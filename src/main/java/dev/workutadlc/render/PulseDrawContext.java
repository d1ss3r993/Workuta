package dev.workutadlc.render;

import com.mojang.blaze3d.platform.Window;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.textures.FilterMode;
import dev.workutadlc.mixin.GuiGraphicsExtractorAccessor;
import dev.workutadlc.render.font.PulseFontFace;
import dev.workutadlc.render.font.PulseFontManager;
import dev.workutadlc.theme.M3ThemeManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import net.minecraft.client.gui.components.PlayerFaceExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.core.Holder;
import net.minecraft.resources.Identifier;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.entity.player.PlayerSkin;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3x2f;
import org.joml.Matrix4f;

import java.util.ArrayDeque;
import java.util.Deque;

/**
 * DPI-aware RenderPearl 2D canvas operating entirely in logical Material dp coordinates.
 */
public final class PulseDrawContext {
    private final Minecraft minecraft;
    private final GuiGraphicsExtractor extractor;
    private final GuiRenderState guiRenderState;
    private final float dpiScale;
    private final float physicalPixelsPerDp;
    private final float mcScaleFactor;
    private final float logicalWidth;
    private final float logicalHeight;
    private final int windowWidth;
    private final int windowHeight;
    private final int mcGuiScale;
    private final ScreenRectangle screenRect;

    private final Matrix3x2f currentPose = new Matrix3x2f();
    private final Deque<Matrix3x2f> poseStack = new ArrayDeque<>();
    private final Deque<ScreenRectangle> scissorStack = new ArrayDeque<>();

    /**
     * Owned by one screen or HUD pass, never shared with a nested screen. Only
     * primitive scratch arrays survive the frame. Each build() copies the used
     * range before handing the draw call to Minecraft's deferred renderer.
     */
    public static final class Buffers {
        private final SdfBatchRenderState.Builder rects = new SdfBatchRenderState.Builder(16);
        private final TextBatchRenderState.Builder text = new TextBatchRenderState.Builder(32);
        private final TextBatchRenderState.Builder symbols = new TextBatchRenderState.Builder(32);
        private final QuadMeshRenderState.Builder mesh = new QuadMeshRenderState.Builder(64);
        private final GlowBatchRenderState.Builder glow = new GlowBatchRenderState.Builder(64);
    }

    private boolean sdfBatchActive;
    private final SdfBatchRenderState.Builder sdfBatchBuilder;
    private boolean textBatchActive;
    private TextureSetup textBatchTexture;
    private final TextBatchRenderState.Builder textBatchBuilder;
    private static final Identifier SYMBOLS = Identifier.fromNamespaceAndPath("workutadlc", "textures/gui/symbols.png");
    // Scoped to this frame's context so resource reloads never keep an obsolete texture view.
    private TextureSetup symbols;
    private final TextBatchRenderState.Builder symbolQuads;
    private boolean batchingRows;
    private boolean meshBatchActive;
    private RenderPipeline meshBatchPipeline = RenderPipelines.GUI;
    private final QuadMeshRenderState.Builder meshBatchBuilder;
    private boolean glowBatchActive;
    private final GlowBatchRenderState.Builder glowBatchBuilder;
    private boolean cameraCached;
    private Vec3 cachedCamPos;
    private final Matrix4f cachedViewProj = new Matrix4f();

    public PulseDrawContext(GuiGraphicsExtractor extractor, float dpiScale) {
        this(extractor, dpiScale, new Buffers());
    }

    public PulseDrawContext(GuiGraphicsExtractor extractor, float dpiScale, Buffers buffers) {
        (sdfBatchBuilder = buffers.rects).reset();
        (textBatchBuilder = buffers.text).reset();
        (symbolQuads = buffers.symbols).reset();
        (meshBatchBuilder = buffers.mesh).reset();
        (glowBatchBuilder = buffers.glow).reset();
        this.minecraft = Minecraft.getInstance();
        this.extractor = extractor;
        this.guiRenderState = ((GuiGraphicsExtractorAccessor) extractor).pulse$getGuiRenderState();
        this.dpiScale = Math.max(0.5f, dpiScale);

        Window window = minecraft.getWindow();
        this.mcGuiScale = Math.max(1, window.getGuiScale());
        this.windowWidth = Math.max(1, window.getWidth());
        this.windowHeight = Math.max(1, window.getHeight());
        this.physicalPixelsPerDp = 2.0f * this.dpiScale;
        this.mcScaleFactor = this.physicalPixelsPerDp / this.mcGuiScale;
        this.logicalWidth = this.windowWidth / this.physicalPixelsPerDp;
        this.logicalHeight = this.windowHeight / this.physicalPixelsPerDp;
        this.screenRect = new ScreenRectangle(0, 0, Math.max(1, extractor.guiWidth()), Math.max(1, extractor.guiHeight()));

        this.currentPose.identity().scale(this.mcScaleFactor, this.mcScaleFactor);
    }

    public float getDpiScale() {
        return dpiScale;
    }

    public float getPhysicalPixelsPerDp() {
        return physicalPixelsPerDp;
    }

    public float getLogicalWidth() {
        return logicalWidth;
    }

    public float getLogicalHeight() {
        return logicalHeight;
    }

    public float toLogicalX(double mcMouseX) {
        return (float) (mcMouseX / mcScaleFactor);
    }

    public float toLogicalY(double mcMouseY) {
        return (float) (mcMouseY / mcScaleFactor);
    }

    private void ensureCameraCached() {
        if (cameraCached) {
            return;
        }
        cameraCached = true;
        if (minecraft.gameRenderer != null) {
            var cam = minecraft.gameRenderer.mainCamera();
            cachedCamPos = cam.position();
            cam.getViewRotationProjectionMatrix(cachedViewProj);
        } else {
            cachedCamPos = Vec3.ZERO;
            cachedViewProj.identity();
        }
    }

