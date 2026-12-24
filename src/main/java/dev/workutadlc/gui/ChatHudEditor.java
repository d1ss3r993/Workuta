package dev.workutadlc.gui;

import com.mojang.blaze3d.platform.InputConstants;
import dev.workutadlc.config.PulseConfig;
import dev.workutadlc.module.ModuleManager;
import dev.workutadlc.module.PanicManager;
import dev.workutadlc.module.impl.ClientSoundModule;
import dev.workutadlc.module.impl.FuntimeHelperModule;
import dev.workutadlc.module.impl.InterfaceModule;
import dev.workutadlc.render.ColorUtil;
import dev.workutadlc.render.PulseDrawContext;
import dev.workutadlc.render.VisualStealth;
import dev.workutadlc.render.anim.SpringAnimation;
import dev.workutadlc.theme.M3ColorScheme;
import dev.workutadlc.theme.M3ThemeManager;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.InBedChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.util.Mth;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Live Snap-Grid HUD Editor embedded directly inside Minecraft's {@link ChatScreen}.
 */
public final class ChatHudEditor {
    private static final ChatHudEditor INSTANCE = new ChatHudEditor();

    private record ToolbarButton(float x, float y, float w, float h, Runnable onClick) {
        boolean contains(float px, float py) {
            return px >= x && px <= x + w && py >= y && py <= y + h;
        }
    }

    private final SpringAnimation openAnim = new SpringAnimation(0.0f, SpringAnimation.SPATIAL_DEFAULT);
    private final List<ToolbarButton> toolbarButtons = new ArrayList<>();
    private final Map<String, SpringAnimation> widgetHoverAnims = new HashMap<>();
    private final Map<String, SpringAnimation> toolbarHoverAnims = new HashMap<>();

    private boolean registered;
    private long lastFrameNanos;
    private float frameDt = 0.016f;
    private float frameAlpha = 1.0f;
    private float lastDpiScale = 1.0f;

    private String draggingHudId;
    private boolean profileClick;
    private float profileDownX, profileDownY;
    private float draggingHudOffsetX;
    private float draggingHudOffsetY;
    private float activeGuideX = Float.NaN;
    private float activeGuideY = Float.NaN;

    private ChatHudEditor() {
    }

    public static ChatHudEditor getInstance() {
        return INSTANCE;
    }

    public static boolean isActive() {
        if (PanicManager.isPanicked()) {
            return false;
        }
        Minecraft mc = Minecraft.getInstance();
        return mc != null && mc.gui != null && isEditableChatScreen(mc.gui.screen());
    }

    private static boolean isEditableChatScreen(Screen screen) {
        return screen instanceof ChatScreen && !(screen instanceof InBedChatScreen);
    }

    public void register() {
        if (registered) {
            return;
        }
        registered = true;
        ScreenEvents.AFTER_INIT.register(this::onAfterInit);
    }

    private void onAfterInit(Minecraft client, Screen screen, int scaledWidth, int scaledHeight) {
        if (!isEditableChatScreen(screen)) {
            return;
        }
        resetDragState(false);
        toolbarButtons.clear();
        openAnim.snapTo(0.0f);
        openAnim.setTarget(1.0f);
        lastFrameNanos = 0L;

        ScreenEvents.beforeExtract(screen).register(this::onBeforeExtract);
        ScreenEvents.afterExtract(screen).register(this::onAfterExtract);
        ScreenMouseEvents.allowMouseClick(screen).register(this::onAllowMouseClick);
        ScreenMouseEvents.allowMouseDrag(screen).register(this::onAllowMouseDrag);
        ScreenMouseEvents.allowMouseRelease(screen).register(this::onAllowMouseRelease);
        ScreenEvents.remove(screen).register(s -> resetDragState(true));
    }

