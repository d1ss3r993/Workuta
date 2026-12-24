package dev.workutadlc.render;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import org.joml.Matrix3x2f;
import org.joml.Matrix3x2fc;

/**
 * Renders an anti-aliased radial annular sector or outer rim arc via pulse_ring_sector.
 */
public record RingSectorRenderState(
        Matrix3x2fc pose,
        float cx,
        float cy,
        float innerR,
        float outerR,
        float midAngleDeg,
        float halfSweepDeg,
        float cornerRadius,
        float strokeWidth,
        int color,
        ScreenRectangle scissorArea,
        ScreenRectangle bounds
) implements GuiElementRenderState {

    public static RingSectorRenderState create(
            Matrix3x2fc pose,
            float cx,
            float cy,
            float innerR,
            float outerR,
            float midAngleDeg,
            float halfSweepDeg,
            float cornerRadius,
            float strokeWidth,
            int color,
            ScreenRectangle scissorArea
    ) {
        float pad = outerR + 2.5f;
        Matrix3x2f snapshot = new Matrix3x2f(pose);
        int ix0 = (int) Math.floor(cx - pad);
        int iy0 = (int) Math.floor(cy - pad);
        int iw = Math.max(1, (int) Math.ceil(cx + pad) - ix0);
        int ih = Math.max(1, (int) Math.ceil(cy + pad) - iy0);
        ScreenRectangle rect = new ScreenRectangle(ix0, iy0, iw, ih).transformMaxBounds(snapshot);
        ScreenRectangle computedBounds = scissorArea != null ? rect.intersection(scissorArea) : rect;
        return new RingSectorRenderState(
                snapshot, cx, cy, innerR, outerR, midAngleDeg, halfSweepDeg,
                cornerRadius, strokeWidth, color, scissorArea, computedBounds
        );
    }

    private static int encodeFixed(float v) {
        int scaled = Math.round(v * 10.0f);
        return Math.max(Short.MIN_VALUE, Math.min(Short.MAX_VALUE, scaled));
    }

    @Override
    public void buildVertices(VertexConsumer consumer) {
        float pad = outerR + 2.5f;
        float normMid = ((midAngleDeg % 360.0f) + 360.0f) % 360.0f;
        int uv1x = encodeFixed(normMid);
        int uv1y = encodeFixed(halfSweepDeg);
        int uv2x = encodeFixed(Math.max(0.0f, cornerRadius));

        float x0 = cx - pad;
        float y0 = cy - pad;
        float x1 = cx + pad;
        float y1 = cy + pad;

        consumer.addVertexWith2DPose(pose, x0, y0)
                .setColor(color).setUv(-pad, -pad).setUv1(uv1x, uv1y).setUv2(uv2x, 0).setUv3(innerR, outerR).setLineWidth(strokeWidth);
        consumer.addVertexWith2DPose(pose, x0, y1)
                .setColor(color).setUv(-pad, pad).setUv1(uv1x, uv1y).setUv2(uv2x, 0).setUv3(innerR, outerR).setLineWidth(strokeWidth);
        consumer.addVertexWith2DPose(pose, x1, y1)
                .setColor(color).setUv(pad, pad).setUv1(uv1x, uv1y).setUv2(uv2x, 0).setUv3(innerR, outerR).setLineWidth(strokeWidth);
        consumer.addVertexWith2DPose(pose, x1, y0)
                .setColor(color).setUv(pad, -pad).setUv1(uv1x, uv1y).setUv2(uv2x, 0).setUv3(innerR, outerR).setLineWidth(strokeWidth);
    }

    @Override
    public RenderPipeline pipeline() {
        return PulseRenderPipelines.RING_SECTOR_PIPELINE;
    }

    @Override
    public TextureSetup textureSetup() {
        return TextureSetup.noTexture();
    }
}
