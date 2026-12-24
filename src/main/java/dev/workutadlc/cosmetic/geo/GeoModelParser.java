// Adapted from the supplied Warecode 26.3 Cosmetics component.
package dev.workutadlc.cosmetic.geo;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.HashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import dev.workutadlc.cosmetic.geo.GeoBone;
import dev.workutadlc.cosmetic.geo.GeoCube;
import dev.workutadlc.cosmetic.geo.GeoModel;
import dev.workutadlc.cosmetic.geo.GeoQuad;
import dev.workutadlc.cosmetic.geo.GeoVertex;
import dev.workutadlc.cosmetic.geo.Vec3F;

public final class GeoModelParser {
    private static final Logger LOGGER = LoggerFactory.getLogger((String)"WorkutaDLCCosmetics");

    private GeoModelParser() {
    }

    public static GeoModel parse(String rawJson) {
        if (rawJson == null || rawJson.isEmpty()) {
            return null;
        }
        try {
            JsonObject bObj;
            JsonObject root = JsonParser.parseString((String)rawJson).getAsJsonObject();
            if (!root.has("minecraft:geometry") || !root.get("minecraft:geometry").isJsonArray()) {
                return null;
            }
            JsonArray geos = root.getAsJsonArray("minecraft:geometry");
            if (geos.isEmpty()) {
                return null;
            }
            JsonObject geo = geos.get(0).getAsJsonObject();
            GeoModel model = new GeoModel();
            if (geo.has("description") && geo.get("description").isJsonObject()) {
                JsonObject desc = geo.getAsJsonObject("description");
                if (desc.has("texture_width")) {
                    model.textureWidth = desc.get("texture_width").getAsInt();
                }
                if (desc.has("texture_height")) {
                    model.textureHeight = desc.get("texture_height").getAsInt();
                }
            }
            if (!geo.has("bones") || !geo.get("bones").isJsonArray()) {
                return model;
            }
            JsonArray bonesArr = geo.getAsJsonArray("bones");
            HashMap<String, GeoBone> byName = new HashMap<String, GeoBone>();
            HashMap<String, String> parentOf = new HashMap<String, String>();
            for (JsonElement el : bonesArr) {
                if (!el.isJsonObject()) continue;
                bObj = el.getAsJsonObject();
                GeoBone bone = GeoModelParser.parseBone(bObj, model.textureWidth, model.textureHeight);
                if (bone.name == null) continue;
                byName.put(bone.name, bone);
                if (!bObj.has("parent") || !bObj.get("parent").isJsonPrimitive()) continue;
                parentOf.put(bone.name, bObj.get("parent").getAsString());
            }
            for (JsonElement el : bonesArr) {
                String name;
                GeoBone bone;
                if (!el.isJsonObject() || !(bObj = el.getAsJsonObject()).has("name") || (bone = (GeoBone)byName.get(name = bObj.get("name").getAsString())) == null) continue;
                String pName = (String)parentOf.get(name);
                if (pName != null) {
                    GeoBone pBone = (GeoBone)byName.get(pName);
                    if (pBone == null) continue;
                    bone.parent = pBone;
                    pBone.childBones.add(bone);
                    continue;
                }
                model.topLevelBones.add(bone);
            }
            return model;
        }
        catch (Exception e) {
            LOGGER.warn("Failed to parse GeoModel", (Throwable)e);
            return null;
        }
    }

    private static GeoBone parseBone(JsonObject bObj, int texW, int texH) {
        GeoBone bone = new GeoBone();
        bone.name = bObj.has("name") ? bObj.get("name").getAsString() : "";
        float[] pivot = GeoModelParser.float3(bObj, "pivot", 0.0f, 0.0f, 0.0f);
        bone.rotationPointX = -pivot[0];
        bone.rotationPointY = pivot[1];
        bone.rotationPointZ = pivot[2];
        float[] rot = GeoModelParser.float3(bObj, "rotation", 0.0f, 0.0f, 0.0f);
        bone.setRotationX((float)Math.toRadians(-rot[0]));
        bone.setRotationY((float)Math.toRadians(-rot[1]));
        bone.setRotationZ((float)Math.toRadians(rot[2]));
        if (bObj.has("cubes") && bObj.get("cubes").isJsonArray()) {
            for (JsonElement ce : bObj.getAsJsonArray("cubes")) {
                GeoCube cube;
                if (!ce.isJsonObject() || (cube = GeoModelParser.parseCube(ce.getAsJsonObject(), texW, texH)) == null) continue;
                bone.childCubes.add(cube);
            }
        }
        return bone;
    }

