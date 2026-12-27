package com.kaistudios.kaiwardrobe;

import com.google.gson.*;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityFeatureRendererRegistrationCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;

import java.net.URI;
import java.net.http.*;
import java.nio.file.*;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;

public class KaiWardrobe implements ClientModInitializer {
    static final String SERVER = "https://kai-server-1812.onrender.com";
    static final Map<UUID, JsonObject> PLAYERS = new ConcurrentHashMap<>();
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private final ExecutorService worker = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "kai-wardrobe");
        t.setDaemon(true);
        return t;
    });
    private String uploaded = "";
    private long uploadedAt;
    private int ticks;

    @Override
    @SuppressWarnings("unchecked")
    public void onInitializeClient() {
        LivingEntityFeatureRendererRegistrationCallback.EVENT.register((type, renderer, helper, context) -> {
            if (renderer instanceof AvatarRenderer<?>) {
                helper.register(new WardrobeLayer((RenderLayerParent<AvatarRenderState, PlayerModel>) (Object) renderer));
            }
        });
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (mc.level == null || ticks++ % 200 != 0) return;
            List<String> ids = mc.level.players().stream().limit(100)
                    .map(p -> p.getUUID().toString().replace("-", "")).toList();
            worker.execute(() -> sync(mc, ids));
        });
    }
    public static JsonObject wornBy(UUID id) {
        return PLAYERS.get(id);
    }
    private void sync(Minecraft mc, List<String> ids) {
        try {
            Path file = Path.of(System.getProperty("user.home"), ".kailauncher", "cosmetics.json");
            String mine = Files.exists(file) ? Files.readString(file) : "{}";
            UUID self = mc.getUser().getProfileId();
            PLAYERS.put(self, JsonParser.parseString(mine).getAsJsonObject());
            if (!mine.equals(uploaded) || System.currentTimeMillis() - uploadedAt > 600_000) {
                uploaded = mine;
                uploadedAt = System.currentTimeMillis();
                String serverId = UUID.randomUUID().toString().replace("-", "");
                mc.services().sessionService().joinServer(self, mc.getUser().getAccessToken(), serverId);
                JsonObject body = new JsonObject();
                body.addProperty("name", mc.getUser().getName());
                body.addProperty("serverId", serverId);
                body.add("equipped", PLAYERS.get(self));
                http.send(HttpRequest.newBuilder(URI.create(SERVER + "/equip"))
                        .timeout(Duration.ofSeconds(60))
                        .POST(HttpRequest.BodyPublishers.ofString(body.toString())).build(),
                        HttpResponse.BodyHandlers.discarding());
            }
            var reply = http.send(HttpRequest.newBuilder(URI.create(SERVER + "/players?u=" + String.join(",", ids)))
                    .timeout(Duration.ofSeconds(60)).build(), HttpResponse.BodyHandlers.ofString());
            if (reply.statusCode() != 200) return;
            JsonObject all = JsonParser.parseString(reply.body()).getAsJsonObject();
            for (String id : ids) {
                UUID uuid = UUID.fromString(id.replaceFirst("(.{8})(.{4})(.{4})(.{4})(.{12})", "$1-$2-$3-$4-$5"));
                if (!uuid.equals(self) && all.has(id)) PLAYERS.put(uuid, all.getAsJsonObject(id));
            }
        } catch (Exception e) {
            System.err.println("[KaiWardrobe] sync failed: " + e);
        }
    }
}
