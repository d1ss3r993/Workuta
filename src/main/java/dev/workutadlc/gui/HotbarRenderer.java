package dev.workutadlc.gui;

import dev.workutadlc.render.ColorUtil;
import dev.workutadlc.render.PulseDrawContext;
import dev.workutadlc.render.anim.SpringAnimation;
import dev.workutadlc.theme.M3ThemeManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;

/** Paint only the vanilla frames. The game retains items, counts, cooldowns and the attack indicator. */
public final class HotbarRenderer {
    private static final PulseDrawContext.Buffers BUFFERS = new PulseDrawContext.Buffers();
    private static final SpringAnimation SLOT = new SpringAnimation(0, SpringAnimation.EFFECTS_FAST);
    private static long lastFrame;

    private HotbarRenderer() {}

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
        int accent = scheme.primary();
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
            c.fillPill(sx+5, y+21, 9, 1.3f, accent);
        } else {
            float bx = bar || left ? x : x + 7;
            float by = bar ? y : y + 1;
            float w = bar ? 182 : 22;
            int base = ColorUtil.lerp(scheme.surfaceContainerLowest(), accent, .09f);
            c.fillRoundedRect(bx, by, w, 22, 5, ColorUtil.scaleAlpha(base, theme.getEffectiveHudAlpha()));
            c.strokeRoundedRect(bx, by, w, 22, 5, .6f, ColorUtil.scaleAlpha(scheme.onSurface(), .23f));
            for (int i=0; i<(bar ? 9 : 1); i++) {
                c.fillRoundedRect(bx+2+i*20, by+2, 18, 18, 3, ColorUtil.scaleAlpha(scheme.onSurface(), .075f));
            }
        }
        c.endSdfBatch();
        return true;
    }
}