    /**
     * Returns the lazily cached camera world position for the current HUD frame.
     */
    public Vec3 getCameraPos() {
        ensureCameraCached();
        return cachedCamPos;
    }

    /**
     * Returns the lazily cached view-projection matrix for the current HUD frame without extra allocations.
     */
    public Matrix4f getViewProjMatrix() {
        ensureCameraCached();
        return cachedViewProj;
    }

    /**
     * Safely identifies the active RenderPearl backend ("Vulkan", "OpenGL", or "Unknown").
     */
    public static String getActiveGraphicsBackend() {
        try {
            var device = RenderSystem.getDevice();
            if (device != null && device.getDeviceInfo() != null && device.getDeviceInfo().backendName() != null) {
                return device.getDeviceInfo().backendName();
            }
        } catch (Throwable ignored) {
        }
        return "Unknown";
    }

    public void beginSdfBatch() {
        flushSdfBatch();
        sdfBatchBuilder.reset();
        sdfBatchActive = true;
    }

    public void endSdfBatch() {
        flushSdfBatch();
        sdfBatchActive = false;
    }

    public void beginTextBatch() {
        flushTextBatch();
        textBatchBuilder.reset();
        textBatchTexture = null;
        textBatchActive = true;
    }

    public void endTextBatch() {
        flushTextBatch();
        textBatchTexture = null;
        textBatchActive = false;
    }

    public void beginMeshBatch() {
        flushMeshBatch();
        meshBatchBuilder.reset();
        meshBatchPipeline = RenderPipelines.GUI;
        meshBatchActive = true;
    }

    public void beginAdditiveMeshBatch() {
        flushMeshBatch();
        meshBatchBuilder.reset();
        meshBatchPipeline = PulseRenderPipelines.ADDITIVE_MESH_PIPELINE;
        meshBatchActive = true;
    }

    public void endMeshBatch() {
        flushMeshBatch();
        meshBatchPipeline = RenderPipelines.GUI;
        meshBatchActive = false;
    }

    public void endAdditiveMeshBatch() {
        endMeshBatch();
    }

    public void beginGlowBatch() {
        flushGlowBatch();
        glowBatchBuilder.reset();
        glowBatchActive = true;
    }

    public void endGlowBatch() {
        flushGlowBatch();
        glowBatchActive = false;
    }

    private void flushMeshBatch() {
        if (!meshBatchBuilder.isEmpty()) {
            QuadMeshRenderState state = meshBatchBuilder.build(currentPose, currentScissor(), meshBatchPipeline);
            meshBatchBuilder.reset();
            if (state != null) {
                guiRenderState.addGuiElement(state);
            }
        }
    }

    private void flushGlowBatch() {
        if (!glowBatchBuilder.isEmpty()) {
            GlowBatchRenderState state = glowBatchBuilder.build(currentPose, currentScissor());
            glowBatchBuilder.reset();
            if (state != null) {
                guiRenderState.addGuiElement(state);
            }
        }
    }

    private void flushSdfBatch() {
        if (!sdfBatchBuilder.isEmpty()) {
            SdfBatchRenderState state = sdfBatchBuilder.build(currentPose, currentScissor());
            sdfBatchBuilder.reset();
            if (state != null) {
                guiRenderState.addGuiElement(state);
            }
        }
    }

    private void flushTextBatch() {
        if (!textBatchBuilder.isEmpty() && textBatchTexture != null) {
            TextBatchRenderState state = textBatchBuilder.build(currentPose, textBatchTexture, currentScissor());
            textBatchBuilder.reset();
            textBatchTexture = null;
            if (state != null) {
                guiRenderState.addGuiElement(state);
            }
        } else {
            textBatchBuilder.reset();
            textBatchTexture = null;
        }
    }

    private void flushBatches() {
        flushSdfBatch();
        flushTextBatch();
        flushMeshBatch();
        flushGlowBatch();
        flushSymbols();
    }

    public void blurBackdrop() {
        flushBatches();
        try {
            extractor.blurBeforeThisStratum();
            extractor.nextStratum();
        } catch (IllegalStateException ignored) {
        }
    }

    public void nextLayer() {
        flushBatches();
        extractor.nextStratum();
    }

    public void pushTransform() {
        flushBatches();
        poseStack.push(new Matrix3x2f(currentPose));
    }

    public void popTransform() {
        flushBatches();
        if (!poseStack.isEmpty()) {
            currentPose.set(poseStack.pop());
        }
    }

    public void translate(float dx, float dy) {
        flushBatches();
        currentPose.translate(dx, dy);
    }

    public void scaleAround(float pivotX, float pivotY, float sx, float sy) {
        flushBatches();
        currentPose.translate(pivotX, pivotY);
        currentPose.scale(sx, sy);
        currentPose.translate(-pivotX, -pivotY);
    }

    public void rotateAround(float pivotX, float pivotY, float radians) {
        flushBatches();
        currentPose.translate(pivotX, pivotY);
        currentPose.rotate(radians);
        currentPose.translate(-pivotX, -pivotY);
    }

    public void rotate(float angleRad) {
        flushBatches();
        currentPose.rotate(angleRad);
    }

