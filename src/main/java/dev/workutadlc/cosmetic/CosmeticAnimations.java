// Adapted from the supplied Warecode 26.3 Cosmetics component.
package dev.workutadlc.cosmetic;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import dev.workutadlc.cosmetic.CosmeticDef;
import dev.workutadlc.cosmetic.geo.GeoBone;
import dev.workutadlc.cosmetic.geo.GeoModel;

public final class CosmeticAnimations {
    private static final Map<Integer, Map<String, float[]>> INITIAL = new ConcurrentHashMap<Integer, Map<String, float[]>>();
    private static final Map<Integer, AnimationData> CACHE = new ConcurrentHashMap<Integer, AnimationData>();
    private static final Set<Integer> NONE = ConcurrentHashMap.newKeySet();
    private static final Map<Integer, Long> START = new ConcurrentHashMap<Integer, Long>();

    private CosmeticAnimations() {
    }

    public static void apply(int index, CosmeticDef def, GeoModel model) {
        if (model == null) {
            return;
        }
        Map initMap = INITIAL.computeIfAbsent(index, k -> {
            HashMap<String, float[]> snap = new HashMap<String, float[]>();
            for (GeoBone bone : model.topLevelBones) {
                CosmeticAnimations.snapshotBone(bone, snap);
            }
            return snap;
        });
        for (GeoBone bone : model.topLevelBones) {
            CosmeticAnimations.resetBone(bone, initMap);
        }
        if (def == null || def.animationJson == null || NONE.contains(index)) {
            return;
        }
        AnimationData data = CACHE.get(index);
        if (data == null) {
            data = CosmeticAnimations.parseAnimation(def.animationJson);
            if (data == null) {
                NONE.add(index);
                return;
            }
            CACHE.put(index, data);
        }
        long startNanos = START.computeIfAbsent(index, k -> System.nanoTime());
        float elapsed = Math.max(0.0f, (float)(System.nanoTime() - startNanos) / 1.0E9f);
        float time = data.loop && data.length > 0.0f ? elapsed % data.length : Math.min(elapsed, data.length);
        for (Map.Entry<String, BoneAnimationData> entry : data.bones.entrySet()) {
            GeoBone bone = model.findBone(entry.getKey());
            if (bone == null) continue;
            BoneAnimationData bad = entry.getValue();
            float[] base = (float[])initMap.get(entry.getKey());
            if (base == null) {
                base = new float[]{0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 1.0f, 1.0f, 1.0f};
            }
            if (!bad.rotation.isEmpty()) {
                float[] rot = CosmeticAnimations.interpolate(bad.rotation, time);
                bone.setRotationX(base[0] + (float)Math.toRadians(-rot[0]));
                bone.setRotationY(base[1] + (float)Math.toRadians(-rot[1]));
                bone.setRotationZ(base[2] + (float)Math.toRadians(rot[2]));
            }
            if (!bad.position.isEmpty()) {
                float[] pos = CosmeticAnimations.interpolate(bad.position, time);
                bone.setPositionX(base[3] + pos[0]);
                bone.setPositionY(base[4] + pos[1]);
                bone.setPositionZ(base[5] + pos[2]);
            }
            if (bad.scale.isEmpty()) continue;
            float[] sc = CosmeticAnimations.interpolate(bad.scale, time);
            bone.setScaleX(base[6] * sc[0]);
            bone.setScaleY(base[7] * sc[1]);
            bone.setScaleZ(base[8] * sc[2]);
        }
    }

    private static void snapshotBone(GeoBone bone, Map<String, float[]> out) {
        if (bone.name != null) {
            out.put(bone.name, new float[]{bone.getRotationX(), bone.getRotationY(), bone.getRotationZ(), bone.getPositionX(), bone.getPositionY(), bone.getPositionZ(), bone.getScaleX(), bone.getScaleY(), bone.getScaleZ()});
        }
        for (GeoBone child : bone.childBones) {
            CosmeticAnimations.snapshotBone(child, out);
        }
    }

    private static void resetBone(GeoBone bone, Map<String, float[]> init) {
        float[] b;
        if (bone.name != null && (b = init.get(bone.name)) != null) {
            bone.setRotationX(b[0]);
            bone.setRotationY(b[1]);
            bone.setRotationZ(b[2]);
            bone.setPositionX(b[3]);
            bone.setPositionY(b[4]);
            bone.setPositionZ(b[5]);
            bone.setScaleX(b[6]);
            bone.setScaleY(b[7]);
            bone.setScaleZ(b[8]);
        }
        for (GeoBone child : bone.childBones) {
            CosmeticAnimations.resetBone(child, init);
        }
    }