    private static GeoCube parseCube(JsonObject cObj, int texW, int texH) {
        float[] orig = GeoModelParser.float3(cObj, "origin", 0.0f, 0.0f, 0.0f);
        float[] sz = GeoModelParser.float3(cObj, "size", 1.0f, 1.0f, 1.0f);
        float[] piv = GeoModelParser.float3(cObj, "pivot", orig[0], orig[1], orig[2]);
        float[] rot = GeoModelParser.float3(cObj, "rotation", 0.0f, 0.0f, 0.0f);
        float inflate = cObj.has("inflate") && cObj.get("inflate").isJsonPrimitive() ? cObj.get("inflate").getAsFloat() : 0.0f;
        boolean mirror = cObj.has("mirror") && cObj.get("mirror").isJsonPrimitive() && cObj.get("mirror").getAsBoolean();
        GeoCube cube = new GeoCube(sz[0], sz[1], sz[2]);
        cube.inflate = inflate;
        cube.mirror = mirror;
        cube.pivot = new Vec3F(-piv[0], piv[1], piv[2]);
        cube.rotation = new Vec3F((float)Math.toRadians(-rot[0]), (float)Math.toRadians(-rot[1]), (float)Math.toRadians(rot[2]));
        GeoModelParser.buildCubeQuads(cube, orig, sz, inflate, cObj.get("uv"), texW, texH);
        return cube;
    }

    private static void buildCubeQuads(GeoCube cube, float[] orig, float[] size, float inflate, JsonElement uvEl, int texW, int texH) {
        JsonArray arr;
        float ox = orig[0] - inflate;
        float oy = orig[1] - inflate;
        float oz = orig[2] - inflate;
        float sx = size[0] + inflate * 2.0f;
        float sy = size[1] + inflate * 2.0f;
        float sz = size[2] + inflate * 2.0f;
        float x0 = -(ox + sx) / 16.0f;
        float x1 = -ox / 16.0f;
        float y0 = oy / 16.0f;
        float y1 = (oy + sy) / 16.0f;
        float z0 = oz / 16.0f;
        float z1 = (oz + sz) / 16.0f;
        float tw = Math.max(1.0f, (float)texW);
        float th = Math.max(1.0f, (float)texH);
        if (uvEl != null && uvEl.isJsonObject()) {
            JsonObject uvObj = uvEl.getAsJsonObject();
            cube.quads[0] = GeoModelParser.faceQuad("west", uvObj, x0, y0, z0, x0, y1, z1, -1.0f, 0.0f, 0.0f, tw, th);
            cube.quads[1] = GeoModelParser.faceQuad("east", uvObj, x1, y0, z0, x1, y1, z1, 1.0f, 0.0f, 0.0f, tw, th);
            cube.quads[2] = GeoModelParser.faceQuad("down", uvObj, x0, y0, z0, x1, y0, z1, 0.0f, -1.0f, 0.0f, tw, th);
            cube.quads[3] = GeoModelParser.faceQuad("up", uvObj, x0, y1, z0, x1, y1, z1, 0.0f, 1.0f, 0.0f, tw, th);
            cube.quads[4] = GeoModelParser.faceQuad("north", uvObj, x0, y0, z0, x1, y1, z0, 0.0f, 0.0f, -1.0f, tw, th);
            cube.quads[5] = GeoModelParser.faceQuad("south", uvObj, x0, y0, z1, x1, y1, z1, 0.0f, 0.0f, 1.0f, tw, th);
            return;
        }
        float u = 0.0f;
        float v = 0.0f;
        if (uvEl != null && uvEl.isJsonArray() && (arr = uvEl.getAsJsonArray()).size() >= 2) {
            u = arr.get(0).getAsFloat();
            v = arr.get(1).getAsFloat();
        }
        float w = sx;
        float h = sy;
        float d = sz;
        cube.quads[0] = new GeoQuad(GeoModelParser.faceVertices("west", x0, y0, z0, x0, y1, z1, (u + d + w) / tw, (v + d) / th, d / tw, h / th), -1.0f, 0.0f, 0.0f);
        cube.quads[1] = new GeoQuad(GeoModelParser.faceVertices("east", x1, y0, z0, x1, y1, z1, u / tw, (v + d) / th, d / tw, h / th), 1.0f, 0.0f, 0.0f);
        cube.quads[2] = new GeoQuad(GeoModelParser.faceVertices("down", x0, y0, z0, x1, y0, z1, (u + d + w) / tw, v / th, w / tw, d / th), 0.0f, -1.0f, 0.0f);
        cube.quads[3] = new GeoQuad(GeoModelParser.faceVertices("up", x0, y1, z0, x1, y1, z1, (u + d) / tw, v / th, w / tw, d / th), 0.0f, 1.0f, 0.0f);
        cube.quads[4] = new GeoQuad(GeoModelParser.faceVertices("north", x0, y0, z0, x1, y1, z0, (u + d + w) / tw, (v + d) / th, w / tw, h / th), 0.0f, 0.0f, -1.0f);
        cube.quads[5] = new GeoQuad(GeoModelParser.faceVertices("south", x0, y0, z1, x1, y1, z1, (u + d + w + d) / tw, (v + d) / th, w / tw, h / th), 0.0f, 0.0f, 1.0f);
    }

