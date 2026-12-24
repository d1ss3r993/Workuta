package dev.workutadlc.render;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import org.joml.Matrix3x2f;
import org.joml.Matrix3x2fc;

import java.util.Arrays;

/**
 * Batched GPU procedural additive bloom & per-pixel anti-aliased SDF glow sprite renderer
 * using {@link PulseRenderPipelines#GLOW_PIPELINE}.
 */
public final class GlowBatchRenderState implements GuiElementRenderState {
    public static final float MODE_ORB = 0.0f;
    public static final float MODE_STAR = 1.0f;
    public static final float MODE_RING = 2.0f;
    public static final float MODE_DIAMOND = 3.0f;
    public static final float MODE_SNOWFLAKE = 4.0f;
    public static final float MODE_HEART = 5.0f;
    public static final float MODE_SAKURA = 6.0f;
    public static final float MODE_SWIRL = 7.0f;

    private static final int STRIDE = 7; // cx, cy, hw, hh, rotRad, mode, softness

    private final Matrix3x2fc pose;
    private final float[] params;
    private final int[] colors;
    private final int count;
    private final ScreenRectangle scissorArea;
    private final ScreenRectangle bounds;

    private GlowBatchRenderState(
            Matrix3x2fc pose,
            float[] params,
            int[] colors,
            int count,
            ScreenRectangle scissorArea,
            ScreenRectangle bounds
    ) {
        this.pose = pose;
        this.params = params;
        this.colors = colors;
        this.count = count;
        this.scissorArea = scissorArea;
        this.bounds = bounds;
    }

    @Override
    public void buildVertices(VertexConsumer consumer) {
        for (int i = 0; i < count; i++) {
            int po = i * STRIDE;
            float cx = params[po];
            float cy = params[po + 1];
            float hw = params[po + 2];
            float hh = params[po + 3];
            float rot = params[po + 4];
            float mode = params[po + 5];
            float softness = params[po + 6];
            int color = colors[i];

            if (Math.abs(rot) < 1e-4f) {
                float x0 = cx - hw;
                float y0 = cy - hh;
                float x1 = cx + hw;
                float y1 = cy + hh;
                consumer.addVertexWith2DPose(pose, x0, y0)
                        .setColor(color).setUv(-1.0f, -1.0f).setUv3(mode, softness);
                consumer.addVertexWith2DPose(pose, x0, y1)
                        .setColor(color).setUv(-1.0f, 1.0f).setUv3(mode, softness);
                consumer.addVertexWith2DPose(pose, x1, y1)
                        .setColor(color).setUv(1.0f, 1.0f).setUv3(mode, softness);
                consumer.addVertexWith2DPose(pose, x1, y0)
                        .setColor(color).setUv(1.0f, -1.0f).setUv3(mode, softness);
            } else {
                float c = (float) Math.cos(rot);
                float s = (float) Math.sin(rot);
                float hwc = hw * c, hws = hw * s;
                float hhc = hh * c, hhs = hh * s;
                // Rotated local corners (-hw,-hh), (-hw,hh), (hw,hh), (hw,-hh)
                consumer.addVertexWith2DPose(pose, cx - hwc + hhs, cy - hws - hhc)
                        .setColor(color).setUv(-1.0f, -1.0f).setUv3(mode, softness);
                consumer.addVertexWith2DPose(pose, cx - hwc - hhs, cy - hws + hhc)
                        .setColor(color).setUv(-1.0f, 1.0f).setUv3(mode, softness);
                consumer.addVertexWith2DPose(pose, cx + hwc - hhs, cy + hws + hhc)
                        .setColor(color).setUv(1.0f, 1.0f).setUv3(mode, softness);
                consumer.addVertexWith2DPose(pose, cx + hwc + hhs, cy + hws - hhc)
                        .setColor(color).setUv(1.0f, -1.0f).setUv3(mode, softness);
            }
        }
    }

    @Override
    public RenderPipeline pipeline() {
        return PulseRenderPipelines.GLOW_PIPELINE;
    }

    @Override
    public TextureSetup textureSetup() {
        return TextureSetup.noTexture();
    }

