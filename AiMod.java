package ai.bot;

import com.google.gson.*;
import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.message.v1.ServerMessageEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.commands.Commands;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.CompletableFuture;

public class AiMod implements ModInitializer {
    public static class Config {
        String url = "http://localhost:11434";
        String model = "llama3.1:8b";
        int autoJoin = 1;
        List<String> names = List.of("Pixel_Fox", "MossyMiner", "Kuba_22", "CreeperBait", "NightOwl77");
        List<String> skins = List.of("Notch", "jeb_", "Dinnerbone", "Grumm");
    }
    public static Config config = new Config();
    public static final Map<String, Bot> BOTS = new HashMap<>();
    private static final Map<String, Brain> BRAINS = new HashMap<>();
    private static final Path DIR = FabricLoader.getInstance().getConfigDir().resolve("aiplayer");
    private static final Random RANDOM = new Random();

    private static <T> T pick(List<T> list) { return list.get(RANDOM.nextInt(list.size())); }

    static void add(MinecraftServer s, ServerPlayer near, String wanted, String skin) {
        String name = wanted != null ? wanted : pick(config.names);
        if (name.length() > 16 || s.getPlayerList().getPlayerByName(name) != null) return;
        String skinName = skin != null ? skin : pick(config.skins);
        CompletableFuture.supplyAsync(() -> {
            GameProfile p = new GameProfile(UUIDUtil.createOfflinePlayerUUID(name), name);
            try {
                s.getProfileCache().get(skinName).ifPresent(found -> {
                    var full = s.getSessionService().fetchProfile(found.getId(), true);
                    if (full != null) p.getProperties().putAll(full.profile().getProperties());
                });
            } catch (Exception e) { e.printStackTrace(); }
            return p;
        }).thenAcceptAsync(p -> {
            if (near.isRemoved() || s.getPlayerList().getPlayerByName(name) != null) return;
            BOTS.put(name.toLowerCase(), Bot.spawn(s, near, p));
        }, s);
    }

    @Override public void onInitialize() {
        try {
            Files.createDirectories(DIR);
            Path f = DIR.resolve("config.json");
            if (Files.exists(f)) config = new Gson().fromJson(Files.readString(f), Config.class);
            else Files.writeString(f, new GsonBuilder().setPrettyPrinting().create().toJson(config));
        } catch (Exception e) { e.printStackTrace(); }

        CommandRegistrationCallback.EVENT.register((d, access, env) -> d.register(
            Commands.literal("aiplayer").requires(c -> c.hasPermission(2))
                .then(Commands.literal("add").executes(c -> {
                        add(c.getSource().getServer(), c.getSource().getPlayerOrException(), null, null); return 1; })
                    .then(Commands.argument("name", StringArgumentType.word()).executes(c -> {
                            add(c.getSource().getServer(), c.getSource().getPlayerOrException(),
                                StringArgumentType.getString(c, "name"), null); return 1; })
                        .then(Commands.argument("skin", StringArgumentType.word()).executes(c -> {
                            add(c.getSource().getServer(), c.getSource().getPlayerOrException(),
                                StringArgumentType.getString(c, "name"), StringArgumentType.getString(c, "skin")); return 1; }))))
                .then(Commands.literal("remove").then(Commands.argument("name", StringArgumentType.word()).executes(c -> {
                    Bot b = BOTS.remove(StringArgumentType.getString(c, "name").toLowerCase());
                    if (b != null) b.leave();
                    return 1; })))));

        ServerPlayConnectionEvents.JOIN.register((handler, sender, s) -> {
            ServerPlayer p = handler.player;
            if (!(p instanceof Bot) && BOTS.isEmpty())
                s.execute(() -> { for (int i = 0; i < config.autoJoin; i++) add(s, p, null, null); });
        });

        // Talk in normal chat: a bot answers only when the message has its name.
        ServerMessageEvents.CHAT.register((message, sender, params) -> {
            if (sender instanceof Bot) return;
            String text = message.signedContent();
            for (Bot bot : List.copyOf(BOTS.values())) {
                String name = bot.getGameProfile().getName();
                if (!text.toLowerCase().matches(".*(?<![a-z0-9_])" + name.toLowerCase() + "(?![a-z0-9_]).*")) continue;
                MinecraftServer s = sender.server;
                BRAINS.computeIfAbsent(name.toLowerCase(), k -> new Brain(name, DIR))
                    .reply(sender.getGameProfile().getName(), text)
                    .thenAcceptAsync(answer -> {
                        if (BOTS.get(name.toLowerCase()) != bot) return;
                        if (answer.contains("[FOLLOW]")) bot.following = sender;
                        if (answer.contains("[STOP]")) bot.following = null;
                        String clean = answer.replaceAll("\\[(FOLLOW|STOP)\\]", "").trim();
                        if (!clean.isEmpty()) s.getPlayerList().broadcastSystemMessage(
                            Component.literal("<" + name + "> " + clean), false);
                    }, s);
            }
        });

        ServerLifecycleEvents.SERVER_STOPPED.register(s -> BOTS.clear());
    }
}
