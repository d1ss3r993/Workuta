package dev.workutadlc.render;

import dev.workutadlc.theme.M3ColorScheme;
import dev.workutadlc.theme.M3ThemePreset;
import net.minecraft.resources.Identifier;

/**
 * Renders 23 distinct Material You vector emblems — one bespoke icon per theme preset + Custom Prism —
 * plus the volumetric 3D WorkutaDLC client avatar badge.
 */
public final class ThemeEmblemRenderer {
    public static void drawW(PulseDrawContext ctx, M3ColorScheme scheme,
                                float cx, float cy, float width, float alpha) {
        ctx.drawTexture(CLIENT_AVATAR_TEXTURE,cx-width/2,cy-width/2,width,width,alpha);
    }

    public static final Identifier CLIENT_AVATAR_TEXTURE =
            Identifier.fromNamespaceAndPath("workutadlc", "textures/gui/client_avatar.png");

    private ThemeEmblemRenderer() {
    }

    public static void drawClientAvatarBadge(
            PulseDrawContext ctx,
            M3ColorScheme scheme,
            float x, float y, float size, float radius, float alpha
    ) {
        if (alpha <= 0.01f || size <= 0.0f) {
            return;
        }
        float cx = x + size * 0.5f;
        float cy = y + size * 0.5f;
        if (size >= 16.0f) {
            ctx.drawGlowOrb(cx, cy, size * 0.72f, ColorUtil.scaleAlpha(scheme.primary(), 0.24f * alpha), 0.75f);
        }
        ctx.fillRoundedRect(x, y, size, size, radius, ColorUtil.scaleAlpha(0xFF0E0916, alpha));
        ctx.drawTexture(CLIENT_AVATAR_TEXTURE, x, y, size, size, alpha);
        ctx.strokeRoundedRect(x, y, size, size, radius, Math.max(0.6f, size * 0.032f),
                ColorUtil.scaleAlpha(scheme.primary(), 0.62f * alpha));
    }

    public static void drawEmblemBadge(
            PulseDrawContext ctx,
            M3ThemePreset.Emblem emblem,
            M3ColorScheme scheme,
            float x, float y, float size, float radius, float alpha
    ) {
        ctx.fillRoundedRect(x, y, size, size, radius, ColorUtil.scaleAlpha(scheme.primaryContainer(), alpha));
        ctx.strokeRoundedRect(x, y, size, size, radius, 0.8f, ColorUtil.scaleAlpha(scheme.primary(), 0.48f * alpha));
        drawEmblem(ctx, emblem, scheme, x + size * 0.5f, y + size * 0.5f, size * 0.58f, alpha);
    }