    @Override
    public ScreenRectangle scissorArea() {
        return scissorArea;
    }

    @Override
    public ScreenRectangle bounds() {
        return bounds;
    }

    public static final class Builder {
        private float[] params;
        private int[] colors;
        private int count;
        private float minX = Float.POSITIVE_INFINITY;
        private float minY = Float.POSITIVE_INFINITY;
        private float maxX = Float.NEGATIVE_INFINITY;
        private float maxY = Float.NEGATIVE_INFINITY;

        public Builder(int initialCapacity) {
            int cap = Math.max(8, initialCapacity);
            this.params = new float[cap * STRIDE];
            this.colors = new int[cap];
        }

        public void reset() {
            count = 0;
            minX = Float.POSITIVE_INFINITY;
            minY = Float.POSITIVE_INFINITY;
            maxX = Float.NEGATIVE_INFINITY;
            maxY = Float.NEGATIVE_INFINITY;
        }

        public boolean isEmpty() {
            return count == 0;
        }

        public void append(float cx, float cy, float halfW, float halfH, int argb, float mode, float softness) {
            appendRotated(cx, cy, halfW, halfH, 0.0f, argb, mode, softness);
        }

        public void appendRotated(
                float cx, float cy, float halfW, float halfH, float rotRad,
                int argb, float mode, float softness
        ) {
            if ((argb >>> 24) == 0 || halfW <= 0.0f || halfH <= 0.0f
                    || !Float.isFinite(cx) || !Float.isFinite(cy)
                    || !Float.isFinite(halfW) || !Float.isFinite(halfH)) {
                return;
            }
            if (count == colors.length) {
                int nextCap = Math.max(8, colors.length * 2);
                params = Arrays.copyOf(params, nextCap * STRIDE);
                colors = Arrays.copyOf(colors, nextCap);
            }
            float rot = Float.isFinite(rotRad) ? rotRad : 0.0f;
            int po = count * STRIDE;
            params[po] = cx;
            params[po + 1] = cy;
            params[po + 2] = halfW;
            params[po + 3] = halfH;
            params[po + 4] = rot;
            params[po + 5] = mode;
            params[po + 6] = softness;
            colors[count] = argb;
            count++;

            float extX = halfW;
            float extY = halfH;
            if (Math.abs(rot) >= 1e-4f) {
                float ac = Math.abs((float) Math.cos(rot));
                float as = Math.abs((float) Math.sin(rot));
                extX = halfW * ac + halfH * as;
                extY = halfW * as + halfH * ac;
            }
            float x0 = cx - extX;
            float y0 = cy - extY;
            float x1 = cx + extX;
            float y1 = cy + extY;
            if (x0 < minX) minX = x0;
            if (y0 < minY) minY = y0;
            if (x1 > maxX) maxX = x1;
            if (y1 > maxY) maxY = y1;
        }

        public GlowBatchRenderState build(Matrix3x2fc pose, ScreenRectangle scissorArea) {
            if (count == 0 || !Float.isFinite(minX)) {
                return null;
            }
            Matrix3x2f snapshot = new Matrix3x2f(pose);
            int ix0 = (int) Math.floor(minX - 1.0f);
            int iy0 = (int) Math.floor(minY - 1.0f);
            int ix1 = (int) Math.ceil(maxX + 1.0f);
            int iy1 = (int) Math.ceil(maxY + 1.0f);
            ScreenRectangle rect = new ScreenRectangle(ix0, iy0, Math.max(1, ix1 - ix0), Math.max(1, iy1 - iy0))
                    .transformMaxBounds(snapshot);
            ScreenRectangle computedBounds = scissorArea != null ? rect.intersection(scissorArea) : rect;
            if (computedBounds == null || computedBounds.width() <= 0 || computedBounds.height() <= 0) {
                return null;
            }
            return new GlowBatchRenderState(
                    snapshot,
                    Arrays.copyOf(params, count * STRIDE),
                    Arrays.copyOf(colors, count),
                    count,
                    scissorArea,
                    computedBounds
            );
        }
    }
}
