package dev.workutadlc.gui;

import dev.workutadlc.render.ColorUtil;
import dev.workutadlc.render.PulseDrawContext;
import dev.workutadlc.render.ThemeEmblemRenderer;
import dev.workutadlc.theme.M3ColorScheme;
import dev.workutadlc.theme.M3ThemeManager;

record MenuFrame(float x, float y, float w, float h, float rail) {
    // Fit at Minecraft's GUI size first, then shrink the whole window around its center.
    record Transform(float cx, float cy, float scale, float slideY, float offsetX, float offsetY) {
        private static final float SCALE = .75f;

        Transform(float cx, float cy, float scale, float slideY) {
            this(cx, cy, scale, slideY, 0.0f, 0.0f);
        }

        static Transform centered(float width, float height, float animation, float slide) {
            return new Transform(width / 2, height / 2, SCALE * animation, SCALE * slide, 0.0f, 0.0f);
        }

        static Transform centered(float width, float height, float animation, float slide, float offsetX, float offsetY) {
            return new Transform(width / 2, height / 2, SCALE * animation, SCALE * slide, offsetX, offsetY);
        }

        void push(PulseDrawContext ctx) {
            ctx.pushTransform();
            ctx.translate(offsetX, slideY + offsetY);
            ctx.scaleAround(cx, cy, scale, scale);
        }

        float localX(double x) { return (float) (cx + (x - cx - offsetX) / scale); }
        float localY(double y) { return (float) (cy + (y - cy - slideY - offsetY) / scale); }
    }

    static MenuFrame fit(float width, float height) {
        float w = Math.min(720, width - 6);
        float h = Math.min(452, height - 8);
        return new MenuFrame((width - w) / 2, (height - h) / 2, w, h, Math.min(153, w * 0.29f));
    }

    record WithSettings(MenuFrame menu, float panelWidth, float scale, float progress) {
        float panelX() { return menu.x + menu.w + 10 * progress; }
        float visibleWidth() { return panelWidth * progress; }
        float slidingX() { return panelX() + visibleWidth() - panelWidth; }
    }

    static WithSettings withSettings(float width, float height, float progress) {
        MenuFrame base = fit(width, height);
        // Keep the normal scale until the narrowest usable menu and panel no longer fit.
        float minMenu = 314, minPanel = 236, gap = 10, margins = 16;
        float available = Math.max(width / Transform.SCALE, minMenu + minPanel + gap + margins);
        float space = available - margins;
        float panel = Math.clamp(space - minMenu - gap, minPanel, 286f);
        float fullMain = Math.min(base.w, space - panel - gap);
        float main = base.w + (fullMain - base.w) * progress;
        // Keep the midpoint of the visible pair fixed, including the opening gap.
        float span = main + (panel + gap) * progress;
        float left = (width - span) / 2;
        float scale = Math.min(Transform.SCALE, width / (span + margins));
        return new WithSettings(new MenuFrame(left, base.y, main, base.h, Math.min(153, main * .29f)),
                panel, scale, progress);
    }

    float contentX() { return x + rail + 9; }
    float contentWidth() { return w - rail - 18; }
    float profileY() { return y + 51; }
    static int moduleColumns(float contentWidth) {
        return contentWidth >= 345 ? 2 : 1;
    }

    static float columnWidth(float width, int columns) {
        return (width - 9 * (columns - 1)) / columns;
    }

    void draw(PulseDrawContext ctx, M3ColorScheme s, float alpha) {
        float opacity = alpha * M3ThemeManager.getInstance().getEffectiveMenuSurfaceAlpha();
        ctx.drawElevationShadow(x, y, w, h, 17, 3, ColorUtil.scaleAlpha(s.shadow(), alpha));
        ctx.drawPanel(x, y, w, h, 17, s.surface(), opacity);
        ctx.fillRoundedRect(x, y, rail, h, 17, 0, 0, 17, ColorUtil.scaleAlpha(s.surfaceContainerLow(),
                M3ThemeManager.getInstance().isLiquidGlass() ? .14f * alpha : opacity));
        ctx.strokePanel(x, y, w, h, 17, 0.7f, ColorUtil.scaleAlpha(s.outlineVariant(), alpha * 0.6f));
        ThemeEmblemRenderer.drawW(ctx, s, x + rail / 2, y + 27, 39, alpha);
        int rule = ColorUtil.scaleAlpha(s.outlineVariant(), alpha * 0.72f);
        ctx.fillRect(x + 9, y + 54, rail - 18, 0.7f, rule);
        ctx.fillRect(x + rail + 9, y + 54, w - rail - 18, 0.7f, rule);
        ctx.fillRect(x + 9, y + h - (h >= 280 ? 55 : 40), rail - 18, 0.7f, rule);
    }

    static void label(PulseDrawContext ctx, String text, float x, float centerY, float size, int color) {
        ctx.drawText(text, x, centerY - ctx.lineHeight(size) / 2, size, color);
    }

    static void box(PulseDrawContext ctx, M3ColorScheme s, float x, float y, float w, float h, float alpha) {
        ctx.fillRoundedRect(x, y, w, h, 8, ColorUtil.scaleAlpha(s.surfaceContainerLow(), (M3ThemeManager.getInstance().isLiquidGlass() ? .15f : .44f) * alpha));
        ctx.strokePanel(x, y, w, h, 8, 0.7f, ColorUtil.scaleAlpha(s.outlineVariant(), 0.52f * alpha));
    }
}