    public static void drawEmblem(
            PulseDrawContext ctx,
            M3ThemePreset.Emblem emblem,
            M3ColorScheme scheme,
            float cx, float cy, float size, float alpha
    ) {
        M3ThemePreset.Emblem e = emblem != null ? emblem : M3ThemePreset.Emblem.FLAME;
        float r = size * 0.5f;
        float t = Math.max(1.0f, size * 0.13f);
        int pri = ColorUtil.scaleAlpha(scheme.primary(), alpha);
        int ter = ColorUtil.scaleAlpha(scheme.tertiary(), alpha);
        int sec = ColorUtil.scaleAlpha(scheme.secondary(), alpha);
        int hi = ColorUtil.scaleAlpha(scheme.onPrimaryContainer(), alpha);

        switch (e) {
            case FLAME -> {
                ctx.fillCircle(cx, cy + r * 0.22f, r * 0.54f, pri);
                ctx.drawLine(cx - r * 0.36f, cy + r * 0.15f, cx, cy - r * 0.85f, t * 1.4f, pri);
                ctx.drawLine(cx + r * 0.36f, cy + r * 0.15f, cx, cy - r * 0.85f, t * 1.4f, pri);
                ctx.fillCircle(cx + r * 0.08f, cy + r * 0.24f, r * 0.26f, ter);
                ctx.fillCircle(cx, cy + r * 0.30f, r * 0.13f, hi);
            }
            case CROWN -> {
                ctx.fillPill(cx - r * 0.68f, cy + r * 0.32f, size * 0.68f, r * 0.30f, pri);
                ctx.drawLine(cx - r * 0.62f, cy + r * 0.34f, cx - r * 0.72f, cy - r * 0.34f, t, pri);
                ctx.drawLine(cx - r * 0.72f, cy - r * 0.34f, cx - r * 0.28f, cy + r * 0.06f, t, pri);
                ctx.drawLine(cx - r * 0.28f, cy + r * 0.06f, cx, cy - r * 0.58f, t, pri);
                ctx.drawLine(cx, cy - r * 0.58f, cx + r * 0.28f, cy + r * 0.06f, t, pri);
                ctx.drawLine(cx + r * 0.28f, cy + r * 0.06f, cx + r * 0.72f, cy - r * 0.34f, t, pri);
                ctx.drawLine(cx + r * 0.72f, cy - r * 0.34f, cx + r * 0.62f, cy + r * 0.34f, t, pri);
                ctx.fillCircle(cx, cy - r * 0.62f, r * 0.16f, ter);
            }
            case CLOUD -> {
                ctx.fillCircle(cx - r * 0.34f, cy + r * 0.10f, r * 0.36f, pri);
                ctx.fillCircle(cx + r * 0.32f, cy + r * 0.14f, r * 0.32f, pri);
                ctx.fillCircle(cx, cy - r * 0.14f, r * 0.44f, pri);
                ctx.fillPill(cx - r * 0.68f, cy + r * 0.08f, size * 0.68f, r * 0.38f, pri);
                ctx.fillCircle(cx + r * 0.26f, cy - r * 0.32f, r * 0.16f, ter);
            }
            case SAKURA -> {
                for (int i = 0; i < 5; i++) {
                    double ang = i * (Math.PI * 2.0 / 5.0) - Math.PI * 0.5;
                    float px = cx + (float) Math.cos(ang) * r * 0.48f;
                    float py = cy + (float) Math.sin(ang) * r * 0.48f;
                    ctx.fillCircle(px, py, r * 0.30f, (i % 2 == 0) ? pri : ter);
                }
                ctx.fillCircle(cx, cy, r * 0.22f, hi);
            }
            case BERRY -> {
                ctx.fillCircle(cx - r * 0.26f, cy + r * 0.18f, r * 0.36f, pri);
                ctx.fillCircle(cx + r * 0.26f, cy + r * 0.18f, r * 0.36f, pri);
                ctx.fillCircle(cx, cy - r * 0.12f, r * 0.34f, pri);
                ctx.drawLine(cx, cy - r * 0.32f, cx - r * 0.28f, cy - r * 0.72f, t, ter);
                ctx.drawLine(cx, cy - r * 0.32f, cx + r * 0.30f, cy - r * 0.66f, t, ter);
            }
            case RUBY -> {
                float[] vx = {cx, cx + r * 0.70f, cx + r * 0.42f, cx - r * 0.42f, cx - r * 0.70f};
                float[] vy = {cy + r * 0.74f, cy - r * 0.14f, cy - r * 0.64f, cy - r * 0.64f, cy - r * 0.14f};
                for (int i = 0; i < 5; i++) {
                    int next = (i + 1) % 5;
                    ctx.drawLine(vx[i], vy[i], vx[next], vy[next], t, pri);
                }
                ctx.drawLine(vx[4], vy[4], vx[1], vy[1], t * 0.85f, ter);
                ctx.fillCircle(cx, cy - r * 0.04f, r * 0.18f, ter);
            }
            case CORAL -> {
                ctx.drawLine(cx, cy + r * 0.72f, cx, cy - r * 0.56f, t * 1.1f, pri);
                ctx.drawLine(cx, cy + r * 0.18f, cx - r * 0.55f, cy - r * 0.38f, t, pri);
                ctx.drawLine(cx, cy - r * 0.08f, cx + r * 0.55f, cy - r * 0.48f, t, ter);
                ctx.fillCircle(cx, cy - r * 0.60f, r * 0.16f, ter);
                ctx.fillCircle(cx - r * 0.56f, cy - r * 0.40f, r * 0.14f, pri);
                ctx.fillCircle(cx + r * 0.56f, cy - r * 0.50f, r * 0.14f, ter);
            }
            case CITRUS -> {
                ctx.strokeCircle(cx, cy, r * 0.76f, t * 1.05f, pri);
                for (int i = 0; i < 6; i++) {
                    double ang = i * (Math.PI / 3.0);
                    ctx.drawLine(cx, cy, cx + (float) Math.cos(ang) * r * 0.64f,
                            cy + (float) Math.sin(ang) * r * 0.64f, t * 0.75f, ter);
                }
                ctx.fillCircle(cx, cy, r * 0.18f, hi);
            }
            case SUNSET -> {
                ctx.strokeRingArc(cx, cy + r * 0.16f, r * 0.64f, -90.0f, 90.0f, r * 0.64f, ter);
                ctx.fillPill(cx - r * 0.84f, cy + r * 0.16f, size * 0.84f, t * 0.95f, pri);
                ctx.fillPill(cx - r * 0.56f, cy + r * 0.46f, size * 0.56f, t * 0.90f, pri);
                ctx.fillPill(cx - r * 0.30f, cy + r * 0.72f, size * 0.30f, t * 0.80f, sec);
            }
            case HONEYCOMB -> {
                drawHex(ctx, cx - r * 0.32f, cy - r * 0.18f, r * 0.42f, t, pri);
                drawHex(ctx, cx + r * 0.32f, cy - r * 0.18f, r * 0.42f, t, ter);
                drawHex(ctx, cx, cy + r * 0.34f, r * 0.42f, t, pri);
            }
            case BOLT -> {
                ctx.drawLine(cx + r * 0.24f, cy - r * 0.76f, cx - r * 0.36f, cy + r * 0.04f, t * 1.15f, pri);
                ctx.drawLine(cx - r * 0.36f, cy + r * 0.04f, cx + r * 0.18f, cy + r * 0.04f, t * 1.15f, pri);
                ctx.drawLine(cx + r * 0.18f, cy + r * 0.04f, cx - r * 0.24f, cy + r * 0.76f, t * 1.15f, ter);
            }
            case LEAF -> {
                ctx.strokeRingArc(cx, cy, r * 0.72f, -45.0f, 110.0f, t * 1.1f, pri);
                ctx.strokeRingArc(cx, cy, r * 0.72f, 135.0f, 110.0f, t * 1.1f, ter);
                ctx.drawLine(cx - r * 0.46f, cy + r * 0.46f, cx + r * 0.46f, cy - r * 0.46f, t, pri);
                ctx.drawLine(cx, cy, cx - r * 0.24f, cy - r * 0.20f, t * 0.8f, ter);
            }
            case CRYSTAL -> {
                ctx.drawLine(cx, cy - r * 0.80f, cx + r * 0.56f, cy, t, pri);
                ctx.drawLine(cx + r * 0.56f, cy, cx, cy + r * 0.80f, t, ter);
                ctx.drawLine(cx, cy + r * 0.80f, cx - r * 0.56f, cy, t, pri);
                ctx.drawLine(cx - r * 0.56f, cy, cx, cy - r * 0.80f, t, ter);
                ctx.drawLine(cx, cy - r * 0.80f, cx, cy + r * 0.80f, t * 0.75f, hi);
            }
            case SNOWFLAKE -> {
                for (int i = 0; i < 3; i++) {
                    double ang = i * (Math.PI / 3.0);
                    float dx = (float) Math.cos(ang) * r * 0.78f;
                    float dy = (float) Math.sin(ang) * r * 0.78f;
                    ctx.drawLine(cx - dx, cy - dy, cx + dx, cy + dy, t * 0.9f, (i == 0) ? ter : pri);
                }
                ctx.fillCircle(cx, cy, r * 0.18f, hi);
            }
            case WAVE -> {
                drawSineWave(ctx, cx - r * 0.78f, cy - r * 0.22f, size * 0.78f, r * 0.24f, t, pri);
                drawSineWave(ctx, cx - r * 0.78f, cy + r * 0.28f, size * 0.78f, r * 0.24f, t, ter);
            }
            case ATOM -> {
                ctx.fillCircle(cx, cy, r * 0.20f, ter);
                ctx.strokeRingArc(cx, cy, r * 0.74f, -30.0f, 125.0f, t * 0.9f, pri);
                ctx.strokeRingArc(cx, cy, r * 0.74f, 150.0f, 125.0f, t * 0.9f, sec);
                ctx.fillCircle(cx + r * 0.58f, cy - r * 0.38f, r * 0.13f, hi);
            }
            case WING -> {
                ctx.drawLine(cx - r * 0.70f, cy + r * 0.42f, cx + r * 0.72f, cy - r * 0.54f, t * 1.15f, pri);
                ctx.drawLine(cx - r * 0.36f, cy + r * 0.56f, cx + r * 0.62f, cy - r * 0.12f, t, ter);
                ctx.drawLine(cx - r * 0.04f, cy + r * 0.68f, cx + r * 0.48f, cy + r * 0.30f, t * 0.9f, sec);
            }
            case PIXEL -> {
                float cell = size * 0.26f;
                float gap = cell * 0.25f;
                float off = cell * 0.5f + gap * 0.5f;
                ctx.fillRoundedRect(cx - off - cell * 0.5f, cy - off - cell * 0.5f, cell, cell, 1.5f, pri);
                ctx.fillRoundedRect(cx + off - cell * 0.5f, cy - off - cell * 0.5f, cell, cell, 1.5f, ter);
                ctx.fillRoundedRect(cx - off - cell * 0.5f, cy + off - cell * 0.5f, cell, cell, 1.5f, sec);
                ctx.fillRoundedRect(cx + off - cell * 0.5f, cy + off - cell * 0.5f, cell, cell, 1.5f, pri);
            }
            case CRESCENT -> {
                ctx.strokeRingArc(cx, cy, r * 0.74f, 145.0f, 118.0f, r * 0.42f, pri);
                ctx.fillCircle(cx + r * 0.42f, cy - r * 0.36f, r * 0.15f, ter);
                ctx.fillCircle(cx + r * 0.18f, cy + r * 0.18f, r * 0.09f, hi);
            }
            case COFFEE -> {
                ctx.fillRoundedRect(cx - r * 0.52f, cy - r * 0.18f, size * 0.52f, r * 0.78f,
                        1.5f, 1.5f, r * 0.42f, r * 0.42f, pri);
                ctx.strokeRingArc(cx + r * 0.48f, cy + r * 0.14f, r * 0.30f, 0.0f, 95.0f, t * 0.85f, pri);
                ctx.drawLine(cx - r * 0.18f, cy - r * 0.36f, cx - r * 0.10f, cy - r * 0.72f, t * 0.75f, ter);
                ctx.drawLine(cx + r * 0.16f, cy - r * 0.36f, cx + r * 0.24f, cy - r * 0.72f, t * 0.75f, ter);
            }
            case SHIELD -> {
                ctx.drawLine(cx - r * 0.58f, cy - r * 0.62f, cx + r * 0.58f, cy - r * 0.62f, t, pri);
                ctx.drawLine(cx - r * 0.58f, cy - r * 0.62f, cx - r * 0.54f, cy + r * 0.08f, t, pri);
                ctx.drawLine(cx + r * 0.58f, cy - r * 0.62f, cx + r * 0.54f, cy + r * 0.08f, t, pri);
                ctx.drawLine(cx - r * 0.54f, cy + r * 0.08f, cx, cy + r * 0.76f, t, ter);
                ctx.drawLine(cx + r * 0.54f, cy + r * 0.08f, cx, cy + r * 0.76f, t, ter);
                ctx.fillCircle(cx, cy - r * 0.12f, r * 0.18f, ter);
            }
            case CONTRAST -> {
                ctx.strokeCircle(cx, cy, r * 0.74f, t, pri);
                ctx.strokeRingArc(cx, cy, r * 0.66f, 0.0f, 90.0f, r * 0.66f, pri);
            }
            case CUSTOM_PRISM -> {
                ctx.drawLine(cx, cy - r * 0.78f, cx + r * 0.74f, cy + r * 0.60f, t, pri);
                ctx.drawLine(cx + r * 0.74f, cy + r * 0.60f, cx - r * 0.74f, cy + r * 0.60f, t, sec);
                ctx.drawLine(cx - r * 0.74f, cy + r * 0.60f, cx, cy - r * 0.78f, t, ter);
                ctx.fillCircle(cx, cy + r * 0.12f, r * 0.22f, hi);
            }
            case DROPLET -> {
                ctx.fillCircle(cx, cy + r * 0.24f, r * 0.52f, pri);
                ctx.drawLine(cx - r * 0.44f, cy + r * 0.14f, cx, cy - r * 0.80f, t * 1.25f, pri);
                ctx.drawLine(cx + r * 0.44f, cy + r * 0.14f, cx, cy - r * 0.80f, t * 1.25f, sec);
                ctx.fillCircle(cx - r * 0.14f, cy + r * 0.20f, r * 0.16f, hi);
            }
        }
    }

    private static void drawHex(PulseDrawContext ctx, float cx, float cy, float r, float thick, int col) {
        for (int i = 0; i < 6; i++) {
            double a0 = i * (Math.PI / 3.0);
            double a1 = (i + 1) * (Math.PI / 3.0);
            ctx.drawLine(
                    cx + (float) Math.cos(a0) * r, cy + (float) Math.sin(a0) * r,
                    cx + (float) Math.cos(a1) * r, cy + (float) Math.sin(a1) * r,
                    thick * 0.8f, col
            );
        }
    }

    private static void drawSineWave(PulseDrawContext ctx, float x, float cy, float w, float amp, float thick, int col) {
        int segs = 8;
        float prevX = x;
        float prevY = cy;
        for (int i = 1; i <= segs; i++) {
            float t = i / (float) segs;
            float nx = x + w * t;
            float ny = cy + (float) Math.sin(t * Math.PI * 2.0) * amp;
            ctx.drawLine(prevX, prevY, nx, ny, thick, col);
            prevX = nx;
            prevY = ny;
        }
    }
}
