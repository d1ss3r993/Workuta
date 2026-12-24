package dev.workutadlc.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;

/**
 * Optimized binary triangle mesh loader (WM3D format) for 3D emote props.
 * Loads once into flat primitive arrays and submits in a single draw call with zero per-frame allocations.
 */
public final class EmoteMesh {
    private static final Logger LOGGER = LoggerFactory.getLogger(EmoteMesh.class);
    private static final int MAGIC = 0x574D3344; // "WM3D"

    public static final EmoteMesh PITBIKE = new EmoteMesh("/assets/workutadlc/models/emotes/pitbike.wmesh");
    public static final EmoteMesh COLA = new EmoteMesh("/assets/workutadlc/models/emotes/cola.wmesh");

    private final String resourcePath;
    private volatile boolean loaded;
    private int triCount;
    private float[] verts;   // 9 floats per tri (x0,y0,z0,x1,y1,z1,x2,y2,z2)
    private float[] normals; // 3 floats per tri
    private int[] colors;    // 1 ARGB int per tri

    private EmoteMesh(String resourcePath) {
        this.resourcePath = resourcePath;
    }

    public boolean ensureLoaded() {
        if (loaded) {
            return triCount > 0;
        }
        synchronized (this) {
            if (loaded) {
                return triCount > 0;
            }
            try (InputStream raw = EmoteMesh.class.getResourceAsStream(resourcePath)) {
                if (raw == null) {
                    LOGGER.warn("Missing emote mesh resource: {}", resourcePath);
                    loaded = true;
                    return false;
                }
                try (DataInputStream in = new DataInputStream(raw)) {
                    int magic = in.readInt();
                    if (magic != MAGIC) {
                        LOGGER.warn("Invalid WM3D magic in {}", resourcePath);
                        loaded = true;
                        return false;
                    }
                    int count = in.readInt();
                    if (count <= 0 || count > 200_000) {
                        LOGGER.warn("Invalid triangle count {} in {}", count, resourcePath);
                        loaded = true;
                        return false;
                    }
                    float[] v = new float[count * 9];
                    float[] n = new float[count * 3];
                    int[] c = new int[count];
                    for (int i = 0; i < count; i++) {
                        int b = i * 9;
                        float x0 = in.readFloat(), y0 = in.readFloat(), z0 = in.readFloat();
                        float x1 = in.readFloat(), y1 = in.readFloat(), z1 = in.readFloat();
                        float x2 = in.readFloat(), y2 = in.readFloat(), z2 = in.readFloat();
                        int argb = in.readInt();
                        v[b] = x0;     v[b + 1] = y0; v[b + 2] = z0;
                        v[b + 3] = x1; v[b + 4] = y1; v[b + 5] = z1;
                        v[b + 6] = x2; v[b + 7] = y2; v[b + 8] = z2;
                        c[i] = argb;

                        float ax = x1 - x0, ay = y1 - y0, az = z1 - z0;
                        float bx = x2 - x0, by = y2 - y0, bz = z2 - z0;
                        float nx = ay * bz - az * by;
                        float ny = az * bx - ax * bz;
                        float nz = ax * by - ay * bx;
                        float len = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
                        int ni = i * 3;
                        if (len > 1.0e-6f) {
                            n[ni] = nx / len;
                            n[ni + 1] = ny / len;
                            n[ni + 2] = nz / len;
                        } else {
                            n[ni] = 0.0f;
                            n[ni + 1] = -1.0f;
                            n[ni + 2] = 0.0f;
                        }
                    }
                    this.verts = v;
                    this.normals = n;
                    this.colors = c;
                    this.triCount = count;
                    LOGGER.info("Loaded emote mesh {} ({} tris)", resourcePath, count);
                }
            } catch (IOException e) {
                LOGGER.warn("Failed to load emote mesh {}", resourcePath, e);
            } finally {
                loaded = true;
            }
            return triCount > 0;
        }
    }

    public void emit(PoseStack.Pose pose, VertexConsumer vc, int packedLight) {
        if (!ensureLoaded()) {
            return;
        }
        float[] v = this.verts;
        float[] n = this.normals;
        int[] c = this.colors;
        int count = this.triCount;
        for (int i = 0; i < count; i++) {
            int b = i * 9;
            int ni = i * 3;
            int argb = c[i];
            float nx = n[ni], ny = n[ni + 1], nz = n[ni + 2];
            // Emit triangle as a degenerate quad (v0, v1, v2, v2) for Minecraft QUADS VertexConsumer
            vc.addVertex(pose, v[b], v[b + 1], v[b + 2])
                    .setColor(argb).setUv(0.5f, 0.5f).setOverlay(OverlayTexture.NO_OVERLAY)
                    .setLight(packedLight).setNormal(pose, nx, ny, nz);
            vc.addVertex(pose, v[b + 3], v[b + 4], v[b + 5])
                    .setColor(argb).setUv(0.5f, 0.5f).setOverlay(OverlayTexture.NO_OVERLAY)
                    .setLight(packedLight).setNormal(pose, nx, ny, nz);
            vc.addVertex(pose, v[b + 6], v[b + 7], v[b + 8])
                    .setColor(argb).setUv(0.5f, 0.5f).setOverlay(OverlayTexture.NO_OVERLAY)
                    .setLight(packedLight).setNormal(pose, nx, ny, nz);
            vc.addVertex(pose, v[b + 6], v[b + 7], v[b + 8])
                    .setColor(argb).setUv(0.5f, 0.5f).setOverlay(OverlayTexture.NO_OVERLAY)
                    .setLight(packedLight).setNormal(pose, nx, ny, nz);
        }
    }
}
