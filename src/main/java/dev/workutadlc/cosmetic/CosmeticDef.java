package dev.workutadlc.cosmetic;

import com.google.gson.JsonObject;
import net.minecraft.resources.Identifier;
import dev.workutadlc.cosmetic.AttachPos;

public final class CosmeticDef {
    public final String name;
    public final String displayName;
    public final int index;
    public final String type;
    public final Identifier icon;
    public final Identifier texture;
    public final AttachPos pos;
    public final float scale;
    public final float x;
    public final float y;
    public final float z;
    public final float yaw;
    public final float pitch;
    public final float roll;
    public final float previewScale;
    public final float previewY;
    public final String rawModelJson;
    public final JsonObject animationJson;

    private CosmeticDef(String name, String displayName, int index, String type,
                        Identifier texture, AttachPos pos, float scale,
                        float x, float y, float z, float yaw, float pitch, float roll,
                        float previewScale, float previewY, String rawModelJson,
                        JsonObject animationJson) {
        this.name = name;
        this.displayName = displayName;
        this.index = index;
        this.type = type;
        this.texture = texture;
        this.icon = Identifier.fromNamespaceAndPath("workutadlc", "textures/cosmetics/icons/" + index + ".png");
        this.pos = pos;
        this.scale = scale;
        this.x = x;
        this.y = y;
        this.z = z;
        this.yaw = yaw;
        this.pitch = pitch;
        this.roll = roll;
        this.previewScale = previewScale;
        this.previewY = previewY;
        this.rawModelJson = rawModelJson;
        this.animationJson = animationJson;
    }

    static final String MASK = "mask";

    float modelScale(boolean helmet) {
        // A mask spans ten model pixels. It needs to clear the ten-pixel helmet on all four sides.
        return helmet && MASK.equals(type) ? 1.04f : modelScale();
    }

    // Some models were authored with a mirrored basis. Their origin and scale are a pair.
    float modelScale() {
        return Math.abs(scale) < .01f ? 1f : scale;
    }

    float anchorY() {
        return y + switch (pos) {
            case HEAD -> .5f;
            case ABOVE_HEAD -> .75f;
            case BODY -> -.3f;
            case RIGHT_ARM, LEFT_ARM -> -.25f;
            case RIGHT_LEG, LEFT_LEG -> -.35f;
            case FREE -> 0;
        };
    }

    // Extra clearance for wearables with a deep brim, face accessories and extended gliders.
    float mountedY(boolean helmet) {
        if (MASK.equals(type)) return (4f - 5f * modelScale(helmet)) / 16f;
        float offset = anchorY();
        if (index == 163 || index == 164) return offset - .19f; // Carrot nose
        if (index == 87) return offset - .19f; // Amethyst Glider
        if (index == 96) offset += .22f; // Gentleman Tophat
        if (index == 102) return offset + (helmet ? .19f : .07f); // Classic Bowler
        if (helmet && pos == AttachPos.HEAD && "hat".equals(type)
                && index != 94 && index != 95) offset += 1f / 16;
        return offset;
    }

    // Seat the bowler brim on the mask so the face plate cannot protrude through the ribbon.
    float bowlerLift(boolean helmet) {
        return index == 102 ? (helmet ? .08f : .16f) : 0f;
    }

    float mountedZ(boolean chestplate) {
        if (index == 163 || index == 164) return z - .19f; // Carrot nose
        return z + (chestplate && "wings".equals(type) ? 1f / 16 : 0);
    }

    static CosmeticDef watch(int id, String label) {
        return new CosmeticDef("watch_"+id, label, id, "watch", null, AttachPos.RIGHT_ARM,
                1,0,0,0,0,0,0,1,0,null,null);
    }

    public static CosmeticDef fromJson(JsonObject obj, int index) {
        AttachPos pos;
        String rawType;
        if (obj == null || !obj.has("name")) {
            return null;
        }
        String rawName = obj.get("name").getAsString();
        String cleanName = (rawName.startsWith("pulse_") ? rawName.substring(6) : rawName).trim();
        if (cleanName.isEmpty()) {
            cleanName = "Cosmetic #" + index;
        }
        String type = CosmeticDef.typeByIndex(index);
        if (obj.has("type") && obj.get("type").isJsonPrimitive() && (rawType = obj.get("type").getAsString()) != null && !rawType.isEmpty()) {
            type = rawType;
        }
        Identifier texture = Identifier.fromNamespaceAndPath("workutadlc", "textures/cosmetics/cosmetic_" + index + ".png");
        pos = obj.has("pos") && obj.get("pos").isJsonPrimitive() ? AttachPos.getById(obj.get("pos").getAsInt()) : AttachPos.HEAD;
        if (!obj.has("pos") && "cape".equals(type)) {
            pos = AttachPos.BODY;
        }
        float scale = CosmeticDef.getFloat(obj, "scale", 1.0f);
        float x = CosmeticDef.getFloat(obj, "x", 0.0f);
        float y = CosmeticDef.getFloat(obj, "y", 0.0f);
        float z = CosmeticDef.getFloat(obj, "z", 0.0f);
        float yaw = CosmeticDef.getFloat(obj, "yaw", 0.0f);
        float pitch = CosmeticDef.getFloat(obj, "pitch", 0.0f);
        float roll = CosmeticDef.getFloat(obj, "roll", 0.0f);
        float previewScale = CosmeticDef.getFloat(obj, "previewScale", 1.0f);
        float previewY = CosmeticDef.getFloat(obj, "previewY", 0.0f);
        String rawModel = obj.has("model") && obj.get("model").isJsonObject() ? obj.getAsJsonObject("model").toString() : null;
        JsonObject anim = obj.has("animation") && obj.get("animation").isJsonObject() ? obj.getAsJsonObject("animation") : null;
        return new CosmeticDef(rawName, cleanName, index, type, texture, pos, scale,
                x, y, z, yaw, pitch, roll, previewScale, previewY, rawModel, anim);
    }

    public static String typeByIndex(int index) {
        if (index <= 13) {
            return "cape";
        }
        if (index <= 26) {
            return "wings";
        }
        if (index <= 37) {
            return "bodywear";
        }
        if (index <= 49) {
            return "pet";
        }
        if (index <= 62) {
            return "hat";
        }
        if (index >= 63 && index <= 66) return MASK;
        return "misc";
    }

    private static float getFloat(JsonObject obj, String key, float def) {
        return obj.has(key) && obj.get(key).isJsonPrimitive() ? obj.get(key).getAsFloat() : def;
    }
}
