package dev.workutadlc.render;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.textures.FilterMode;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;

/** Reuses the GUI's rounded-rectangle geometry, sampling a separate copy of the current render target. */
public record GlassPanel(SdfRectRenderState rect) implements GuiElementRenderState {
    private static TextureTarget background;
    private static TextureSetup texture;
    static final float WORLD_PREVIEW = 5f;
    private static boolean requested, previewRequested, capturedWorld;

    @Override public ScreenRectangle bounds() { return rect.bounds(); }
    @Override public ScreenRectangle scissorArea() { return rect.scissorArea(); }
    @Override public RenderPipeline pipeline() { return PulseRenderPipelines.GLASS_PIPELINE; }
    @Override public void buildVertices(VertexConsumer consumer) { rect.buildVertices(consumer); }

    @Override
    public TextureSetup textureSetup() {
        RenderTarget source = Minecraft.getInstance().gameRenderer.mainRenderTarget();
        if (background == null || background.width != source.width || background.height != source.height
                || background.getColorTexture().getFormat() != source.getColorTexture().getFormat()) {
            release();
            background = new TextureTarget("WorkutaDLC panel background", source.width, source.height,
                    source.getColorTexture().getFormat(), null);
            texture = TextureSetup.singleTexture(background.getColorTextureView(),
                    RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
        }
        requested = true;
        previewRequested |= rect.mode() == WORLD_PREVIEW;
        return texture;
    }

    public static boolean requested() {
        return requested;
    }

    // In the atmosphere editor, all glass can share a single pristine pre-HUD snapshot.
    public static boolean useWorldSnapshot(RenderTarget source) {
        if (!previewRequested) return false;
        if (!capturedWorld) {
            capture(source);
            capturedWorld = true;
        }
        return true;
    }

    public static void capture(RenderTarget source) {
        if (requested) background.copyColorFrom(source);
    }

    public static void endFrame() {
        if (!requested && background != null) release();
        requested = previewRequested = capturedWorld = false;
    }

    public static void release() {
        if (background != null) background.destroyBuffers();
        background = null;
        texture = null;
        requested = previewRequested = capturedWorld = false;
    }
}