    private static AnimationData parseAnimation(JsonObject animRoot) {
        if (!animRoot.has("animations") || !animRoot.get("animations").isJsonObject()) {
            return null;
        }
        JsonObject animations = animRoot.getAsJsonObject("animations");
        // The icon pose can be listed before the wearable clip and has its own origin.
        for (var first : animations.entrySet()) {
            if (!first.getValue().isJsonObject()) continue;
            String name = first.getKey();
            if (name.equals("gui") || name.startsWith("gui.") || name.endsWith(".gui")) continue;
            JsonObject animObj = first.getValue().getAsJsonObject();
            boolean loop = animObj.has("loop") && animObj.get("loop").isJsonPrimitive() && animObj.get("loop").getAsBoolean();
            float length = animObj.has("animation_length") && animObj.get("animation_length").isJsonPrimitive() ? animObj.get("animation_length").getAsFloat() : 1.0f;
            AnimationData data = new AnimationData(loop, length);
            if (animObj.has("bones") && animObj.get("bones").isJsonObject()) {
                JsonObject bonesObj = animObj.getAsJsonObject("bones");
                for (Map.Entry be : bonesObj.entrySet()) {
                    if (!((JsonElement)be.getValue()).isJsonObject()) continue;
                    JsonObject bo = ((JsonElement)be.getValue()).getAsJsonObject();
                    BoneAnimationData bad = new BoneAnimationData();
                    CosmeticAnimations.parseKeyframes(bo.get("rotation"), bad.rotation);
                    CosmeticAnimations.parseKeyframes(bo.get("position"), bad.position);
                    CosmeticAnimations.parseKeyframes(bo.get("scale"), bad.scale);
                    data.bones.put((String)be.getKey(), bad);
                }
            }
            return data;
        }
        return null;
    }

    private static void parseKeyframes(JsonElement el, TreeMap<Float, float[]> out) {
        if (el == null || !el.isJsonObject()) {
            return;
        }
        for (Map.Entry e : el.getAsJsonObject().entrySet()) {
            float t;
            try {
                t = Float.parseFloat((String)e.getKey());
            }
            catch (NumberFormatException ignored) {
                continue;
            }
            JsonElement val = (JsonElement)e.getValue();
            if (val.isJsonArray()) {
                out.put(Float.valueOf(t), CosmeticAnimations.toVec3(val.getAsJsonArray()));
                continue;
            }
            if (!val.isJsonObject()) continue;
            JsonObject vo = val.getAsJsonObject();
            if (vo.has("vector") && vo.get("vector").isJsonArray()) {
                out.put(Float.valueOf(t), CosmeticAnimations.toVec3(vo.getAsJsonArray("vector")));
                continue;
            }
            out.put(Float.valueOf(t), new float[]{0.0f, 0.0f, 0.0f});
        }
    }

    private static float[] toVec3(JsonArray arr) {
        if (arr.size() < 3) {
            return new float[]{0.0f, 0.0f, 0.0f};
        }
        return new float[]{arr.get(0).getAsFloat(), arr.get(1).getAsFloat(), arr.get(2).getAsFloat()};
    }

    private static float[] interpolate(TreeMap<Float, float[]> map, float time) {
        if (map.isEmpty()) {
            return new float[]{0.0f, 0.0f, 0.0f};
        }
        Map.Entry<Float, float[]> prev = map.floorEntry(Float.valueOf(time));
        Map.Entry<Float, float[]> next = map.ceilingEntry(Float.valueOf(time));
        if (prev == null) {
            return next.getValue();
        }
        if (next == null || prev.getKey().equals(next.getKey())) {
            return prev.getValue();
        }
        float span = next.getKey().floatValue() - prev.getKey().floatValue();
        if (span <= 1.0E-5f) {
            return next.getValue();
        }
        float alpha = (time - prev.getKey().floatValue()) / span;
        float[] a = prev.getValue();
        float[] b = next.getValue();
        return new float[]{a[0] + alpha * (b[0] - a[0]), a[1] + alpha * (b[1] - a[1]), a[2] + alpha * (b[2] - a[2])};
    }

    private static final class AnimationData {
        final boolean loop;
        final float length;
        final Map<String, BoneAnimationData> bones = new HashMap<String, BoneAnimationData>();

        AnimationData(boolean loop, float length) {
            this.loop = loop;
            this.length = length;
        }
    }

    private static final class BoneAnimationData {
        final TreeMap<Float, float[]> rotation = new TreeMap();
        final TreeMap<Float, float[]> position = new TreeMap();
        final TreeMap<Float, float[]> scale = new TreeMap();

        private BoneAnimationData() {
        }
    }
}

