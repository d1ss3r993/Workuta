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
 * Batched textured-quad GuiElementRenderState submitting an entire string or multi-string run
 * sharing one font atlas as a single GuiRenderState node to eliminate per-glyph tree traversal.
 */
public final class TextBatchRenderState implements GuiElementRenderState {
    private final Matrix3x2fc pose;
    private final TextureSetup textureSetup;
    private final float[] quads;
    private final int[] colors;
    private final int count;
    private final ScreenRectangle scissorArea;
    private final ScreenRectangle bounds;

    private TextBatchRenderState(
            Matrix3x2fc pose,
            TextureSetup textureSetup,
            float[] quads,
            int[] colors,
            int count,
            ScreenRectangle scissorArea,
            ScreenRectangle bounds
    ) {
        this.pose = pose;
        this.textureSetup = textureSetup;
        this.quads = quads;
        this.colors = colors;
        this.count = count;
        this.scissorArea = scissorArea;
        this.bounds = bounds;
    }

    @Override
    public void buildVertices(VertexConsumer consumer) {
        for (int i = 0; i < count; i++) {
            int o = i * 8;
            float x0 = quads[o];
            float y0 = quads[o + 1];
            float x1 = quads[o + 2];
            float y1 = quads[o + 3];
            float u0 = quads[o + 4];
            float v0 = quads[o + 5];
            float u1 = quads[o + 6];
            float v1 = quads[o + 7];
            int color = colors[i];
            consumer.addVertexWith2DPose(pose, x0, y0).setUv(u0, v0).setColor(color);
            consumer.addVertexWith2DPose(pose, x0, y1).setUv(u0, v1).setColor(color);
            consumer.addVertexWith2DPose(pose, x1, y1).setUv(u1, v1).setColor(color);
            consumer.addVertexWith2DPose(pose, x1, y0).setUv(u1, v0).setColor(color);
        }
    }

    @Override
    public RenderPipeline pipeline() {
        return PulseRenderPipelines.TEXT_PIPELINE;
    }

    @Override
    public TextureSetup textureSetup() {
        return textureSetup;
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
        private float[] quads;
        private int[] colors;
        private int count;
        private float minX = Float.POSITIVE_INFINITY;
        private float minY = Float.POSITIVE_INFINITY;
        private float maxX = Float.NEGATIVE_INFINITY;
        private float maxY = Float.NEGATIVE_INFINITY;

        public Builder(int initialCapacity) {
            int cap = Math.max(4, initialCapacity);
            this.quads = new float[cap * 8];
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

        public void append(
                float x0, float y0, float x1, float y1,
                float u0, float v0, float u1, float v1,
                int color
        ) {
            if (!Float.isFinite(x0) || !Float.isFinite(y0) || !Float.isFinite(x1) || !Float.isFinite(y1)) {
                return;
            }
            if (count == colors.length) {
                int nextCap = colors.length * 2;
                quads = Arrays.copyOf(quads, nextCap * 8);
                colors = Arrays.copyOf(colors, nextCap);
            }
            int o = count * 8;
            quads[o] = x0;
            quads[o + 1] = y0;
            quads[o + 2] = x1;
            quads[o + 3] = y1;
            quads[o + 4] = u0;
            quads[o + 5] = v0;
            quads[o + 6] = u1;
            quads[o + 7] = v1;
            colors[count] = color;
            count++;

            float loX = Math.min(x0, x1);
            float hiX = Math.max(x0, x1);
            float loY = Math.min(y0, y1);
            float hiY = Math.max(y0, y1);
            if (loX < minX) minX = loX;
            if (loY < minY) minY = loY;
            if (hiX > maxX) maxX = hiX;
            if (hiY > maxY) maxY = hiY;
        }

        public TextBatchRenderState build(Matrix3x2fc pose, TextureSetup textureSetup, ScreenRectangle scissorArea) {
            if (count == 0 || textureSetup == null || !Float.isFinite(minX)) {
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
            return new TextBatchRenderState(
                    snapshot,
                    textureSetup,
                    Arrays.copyOf(quads, count * 8),
                    Arrays.copyOf(colors, count),
                    count,
                    scissorArea,
                    computedBounds
            );
        }
    }
}
