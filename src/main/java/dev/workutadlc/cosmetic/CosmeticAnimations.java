// Adapted from the supplied Warecode 26.3 Cosmetics component.
package dev.workutadlc.cosmetic;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.HashMap;
import java.util.Map;
import java.util.EnumMap;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import dev.workutadlc.cosmetic.CosmeticDef;
import dev.workutadlc.cosmetic.geo.GeoBone;
import dev.workutadlc.cosmetic.geo.GeoModel;

public final class CosmeticAnimations {
    private static final Map<Integer, Map<String, float[]>> INITIAL = new ConcurrentHashMap<Integer, Map<String, float[]>>();
    enum Motion {
        IDLE("idle", "main"), WALK("walking","walk","moving","run"),
        FLY("elytra","flying","fly"), SWIM("swimming","swimmings","water","water_deep"), SNEAK("sneak");
        final java.util.List<String> names;
        Motion(String... names) { this.names = java.util.List.of(names); }
    }

    private static final Map<Integer, Map<Motion, AnimationData>> CACHE = new ConcurrentHashMap<>();
    static final long START = System.nanoTime();

    private CosmeticAnimations() {}

    public static void apply(int index, CosmeticDef def, GeoModel model) {
        apply(index, def, model, Motion.IDLE, System.nanoTime() - START);
    }

    static void apply(int index, CosmeticDef def, GeoModel model, Motion motion, long nanos) {
        if (model == null || def == null || def.animationJson == null) return;
        var clips = CACHE.computeIfAbsent(index, ignored -> parseClips(def.animationJson));
        var data = clips.getOrDefault(motion, clips.get(Motion.IDLE));
        if (data == null) return;
        var initMap = INITIAL.computeIfAbsent(index, k -> {
            var snap = new HashMap<String, float[]>();
            for (GeoBone bone : model.topLevelBones) snapshotBone(bone, snap);
            return snap;
        });
        for (GeoBone bone : model.topLevelBones) resetBone(bone, initMap);
        double elapsed = Math.max(0, nanos * 1e-9);
        float time = (float)(data.loop && data.length > 0 ? elapsed % data.length : Math.min(elapsed, data.length));
        for (Map.Entry<String, BoneAnimationData> entry : data.bones.entrySet()) {
            GeoBone bone = model.findBone(entry.getKey());
            if (bone == null) continue;
            BoneAnimationData bad = entry.getValue();
            float[] base = initMap.get(entry.getKey());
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

    // Bedrock packs use both fully qualified names and short clips such as "main.sneak".
    private static Map<Motion, AnimationData> parseClips(JsonObject root) {
        var clips = new EnumMap<Motion, AnimationData>(Motion.class);
        if (!root.has("animations") || !root.get("animations").isJsonObject()) return clips;
        AnimationData fallback = null;
        for (var entry : root.getAsJsonObject("animations").entrySet()) {
            String name = entry.getKey().toLowerCase(java.util.Locale.ROOT);
            if (!entry.getValue().isJsonObject() || name.contains("gui")) continue;
            var clip = entry.getValue().getAsJsonObject();
            if (!clip.has("bones") || !clip.get("bones").isJsonObject()) continue;
            var data = new AnimationData(clip.has("loop") && clip.get("loop").getAsBoolean(),
                    clip.has("animation_length") ? clip.get("animation_length").getAsFloat() : 1f);
            for (var part : clip.getAsJsonObject("bones").entrySet()) {
                if (!part.getValue().isJsonObject()) continue;
                var bone = part.getValue().getAsJsonObject();
                var tracks = new BoneAnimationData();
                parseKeyframes(bone.get("rotation"), tracks.rotation);
                parseKeyframes(bone.get("position"), tracks.position);
                parseKeyframes(bone.get("scale"), tracks.scale);
                data.bones.put(part.getKey(), tracks);
            }
            if (fallback == null) fallback = data;
            String suffix = name.substring(name.lastIndexOf('.') + 1);
            for (Motion motion : Motion.values()) {
                if (motion.names.contains(suffix)) clips.putIfAbsent(motion, data);
            }
        }
        if (fallback != null) clips.putIfAbsent(Motion.IDLE, fallback);
        return clips;
    }

    record Key(float[] in, float[] out, boolean curved, boolean ease) {}

    static void parseKeyframes(JsonElement channel, TreeMap<Float,Key> out) {
        if (channel == null) return;
        if (channel.isJsonArray()) {
            addKey(out, 0, channel);
        } else if (channel.isJsonObject()) {
            for (var entry : channel.getAsJsonObject().entrySet()) {
                try {
                    float time = Float.parseFloat(entry.getKey());
                    if (Float.isFinite(time)) addKey(out, time, entry.getValue());
                } catch (NumberFormatException ignored) {
                    // Ignore metadata and unsupported expressions.
                }
            }
        }
    }

    private static float[] vector(JsonElement el) {
        if (el == null || !el.isJsonArray() || el.getAsJsonArray().size() < 3) return null;
        JsonArray a = el.getAsJsonArray();
        float[] result = new float[3];
        for (int i=0; i<3; i++) {
            if (!a.get(i).isJsonPrimitive() || !a.get(i).getAsJsonPrimitive().isNumber()) return null;
            result[i] = a.get(i).getAsFloat();
            if (!Float.isFinite(result[i])) return null;
        }
        return result;
    }

    private static void addKey(TreeMap<Float,Key> out, float time, JsonElement value) {
        var obj = value.isJsonObject() ? value.getAsJsonObject() : null;
        float[] after = obj == null ? vector(value) : vector(obj.get("post"));
        if (after == null && obj != null) after = vector(obj.get("vector"));
        float[] before = obj == null ? null : vector(obj.get("pre"));
        if (after == null) after = before;
        if (after == null) return;
        out.put(time, new Key(before == null ? after : before, after,
                obj != null && obj.has("lerp_mode") && "catmullrom".equals(obj.get("lerp_mode").getAsString()),
                obj != null && obj.has("easing") && "easeInOutQuad".equals(obj.get("easing").getAsString())));
    }

    static float[] interpolate(TreeMap<Float,Key> map, float time) {
        var left = map.floorEntry(time);
        if (left == null) return map.firstEntry().getValue().in;
        var right = map.higherEntry(time);
        Key a = left.getValue();
        if (right == null || left.getKey() == time) return a.out;
        Key b = right.getValue();
        float u = (time - left.getKey()) / (right.getKey() - left.getKey());
        if (a.ease || b.ease) u = u < .5f ? 2*u*u : 1-2*(1-u)*(1-u);
        float[] result = new float[3];
        if (a.curved || b.curved) {
            var prev = map.lowerEntry(left.getKey());
            var next = map.higherEntry(right.getKey());
            for (int i=0; i<3; i++) {
                float p = a.out[i], q = b.in[i];
                float l = prev == null ? p : prev.getValue().out[i];
                float r = next == null ? q : next.getValue().in[i];
                result[i] = p + .5f*u*((q-l) + u*((2*l-5*p+4*q-r) + u*(3*(p-q)+r-l)));
            }
        } else {
            for (int i=0; i<3; i++) result[i] = a.out[i] + u*(b.in[i]-a.out[i]);
        }
        return result;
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
        final TreeMap<Float, Key> rotation = new TreeMap<>();
        final TreeMap<Float, Key> position = new TreeMap<>();
        final TreeMap<Float, Key> scale = new TreeMap<>();

        private BoneAnimationData() {
        }
    }
}