    private void onBeforeExtract(Screen screen, GuiGraphicsExtractor extractor, int mouseX, int mouseY, float tickDelta) {
        if (PanicManager.isPanicked() || VisualStealth.isHudSuppressed()) {
            return;
        }
        long now = System.nanoTime();
        frameDt = lastFrameNanos == 0L ? 0.016f : Math.min(0.05f, (now - lastFrameNanos) / 1_000_000_000.0f);
        lastFrameNanos = now;

        M3ThemeManager theme = M3ThemeManager.getInstance();
        theme.update(frameDt);
        M3ColorScheme scheme = theme.getScheme();

        lastDpiScale = theme.getEffectiveDpiScale();
        frameAlpha = Mth.clamp(openAnim.update(frameDt), 0.0f, 1.0f);
        if (frameAlpha <= 0.02f) {
            return;
        }

        PulseDrawContext ctx = new PulseDrawContext(extractor, lastDpiScale);
        float lw = ctx.getLogicalWidth();
        float lh = ctx.getLogicalHeight();
        InterfaceModule ui = ModuleManager.getInstance().getInterfaceModule();
        boolean gridOn = ui != null && ui.isSnapGrid();
        float gridStep = Math.max(4.0f, ui != null ? ui.getGridSize() : 8.0f);
        boolean dragging = draggingHudId != null;

        ctx.beginSdfBatch();
        if (dragging) {
            ctx.fillRect(0.0f, 0.0f, lw, lh, ColorUtil.scaleAlpha(scheme.scrim(), 0.10f * frameAlpha));
        }

        if (gridOn) {
            int minorLine = ColorUtil.scaleAlpha(scheme.outlineVariant(), (dragging ? 0.24f : 0.13f) * frameAlpha);
            int majorLine = ColorUtil.scaleAlpha(scheme.outline(), (dragging ? 0.32f : 0.20f) * frameAlpha);
            int stepIdx = 0;
            for (float gx = gridStep; gx < lw; gx += gridStep, stepIdx++) {
                ctx.fillRect(gx, 0.0f, 0.5f, lh, (stepIdx % 4 == 3) ? majorLine : minorLine);
            }
            stepIdx = 0;
            for (float gy = gridStep; gy < lh; gy += gridStep, stepIdx++) {
                ctx.fillRect(0.0f, gy, lw, 0.5f, (stepIdx % 4 == 3) ? majorLine : minorLine);
            }
        }

        int axisCol = ColorUtil.scaleAlpha(scheme.primary(), (dragging ? 0.28f : 0.16f) * frameAlpha);
        ctx.fillRect(lw * 0.5f - 0.5f, 0.0f, 1.0f, lh, axisCol);
        ctx.fillRect(0.0f, lh * 0.5f - 0.5f, lw, 1.0f, axisCol);
        ctx.endSdfBatch();
    }

