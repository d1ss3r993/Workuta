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
import net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents;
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

    private final SpringAnimation toolsReveal = new SpringAnimation(0, SpringAnimation.EFFECTS_DEFAULT);
    private final SpringAnimation guides = new SpringAnimation(0, SpringAnimation.EFFECTS_FAST);
    private final SpringAnimation grid = new SpringAnimation(0, SpringAnimation.EFFECTS_DEFAULT);
    private final Map<String, SpringAnimation> toolbarSelection = new HashMap<>();
    private final HudContextMenu menu = new HudContextMenu();
    private boolean toolsOpen;
    private long resetDeadline;
    private boolean registered;
    private long lastFrameNanos;
    private final PulseDrawContext.Buffers drawBuffers = new PulseDrawContext.Buffers();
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
        menu.close();
        resetDragState(false);
        toolbarButtons.clear();
        toolsOpen = false;
        toolsReveal.snapTo(0);
        guides.snapTo(0);
        grid.snapTo(0);
        toolbarHoverAnims.clear();
        widgetHoverAnims.clear();
        toolbarSelection.clear();
        resetDeadline = 0;
        HudDragManager.getInstance().clearRenderedBounds();
        openAnim.snapTo(0.0f);
        openAnim.setTarget(1.0f);
        lastFrameNanos = 0L;

        ScreenEvents.beforeExtract(screen).register(this::onBeforeExtract);
        ScreenEvents.afterExtract(screen).register(this::onAfterExtract);
        ScreenMouseEvents.allowMouseClick(screen).register(this::onAllowMouseClick);
        ScreenMouseEvents.allowMouseDrag(screen).register(this::onAllowMouseDrag);
        ScreenMouseEvents.allowMouseRelease(screen).register(this::onAllowMouseRelease);
        ScreenKeyboardEvents.allowKeyPress(screen).register((scr,event) -> {
            if (menu.open() && event.key() == InputConstants.KEY_ESCAPE) {
                menu.close();
                return false;
            }
            return true;
        });
        ScreenMouseEvents.allowMouseScroll(screen).register((scr, mx, my, dx, dy) -> {
            if (menu.open()) {
                menu.scroll(dy);
                return false;
            }
            InterfaceModule ui = ModuleManager.getInstance().getInterfaceModule();
            return PanicManager.isPanicked() || VisualStealth.isHudSuppressed() || ui == null
                    || !ui.scrollJournal(toLogicalX(mx), toLogicalY(my), dy);
        });
        ScreenEvents.remove(screen).register(s -> {
            menu.close();
            resetDragState(true);
            var ui = ModuleManager.getInstance().getInterfaceModule();
            if (ui != null) ui.closeJournal();
        });
    }

    private void onBeforeExtract(Screen screen, GuiGraphicsExtractor extractor, int mouseX, int mouseY, float tickDelta) {
        if (PanicManager.isPanicked() || VisualStealth.isHudSuppressed()) {
            return;
        }
        long now = System.nanoTime();
        frameDt = lastFrameNanos == 0L ? 0.016f : Math.min(0.05f, (now - lastFrameNanos) / 1_000_000_000.0f);
        lastFrameNanos = now;

        M3ThemeManager theme = M3ThemeManager.getInstance();
        frameDt = theme.animationDelta(frameDt);
        theme.update(frameDt);
        M3ColorScheme scheme = theme.getScheme();

        lastDpiScale = theme.getEffectiveDpiScale();
        frameAlpha = Mth.clamp(openAnim.update(frameDt), 0.0f, 1.0f);
        if (frameAlpha <= 0.02f) {
            return;
        }

        PulseDrawContext ctx = new PulseDrawContext(extractor, lastDpiScale, drawBuffers);
        float lw = ctx.getLogicalWidth();
        float lh = ctx.getLogicalHeight();
        InterfaceModule ui = ModuleManager.getInstance().getInterfaceModule();
        boolean locked = ui != null && ui.isHudLocked();
        boolean dragging = !locked && draggingHudId != null;
        float gridStep = Math.max(4.0f, ui != null ? ui.getGridSize() : 8.0f);
        guides.setTarget(dragging ? 1 : 0);
        grid.setTarget(!locked && ui != null && ui.isSnapGrid() && (dragging || toolsOpen) ? 1 : 0);
        float dragAlpha = guides.update(frameDt), gridAlpha = grid.update(frameDt);
        float axes = Math.max(dragAlpha,locked ? 0 : toolsReveal.getValue()*.57f);
        if (Math.max(axes,gridAlpha) <= .005f) return;
        ctx.beginSdfBatch();
        if (dragAlpha>.01f) ctx.fillRect(0,0,lw,lh,ColorUtil.scaleAlpha(scheme.scrim(),.10f*dragAlpha*frameAlpha));
        if (gridAlpha>.01f) {
            int minorLine = ColorUtil.scaleAlpha(scheme.outlineVariant(), (.13f+.11f*dragAlpha)*gridAlpha*frameAlpha);
            int majorLine = ColorUtil.scaleAlpha(scheme.outline(), (.2f+.12f*dragAlpha)*gridAlpha*frameAlpha);
            int stepIdx = 0;
            for (float gx = gridStep; gx < lw; gx += gridStep, stepIdx++) {
                ctx.fillRect(gx, 0.0f, 0.5f, lh, (stepIdx % 4 == 3) ? majorLine : minorLine);
            }
            stepIdx = 0;
            for (float gy = gridStep; gy < lh; gy += gridStep, stepIdx++) {
                ctx.fillRect(0.0f, gy, lw, 0.5f, (stepIdx % 4 == 3) ? majorLine : minorLine);
            }
        }

        int axisCol = ColorUtil.scaleAlpha(scheme.primary(), .28f * axes * frameAlpha);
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
        PulseDrawContext ctx = new PulseDrawContext(extractor, lastDpiScale, drawBuffers);
        float lw = ctx.getLogicalWidth();
        float lh = ctx.getLogicalHeight();
        float mx = toLogicalX(mouseX);
        float my = toLogicalY(mouseY);

        HudDragManager drag = HudDragManager.getInstance();
        drag.clearRenderedBounds();

        InterfaceModule ui = ModuleManager.getInstance().getInterfaceModule();
        if (ui != null && ui.isEnabled()) {
            ui.renderHudElements(ctx, null, frameDt, !ui.isHudLocked());
        }
        FuntimeHelperModule ft = ModuleManager.getInstance().getFuntimeHelper();
        if (ft != null && ft.isEnabled()) {
            ft.renderHudPills(ctx, frameDt, ui == null || !ui.isHudLocked());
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

        boolean locked = ui != null && ui.isHudLocked();
        HudDragManager.Bounds hoveredBounds = draggingHudId != null || menu.open() ? null : drag.findTopmostAt(mx, my);
        for (HudDragManager.Bounds b : drag.getRenderedBounds()) {
            if (locked) break;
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
                String tag = PulseLocalization.optionLabel(b.label()) + " • " + Math.round(b.x()) + ", " + Math.round(b.y());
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

        if (ui != null && ui.isEnabled()) {
            if (draggingHudId == null) renderToolbar(ctx, scheme, ui, mx, my, frameDt);
            ui.drawIslandJournal(ctx, scheme, mx, my, frameDt, frameAlpha);
            menu.draw(ctx,scheme,mx,my,frameDt);
        }
    }

    static float toolbarY(float right, float height, java.util.Collection<HudDragManager.Bounds> widgets) {
        float first = Math.max(6, height - 45);
        float y = first;
        // Walk up the right edge until the control has room above the hotbar/armor.
        for (int i = 0; i <= widgets.size(); i++) {
            float next = y;
            for (var b : widgets) {
                if (b.x() + b.w() + 4 > right-43 && b.x() < right+4 && y+24 > b.y() && y < b.y()+b.h()+4) {
                    next = Math.min(next, b.y()-25);
                }
            }
            if (next == y) return y;
            if (next < 6) return first;
            y = next;
        }
        return first;
    }

    private void renderToolbar(PulseDrawContext ctx, M3ColorScheme s, InterfaceModule ui, float mx, float my, float dt) {
        float right = ctx.getLogicalWidth()-7;
        float y = toolbarY(right,ctx.getLogicalHeight(),HudDragManager.getInstance().getRenderedBounds());
        boolean locked = ui.isHudLocked();
        tool(ctx,s,"hud",toolsOpen ? "HUD  ×" : "HUD",right-43,y,43,mx,my,frameAlpha,toolsOpen,true,()->{
            toolsOpen = !toolsOpen;
            resetDeadline = 0;
        });
        toolsReveal.setTarget(toolsOpen ? 1 : 0);
        float t = toolsReveal.update(dt);
        if (t < .01f) return;
        float a = frameAlpha*t;
        float w = Math.min(215, right-7);
        float x = right-w;
        float top = y >= 82 ? y-76 + (1-t)*8 : y+24 - (1-t)*8;
        var drag = HudDragManager.getInstance();
        ctx.drawElevationShadow(x,top,w,72,10,2,ColorUtil.scaleAlpha(s.shadow(),a));
        ctx.fillRoundedRect(x,top,w,72,10,ColorUtil.scaleAlpha(s.surfaceContainerLow(),.98f*a));
        ctx.strokeRoundedRect(x,top,w,72,10,.75f,ColorUtil.scaleAlpha(s.outlineVariant(),a));
        if (toolsOpen) toolbarButtons.add(new ToolbarButton(x,top,w,72,()->{}));
        float col = (w-20)/3;
        float left = x+6;
        float row = top+6;
        tool(ctx,s,"lock",locked ? PulseLocalization.ui("Открепить","Unlock") : PulseLocalization.ui("Закрепить","Lock"),
                left,row,col,mx,my,a,locked,true,ui::toggleHudLock);
        tool(ctx,s,"grid",PulseLocalization.ui("Сетка","Grid"),left+col+4,row,col,mx,my,a,
                ui.isSnapGrid(),!locked,ui::toggleSnapGrid);
        tool(ctx,s,"step",Math.round(ui.getGridSize())+" dp",left+2*col+8,row,col,mx,my,a,
                false,!locked && ui.isSnapGrid(),ui::cycleGridSize);
        row+=23;
        tool(ctx,s,"undo",PulseLocalization.ui("Отменить","Undo"),left,row,col,mx,my,a,
                false,!locked && drag.canUndo(),drag::undo);
        tool(ctx,s,"redo",PulseLocalization.ui("Повторить","Redo"),left+col+4,row,col,mx,my,a,
                false,!locked && drag.canRedo(),drag::redo);
        boolean confirm = System.currentTimeMillis() < resetDeadline;
        tool(ctx,s,"reset",confirm ? PulseLocalization.ui("Точно?","Confirm?") : PulseLocalization.ui("Сброс","Reset"),
                left+2*col+8,row,col,mx,my,a,confirm,!locked,()->{
                    if (System.currentTimeMillis() < resetDeadline) {
                        drag.restoreDefault(null);
                        resetDeadline = 0;
                    } else resetDeadline = System.currentTimeMillis()+2500;
                });
        String hint = locked ? PulseLocalization.ui("Положение элементов закреплено", "Widget positions are locked")
                : PulseLocalization.ui("Shift • без привязки    ПКМ • настройки и добавление", "Shift • free move    RMB • settings and widgets");
        ctx.drawCenteredText(ctx.truncateText(hint,w-10,8,false), x+w/2, top+61, 8,
                ColorUtil.scaleAlpha(s.onSurfaceVariant(),a),false);
    }

    private void tool(PulseDrawContext ctx, M3ColorScheme s, String key, String label,
                      float x, float y, float w, float mx, float my, float a, boolean active,
                      boolean enabled, Runnable action) {
        float hover = updateToolbarHover(key, enabled && mx>=x && mx<x+w && my>=y && my<y+20);
        SpringAnimation selection = toolbarSelection.computeIfAbsent(key,
                _ -> new SpringAnimation(active ? 1 : 0,SpringAnimation.EFFECTS_FAST));
        selection.setTarget(active ? 1 : 0);
        float t = selection.update(frameDt);
        int ink = ColorUtil.lerp(s.onSurface(),s.onPrimary(),t);
        int base = ColorUtil.lerp(s.surfaceContainerHighest(),s.primary(),t);
        ctx.fillRoundedRect(x,y-hover,w,20,6,ColorUtil.scaleAlpha(ColorUtil.stateLayer(base,ink,.1f*hover),a));
        ctx.drawCenteredText(ctx.truncateText(label,w-5,8.6f,true),x+w/2,y+10-hover,8.6f,
                ColorUtil.scaleAlpha(ink,enabled ? a : .38f*a),true);
        if (enabled && a > .12f && (toolsOpen || key.equals("hud"))) {
            toolbarButtons.add(new ToolbarButton(x,y,w,20,()->{
                if (!key.equals("reset")) resetDeadline = 0;
                action.run();
            }));
        }
    }

    private boolean onAllowMouseClick(Screen screen, MouseButtonEvent event) {
        if (PanicManager.isPanicked() || VisualStealth.isHudSuppressed()) return true;
        float mx = toLogicalX(event.x());
        float my = toLogicalY(event.y());
        InterfaceModule hud = ModuleManager.getInstance().getInterfaceModule();
        boolean right = event.button() == InputConstants.MOUSE_BUTTON_RIGHT;
        boolean hotbar = right && hud != null && hud.usesCustomHotbar() && event.y() >= screen.height-22
                && Math.abs(event.x()-screen.width/2.0) <= 91;
        if (!hotbar && event.y() >= screen.height-16) {
            menu.close();
            return true;
        }
        if (menu.open()) {
            if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
                menu.click(mx,my);
                playUiClick();
                return false;
            }
            if (menu.contains(mx,my)) { menu.close(); return false; }
            menu.close();
        }
        if (right && hud != null && hud.isEnabled()) {
            for (var control : toolbarButtons) if (control.contains(mx,my)) return false;
            var widget = HudDragManager.getInstance().findTopmostAt(mx,my);
            String id = widget == null ? "" : widget.id();
            if (hud.isIslandAt(mx,my)) id = "island";
            else if (widget == null && hotbar) id = "hotbar";
            resetDragState(true);
            toolsOpen = false;
            hud.closeJournal();
            menu.show(hud,id,mx,my);
            playUiClick();
            return false;
        }
        if (hud != null && hud.clickIsland(mx, my, event.button())) return false;
        if (event.button() != InputConstants.MOUSE_BUTTON_LEFT) return true;

        for (int i = toolbarButtons.size() - 1; i >= 0; i--) {
            ToolbarButton btn = toolbarButtons.get(i);
            if (btn.contains(mx, my)) {
                btn.onClick().run();
                playUiClick();
                return false;
            }
        }

        if (toolsOpen) {
            toolsOpen = false;
            resetDeadline = 0;
        }
        HudDragManager.Bounds b = HudDragManager.getInstance().findTopmostAt(mx, my);
        if (hud != null && hud.isHudLocked()) {
            if (b != null && b.id().equals("watermark") && hud.isEnabled() && hud.isProfileAt(mx,my)) {
                Minecraft.getInstance().gui.setScreen(PulseClickGuiScreen.profile(screen));
                return false;
            }
            return true;
        }
        if (b != null) {
            InterfaceModule ui = ModuleManager.getInstance().getInterfaceModule();
            profileClick = "watermark".equals(b.id()) && ui != null && ui.isProfileAt(mx, my);
            profileDownX = mx;
            profileDownY = my;
            HudDragManager.getInstance().beginEdit();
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

            if ((event.modifiers() & InputConstants.MOD_SHIFT) != 0) {
                activeGuideX = activeGuideY = Float.NaN;
                drag.setPositionFromPixels(draggingHudId, mx-draggingHudOffsetX, my-draggingHudOffsetY,
                        b.w(),b.h(),screenW,screenH);
                return false;
            }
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
            menu.close();
        resetDragState(false);
            return true;
        }
        if (draggingHudId != null && event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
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
        menu.close();
        resetDragState(false);
        toolbarButtons.clear();
        widgetHoverAnims.clear();
        toolbarHoverAnims.clear();
        toolbarSelection.clear();
    }

    private void resetDragState(boolean saveIfDragging) {
        boolean wasDragging = draggingHudId != null;
        if (wasDragging) HudDragManager.getInstance().finishEdit();
        draggingHudId = null;
        profileClick = false;
        activeGuideX = Float.NaN;
        activeGuideY = Float.NaN;
        if (saveIfDragging && wasDragging) {
            PulseConfig.getInstance().markDirty();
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
