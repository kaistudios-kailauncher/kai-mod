package com.kaistudios.kaiwardrobe;

import com.google.gson.*;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.io.InputStreamReader;

public class WardrobeLayer extends RenderLayer<AvatarRenderState, PlayerModel> {
    private static final JsonArray ITEMS = load();
    private static final int[][][] FACES = {
        {{0,0,1},{1,0,0},{0,1,0}}, {{0,0,-1},{1,0,0},{0,1,0}},
        {{1,0,0},{0,0,-1},{0,1,0}}, {{-1,0,0},{0,0,1},{0,1,0}},
        {{0,1,0},{1,0,0},{0,0,-1}}, {{0,-1,0},{1,0,0},{0,0,1}}};

    WardrobeLayer(RenderLayerParent<AvatarRenderState, PlayerModel> parent) { super(parent); }

    private static JsonArray load() {
        try (var in = WardrobeLayer.class.getResourceAsStream("/assets/kaiwardrobe/cosmetics/catalog.json")) {
            return JsonParser.parseReader(new InputStreamReader(in)).getAsJsonObject().getAsJsonArray("items");
        } catch (Exception e) {
            throw new IllegalStateException("catalog.json is missing from the jar", e);
        }
    }

    @Override
    public void submit(PoseStack stack, SubmitNodeCollector out, int light, AvatarRenderState state, float yRot, float xRot) {
        var level = Minecraft.getInstance().level;
        if (level == null || state.isInvisible) return;
        var entity = level.getEntity(state.id);
        if (entity == null) return;
        JsonObject worn = KaiWardrobe.PLAYERS.get(entity.getUUID());
        if (worn == null) return;
        for (JsonElement element : ITEMS) {
            JsonObject item = element.getAsJsonObject();
            String category = item.get("category").getAsString();
            if (!worn.has(category) || !worn.get(category).equals(item.get("id"))) continue;
            for (JsonElement part : item.getAsJsonArray("parts")) {
                draw(stack, out, light, state.ageInTicks / 20f, item.get("id").getAsString(), part.getAsJsonObject());
            }
        }
    }

    private static Vector3f vec(JsonObject o, String key, Vector3f fallback) {
        if (o == null || !o.has(key)) return new Vector3f(fallback);
        JsonArray a = o.getAsJsonArray(key);
        return new Vector3f(a.get(0).getAsFloat(), a.get(1).getAsFloat(), a.get(2).getAsFloat());
    }

    private static Quaternionf turn(Vector3f degrees) {
        return new Quaternionf().rotationXYZ((float) Math.toRadians(degrees.x),
                (float) Math.toRadians(degrees.y), (float) Math.toRadians(degrees.z));
    }

    private void draw(PoseStack stack, SubmitNodeCollector out, int light, float time, String id, JsonObject p) {
        String anchor = p.get("anchor").getAsString();
        PlayerModel model = getParentModel();
        ModelPart bone = switch (anchor) {
            case "head" -> model.head;
            case "body" -> model.body;
            case "rightArm" -> model.rightArm;
            case "leftArm" -> model.leftArm;
            default -> null;
        };
        if (bone == null) return;
        float drop = anchor.equals("body") ? 6 : 0;

        Vector3f zero = new Vector3f();
        Vector3f size = vec(p, "size", zero), pos = vec(p, "pos", zero);
        JsonObject anim = p.has("anim") && p.get("anim").isJsonObject() ? p.getAsJsonObject("anim") : null;
        Vector3f origin = vec(p, "hinge", vec(anim, "pivot", pos));
        Quaternionf swing = new Quaternionf();
        if (anim != null) {
            float angle = (float) (Math.toRadians(anim.get("amp").getAsFloat()) * Math.sin(time * anim.get("speed").getAsFloat()));
            switch (anim.get("axis").getAsString()) {
                case "x" -> swing.rotationX(angle);
                case "y" -> swing.rotationY(angle);
                default -> swing.rotationZ(angle);
            }
        }
        Quaternionf tilt = turn(vec(p, "tilt", zero)), rot = turn(vec(p, "rot", zero));
        String shape = p.has("faces") ? p.get("faces").getAsString() : "box";
        boolean mirror = p.has("mirror") && p.get("mirror").getAsBoolean();
        int color = p.has("color") ? 0xFF000000 | Integer.parseInt(p.get("color").getAsString().substring(1), 16) : -1;

        stack.pushPose();
        bone.translateAndRotate(stack);
        for (int f = 0; f < 6; f++) {
            if (shape.equals("flat") && f > 1) break;
            if (shape.equals("tube") && f > 3) break;
            int tex = f == 1 && p.has("back") ? p.get("back").getAsInt() : p.get("tex").getAsInt();
            Identifier texture = color == -1
                    ? Identifier.fromNamespaceAndPath("kaiwardrobe", "cosmetics/" + id + "_" + tex + ".png")
                    : Identifier.withDefaultNamespace("textures/misc/white.png");
            int[][] face = FACES[f];
            Vector3f[] corners = new Vector3f[4];
            float[][] sign = {{-1, 1}, {-1, -1}, {1, -1}, {1, 1}};
            for (int i = 0; i < 4; i++) {
                Vector3f v = new Vector3f(
                        face[0][0] + face[1][0] * sign[i][0] + face[2][0] * sign[i][1],
                        face[0][1] + face[1][1] * sign[i][0] + face[2][1] * sign[i][1],
                        face[0][2] + face[1][2] * sign[i][0] + face[2][2] * sign[i][1]).mul(size).mul(0.5f);
                rot.transform(v).add(pos).sub(origin);
                swing.transform(tilt.transform(v)).add(origin);
                corners[i] = new Vector3f(v.x, drop - v.y, -v.z).div(16);
            }
            Vector3f n = swing.transform(tilt.transform(rot.transform(new Vector3f(face[0][0], face[0][1], face[0][2]))));
            out.submitCustomGeometry(stack, RenderTypes.entityCutoutNoCull(texture), (pose, buffer) -> {
                for (int i = 0; i < 4; i++) {
                    float u = i < 2 ? 0 : 1;
                    vertex(buffer, pose, corners[i], mirror ? 1 - u : u, i == 1 || i == 2 ? 1 : 0, color, light, n);
                }
            });
        }
        stack.popPose();
    }

    private static void vertex(VertexConsumer b, PoseStack.Pose pose, Vector3f at, float u, float v, int color, int light, Vector3f n) {
        b.addVertex(pose, at.x, at.y, at.z).setColor(color).setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, n.x, -n.y, -n.z);
    }
}