    private void onAfterExtract(Screen screen, GuiGraphicsExtractor extractor, int mouseX, int mouseY, float tickDelta) {
        toolbarButtons.clear();
        if (PanicManager.isPanicked()
                || VisualStealth.isHudSuppressed() || frameAlpha <= 0.02f) {
            return;
        }

        M3ThemeManager theme = M3ThemeManager.getInstance();
        M3ColorScheme scheme = theme.getScheme();
        PulseDrawContext ctx = new PulseDrawContext(extractor, lastDpiScale);
        float lw = ctx.getLogicalWidth();
        float lh = ctx.getLogicalHeight();
        float mx = toLogicalX(mouseX);
        float my = toLogicalY(mouseY);

        HudDragManager drag = HudDragManager.getInstance();
        drag.clearRenderedBounds();

        InterfaceModule ui = ModuleManager.getInstance().getInterfaceModule();
        if (ui != null && ui.isEnabled()) {
            ui.renderHudElements(ctx, null, frameDt, true);
        }
        FuntimeHelperModule ft = ModuleManager.getInstance().getFuntimeHelper();
        if (ft != null && ft.isEnabled()) {
            ft.renderHudPills(ctx, frameDt, true);
        }

        if (draggingHudId != null) {
            int guideCol = ColorUtil.scaleAlpha(scheme.tertiary(), 0.92f * frameAlpha);
            if (!Float.isNaN(activeGuideX)) {
                ctx.fillRect(activeGuideX - 0.6f, 0.0f, 1.2f, lh, guideCol);
            }
            if (!Float.isNaN(activeGuideY)) {
                ctx.fillRect(0.0f, activeGuideY - 0.6f, lw, 1.2f, guideCol);
            }
        }

        HudDragManager.Bounds hoveredBounds = draggingHudId != null ? null : drag.findTopmostAt(mx, my);
        for (HudDragManager.Bounds b : drag.getRenderedBounds()) {
            boolean isDragged = b.id().equals(draggingHudId);
            boolean isHover = b == hoveredBounds;
            SpringAnimation hAnim = widgetHoverAnims.computeIfAbsent(b.id(),
                    _ -> new SpringAnimation(0.0f, SpringAnimation.EFFECTS_FAST));
            hAnim.setTarget((isDragged || isHover) ? 1.0f : 0.0f);
            float hT = Mth.clamp(hAnim.update(frameDt), 0.0f, 1.0f);
            int baseCol = isDragged ? scheme.tertiary() : ColorUtil.lerp(scheme.outlineVariant(), scheme.primary(), hT);
            float boxAlpha = (0.34f + 0.56f * hT) * frameAlpha;
            ctx.strokeRoundedRect(b.x() - 2.0f, b.y() - 2.0f, b.w() + 4.0f, b.h() + 4.0f, 10.0f,
                    0.9f + 0.6f * hT, ColorUtil.scaleAlpha(baseCol, boxAlpha));

            if (hT > 0.03f) {
                String tag = b.label() + " • " + Math.round(b.x()) + ", " + Math.round(b.y());
                float tw = ctx.measureBoldText(tag, 7.6f) + 12.0f;
                float th = 14.0f;
                float tx = Mth.clamp(b.x(), 6.0f, lw - tw - 6.0f);
                float ty = b.y() - th - 5.0f;
                if (ty < 44.0f) {
                    ty = b.y() + b.h() + 5.0f;
                }
                int tagBg = isDragged ? scheme.tertiaryContainer() : scheme.primaryContainer();
                int tagFg = isDragged ? scheme.onTertiaryContainer() : scheme.onPrimaryContainer();
                ctx.pushTransform();
                float popS = 0.90f + 0.10f * hT;
                ctx.scaleAround(tx + tw * 0.5f, ty + th * 0.5f, popS, popS);
                ctx.fillRoundedRect(tx, ty, tw, th, 4, ColorUtil.scaleAlpha(tagBg, 0.95f * hT * frameAlpha));
                ctx.drawCenteredText(tag, tx + tw * 0.5f, ty + th * 0.5f, 7.6f,
                        ColorUtil.scaleAlpha(tagFg, hT * frameAlpha), true);
                ctx.popTransform();
            }
        }

        boolean gridOn = ui != null && ui.isSnapGrid();
        float gridStep = Math.max(4.0f, ui != null ? ui.getGridSize() : 8.0f);
        renderToolbar(ctx, scheme, ui, gridOn, gridStep, lw, mx, my, frameAlpha);
    }

