package dev.workutadlc.render;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import org.joml.Matrix3x2f;
import org.joml.Matrix3x2fc;

import java.util.Arrays;

/**
 * Hardware-accelerated vertex-colored quad/triangle mesh batcher using RenderPipelines.GUI
 * for solid 3D projected visuals (cones, feathered wings, ribbons, ripples, crystal prisms).
 */
public final class QuadMeshRenderState implements GuiElementRenderState {
    private final Matrix3x2fc pose;
    private final float[] xy;
    private final int[] argb;
    private final int quadCount;
    private final RenderPipeline pipeline;
    private final ScreenRectangle scissorArea;
    private final ScreenRectangle bounds;

    private QuadMeshRenderState(
            Matrix3x2fc pose,
            float[] xy,
            int[] argb,
            int quadCount,
            RenderPipeline pipeline,
            ScreenRectangle scissorArea,
            ScreenRectangle bounds
    ) {
        this.pose = pose;
        this.xy = xy;
        this.argb = argb;
        this.quadCount = quadCount;
        this.pipeline = pipeline != null ? pipeline : RenderPipelines.GUI;
        this.scissorArea = scissorArea;
        this.bounds = bounds;
    }

    @Override
    public void buildVertices(VertexConsumer consumer) {
        for (int i = 0; i < quadCount; i++) {
            int po = i * 8;
            int co = i * 4;
            consumer.addVertexWith2DPose(pose, xy[po], xy[po + 1]).setColor(argb[co]);
            consumer.addVertexWith2DPose(pose, xy[po + 2], xy[po + 3]).setColor(argb[co + 1]);
            consumer.addVertexWith2DPose(pose, xy[po + 4], xy[po + 5]).setColor(argb[co + 2]);
            consumer.addVertexWith2DPose(pose, xy[po + 6], xy[po + 7]).setColor(argb[co + 3]);
        }
    }

    @Override
    public RenderPipeline pipeline() {
        return pipeline;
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
        private float[] xy;
        private int[] argb;
        private int quadCount;
        private float minX = Float.POSITIVE_INFINITY;
        private float minY = Float.POSITIVE_INFINITY;
        private float maxX = Float.NEGATIVE_INFINITY;
        private float maxY = Float.NEGATIVE_INFINITY;

        public Builder(int initialCapacity) {
            int cap = Math.max(8, initialCapacity);
            this.xy = new float[cap * 8];
            this.argb = new int[cap * 4];
        }

        public void reset() {
            quadCount = 0;
            minX = Float.POSITIVE_INFINITY;
            minY = Float.POSITIVE_INFINITY;
            maxX = Float.NEGATIVE_INFINITY;
            maxY = Float.NEGATIVE_INFINITY;
        }

        public boolean isEmpty() {
            return quadCount == 0;
        }

        public void appendQuad(
                float x0, float y0, int c0,
                float x1, float y1, int c1,
                float x2, float y2, int c2,
                float x3, float y3, int c3
        ) {
            if (((c0 | c1 | c2 | c3) >>> 24) == 0
                    || !Float.isFinite(x0) || !Float.isFinite(y0)
                    || !Float.isFinite(x1) || !Float.isFinite(y1)
                    || !Float.isFinite(x2) || !Float.isFinite(y2)
                    || !Float.isFinite(x3) || !Float.isFinite(y3)) {
                return;
            }
            ensureCapacity();
            float cross = (x1 - x0) * (y2 - y0) - (y1 - y0) * (x2 - x0);
            if (Math.abs(cross) < 1e-4f) {
                cross = (x2 - x0) * (y3 - y0) - (y2 - y0) * (x3 - x0);
            }
            int po = quadCount * 8;
            int co = quadCount * 4;
            if (cross > 0.0f) {
                xy[po] = x0; xy[po + 1] = y0; argb[co] = c0;
                xy[po + 2] = x3; xy[po + 3] = y3; argb[co + 1] = c3;
                xy[po + 4] = x2; xy[po + 5] = y2; argb[co + 2] = c2;
                xy[po + 6] = x1; xy[po + 7] = y1; argb[co + 3] = c1;
            } else {
                xy[po] = x0; xy[po + 1] = y0; argb[co] = c0;
                xy[po + 2] = x1; xy[po + 3] = y1; argb[co + 1] = c1;
                xy[po + 4] = x2; xy[po + 5] = y2; argb[co + 2] = c2;
                xy[po + 6] = x3; xy[po + 7] = y3; argb[co + 3] = c3;
            }
            quadCount++;
            expandBounds(x0, y0);
            expandBounds(x1, y1);
            expandBounds(x2, y2);
            expandBounds(x3, y3);
        }

        public void appendTriangle(
                float x0, float y0, int c0,
                float x1, float y1, int c1,
                float x2, float y2, int c2
        ) {
            if (((c0 | c1 | c2) >>> 24) == 0
                    || !Float.isFinite(x0) || !Float.isFinite(y0)
                    || !Float.isFinite(x1) || !Float.isFinite(y1)
                    || !Float.isFinite(x2) || !Float.isFinite(y2)) {
                return;
            }
            ensureCapacity();
            float cross = (x1 - x0) * (y2 - y0) - (y1 - y0) * (x2 - x0);
            int po = quadCount * 8;
            int co = quadCount * 4;
            if (cross > 0.0f) {
                xy[po] = x0; xy[po + 1] = y0; argb[co] = c0;
                xy[po + 2] = x2; xy[po + 3] = y2; argb[co + 1] = c2;
                xy[po + 4] = x1; xy[po + 5] = y1; argb[co + 2] = c1;
                xy[po + 6] = x1; xy[po + 7] = y1; argb[co + 3] = c1;
            } else {
                xy[po] = x0; xy[po + 1] = y0; argb[co] = c0;
                xy[po + 2] = x1; xy[po + 3] = y1; argb[co + 1] = c1;
                xy[po + 4] = x2; xy[po + 5] = y2; argb[co + 2] = c2;
                xy[po + 6] = x2; xy[po + 7] = y2; argb[co + 3] = c2;
            }
            quadCount++;
            expandBounds(x0, y0);
            expandBounds(x1, y1);
            expandBounds(x2, y2);
        }

        private void ensureCapacity() {
            if (quadCount * 4 == argb.length) {
                int nextCap = Math.max(8, (argb.length / 4) * 2);
                xy = Arrays.copyOf(xy, nextCap * 8);
                argb = Arrays.copyOf(argb, nextCap * 4);
            }
        }

        private void expandBounds(float x, float y) {
            if (x < minX) minX = x;
            if (y < minY) minY = y;
            if (x > maxX) maxX = x;
            if (y > maxY) maxY = y;
        }

        public QuadMeshRenderState build(Matrix3x2fc pose, ScreenRectangle scissorArea) {
            return build(pose, scissorArea, RenderPipelines.GUI);
        }

        public QuadMeshRenderState build(Matrix3x2fc pose, ScreenRectangle scissorArea, RenderPipeline pipeline) {
            if (quadCount == 0 || !Float.isFinite(minX)) {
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
            return new QuadMeshRenderState(
                    snapshot,
                    Arrays.copyOf(xy, quadCount * 8),
                    Arrays.copyOf(argb, quadCount * 4),
                    quadCount,
                    pipeline,
                    scissorArea,
                    computedBounds
            );
        }
    }
}
