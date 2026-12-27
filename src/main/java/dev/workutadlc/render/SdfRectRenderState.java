package dev.workutadlc.render;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import org.joml.Matrix3x2f;
import org.joml.Matrix3x2fc;

public record SdfRectRenderState(
        Matrix3x2fc pose,
        float x,
        float y,
        float width,
        float height,
        float rTL,
        float rTR,
        float rBR,
        float rBL,
        int cTL,
        int cBL,
        int cBR,
        int cTR,
        float mode,
        ScreenRectangle scissorArea,
        ScreenRectangle bounds
) implements GuiElementRenderState {

    public static SdfRectRenderState create(
            Matrix3x2fc pose,
            float x,
            float y,
            float width,
            float height,
            float rTL,
            float rTR,
            float rBR,
            float rBL,
            int cTL,
            int cBL,
            int cBR,
            int cTR,
            float mode,
            ScreenRectangle scissorArea
    ) {
        float pad = mode < 0.0f ? (-mode + 1.5f) : 1.5f;
        Matrix3x2f snapshot = new Matrix3x2f(pose);
        ScreenRectangle computedBounds = computeBounds(
                x - pad,
                y - pad,
                x + width + pad,
                y + height + pad,
                snapshot,
                scissorArea
        );
        return new SdfRectRenderState(
                snapshot, x, y, width, height,
                rTL, rTR, rBR, rBL,
                cTL, cBL, cBR, cTR,
                mode, scissorArea, computedBounds
        );
    }

    private static ScreenRectangle computeBounds(
            float x0, float y0, float x1, float y1,
            Matrix3x2fc pose,
            ScreenRectangle scissorArea
    ) {
        int ix0 = (int) Math.floor(x0);
        int iy0 = (int) Math.floor(y0);
        int iw = Math.max(1, (int) Math.ceil(x1) - ix0);
        int ih = Math.max(1, (int) Math.ceil(y1) - iy0);
        ScreenRectangle rect = new ScreenRectangle(ix0, iy0, iw, ih).transformMaxBounds(pose);
        return scissorArea != null ? rect.intersection(scissorArea) : rect;
    }

    private static int encodeRadius(float r, float maxR) {
        float clamped = Math.max(0.0f, Math.min(r, maxR));
        return Math.min(Short.MAX_VALUE, Math.round(clamped * 10.0f));
    }

    @Override
    public void buildVertices(VertexConsumer consumer) {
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

        // Top-Left -> Bottom-Left -> Bottom-Right -> Top-Right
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

    @Override
    public RenderPipeline pipeline() {
        return PulseRenderPipelines.SDF_PIPELINE;
    }

    @Override
    public TextureSetup textureSetup() {
        return TextureSetup.noTexture();
    }
}
