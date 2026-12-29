package dev.workutadlc.gui;

import dev.workutadlc.render.ThemeEmblemRenderer;
import dev.workutadlc.render.ColorUtil;
import dev.workutadlc.render.GlowBatchRenderState;
import dev.workutadlc.render.PulseDrawContext;
import dev.workutadlc.theme.M3ColorScheme;
import dev.workutadlc.theme.M3ThemePreset;

/** Paint used only by the in-game settings window. */
final class ClickGuiStyle {
    private ClickGuiStyle() {}

    static int panel(M3ColorScheme s, float opacity) {
        // Compensate for a dark world behind the glass without overriding the opacity slider.
        if (!s.equals(M3ThemePreset.VIOLET_EXPRESSIVE.getScheme(true))) return s.surface();
        return ColorUtil.lerp(0xFF14121D, 0xFF201D2D, 1 - opacity);
    }

    static int rail(M3ColorScheme s) {
        return ColorUtil.lerp(s.surfaceContainerLowest(), s.surfaceContainerLow(), .35f);
    }

    static int selection(M3ColorScheme s) {
        return ColorUtil.lerp(s.surfaceContainerHigh(), s.surfaceContainerLow(), .12f);
    }

    static int sectionEdge(M3ColorScheme s, float alpha) {
        return ColorUtil.scaleAlpha(s.outlineVariant(), .19f * alpha);
    }

    static int glow(M3ColorScheme s, float alpha) {
        return ColorUtil.scaleAlpha(ColorUtil.lerp(s.primary(), s.surface(), .12f), alpha);
    }

    static void drawFrame(PulseDrawContext ctx, MenuFrame f, M3ColorScheme s, float opacity, float alpha) {
        float x = f.x(), y = f.y(), w = f.w(), h = f.h(), rail = f.rail();
        if (dev.workutadlc.theme.M3ThemeManager.getInstance().isLiquidGlass()) {
            f.draw(ctx, s, alpha);
            return;
        }
        ctx.drawElevationShadow(x, y, w, h, 17, 3, ColorUtil.scaleAlpha(s.shadow(), alpha));
        // Elongated, overlapping falloffs follow just the top and left edges.
        ctx.beginGlowBatch();
        ctx.drawGlowSprite(x + .70f * w, y - 2, w * .35f, 19, glow(s, alpha * .46f),
                GlowBatchRenderState.MODE_ORB, 3.7f);
        ctx.drawGlowSprite(x + 6, y + 7, 110, 72, glow(s, alpha * .49f),
                GlowBatchRenderState.MODE_ORB, 3.5f);
        ctx.drawGlowSprite(x - 1, y + .19f * h, 19, h * .39f, glow(s, alpha * .34f),
                GlowBatchRenderState.MODE_ORB, 3.8f);
        ctx.endGlowBatch();

        ctx.fillRoundedRect(x, y, w, h, 17, ColorUtil.scaleAlpha(panel(s, opacity), opacity * alpha));
        ctx.fillRoundedRect(x, y, rail, h, 17, 0, 0, 17, ColorUtil.scaleAlpha(rail(s), opacity * alpha));
        // The inside tint remains visible with nearly opaque themes.
        ctx.drawGlowSprite(x + 4, y + 54, 61, 143, glow(s, .092f * alpha), GlowBatchRenderState.MODE_ORB, 3.4f);
        ctx.drawGlowSprite(x + .70f * w, y, w * .32f, 38, glow(s, .048f * alpha), GlowBatchRenderState.MODE_ORB, 3);
        int rule = ColorUtil.scaleAlpha(s.outlineVariant(), .51f * alpha);
        ctx.fillRect(x + 9, y + 54, rail - 18, .65f, rule);
        ctx.fillRect(x + rail + 9, y + 54, w - rail - 18, .65f, rule);
        ctx.fillRect(x + 9, y + h - (h >= 280 ? 55 : 40), rail - 18, .65f, rule);
        ThemeEmblemRenderer.drawW(ctx, s, x + rail / 2, y + 27, 39, alpha);
    }

    static void eye(PulseDrawContext ctx, float x, float y, int color) {
        for (int sign = -1; sign <= 1; sign += 2) {
            ctx.drawLine(x - 7, y, x - 4, y + sign * 3.3f, 1.25f, color);
            ctx.drawLine(x - 4, y + sign * 3.3f, x, y + sign * 4.5f, 1.25f, color);
            ctx.drawLine(x, y + sign * 4.5f, x + 4, y + sign * 3.3f, 1.25f, color);
            ctx.drawLine(x + 4, y + sign * 3.3f, x + 7, y, 1.25f, color);
        }
        ctx.strokeCircle(x, y, 2.6f, 1.1f, color);
    }

    private static final int PROFILE_CHROME = 39 + 32;
    private static final int PROFILE_ROW = 30;

    static float profileHeight(int rows) {
        return PROFILE_CHROME + PROFILE_ROW * Math.max(1, rows);
    }

    static int visibleProfiles(float available, int count) {
        int capacity = Math.min(6, (int)((available - PROFILE_CHROME) / PROFILE_ROW));
        return Math.max(0, Math.min(count, capacity));
    }

    static int profileStart(int selected, int rows, int count) {
        return Math.max(0, Math.min(selected, count - rows));
    }
}
