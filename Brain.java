package ai.bot;

import com.google.gson.*;
import java.net.URI;
import java.net.http.*;
import java.nio.file.*;
import java.time.Duration;
import java.util.concurrent.*;

/** One per bot name. All calls run on a single thread, so memory stays in order. */
public class Brain {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final HttpClient HTTP = HttpClient.newHttpClient();
    private final ExecutorService worker = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "aiplayer"); t.setDaemon(true); return t;
    });
    private final String name;
    private final Path file;
    private JsonObject memory = new JsonObject();

    public Brain(String name, Path dir) {
        this.name = name;
        this.file = dir.resolve(name.toLowerCase() + ".json");
        try {
            if (Files.exists(file)) memory = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
        } catch (Exception e) { e.printStackTrace(); }
        if (!memory.has("summary")) memory.addProperty("summary", "");
        if (!memory.has("history")) memory.add("history", new JsonArray());
    }

    private static JsonObject msg(String role, String text) {
        JsonObject o = new JsonObject();
        o.addProperty("role", role);
        o.addProperty("content", text);
        return o;
    }

    private String ask(JsonArray messages) throws Exception {
        JsonObject body = new JsonObject();
        body.addProperty("model", AiMod.config.model);
        body.addProperty("stream", false);
        body.add("messages", messages);
        HttpRequest req = HttpRequest.newBuilder(URI.create(AiMod.config.url + "/api/chat"))
            .timeout(Duration.ofMinutes(3))
            .POST(HttpRequest.BodyPublishers.ofString(body.toString())).build();
        HttpResponse<String> res = HTTP.send(req, HttpResponse.BodyHandlers.ofString());
        if (res.statusCode() != 200) throw new RuntimeException(res.body());
        return JsonParser.parseString(res.body()).getAsJsonObject()
            .getAsJsonObject("message").get("content").getAsString()
            .replaceAll("(?s)<think>.*?</think>", "").trim();
    }

    public CompletableFuture<String> reply(String player, String text) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                JsonArray history = memory.getAsJsonArray("history");
                JsonArray send = new JsonArray();
                send.add(msg("system", "You are " + name + ", a Minecraft player chatting with friends. "
                    + "Reply casually in one or two short sentences. To follow the speaker add [FOLLOW], "
                    + "to stop add [STOP]. You can only chat, follow and stop. Long-term memory: "
                    + memory.get("summary").getAsString()));
                send.addAll(history);
                JsonObject said = msg("user", player + ": " + text);
                send.add(said);
                String answer = ask(send);
                history.add(said);
                history.add(msg("assistant", answer));
                if (history.size() > 40) compress(history);
                Files.createDirectories(file.getParent());
                Files.writeString(file, GSON.toJson(memory));
                return answer;
            } catch (Exception e) {
                e.printStackTrace();
                return "(Ollama error: is it running and is the model pulled?)";
            }
        }, worker);
    }

    private void compress(JsonArray history) throws Exception {
        StringBuilder old = new StringBuilder("Current notes: " + memory.get("summary").getAsString() + "\nNew chat:\n");
        for (int i = 0; i < 20; i++) {
            JsonObject m = history.get(i).getAsJsonObject();
            old.append(m.get("role").getAsString()).append(": ").append(m.get("content").getAsString()).append('\n');
        }
        JsonArray req = new JsonArray();
        req.add(msg("user", "Update the notes with the new chat. Keep names, facts, promises and places. Under 300 words.\n" + old));
        memory.addProperty("summary", ask(req));
        for (int i = 0; i < 20; i++) history.remove(0);
    }
}