    private void renderToolbar(
            PulseDrawContext ctx, M3ColorScheme scheme, InterfaceModule ui,
            boolean gridOn, float gridStep, float lw, float mx, float my, float alpha
    ) {
        String title = "HUD";
        String gridLabel = gridOn ? "Grid: ON" : "Grid: OFF";
        String stepLabel = Math.round(gridStep) + "dp";
        float titleW = ctx.measureBoldText(title, 9.8f);
        float b1W = ctx.measureBoldText(gridLabel, 8.6f) + 16.0f;
        float b2W = ctx.measureBoldText(stepLabel, 8.6f) + 14.0f;
        float b3W = ctx.measureBoldText("Reset", 8.6f) + 16.0f;
        float barW = 14.0f + titleW + 10.0f + b1W + 5.0f + b2W + 5.0f + b3W + 10.0f;
        float barH = 30.0f;
        float bx = (lw - barW) * 0.5f;
        float by = 8.0f;

        ctx.drawElevationShadow(bx, by, barW, barH, barH * 0.5f, 2, ColorUtil.scaleAlpha(scheme.shadow(), alpha));
        ctx.fillRoundedRect(bx, by, barW, barH, 7, ColorUtil.scaleAlpha(scheme.surfaceContainerLow(), 0.94f * alpha));
        ctx.strokeRoundedRect(bx, by, barW, barH, 7, 0.9f, ColorUtil.scaleAlpha(scheme.outlineVariant(), 0.72f * alpha));

        float cx = bx + 14.0f;
        float cy = by + barH * 0.5f;
        ctx.drawBoldText(title, cx, cy - ctx.lineHeight(9.8f) * 0.5f, 9.8f,
                ColorUtil.scaleAlpha(scheme.onSurface(), alpha));
        cx += titleW + 10.0f;

        float pillH = 20.0f;
        float py = cy - pillH * 0.5f;

        // Grid toggle button
        boolean hov1 = mx >= cx && mx <= cx + b1W && my >= py && my <= py + pillH;
        float h1 = updateToolbarHover("grid", hov1);
        int bg1Base = gridOn ? scheme.primaryContainer() : scheme.surfaceContainerHighest();
        int fg1 = gridOn ? scheme.onPrimaryContainer() : scheme.onSurfaceVariant();
        ctx.fillRoundedRect(cx, py, b1W, pillH, 4,
                ColorUtil.scaleAlpha(ColorUtil.stateLayer(bg1Base, fg1, 0.10f * h1), alpha));
        ctx.drawCenteredText(gridLabel, cx + b1W * 0.5f, cy, 8.6f, ColorUtil.scaleAlpha(fg1, alpha), true);
        toolbarButtons.add(new ToolbarButton(cx, py, b1W, pillH, () -> {
            if (ui != null) {
                ui.toggleSnapGrid();
                PulseConfig.getInstance().markDirty();
            }
        }));
        cx += b1W + 5.0f;

        // Grid step cycle button
        boolean hov2 = mx >= cx && mx <= cx + b2W && my >= py && my <= py + pillH;
        float h2 = updateToolbarHover("step", hov2);
        ctx.fillRoundedRect(cx, py, b2W, pillH, 4,
                ColorUtil.scaleAlpha(ColorUtil.stateLayer(scheme.secondaryContainer(), scheme.onSecondaryContainer(), 0.10f * h2), alpha));
        ctx.drawCenteredText(stepLabel, cx + b2W * 0.5f, cy, 8.6f,
                ColorUtil.scaleAlpha(scheme.onSecondaryContainer(), alpha), true);
        toolbarButtons.add(new ToolbarButton(cx, py, b2W, pillH, () -> {
            if (ui != null) {
                ui.cycleGridSize();
                PulseConfig.getInstance().markDirty();
            }
        }));
        cx += b2W + 5.0f;

        // Reset button
        boolean hov3 = mx >= cx && mx <= cx + b3W && my >= py && my <= py + pillH;
        float h3 = updateToolbarHover("reset", hov3);
        ctx.fillRoundedRect(cx, py, b3W, pillH, 4,
                ColorUtil.scaleAlpha(ColorUtil.stateLayer(scheme.surfaceContainerHighest(), scheme.onSurface(), 0.10f * h3), alpha));
        ctx.drawCenteredText("Reset", cx + b3W * 0.5f, cy, 8.6f, ColorUtil.scaleAlpha(scheme.onSurface(), alpha), true);
        toolbarButtons.add(new ToolbarButton(cx, py, b3W, pillH, () -> {
            HudDragManager.getInstance().resetAll();
            PulseConfig.getInstance().save();
        }));
    }

    private boolean onAllowMouseClick(Screen screen, MouseButtonEvent event) {
        if (PanicManager.isPanicked() || event.button() != InputConstants.MOUSE_BUTTON_LEFT) {
            return true;
        }
        float mx = toLogicalX(event.x());
        float my = toLogicalY(event.y());

        for (int i = toolbarButtons.size() - 1; i >= 0; i--) {
            ToolbarButton btn = toolbarButtons.get(i);
            if (btn.contains(mx, my)) {
                btn.onClick().run();
                playUiClick();
                return false;
            }
        }

        if (event.y() >= screen.height - 16.0) {
            return true;
        }

        HudDragManager.Bounds b = HudDragManager.getInstance().findTopmostAt(mx, my);
        if (b != null) {
            InterfaceModule ui = ModuleManager.getInstance().getInterfaceModule();
            profileClick = "watermark".equals(b.id()) && ui != null && ui.isProfileAt(mx, my);
            profileDownX = mx;
            profileDownY = my;
            draggingHudId = b.id();
            draggingHudOffsetX = mx - b.x();
            draggingHudOffsetY = my - b.y();
            activeGuideX = Float.NaN;
            activeGuideY = Float.NaN;
            playUiClick();
            return false;
        }
        return true;
    }