    public void pushScissor(float x, float y, float width, float height) {
        flushBatches();
        if (width <= 0.0f || height <= 0.0f) {
            scissorStack.push(ScreenRectangle.empty());
            return;
        }
        // Transform corners with sub-dp precision before integer rounding in GUI pixel space
        float x0 = currentPose.m00 * x + currentPose.m10 * y + currentPose.m20;
        float y0 = currentPose.m01 * x + currentPose.m11 * y + currentPose.m21;
        float x1 = currentPose.m00 * (x + width) + currentPose.m10 * y + currentPose.m20;
        float y1 = currentPose.m01 * (x + width) + currentPose.m11 * y + currentPose.m21;
        float x2 = currentPose.m00 * (x + width) + currentPose.m10 * (y + height) + currentPose.m20;
        float y2 = currentPose.m01 * (x + width) + currentPose.m11 * (y + height) + currentPose.m21;
        float x3 = currentPose.m00 * x + currentPose.m10 * (y + height) + currentPose.m20;
        float y3 = currentPose.m01 * x + currentPose.m11 * (y + height) + currentPose.m21;
        int ix0 = (int) Math.floor(Math.min(Math.min(x0, x1), Math.min(x2, x3)));
        int iy0 = (int) Math.floor(Math.min(Math.min(y0, y1), Math.min(y2, y3)));
        int ix1 = (int) Math.ceil(Math.max(Math.max(x0, x1), Math.max(x2, x3)));
        int iy1 = (int) Math.ceil(Math.max(Math.max(y0, y1), Math.max(y2, y3)));
        int iw = ix1 - ix0;
        int ih = iy1 - iy0;
        if (iw <= 0 || ih <= 0) {
            scissorStack.push(ScreenRectangle.empty());
            return;
        }
        ScreenRectangle transformed = new ScreenRectangle(ix0, iy0, iw, ih);
        ScreenRectangle clamped = transformed.intersection(screenRect);
        ScreenRectangle parent = scissorStack.peek();
        ScreenRectangle combined = (clamped != null && parent != null) ? clamped.intersection(parent) : clamped;
        scissorStack.push(isValidPhysicalScissor(combined) ? combined : ScreenRectangle.empty());
    }

    private boolean isValidPhysicalScissor(ScreenRectangle rect) {
        if (rect == null || rect.width() <= 0 || rect.height() <= 0 || rect.left() < 0 || rect.top() < 0) {
            return false;
        }
        int pxLeft = rect.left() * mcGuiScale;
        int pxTop = rect.top() * mcGuiScale;
        int pxRight = Math.min(rect.right() * mcGuiScale, windowWidth);
        int pxBottom = Math.min(rect.bottom() * mcGuiScale, windowHeight);
        return pxLeft >= 0 && pxTop >= 0
                && pxLeft < windowWidth && pxTop < windowHeight
                && pxRight > pxLeft && pxBottom > pxTop;
    }

    public void popScissor() {
        flushBatches();
        if (!scissorStack.isEmpty()) {
            scissorStack.pop();
        }
    }

    private boolean isScissorCulled() {
        ScreenRectangle top = scissorStack.peek();
        return top != null && !isValidPhysicalScissor(top);
    }

    private ScreenRectangle currentScissor() {
        ScreenRectangle top = scissorStack.peek();
        return isValidPhysicalScissor(top) ? top : null;
    }

    public void fillRect(float x, float y, float w, float h, int color) {
        fillRoundedRect(x, y, w, h, 0.0f, color);
    }

    public void drawPanel(float x, float y, float w, float h, float radius, int color, float opacity) {
        if (w <= 0 || h <= 0 || opacity <= 0 || isScissorCulled()) return;
        M3ThemeManager theme = M3ThemeManager.getInstance();
        if (theme.style() == M3ThemeManager.Style.NORMAL) {
            fillRoundedRect(x, y, w, h, radius, ColorUtil.scaleAlpha(color, opacity));
            return;
        }
        flushBatches();
        float pointer = (float)(minecraft.mouseHandler.xpos() / Math.max(1, windowWidth));
        float mode = theme.isLiquidGlass() ? 2 + Math.clamp(pointer, 0f, 1f) : 0;
        if (theme.isLiquidGlass()) {
            float tint=theme.isCustomThemeActive()?theme.getCustomSurfaceTint():.42f;
            color=ColorUtil.lerp(color,theme.getScheme().primary(),.04f+.28f*tint);
        }
        submitGlassPanel(x, y, w, h, radius, color, opacity, mode);
    }

    public void drawModuleBackdrop(float x, float y, float w, float h, float radius, int color, float alpha) {
        if (alpha <= 0 || isScissorCulled()) return;
        flushBatches();
        // Dedicated card modes in workutadlc_glass.fsh, using the same snapshot as the frame.
        boolean liquid = M3ThemeManager.getInstance().isLiquidGlass();
        submitGlassPanel(x, y, w, h, radius, color, alpha * .9f, liquid ? 4f : 1f);
    }

    /** A sharp, centre-cropped view of the current world, before HUD extraction reaches the target. */
    public void drawWorldPreview(float x, float y, float w, float h, float radius, float alpha) {
        if (w <= 0 || h <= 0 || alpha <= 0 || isScissorCulled()) return;
        flushBatches();
        submitGlassPanel(x,y,w,h,radius,0xffffffff,alpha,GlassPanel.WORLD_PREVIEW);
    }

    /** Local frosted surface. Do not feed the whole world through the pause-menu blur. */
    public void drawAtmosphereGlass(float x, float y, float w, float h, float radius, int color, float alpha) {
        var theme = M3ThemeManager.getInstance();
        if (!theme.isBlurEnabled()) {
            fillRoundedRect(x,y,w,h,radius,ColorUtil.scaleAlpha(color,.95f*alpha));
            return;
        }
        flushBatches();
        submitGlassPanel(x,y,w,h,radius,color,alpha,6f+theme.getBlurStrength());
    }

