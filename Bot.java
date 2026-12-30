package ai.bot;

import com.mojang.authlib.GameProfile;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.network.DisconnectionDetails;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.damagesource.DamageSource;

public class Bot extends ServerPlayer {
    public ServerPlayer following;

    private Bot(MinecraftServer s, ServerLevel level, GameProfile p) {
        super(s, level, p, ClientInformation.createDefault());
    }

    public static Bot spawn(MinecraftServer s, ServerPlayer near, GameProfile p) {
        Bot bot = new Bot(s, near.serverLevel(), p);
        s.getPlayerList().placeNewPlayer(new FakeConnection(), bot, CommonListenerCookie.createInitial(p, false));
        bot.teleportTo(near.serverLevel(), near.getX(), near.getY(), near.getZ(), near.getYRot(), 0);
        bot.setHealth(bot.getMaxHealth());
        return bot;
    }

    @Override public void tick() {
        if (server.getTickCount() % 10 == 0) {
            connection.resetPosition();
            serverLevel().getChunkSource().move(this);
        }
        zza = 0;
        setJumping(false);
        if (following != null && !following.isRemoved() && following.level() == level()) {
            lookAt(EntityAnchorArgument.Anchor.EYES, following.getEyePosition());
            setYHeadRot(getYRot());
            if (distanceTo(following) > 3) {
                zza = 1;
                if ((horizontalCollision && onGround()) || isInWater()) setJumping(true);
            }
        }
        super.tick();
        doTick();
    }

    public void leave() {
        connection.onDisconnect(new DisconnectionDetails(Component.literal("Left")));
    }

    @Override public void die(DamageSource source) {
        super.die(source);
        server.execute(() -> { AiMod.BOTS.remove(getGameProfile().getName().toLowerCase()); leave(); });
    }
}
