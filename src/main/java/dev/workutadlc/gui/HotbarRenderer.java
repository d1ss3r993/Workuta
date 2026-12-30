package dev.workutadlc.gui;

import dev.workutadlc.render.ColorUtil;
import dev.workutadlc.render.PulseDrawContext;
import dev.workutadlc.render.anim.SpringAnimation;
import dev.workutadlc.theme.M3ThemeManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;

/** Style vanilla frames and player hearts. The game retains items, counts, cooldowns and the attack indicator. */
public final class HotbarRenderer {
    private static final PulseDrawContext.Buffers BUFFERS = new PulseDrawContext.Buffers();
    private static final SpringAnimation SLOT = new SpringAnimation(0, SpringAnimation.EFFECTS_FAST);
    private static long lastFrame;

    private static final PulseDrawContext.Buffers VITALS = new PulseDrawContext.Buffers();

    private HotbarRenderer() {}

    public static PulseDrawContext beginVitals(GuiGraphicsExtractor graphics) {
        float dpi = Minecraft.getInstance().getWindow().getGuiScale() * .5f;
        var ctx = new PulseDrawContext(graphics, dpi, VITALS);
        ctx.beginSdfBatch();
        ctx.beginMeshBatch();
        return ctx;
    }

    // Vanilla determines row placement, regeneration bounce, damage flash and absorption.
    public static boolean drawVital(PulseDrawContext ctx, Identifier sprite, int x, int y) {
        String path = sprite.getPath();
        if (!sprite.getNamespace().equals("minecraft")) return false;
        if (path.startsWith("hud/food_")) {
            boolean empty = path.startsWith("hud/food_empty");
            int color = empty ? 0xEE46384F : path.endsWith("_hunger") ? 0xFFB8C96C : 0xFFFFCA82;
            float cx = x+4.5f, cy = y+4.5f;
            float r = empty ? 4 : 3.35f;
            int low = ColorUtil.lerp(color, 0xFF32192B, .24f);
            if (path.startsWith("hud/food_half")) {
                ctx.fillTriangle(cx,cy-r,color, cx+r,cy,color, cx,cy+r,low);
            } else {
                ctx.fillQuad(cx,cy-r,color, cx+r,cy,color, cx,cy+r,low, cx-r,cy,color);
            }
            return true;
        }
        if (!path.startsWith("hud/heart/")) return false;
        boolean blink = path.endsWith("_blinking");
        boolean container = path.startsWith("hud/heart/container");
        int color = path.contains("absorbing") ? 0xFFFFD464
                : path.contains("poisoned") ? 0xFF9CDD57
                : path.contains("withered") ? 0xFF696079
                : path.contains("frozen") ? 0xFF7BDEFF : 0xFFFF7899;
        if (blink) color = ColorUtil.lerp(color, 0xFFFFFFFF, .65f);
        if (container) {
            ctx.drawHeart(x+4.5f, y+4.5f, 7.4f, 1, blink ? 0xFFA18CAA : 0xFF45384F, 0xDD171222, 0);
        } else {
            ctx.drawHeart(x+4.5f, y+4.5f, 7.4f, path.contains("half") ? .5f : 1,
                    color, 0, path.contains("hardcore") ? 0xC034122B : 0xAAFFFFFF);
        }
        return true;
    }

    public static boolean replace(GuiGraphicsExtractor graphics, Identifier sprite, int x, int y) {
        if (!sprite.getNamespace().equals("minecraft")) return false;
        String frame = sprite.getPath();
        boolean bar = frame.equals("hud/hotbar"), left = frame.equals("hud/hotbar_offhand_left");
        boolean selected = frame.equals("hud/hotbar_selection");
        if (!bar && !selected && !left && !frame.equals("hud/hotbar_offhand_right")) return false;

        // One logical unit here is exactly one vanilla GUI unit, independent of the ClickGUI scale.
        float dpi = Minecraft.getInstance().getWindow().getGuiScale() * .5f;
        var c = new PulseDrawContext(graphics, dpi, BUFFERS);
        var theme = M3ThemeManager.getInstance();
        var scheme = theme.getScheme();
        var hud=dev.workutadlc.module.ModuleManager.getInstance().getInterfaceModule();
        boolean prism=hud!=null && hud.prism();
        int accent = prism?scheme.onSurface():scheme.primary();
        c.beginSdfBatch();
        if (selected) {
            long now = System.nanoTime();
            float dt = (now - lastFrame) * 1e-9f;
            lastFrame = now;
            int origin = graphics.guiWidth()/2 - 90;
            float slot = (x + 2 - origin) / 20f;
            if (dt > .25f) SLOT.snapTo(slot);
            SLOT.setTarget(slot);
            float sx = origin + SLOT.update(Math.min(dt, .05f))*20 + .5f;
            c.fillRoundedRect(sx, y+2, 19, 20, 4, ColorUtil.scaleAlpha(accent, .30f));
            c.strokeRoundedRect(sx, y+2, 19, 20, 4, 1, accent);
        } else {
            float bx = bar || left ? x : x + 7;
            float by = bar ? y : y + 1;
            float w = bar ? 182 : 22;
            int base = ColorUtil.lerp(scheme.surfaceContainerLowest(), accent, .09f);
            c.fillRoundedRect(bx, by, w, 22, 5, ColorUtil.scaleAlpha(base, theme.getEffectiveHudAlpha()));
            c.strokeRoundedRect(bx, by, w, 22, 5, .6f, ColorUtil.scaleAlpha(scheme.onSurface(), .23f));
            if (prism) {
                c.fillRoundedRectGradientV(bx,by,w,22,5,0x24f0f3ff,0x060b1025);
                c.fillPill(bx+5,by-.4f,w-10,.95f,0xcceef3ff);
            } else Frost.edge(c, bx, by, w, 5, theme.getEffectiveHudAlpha());
            for (int i=0; i<(bar ? 9 : 1); i++) {
                c.fillRoundedRect(bx+2+i*20, by+2, 18, 18, 3, ColorUtil.scaleAlpha(scheme.onSurface(), .075f));
            }
        }
        c.endSdfBatch();
        return true;
    }
}