    private void submitGlassPanel(float x, float y, float w, float h, float radius,
                                  int color, float opacity, float mode) {
        int tint = ColorUtil.scaleAlpha(color, opacity);
        SdfRectRenderState rect = SdfRectRenderState.create(currentPose, x, y, w, h,
                radius, radius, radius, radius, tint, tint, tint, tint, mode, currentScissor());
        if (rect.bounds() != null && rect.bounds().width() > 0 && rect.bounds().height() > 0) {
            guiRenderState.addGuiElement(new GlassPanel(rect));
        }
    }

    public void fillRoundedRect(float x, float y, float w, float h, float radius, int color) {
        fillRoundedRect(x, y, w, h, radius, radius, radius, radius, color, color, color, color);
    }

    public void fillRoundedRectGradientV(float x, float y, float w, float h, float radius, int topColor, int bottomColor) {
        fillRoundedRect(x, y, w, h, radius, radius, radius, radius, topColor, bottomColor, bottomColor, topColor);
    }

    public void fillRoundedRectGradientH(float x, float y, float w, float h, float radius, int leftColor, int rightColor) {
        fillRoundedRect(x, y, w, h, radius, radius, radius, radius, leftColor, leftColor, rightColor, rightColor);
    }

    public void fillRoundedRect(
            float x, float y, float w, float h,
            float rTL, float rTR, float rBR, float rBL,
            int color
    ) {
        fillRoundedRect(x, y, w, h, rTL, rTR, rBR, rBL, color, color, color, color);
    }

    private void flushOtherBatchesBeforeSdf() {
        if (textBatchActive && !batchingRows) flushTextBatch();
        if (meshBatchActive) flushMeshBatch();
        if (glowBatchActive) flushGlowBatch();
    }

    public void fillRoundedRect(
            float x, float y, float w, float h,
            float rTL, float rTR, float rBR, float rBL,
            int cTL, int cBL, int cBR, int cTR
    ) {
        if (w <= 0.0f || h <= 0.0f || isScissorCulled()) {
            return;
        }
        if (((cTL | cBL | cBR | cTR) >>> 24) == 0) {
            return;
        }
        flushOtherBatchesBeforeSdf();
        if (sdfBatchActive) {
            sdfBatchBuilder.append(x, y, w, h, rTL, rTR, rBR, rBL, cTL, cBL, cBR, cTR, 0.0f);
            return;
        }
        SdfRectRenderState state = SdfRectRenderState.create(
                currentPose, x, y, w, h,
                rTL, rTR, rBR, rBL,
                cTL, cBL, cBR, cTR,
                0.0f,
                currentScissor()
        );
        if (state.bounds() != null && state.bounds().width() > 0 && state.bounds().height() > 0) {
            guiRenderState.addGuiElement(state);
        }
    }

    public void strokePanel(float x, float y, float w, float h, float radius, float strokeWidth, int color) {
        if (!M3ThemeManager.getInstance().isLiquidGlass()) {
            strokeRoundedRect(x, y, w, h, radius, strokeWidth, color);
        }
    }

    public void strokeRoundedRect(float x, float y, float w, float h, float radius, float strokeWidth, int color) {
        strokeRoundedRect(x, y, w, h, radius, radius, radius, radius, strokeWidth, color);
    }

    public void strokeRoundedRect(
            float x, float y, float w, float h,
            float rTL, float rTR, float rBR, float rBL,
            float strokeWidth,
            int color
    ) {
        if (w <= 0.0f || h <= 0.0f || strokeWidth <= 0.0f || ColorUtil.alpha(color) == 0 || isScissorCulled()) {
            return;
        }
        flushOtherBatchesBeforeSdf();
        float sw = Math.max(0.5f, strokeWidth);
        if (sdfBatchActive) {
            sdfBatchBuilder.append(x, y, w, h, rTL, rTR, rBR, rBL, color, color, color, color, sw);
            return;
        }
        SdfRectRenderState state = SdfRectRenderState.create(
                currentPose, x, y, w, h,
                rTL, rTR, rBR, rBL,
                color, color, color, color,
                sw,
                currentScissor()
        );
        if (state.bounds() != null && state.bounds().width() > 0 && state.bounds().height() > 0) {
            guiRenderState.addGuiElement(state);
        }
    }

    public void drawShadow(float x, float y, float w, float h, float radius, float blur, float offsetY, int color) {
        if (w <= 0.0f || h <= 0.0f || blur <= 0.0f || ColorUtil.alpha(color) == 0 || isScissorCulled()) {
            return;
        }
        flushOtherBatchesBeforeSdf();
        if (sdfBatchActive) {
            sdfBatchBuilder.append(x, y + offsetY, w, h, radius, radius, radius, radius, color, color, color, color, -blur);
            return;
        }
        SdfRectRenderState state = SdfRectRenderState.create(
                currentPose, x, y + offsetY, w, h,
                radius, radius, radius, radius,
                color, color, color, color,
                -blur,
                currentScissor()
        );
        if (state.bounds() != null && state.bounds().width() > 0 && state.bounds().height() > 0) {
            guiRenderState.addGuiElement(state);
        }
    }

    public void drawRoundedRipple(
            float boxX, float boxY, float boxW, float boxH,
            float rLeft, float rRight,
            float centerX, float centerY,
            float rippleRadius,
            int color
    ) {
        if (boxW <= 0.0f || boxH <= 0.0f || rippleRadius <= 0.0f || ColorUtil.alpha(color) == 0 || isScissorCulled()) {
            return;
        }
        flushBatches();
        RippleRenderState state = RippleRenderState.create(
                currentPose,
                boxX, boxY, boxW, boxH,
                rLeft, rRight,
                centerX, centerY,
                rippleRadius,
                color,
                currentScissor()
        );
        if (state.bounds() != null && state.bounds().width() > 0 && state.bounds().height() > 0) {
            guiRenderState.addGuiElement(state);
        }
    }

