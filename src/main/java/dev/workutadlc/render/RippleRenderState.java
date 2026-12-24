package dev.workutadlc.render;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import org.joml.Matrix3x2f;
import org.joml.Matrix3x2fc;

/**
 * Renders a radial Material You ink ripple analytically clipped inside a rounded host container.
 */
public record RippleRenderState(
        Matrix3x2fc pose,
        float boxX,
        float boxY,
        float boxW,
        float boxH,
        float rLeft,
        float rRight,
        float centerX,
        float centerY,
        float rippleRadius,
        int color,
        ScreenRectangle scissorArea,
        ScreenRectangle bounds
) implements GuiElementRenderState {

    public static RippleRenderState create(
            Matrix3x2fc pose,
            float boxX,
            float boxY,
            float boxW,
            float boxH,
            float rLeft,
            float rRight,
            float centerX,
            float centerY,
            float rippleRadius,
            int color,
            ScreenRectangle scissorArea
    ) {
        float pad = 1.5f;
        Matrix3x2f snapshot = new Matrix3x2f(pose);
        int ix0 = (int) Math.floor(boxX - pad);
        int iy0 = (int) Math.floor(boxY - pad);
        int iw = Math.max(1, (int) Math.ceil(boxX + boxW + pad) - ix0);
        int ih = Math.max(1, (int) Math.ceil(boxY + boxH + pad) - iy0);
        ScreenRectangle rect = new ScreenRectangle(ix0, iy0, iw, ih).transformMaxBounds(snapshot);
        ScreenRectangle computedBounds = scissorArea != null ? rect.intersection(scissorArea) : rect;
        return new RippleRenderState(
                snapshot, boxX, boxY, boxW, boxH,
                rLeft, rRight, centerX, centerY, rippleRadius, color,
                scissorArea, computedBounds
        );
    }

    private static int encodeFixed(float v) {
        int scaled = Math.round(v * 10.0f);
        return Math.max(Short.MIN_VALUE, Math.min(Short.MAX_VALUE, scaled));
    }

    @Override
    public void buildVertices(VertexConsumer consumer) {
        float hw = Math.max(0.001f, boxW * 0.5f);
        float hh = Math.max(0.001f, boxH * 0.5f);
        float maxR = Math.min(hw, hh);
        float pad = 1.5f;

        float boxCx = boxX + hw;
        float boxCy = boxY + hh;
        int uv1x = encodeFixed(centerX - boxCx);
        int uv1y = encodeFixed(centerY - boxCy);
        int uv2x = encodeFixed(Math.max(0.0f, Math.min(rLeft, maxR)));
        int uv2y = encodeFixed(Math.max(0.0f, Math.min(rRight, maxR)));

        float x0 = boxX - pad;
        float y0 = boxY - pad;
        float x1 = boxX + boxW + pad;
        float y1 = boxY + boxH + pad;

        float u0 = -hw - pad;
        float v0 = -hh - pad;
        float u1 = hw + pad;
        float v1 = hh + pad;

        consumer.addVertexWith2DPose(pose, x0, y0)
                .setColor(color).setUv(u0, v0).setUv1(uv1x, uv1y).setUv2(uv2x, uv2y).setUv3(hw, hh).setLineWidth(rippleRadius);
        consumer.addVertexWith2DPose(pose, x0, y1)
                .setColor(color).setUv(u0, v1).setUv1(uv1x, uv1y).setUv2(uv2x, uv2y).setUv3(hw, hh).setLineWidth(rippleRadius);
        consumer.addVertexWith2DPose(pose, x1, y1)
                .setColor(color).setUv(u1, v1).setUv1(uv1x, uv1y).setUv2(uv2x, uv2y).setUv3(hw, hh).setLineWidth(rippleRadius);
        consumer.addVertexWith2DPose(pose, x1, y0)
                .setColor(color).setUv(u1, v0).setUv1(uv1x, uv1y).setUv2(uv2x, uv2y).setUv3(hw, hh).setLineWidth(rippleRadius);
    }

    @Override
    public RenderPipeline pipeline() {
        return PulseRenderPipelines.RIPPLE_PIPELINE;
    }

    @Override
    public TextureSetup textureSetup() {
        return TextureSetup.noTexture();
    }
}