    private boolean onAllowMouseDrag(Screen screen, MouseButtonEvent event, double dx, double dy) {
        if (PanicManager.isPanicked() || draggingHudId == null) {
            return true;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.getWindow() == null) {
            return false;
        }
        float mx = toLogicalX(event.x());
        float my = toLogicalY(event.y());
        if (profileClick && Math.hypot(mx - profileDownX, my - profileDownY) < 3) return false;
        profileClick = false;
        HudDragManager drag = HudDragManager.getInstance();
        HudDragManager.Bounds b = drag.getRenderedBounds().stream()
                .filter(r -> r.id().equals(draggingHudId))
                .findFirst().orElse(null);
        if (b != null) {
            float screenW = mc.getWindow().getWidth() / (2.0f * lastDpiScale);
            float screenH = mc.getWindow().getHeight() / (2.0f * lastDpiScale);
            InterfaceModule ui = ModuleManager.getInstance().getInterfaceModule();
            boolean snapGrid = ui != null && ui.isSnapGrid();
            float gridStep = ui != null ? ui.getGridSize() : 8.0f;

            HudDragManager.SnapResult snapped = HudDragManager.snapPosition(
                    draggingHudId,
                    mx - draggingHudOffsetX,
                    my - draggingHudOffsetY,
                    b.w(), b.h(),
                    screenW, screenH,
                    drag.getRenderedBounds(),
                    snapGrid, gridStep
            );
            activeGuideX = snapped.guideX();
            activeGuideY = snapped.guideY();
            drag.setPositionFromPixels(draggingHudId, snapped.x(), snapped.y(), b.w(), b.h(), screenW, screenH);
        }
        return false;
    }

    private boolean onAllowMouseRelease(Screen screen, MouseButtonEvent event) {
        if (PanicManager.isPanicked()) {
            resetDragState(false);
            return true;
        }
        if (draggingHudId != null) {
            boolean open = profileClick && event.button() == InputConstants.MOUSE_BUTTON_LEFT
                    && Math.hypot(toLogicalX(event.x()) - profileDownX, toLogicalY(event.y()) - profileDownY) < 3;
            resetDragState(!open);
            if (open) Minecraft.getInstance().gui.setScreen(PulseClickGuiScreen.profile(screen));
            return false;
        }
        return true;
    }

    private float updateToolbarHover(String key, boolean hovered) {
        SpringAnimation anim = toolbarHoverAnims.computeIfAbsent(key,
                _ -> new SpringAnimation(0.0f, SpringAnimation.EFFECTS_FAST));
        anim.setTarget(hovered ? 1.0f : 0.0f);
        return Mth.clamp(anim.update(frameDt), 0.0f, 1.0f);
    }

    public void resetOnPanic() {
        resetDragState(false);
        toolbarButtons.clear();
        widgetHoverAnims.clear();
        toolbarHoverAnims.clear();
    }

    private void resetDragState(boolean saveIfDragging) {
        boolean wasDragging = draggingHudId != null;
        draggingHudId = null;
        profileClick = false;
        activeGuideX = Float.NaN;
        activeGuideY = Float.NaN;
        if (saveIfDragging && wasDragging) {
            PulseConfig.getInstance().save();
        }
    }

    private float toLogicalX(double mcX) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.getWindow() == null) {
            return (float) mcX;
        }
        float guiScale = Math.max(1.0f, mc.getWindow().getGuiScale());
        return (float) (mcX / ((2.0f * lastDpiScale) / guiScale));
    }

    private float toLogicalY(double mcY) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.getWindow() == null) {
            return (float) mcY;
        }
        float guiScale = Math.max(1.0f, mc.getWindow().getGuiScale());
        return (float) (mcY / ((2.0f * lastDpiScale) / guiScale));
    }

    private static void playUiClick() {
        ClientSoundModule cs = ModuleManager.getInstance().getClientSound();
        if (cs != null) {
            cs.playUiClick();
        }
    }
}