    public void fillRingSector(
            float cx, float cy,
            float innerR, float outerR,
            float midAngleDeg, float halfSweepDeg,
            float cornerRadius,
            int color
    ) {
        if (outerR <= innerR || halfSweepDeg <= 0.0f || ColorUtil.alpha(color) == 0 || isScissorCulled()) {
            return;
        }
        flushBatches();
        RingSectorRenderState state = RingSectorRenderState.create(
                currentPose, cx, cy, innerR, outerR, midAngleDeg, halfSweepDeg,
                cornerRadius, 0.0f, color, currentScissor()
        );
        if (state.bounds() != null && state.bounds().width() > 0 && state.bounds().height() > 0) {
            guiRenderState.addGuiElement(state);
        }
    }

    public void strokeRingArc(
            float cx, float cy,
            float outerR,
            float midAngleDeg, float halfSweepDeg,
            float strokeWidth,
            int color
    ) {
        if (outerR <= 0.0f || halfSweepDeg <= 0.0f || strokeWidth <= 0.0f || ColorUtil.alpha(color) == 0 || isScissorCulled()) {
            return;
        }
        flushBatches();
        RingSectorRenderState state = RingSectorRenderState.create(
                currentPose, cx, cy, Math.max(0.0f, outerR - strokeWidth), outerR,
                midAngleDeg, halfSweepDeg, 0.0f, strokeWidth, color, currentScissor()
        );
        if (state.bounds() != null && state.bounds().width() > 0 && state.bounds().height() > 0) {
            guiRenderState.addGuiElement(state);
        }
    }

    public void drawItem(ItemStack stack, float x, float y, float logicalSize) {
        if (stack == null || stack.isEmpty() || isScissorCulled()) {
            return;
        }
        flushBatches();
        ScreenRectangle sc = currentScissor();
        if (sc != null) {
            extractor.enableScissor(sc.left(), sc.top(), sc.right(), sc.bottom());
        }
        float s = logicalSize / 16.0f;
        extractor.pose().pushMatrix();
        extractor.pose().set(currentPose);
        extractor.pose().translate(x, y);
        extractor.pose().scale(s, s);
        extractor.item(stack, 0, 0);
        extractor.pose().popMatrix();
        if (sc != null) {
            extractor.disableScissor();
        }
    }

    /**
     * Draws a vanilla MobEffect status icon sprite scaled to {@code logicalSize} dp.
     */
    public void drawMobEffectIcon(Holder<MobEffect> effect, float x, float y, float logicalSize, int tintArgb) {
        if (effect == null || logicalSize <= 0.0f || isScissorCulled()) return;
        flushBatches();
        ScreenRectangle sc = currentScissor();
        if (sc != null) {
            extractor.enableScissor(sc.left(), sc.top(), sc.right(), sc.bottom());
        }
        float s = logicalSize / 18.0f;
        extractor.pose().pushMatrix();
        extractor.pose().set(currentPose);
        extractor.pose().translate(x, y);
        extractor.pose().scale(s, s);
        extractor.blitSprite(RenderPipelines.GUI_TEXTURED, Hud.getMobEffectSprite(effect), 0, 0, 18, 18, tintArgb);
        extractor.pose().popMatrix();
        if (sc != null) {
            extractor.disableScissor();
        }
    }

    public void drawPlayerHead(PlayerSkin skin, float x, float y, float logicalSize, int tintArgb) {
        if (skin == null || logicalSize <= 0.0f || isScissorCulled()) {
            return;
        }
        flushBatches();
        ScreenRectangle sc = currentScissor();
        if (sc != null) {
            extractor.enableScissor(sc.left(), sc.top(), sc.right(), sc.bottom());
        }
        int base = 32;
        float s = logicalSize / base;
        extractor.pose().pushMatrix();
        extractor.pose().set(currentPose);
        extractor.pose().translate(x, y);
        extractor.pose().scale(s, s);
        PlayerFaceExtractor.extractRenderState(extractor, skin, 0, 0, base, tintArgb);
        extractor.pose().popMatrix();
        if (sc != null) {
            extractor.disableScissor();
        }
    }

    public void drawWardrobePreview(float x, float y, float w, float h, float yaw, java.util.List<Integer> outfit, float zoom) {
        drawPlayerPreview(x,y,w,h,yaw,outfit,false,zoom);
    }

    public boolean drawPlayerPreview(float x, float y, float w, float h, float yaw,
                                     java.util.List<Integer> outfit, boolean equipped) {
        return drawPlayerPreview(x,y,w,h,yaw,outfit,equipped,1);
    }

    private boolean drawPlayerPreview(float x, float y, float w, float h, float yaw,
                                      java.util.List<Integer> outfit, boolean equipped, float zoom) {
        var player = minecraft.player;
        if (player == null || w < 1 || h < 1) return false;
        var renderer = minecraft.getEntityRenderDispatcher().getRenderer(player);
        var extracted = renderer.createRenderState(player, 1f);
        if (!(extracted instanceof net.minecraft.client.renderer.entity.state.AvatarRenderState state)) return false;
        state.shadowPieces.clear();
        state.outlineColor = 0;
        state.nameTag = null;
        state.bodyRot = 180 + yaw;
        state.yRot = state.xRot = state.walkAnimationSpeed = state.swimAmount = state.swingAnimation = 0;
        state.scale = 1;
        state.pose = net.minecraft.world.entity.Pose.STANDING;
        state.isSpectator = state.isInvisible = state.isInvisibleToPlayer = false;
        state.isFallFlying = state.isCrouching = state.isPassenger = state.isVisuallySwimming = false;
        state.showCape = false;
        if (!equipped) {
            state.headEquipment = state.chestEquipment = state.legsEquipment = state.feetEquipment = ItemStack.EMPTY;
            state.leftHandItemState.clear();
            state.rightHandItemState.clear();
            state.heldOnHead.clear();
        }
        dev.workutadlc.cosmetic.CosmeticLayer.preview(state, outfit);
        flushBatches();
        // Unlike blits, GuiGraphicsExtractor.entity takes absolute GUI bounds.
        int left = Math.round(x * currentPose.m00 + currentPose.m20);
        int top = Math.round(y * currentPose.m11 + currentPose.m21);
        int right = Math.round((x + w) * currentPose.m00 + currentPose.m20);
        int bottom = Math.round((y + h) * currentPose.m11 + currentPose.m21);
        float size = Math.min((right - left) * .60f, (bottom - top) * .39f) * zoom;
        if (size < 1) return false;
        extractor.entity(state, size, new org.joml.Vector3f(0, 1.02f, 0),
                new org.joml.Quaternionf().rotationZ((float)Math.PI), new org.joml.Quaternionf(),
                left, top, right, bottom);
        return true;
    }