    private static GeoQuad faceQuad(String face, JsonObject uvObj, float x0, float y0, float z0, float x1, float y1, float z1, float nx, float ny, float nz, float tw, float th) {
        JsonArray arr;
        if (!uvObj.has(face) || !uvObj.get(face).isJsonObject()) {
            return null;
        }
        JsonObject fObj = uvObj.getAsJsonObject(face);
        float u = 0.0f;
        float v = 0.0f;
        float uw = 0.0f;
        float vh = 0.0f;
        if (fObj.has("uv") && fObj.get("uv").isJsonArray() && (arr = fObj.getAsJsonArray("uv")).size() >= 2) {
            u = arr.get(0).getAsFloat();
            v = arr.get(1).getAsFloat();
        }
        if (fObj.has("uv_size") && fObj.get("uv_size").isJsonArray() && (arr = fObj.getAsJsonArray("uv_size")).size() >= 2) {
            uw = arr.get(0).getAsFloat();
            vh = arr.get(1).getAsFloat();
        }
        GeoVertex[] verts = GeoModelParser.faceVertices(face, x0, y0, z0, x1, y1, z1, u / tw, v / th, uw / tw, vh / th);
        return new GeoQuad(verts, nx, ny, nz);
    }

    private static GeoVertex[] faceVertices(String face, float x0, float y0, float z0, float x1, float y1, float z1, float u0, float v0, float uw, float vh) {
        GeoVertex[] geoVertexArray;
        float u1 = u0 + uw;
        float v1 = v0 + vh;
        switch (face) {
            case "north": {
                GeoVertex[] geoVertexArray2 = new GeoVertex[4];
                geoVertexArray2[0] = new GeoVertex(x1, y1, z0, u0, v0);
                geoVertexArray2[1] = new GeoVertex(x0, y1, z0, u1, v0);
                geoVertexArray2[2] = new GeoVertex(x0, y0, z0, u1, v1);
                geoVertexArray = geoVertexArray2;
                geoVertexArray2[3] = new GeoVertex(x1, y0, z0, u0, v1);
                break;
            }
            case "south": {
                GeoVertex[] geoVertexArray3 = new GeoVertex[4];
                geoVertexArray3[0] = new GeoVertex(x0, y1, z1, u0, v0);
                geoVertexArray3[1] = new GeoVertex(x1, y1, z1, u1, v0);
                geoVertexArray3[2] = new GeoVertex(x1, y0, z1, u1, v1);
                geoVertexArray = geoVertexArray3;
                geoVertexArray3[3] = new GeoVertex(x0, y0, z1, u0, v1);
                break;
            }
            case "east": {
                GeoVertex[] geoVertexArray4 = new GeoVertex[4];
                geoVertexArray4[0] = new GeoVertex(x1, y1, z1, u0, v0);
                geoVertexArray4[1] = new GeoVertex(x1, y1, z0, u1, v0);
                geoVertexArray4[2] = new GeoVertex(x1, y0, z0, u1, v1);
                geoVertexArray = geoVertexArray4;
                geoVertexArray4[3] = new GeoVertex(x1, y0, z1, u0, v1);
                break;
            }
            case "west": {
                GeoVertex[] geoVertexArray5 = new GeoVertex[4];
                geoVertexArray5[0] = new GeoVertex(x0, y1, z0, u0, v0);
                geoVertexArray5[1] = new GeoVertex(x0, y1, z1, u1, v0);
                geoVertexArray5[2] = new GeoVertex(x0, y0, z1, u1, v1);
                geoVertexArray = geoVertexArray5;
                geoVertexArray5[3] = new GeoVertex(x0, y0, z0, u0, v1);
                break;
            }
            case "up": {
                GeoVertex[] geoVertexArray6 = new GeoVertex[4];
                geoVertexArray6[0] = new GeoVertex(x0, y1, z0, u0, v0);
                geoVertexArray6[1] = new GeoVertex(x0, y1, z1, u1, v0);
                geoVertexArray6[2] = new GeoVertex(x1, y1, z1, u1, v1);
                geoVertexArray = geoVertexArray6;
                geoVertexArray6[3] = new GeoVertex(x1, y1, z0, u0, v1);
                break;
            }
            case "down": {
                GeoVertex[] geoVertexArray7 = new GeoVertex[4];
                geoVertexArray7[0] = new GeoVertex(x1, y0, z0, u0, v0);
                geoVertexArray7[1] = new GeoVertex(x1, y0, z1, u1, v0);
                geoVertexArray7[2] = new GeoVertex(x0, y0, z1, u1, v1);
                geoVertexArray = geoVertexArray7;
                geoVertexArray7[3] = new GeoVertex(x0, y0, z0, u0, v1);
                break;
            }
            default: {
                geoVertexArray = new GeoVertex[]{};
            }
        }
        return geoVertexArray;
    }

    private static float[] float3(JsonObject obj, String key, float dx, float dy, float dz) {
        if (obj == null || !obj.has(key) || !obj.get(key).isJsonArray()) {
            return new float[]{dx, dy, dz};
        }
        JsonArray arr = obj.getAsJsonArray(key);
        if (arr.size() < 3) {
            return new float[]{dx, dy, dz};
        }
        return new float[]{arr.get(0).getAsFloat(), arr.get(1).getAsFloat(), arr.get(2).getAsFloat()};
    }
}

