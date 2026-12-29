package dev.workutadlc.module.impl;

import dev.workutadlc.bind.Bind;
import dev.workutadlc.module.Category;
import dev.workutadlc.module.Module;
import dev.workutadlc.module.setting.BooleanSetting;
import dev.workutadlc.module.setting.ModeSetting;
import dev.workutadlc.module.setting.NumberSetting;
import dev.workutadlc.render.ColorUtil;
import dev.workutadlc.render.PulseDrawContext;
import dev.workutadlc.render.anim.SpringAnimation;
import dev.workutadlc.theme.M3ColorScheme;
import dev.workutadlc.theme.M3ThemeManager;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

import java.util.List;

/**
 * Render module (Expensive / Nursultan style): dynamic Material You SDF crosshair with cooldown arc & hitmarker.
 */
public final class CrosshairModule extends Module {
    private final ModeSetting style = addSetting(new ModeSetting(
            "Style", "Crosshair geometry style", List.of("Cross", "Ring", "Dot"), "Cross"
    ));
    private final NumberSetting size = addSetting(new NumberSetting(
            "Size", "Arm length or ring radius", 3.0, 12.0, 0.5, 5.5, "dp"
    ));
    private final NumberSetting gap = addSetting(new NumberSetting(
            "Gap", "Inner gap around center", 1.0, 8.0, 0.5, 3.0, "dp"
    ));
    private final NumberSetting thickness = addSetting(new NumberSetting(
            "Thickness", "Stroke thickness", 1.0, 3.5, 0.25, 1.6, "dp"
    ));
    private final BooleanSetting cooldownRing = addSetting(new BooleanSetting(
            "Cooldown Ring", "Show circular attack cooldown progress arc", true
    ));
    private final BooleanSetting hitmarker = addSetting(new BooleanSetting(
            "Hitmarker", "Flash diagonal Material You hitmarker on attack", true
    ));
    private final BooleanSetting dynamicSpread = addSetting(new BooleanSetting(
            "Dynamic Spread", "Expand crosshair slightly while moving or sprinting", true
    ));

    private long lastHitMs = 0L;
    private final SpringAnimation spreadSpring = new SpringAnimation(0.0f, SpringAnimation.SPATIAL_FAST);

    public CrosshairModule() {
        super("crosshair", "Crosshair", "Material You SDF crosshair with attack cooldown ring & hitmarker",
                Category.RENDER, Bind.NONE, false);
    }

    public void onAttack(Player attacker, Entity target) {
        if (!isEnabled() || !hitmarker.get() || target == null) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.player == attacker) {
            lastHitMs = System.currentTimeMillis();
        }
    }

    @Override
    public void onHudRender(PulseDrawContext ctx, DeltaTracker deltaTracker, float dt) {
        if (!isEnabled()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.gui.screen() != null || InspectModule.coversCrosshair()) {
            return;
        }

        float anim = Mth.clamp(getToggleAnim().getValue(), 0.0f, 1.0f);
        if (anim <= 0.02f) {
            return;
        }

        M3ColorScheme scheme = M3ThemeManager.getInstance().getScheme();
        float cx = ctx.getLogicalWidth() * 0.5f;
        float cy = ctx.getLogicalHeight() * 0.5f;
        float sz = size.getFloat();
        float t = thickness.getFloat();

        double moveSpeed = Math.hypot(mc.player.getDeltaMovement().x, mc.player.getDeltaMovement().z);
        float extraGap = dynamicSpread.get()
                ? (float) Mth.clamp(moveSpeed * 14.0 + (mc.player.onGround() ? 0.0 : 2.2), 0.0, 5.5)
                : 0.0f;
        spreadSpring.setTarget(extraGap);
        float g = gap.getFloat() + spreadSpring.update(dt);

        int mainCol = ColorUtil.scaleAlpha(scheme.onSurface(), 0.96f * anim);
        int outlineCol = ColorUtil.scaleAlpha(scheme.surfaceContainerLowest(), 0.65f * anim);

        switch (style.get()) {
            case "Ring" -> {
                float r = sz + g * 0.45f;
                ctx.strokeCircle(cx, cy, r, t + 1.4f, outlineCol);
                ctx.strokeCircle(cx, cy, r, t, ColorUtil.scaleAlpha(scheme.primary(), 0.95f * anim));
                ctx.fillCircle(cx, cy, Math.max(1.1f, t * 0.65f), mainCol);
            }
            case "Dot" -> {
                float r = Math.max(1.8f, sz * 0.45f);
                ctx.fillCircle(cx, cy, r + 1.1f, outlineCol);
                ctx.fillCircle(cx, cy, r, ColorUtil.scaleAlpha(scheme.primary(), 0.96f * anim));
            }
            default -> {
                // Outline + 4 SDF pill arms
                drawArm(ctx, cx - g - sz, cy - t * 0.5f, sz, t, outlineCol, mainCol);
                drawArm(ctx, cx + g, cy - t * 0.5f, sz, t, outlineCol, mainCol);
                drawArm(ctx, cx - t * 0.5f, cy - g - sz, t, sz, outlineCol, mainCol);
                drawArm(ctx, cx - t * 0.5f, cy + g, t, sz, outlineCol, mainCol);
                ctx.fillCircle(cx, cy, Math.max(1.0f, t * 0.55f), ColorUtil.scaleAlpha(scheme.primary(), anim));
            }
        }

        if (cooldownRing.get()) {
            float strength = mc.player.getAttackStrengthScale(0.0f);
            if (strength < 0.995f) {
                float ringR = (style.is("Ring") ? sz + g * 0.45f + 4.0f : g + sz + 3.5f);
                ctx.strokeCircle(cx, cy, ringR, 1.8f, ColorUtil.scaleAlpha(scheme.surfaceContainerHighest(), 0.55f * anim));
                float halfSweep = Math.max(2.0f, strength * 180.0f);
                float midAng = -90.0f + halfSweep;
                int cdCol = strength > 0.78f ? scheme.tertiary() : scheme.primary();
                ctx.strokeRingArc(cx, cy, ringR, midAng, halfSweep, 1.9f, ColorUtil.scaleAlpha(cdCol, 0.92f * anim));
            }
        }

        if (hitmarker.get()) {
            long age = System.currentTimeMillis() - lastHitMs;
            if (age >= 0L && age < 210L) {
                float hmAlpha = (1.0f - age / 210.0f) * anim;
                float hmIn = 3.2f + (age / 210.0f) * 2.5f;
                float hmOut = hmIn + 4.5f;
                int hmCol = ColorUtil.scaleAlpha(scheme.error(), 0.95f * hmAlpha);
                ctx.drawLine(cx - hmOut, cy - hmOut, cx - hmIn, cy - hmIn, 1.7f, hmCol);
                ctx.drawLine(cx + hmOut, cy - hmOut, cx + hmIn, cy - hmIn, 1.7f, hmCol);
                ctx.drawLine(cx - hmOut, cy + hmOut, cx - hmIn, cy + hmIn, 1.7f, hmCol);
                ctx.drawLine(cx + hmOut, cy + hmOut, cx + hmIn, cy + hmIn, 1.7f, hmCol);
            }
        }
    }

    private static void drawArm(PulseDrawContext ctx, float x, float y, float w, float h, int bg, int fg) {
        ctx.fillPill(x - 0.8f, y - 0.8f, w + 1.6f, h + 1.6f, bg);
        ctx.fillPill(x, y, w, h, fg);
    }
}