    public void drawTexture(Identifier textureId, float x, float y, float w, float h) {
        drawTexture(textureId, x, y, w, h, 1.0f);
    }

    public void drawTexture(Identifier textureId, float x, float y, float w, float h, float alpha) {
        if (textureId == null || w <= 0.0f || h <= 0.0f || alpha <= 0.01f || isScissorCulled()) {
            return;
        }
        flushBatches();
        ScreenRectangle sc = currentScissor();
        if (sc != null) {
            extractor.enableScissor(sc.left(), sc.top(), sc.right(), sc.bottom());
        }
        int base = 64;
        float sx = w / base;
        float sy = h / base;
        extractor.pose().pushMatrix();
        extractor.pose().set(currentPose);
        extractor.pose().translate(x, y);
        extractor.pose().scale(sx, sy);
        if (alpha < 0.995f) {
            int aByte = Math.max(0, Math.min(255, Math.round(alpha * 255.0f)));
            int tint = (aByte << 24) | 0x00FFFFFF;
            extractor.blit(RenderPipelines.GUI_TEXTURED, textureId, 0, 0, 0.0f, 0.0f, base, base, base, base, tint);
        } else {
            AbstractTexture tex = minecraft.getTextureManager().getTexture(textureId);
            if (tex != null && tex.getTextureView() != null) {
                extractor.blit(
                        tex.getTextureView(),
                        RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR),
                        0, 0, base, base,
                        0.0f, 1.0f, 0.0f, 1.0f
                );
            } else {
                extractor.blit(textureId, 0, 0, base, base, 0.0f, 1.0f, 0.0f, 1.0f);
            }
        }
        extractor.pose().popMatrix();
        if (sc != null) {
            extractor.disableScissor();
        }
    }

    public void drawGlowOrb(float cx, float cy, float radius, int argb, float softness) {
        drawGlowSprite(cx, cy, radius, radius, argb, GlowBatchRenderState.MODE_ORB, softness);
    }

    public void drawGlowStar(float cx, float cy, float radius, int argb, float softness) {
        drawGlowSprite(cx, cy, radius, radius, argb, GlowBatchRenderState.MODE_STAR, softness);
    }

    public void drawGlowRing(float cx, float cy, float radius, int argb, float sharpness) {
        drawGlowSprite(cx, cy, radius, radius, argb, GlowBatchRenderState.MODE_RING, sharpness);
    }

    public void drawGlowDiamond(float cx, float cy, float halfW, float halfH, int argb, float softness) {
        drawGlowSprite(cx, cy, halfW, halfH, argb, GlowBatchRenderState.MODE_DIAMOND, softness);
    }

    public void drawGlowSprite(float cx, float cy, float halfW, float halfH, int argb, float mode, float softness) {
        drawGlowSpriteRotated(cx, cy, halfW, halfH, 0.0f, argb, mode, softness);
    }

    public void drawGlowSpriteRotated(
            float cx, float cy, float halfW, float halfH, float rotRad,
            int argb, float mode, float softness
    ) {
        if (isScissorCulled() || ColorUtil.alpha(argb) == 0 || halfW <= 0.0f || halfH <= 0.0f) {
            return;
        }
        if (sdfBatchActive) flushSdfBatch();
        if (textBatchActive) flushTextBatch();
        if (meshBatchActive) flushMeshBatch();
        glowBatchBuilder.appendRotated(cx, cy, halfW, halfH, rotRad, argb, mode, softness);
        if (!glowBatchActive) flushGlowBatch();
    }

    public void drawElevationShadow(float x, float y, float w, float h, float radius, int level, int shadowColor) {
        int layers = HardwareProfile.getInstance().effectiveShadowLayers(level);
        if (layers <= 0) {
            return;
        }
        if (layers == 1) {
            float blur = 2.8f + level * 3.6f;
            float offset = 0.8f + level * 1.1f;
            drawShadow(x, y, w, h, radius, blur, offset, ColorUtil.scaleAlpha(shadowColor, 0.24f));
            return;
        }
        float ambientBlur = 4.0f + level * 4.5f;
        float keyBlur = 2.0f + level * 3.0f;
        float keyOffset = 1.0f + level * 1.4f;
        drawShadow(x, y, w, h, radius, ambientBlur, 0.5f, ColorUtil.scaleAlpha(shadowColor, 0.12f));
        drawShadow(x, y, w, h, radius, keyBlur, keyOffset, ColorUtil.scaleAlpha(shadowColor, 0.22f));
    }

    public void fillCircle(float cx, float cy, float radius, int color) {
        if (radius <= 0.0f) {
            return;
        }
        fillRoundedRect(cx - radius, cy - radius, radius * 2.0f, radius * 2.0f, radius, color);
    }

    public void strokeCircle(float cx, float cy, float radius, float strokeWidth, int color) {
        if (radius <= 0.0f) {
            return;
        }
        strokeRoundedRect(cx - radius, cy - radius, radius * 2.0f, radius * 2.0f, radius, strokeWidth, color);
    }

    public void fillQuad(
            float x0, float y0, int c0,
            float x1, float y1, int c1,
            float x2, float y2, int c2,
            float x3, float y3, int c3
    ) {
        if (isScissorCulled() || ((c0 | c1 | c2 | c3) >>> 24) == 0) {
            return;
        }
        if (sdfBatchActive) flushSdfBatch();
        if (textBatchActive) flushTextBatch();
        if (glowBatchActive) flushGlowBatch();
        meshBatchBuilder.appendQuad(x0, y0, c0, x1, y1, c1, x2, y2, c2, x3, y3, c3);
        if (!meshBatchActive) flushMeshBatch();
    }

    public void fillTriangle(
            float x0, float y0, int c0,
            float x1, float y1, int c1,
            float x2, float y2, int c2
    ) {
        if (isScissorCulled() || ((c0 | c1 | c2) >>> 24) == 0) {
            return;
        }
        if (sdfBatchActive) flushSdfBatch();
        if (textBatchActive) flushTextBatch();
        if (glowBatchActive) flushGlowBatch();
        meshBatchBuilder.appendTriangle(x0, y0, c0, x1, y1, c1, x2, y2, c2);
        if (!meshBatchActive) flushMeshBatch();
    }

    public void fillPill(float x, float y, float w, float h, int color) {
        fillRoundedRect(x, y, w, h, Math.min(w, h) * 0.5f, color);
    }

    public void strokePill(float x, float y, float w, float h, float strokeWidth, int color) {
        strokeRoundedRect(x, y, w, h, Math.min(w, h) * 0.5f, strokeWidth, color);
    }

    public void drawLine(float x0, float y0, float x1, float y1, float thickness, int color) {
        if (ColorUtil.alpha(color) == 0 || isScissorCulled()) {
            return;
        }
        float dx = x1 - x0;
        float dy = y1 - y0;
        float lenSq = dx * dx + dy * dy;
        if (meshBatchActive) {
            float halfT = Math.max(0.45f, thickness * 0.5f);
            if (lenSq < 1e-4f) {
                fillQuad(
                        x0 - halfT, y0 - halfT, color,
                        x0 + halfT, y0 - halfT, color,
                        x0 + halfT, y0 + halfT, color,
                        x0 - halfT, y0 + halfT, color
                );
                return;
            }
            float invLen = 1.0f / (float) Math.sqrt(lenSq);
            float nx = -dy * invLen * halfT;
            float ny = dx * invLen * halfT;
            float ex = dx * invLen * halfT * 0.35f;
            float ey = dy * invLen * halfT * 0.35f;
            fillQuad(
                    x0 - ex + nx, y0 - ey + ny, color,
                    x1 + ex + nx, y1 + ey + ny, color,
                    x1 + ex - nx, y1 + ey - ny, color,
                    x0 - ex - nx, y0 - ey - ny, color
            );
            return;
        }
        if (lenSq < 1e-4f) {
            fillCircle(x0, y0, thickness * 0.5f, color);
            return;
        }
        if (Math.abs(dy) < 0.001f) {
            fillPill(Math.min(x0, x1), y0 - thickness * 0.5f, Math.abs(dx), thickness, color);
            return;
        }
        if (Math.abs(dx) < 0.001f) {
            fillPill(x0 - thickness * 0.5f, Math.min(y0, y1), thickness, Math.abs(dy), color);
            return;
        }
        float len = (float) Math.sqrt(lenSq);
        float angle = (float) Math.atan2(dy, dx);
        pushTransform();
        currentPose.translate(x0, y0);
        currentPose.rotate(angle);
        fillPill(0.0f, -thickness * 0.5f, len, thickness, color);
        popTransform();
    }

    public void drawHeart(
            float cx, float cy, float size,
            float fillFraction,
            int fillColor, int outlineColor, int highlightColor
    ) {
        if (size <= 0.0f || isScissorCulled()) {
            return;
        }
        float clampedFill = Math.max(0.0f, Math.min(1.0f, fillFraction));
        if (ColorUtil.alpha(outlineColor) > 0) {
            fillHeartShape(cx, cy, size * 1.22f, outlineColor);
        }
        if (clampedFill <= 0.01f) {
            return;
        }
        if (clampedFill < 0.99f) {
            if (ColorUtil.alpha(outlineColor) > 0) {
                fillHeartShape(cx, cy, size, ColorUtil.scaleAlpha(outlineColor, 0.38f));
            }
            pushScissor(cx - size * 0.55f, cy - size * 0.55f, size * 1.10f * clampedFill, size * 1.10f);
            fillHeartShape(cx, cy, size, fillColor);
            drawHeartSpecular(cx, cy, size, highlightColor);
            popScissor();
        } else {
            fillHeartShape(cx, cy, size, fillColor);
            drawHeartSpecular(cx, cy, size, highlightColor);
        }
    }

    private void fillHeartShape(float cx, float cy, float size, int color) {
        if (size <= 0.0f || ColorUtil.alpha(color) == 0) {
            return;
        }
        float a = size * 0.245f;
        float d = a * 0.70710678f;
        float sqCy = cy + size * 0.08f;

        pushTransform();
        currentPose.translate(cx, sqCy);
        currentPose.rotate((float) (Math.PI * 0.25));
        fillRoundedRect(-a, -a, a * 2.0f, a * 2.0f, a * 0.12f, color);
        popTransform();

        fillCircle(cx - d, sqCy - d, a, color);
        fillCircle(cx + d, sqCy - d, a, color);
    }

    private void drawHeartSpecular(float cx, float cy, float size, int highlightColor) {
        if (ColorUtil.alpha(highlightColor) == 0) {
            return;
        }
        float a = size * 0.245f;
        float d = a * 0.70710678f;
        float sqCy = cy + size * 0.08f;
        fillCircle(cx - d - a * 0.22f, sqCy - d - a * 0.20f, a * 0.30f, highlightColor);
    }

    public float measureText(String text, float size) {
        return PulseFontManager.getInstance().measureWidth(text, size, false, physicalPixelsPerDp, minecraft.font);
    }

    public float measureBoldText(String text, float size) {
        return PulseFontManager.getInstance().measureWidth(text, size, true, physicalPixelsPerDp, minecraft.font);
    }

    public float lineHeight(float size) {
        return PulseFontManager.getInstance().lineHeight(size, false, physicalPixelsPerDp);
    }

    public String truncateText(String text, float maxWidth, float size, boolean bold) {
        return PulseFontManager.getInstance().truncate(text, maxWidth, size, bold, physicalPixelsPerDp, minecraft.font);
    }

    public void drawText(String text, float x, float y, float size, int color) {
        drawTextInternal(text, x, y, size, color, false);
    }

    public void drawBoldText(String text, float x, float y, float size, int color) {
        drawTextInternal(text, x, y, size, color, true);
    }

    private void drawTextInternal(String text, float x, float y, float size, int color, boolean bold) {
        if (text == null || text.isEmpty() || ColorUtil.alpha(color) == 0 || isScissorCulled()) {
            return;
        }
        if (sdfBatchActive && !batchingRows) flushSdfBatch();
        if (meshBatchActive) flushMeshBatch();
        if (glowBatchActive) flushGlowBatch();
        if (textBatchActive) {
            PulseFontFace face = PulseFontManager.getInstance().resolveFace(bold, physicalPixelsPerDp);
            if (face != null) {
                if (textBatchTexture != null && textBatchTexture != face.getTextureSetup()) {
                    // Switching font atlases submits the previous text immediately. Submit its
                    // card surface first, just as endRowBatch does at the end of the list.
                    if (batchingRows) flushSdfBatch();
                    flushTextBatch();
                }
                textBatchTexture = face.getTextureSetup();
                face.appendQuads(textBatchBuilder, text, x, y, size, color);
                return;
            }
            if (batchingRows) flushSdfBatch();
            flushTextBatch();
        }
        PulseFontManager.getInstance().draw(
                extractor, currentPose, currentScissor(), text, x, y, size, color, bold, physicalPixelsPerDp, minecraft.font
        );
    }

    public void drawCenteredText(String text, float centerX, float centerY, float size, int color, boolean bold) {
        float w = bold ? measureBoldText(text, size) : measureText(text, size);
        float h = PulseFontManager.getInstance().lineHeight(size, bold, physicalPixelsPerDp);
        if (bold) {
            drawBoldText(text, centerX - w * 0.5f, centerY - h * 0.5f, size, color);
        } else {
            drawText(text, centerX - w * 0.5f, centerY - h * 0.5f, size, color);
        }
    }

    /** Only for non-overlapping module rows. Their surfaces sit behind all text and icons. */
    public void beginRowBatch() {
        beginSdfBatch();
        beginTextBatch();
        batchingRows = true;
    }

    public void endRowBatch() {
        endSdfBatch();
        endTextBatch();
        flushSymbols();
        batchingRows = false;
    }

    private void flushSymbols() {
        if (symbolQuads.isEmpty()) return;
        var state = symbolQuads.build(currentPose, symbols, currentScissor());
        symbolQuads.reset();
        if (state != null) guiRenderState.addGuiElement(state);
    }

    public void drawIcon(PulseIcon icon, float cx, float cy, float size, int color) {
        drawSymbol(icon.cell, cx, cy, size, color);
    }

    // The font shader filters alpha coverage at fractional GUI scales and applies the theme tint.
    void drawSymbol(int cell, float cx, float cy, float size, int color) {
        if (size <= 0 || ColorUtil.alpha(color) == 0 || isScissorCulled()) return;
        if (symbols == null) {
            var atlas = minecraft.getTextureManager().getTexture(SYMBOLS);
            if (atlas == null || atlas.getTextureView() == null) return;
            symbols = TextureSetup.singleTexture(atlas.getTextureView(),
                    RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
        }
        float u = ((cell % 16) * 64 + 8) / 1024f;
        float v = ((cell / 16) * 64 + 8) / 512f;
        float r = size * .5f;
        symbolQuads.append(cx-r, cy-r, cx+r, cy+r, u, v, u+48/1024f, v+48/512f, color);
        if (!batchingRows) flushSymbols();
    }

    /**
     * Draws a subtle frosted-glass specular top sheen and delicate inner highlight rim.
     */
    public void drawGlassSheen(float x, float y, float w, float h, float radius, float alpha) {
        float sheen = M3ThemeManager.getInstance().getEffectiveGlassSheenAlpha();
        if (sheen <= 0.001f || alpha <= 0.01f || w <= 2.0f || h <= 2.0f) {
            return;
        }
        float sheenH = Math.min(h * 0.48f, 26.0f);
        int topCol = ColorUtil.scaleAlpha(0xFFFFFFFF, sheen * alpha);
        fillRoundedRect(x + 0.5f, y + 0.5f, w - 1.0f, sheenH, radius, radius, 0.0f, 0.0f, topCol, 0x00FFFFFF, 0x00FFFFFF, topCol);
        strokeRoundedRect(x + 0.5f, y + 0.5f, w - 1.0f, h - 1.0f, Math.max(0.0f, radius - 0.5f),
                0.55f, ColorUtil.scaleAlpha(0xFFFFFFFF, sheen * 1.55f * alpha));
    }
}
