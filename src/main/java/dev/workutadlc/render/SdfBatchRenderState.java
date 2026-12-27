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
 * Batched SDF rounded-rect/pill/stroke GuiElementRenderState merging multiple shapes under
 * the same pose and scissor into a single GuiRenderState node.
 */
public final class SdfBatchRenderState implements GuiElementRenderState {
    private final Matrix3x2fc pose;
    private final float[] rects;
    private final int[] colors;
    private final int count;
    private final ScreenRectangle scissorArea;
    private final ScreenRectangle bounds;

    private SdfBatchRenderState(
            Matrix3x2fc pose,
            float[] rects,
            int[] colors,
            int count,
            ScreenRectangle scissorArea,
            ScreenRectangle bounds
    ) {
        this.pose = pose;
        this.rects = rects;
        this.colors = colors;
        this.count = count;
        this.scissorArea = scissorArea;
        this.bounds = bounds;
    }

    private static int encodeRadius(float r, float maxR) {
        float clamped = Math.max(0.0f, Math.min(r, maxR));
        return Math.min(Short.MAX_VALUE, Math.round(clamped * 10.0f));
    }

    @Override
    public void buildVertices(VertexConsumer consumer) {
        for (int i = 0; i < count; i++) {
            int ro = i * 9;
            float x = rects[ro];
            float y = rects[ro + 1];
            float width = rects[ro + 2];
            float height = rects[ro + 3];
            float rTL = rects[ro + 4];
            float rTR = rects[ro + 5];
            float rBR = rects[ro + 6];
            float rBL = rects[ro + 7];
            float mode = rects[ro + 8];

            int co = i * 4;
            int cTL = colors[co];
            int cBL = colors[co + 1];
            int cBR = colors[co + 2];
            int cTR = colors[co + 3];

            float hw = Math.max(0.001f, width * 0.5f);
            float hh = Math.max(0.001f, height * 0.5f);
            float maxR = Math.min(hw, hh);
            float pad = mode < 0.0f ? (-mode + 1.5f) : 1.5f;

            int uv1x = encodeRadius(rTL, maxR);
            int uv1y = encodeRadius(rTR, maxR);
            int uv2x = encodeRadius(rBR, maxR);
            int uv2y = encodeRadius(rBL, maxR);
            // UV1/UV2 are signed shorts. Complementing a radius keeps all 15 magnitude bits.
            int softness=dev.workutadlc.theme.M3ThemeManager.getInstance().edgeSoftness();
            if((softness&1)!=0) uv1x=~uv1x;
            if((softness&2)!=0) uv1y=~uv1y;
            if((softness&4)!=0) uv2x=~uv2x;

            float x0 = x - pad;
            float y0 = y - pad;
            float x1 = x + width + pad;
            float y1 = y + height + pad;

            float u0 = -hw - pad;
            float v0 = -hh - pad;
            float u1 = hw + pad;
            float v1 = hh + pad;

            consumer.addVertexWith2DPose(pose, x0, y0)
                    .setColor(cTL)
                    .setUv(u0, v0)
                    .setUv1(uv1x, uv1y)
                    .setUv2(uv2x, uv2y)
                    .setUv3(hw, hh)
                    .setLineWidth(mode);

            consumer.addVertexWith2DPose(pose, x0, y1)
                    .setColor(cBL)
                    .setUv(u0, v1)
                    .setUv1(uv1x, uv1y)
                    .setUv2(uv2x, uv2y)
                    .setUv3(hw, hh)
                    .setLineWidth(mode);

            consumer.addVertexWith2DPose(pose, x1, y1)
                    .setColor(cBR)
                    .setUv(u1, v1)
                    .setUv1(uv1x, uv1y)
                    .setUv2(uv2x, uv2y)
                    .setUv3(hw, hh)
                    .setLineWidth(mode);

            consumer.addVertexWith2DPose(pose, x1, y0)
                    .setColor(cTR)
                    .setUv(u1, v0)
                    .setUv1(uv1x, uv1y)
                    .setUv2(uv2x, uv2y)
                    .setUv3(hw, hh)
                    .setLineWidth(mode);
        }
    }

    @Override
    public RenderPipeline pipeline() {
        return PulseRenderPipelines.SDF_PIPELINE;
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
        private float[] rects;
        private int[] colors;
        private int count;
        private float minX = Float.POSITIVE_INFINITY;
        private float minY = Float.POSITIVE_INFINITY;
        private float maxX = Float.NEGATIVE_INFINITY;
        private float maxY = Float.NEGATIVE_INFINITY;

        public Builder(int initialCapacity) {
            int cap = Math.max(4, initialCapacity);
            this.rects = new float[cap * 9];
            this.colors = new int[cap * 4];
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

        public void append(
                float x, float y, float w, float h,
                float rTL, float rTR, float rBR, float rBL,
                int cTL, int cBL, int cBR, int cTR,
                float mode
        ) {
            if (!Float.isFinite(x) || !Float.isFinite(y) || !Float.isFinite(w) || !Float.isFinite(h)
                    || w <= 0.0f || h <= 0.0f || !Float.isFinite(mode)) {
                return;
            }
            if (count * 4 == colors.length) {
                int nextCap = Math.max(4, (colors.length / 4) * 2);
                rects = Arrays.copyOf(rects, nextCap * 9);
                colors = Arrays.copyOf(colors, nextCap * 4);
            }
            int ro = count * 9;
            rects[ro] = x;
            rects[ro + 1] = y;
            rects[ro + 2] = w;
            rects[ro + 3] = h;
            rects[ro + 4] = rTL;
            rects[ro + 5] = rTR;
            rects[ro + 6] = rBR;
            rects[ro + 7] = rBL;
            rects[ro + 8] = mode;

            int co = count * 4;
            colors[co] = cTL;
            colors[co + 1] = cBL;
            colors[co + 2] = cBR;
            colors[co + 3] = cTR;
            count++;

            float pad = mode < 0.0f ? (-mode + 1.5f) : 1.5f;
            float x0 = x - pad;
            float y0 = y - pad;
            float x1 = x + w + pad;
            float y1 = y + h + pad;
            if (x0 < minX) minX = x0;
            if (y0 < minY) minY = y0;
            if (x1 > maxX) maxX = x1;
            if (y1 > maxY) maxY = y1;
        }

        public SdfBatchRenderState build(Matrix3x2fc pose, ScreenRectangle scissorArea) {
            if (count == 0 || !Float.isFinite(minX)) {
                return null;
            }
            Matrix3x2f snapshot = new Matrix3x2f(pose);
            int ix0 = (int) Math.floor(minX);
            int iy0 = (int) Math.floor(minY);
            int ix1 = (int) Math.ceil(maxX);
            int iy1 = (int) Math.ceil(maxY);
            ScreenRectangle rect = new ScreenRectangle(ix0, iy0, Math.max(1, ix1 - ix0), Math.max(1, iy1 - iy0))
                    .transformMaxBounds(snapshot);
            ScreenRectangle computedBounds = scissorArea != null ? rect.intersection(scissorArea) : rect;
            if (computedBounds == null || computedBounds.width() <= 0 || computedBounds.height() <= 0) {
                return null;
            }
            return new SdfBatchRenderState(
                    snapshot,
                    Arrays.copyOf(rects, count * 9),
                    Arrays.copyOf(colors, count * 4),
                    count,
                    scissorArea,
                    computedBounds
            );
        }
    }
}
