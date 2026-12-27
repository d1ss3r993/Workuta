package dev.workutadlc.module.impl;

import com.mojang.blaze3d.platform.InputConstants;
import dev.workutadlc.bind.Bind;
import dev.workutadlc.bind.BindMode;
import dev.workutadlc.module.Category;
import dev.workutadlc.module.Module;
import dev.workutadlc.module.PanicManager;
import dev.workutadlc.module.setting.BooleanSetting;
import dev.workutadlc.module.setting.NumberSetting;
import dev.workutadlc.render.VisualStealth;
import dev.workutadlc.render.anim.SpringAnimation;
import net.minecraft.client.Minecraft;
import net.minecraft.client.DeltaTracker;
import dev.workutadlc.render.PulseDrawContext;

/**
 * Player module: smooth spring-animated optical camera zoom (default HOLD on C).
 */
public final class ZoomModule extends Module {
    private final NumberSetting zoomFactor = addSetting(new NumberSetting(
            "Zoom Factor", "Camera magnification multiplier", 1.5, 8.0, 0.25, 3.5, "x"
    ));
    private final NumberSetting smoothness = addSetting(new NumberSetting(
            "Smoothness", "Spring transition smoothness", 0.2, 1.0, 0.05, 0.75, ""
    ));
    private final BooleanSetting smoothCamera = addSetting(new BooleanSetting(
            "Smooth Camera", "Enable cinematic camera damping while zoomed", true
    ));

    private final BooleanSetting cinema = addSetting(new BooleanSetting(
            "Cinema Frame", "Frame zoom shots at 2.39:1 with smooth lens movement", false
    ));

    private final SpringAnimation factorAnim = new SpringAnimation(1.0f, SpringAnimation.SPATIAL_DEFAULT);
    private boolean savedSmoothCamera;
    private boolean appliedSmoothCamera;
    private long lastFrameNanos;
    private float lastSmoothness = Float.NaN;

    public ZoomModule() {
        super("zoom", "Zoom", "Smooth spring-animated camera magnification",
                Category.PLAYER, Bind.ofKey(InputConstants.KEY_C, BindMode.HOLD), false);
    }

    @Override
    protected void onEnable() {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.options != null && smoothCamera.get()) {
            savedSmoothCamera = mc.options.smoothCamera;
            mc.options.smoothCamera = true;
            appliedSmoothCamera = true;
        }
    }

    @Override
    protected void onDisable() {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.options != null && appliedSmoothCamera) {
            mc.options.smoothCamera = savedSmoothCamera;
            appliedSmoothCamera = false;
        }
        if (PanicManager.isPanicked()) {
            factorAnim.snapTo(1.0f);
        }
    }

    @Override
    public void onHudRender(PulseDrawContext ctx, DeltaTracker deltaTracker, float dt) {
        if (!cinema.get() || VisualStealth.isWorldVisualSuppressed() || Minecraft.getInstance().gui.screen()!=null) return;
        float w=ctx.getLogicalWidth(), h=ctx.getLogicalHeight();
        float t=Math.clamp(getToggleAnim().getValue(),0f,1f);
        float band=Math.max(0,(h-w/2.39f)/2)*t*t*(3-2*t);
        if (band<.5f) return;
        ctx.fillRect(0,0,w,band,0xff000000);
        ctx.fillRect(0,h-band,w,band,0xff000000);
    }

    public float applyZoomToFov(float baseFov) {
        if (VisualStealth.isWorldVisualSuppressed()) {
            return baseFov;
        }
        Minecraft mc = Minecraft.getInstance();
        if (isEnabled() && mc != null && mc.options != null) {
            boolean wantSmooth = smoothCamera.get();
            if (wantSmooth && !appliedSmoothCamera) {
                savedSmoothCamera = mc.options.smoothCamera;
                mc.options.smoothCamera = true;
                appliedSmoothCamera = true;
            } else if (!wantSmooth && appliedSmoothCamera) {
                mc.options.smoothCamera = savedSmoothCamera;
                appliedSmoothCamera = false;
            }
        }
        long now = System.nanoTime();
        float dt = lastFrameNanos == 0L ? 0.016f : Math.min(0.05f, (now - lastFrameNanos) / 1_000_000_000.0f);
        lastFrameNanos = now;

        float curSmooth = cinema.get() ? 1.0f : smoothness.getFloat();
        if (Float.compare(curSmooth, lastSmoothness) != 0) {
            lastSmoothness = curSmooth;
            float stiffness = 1200.0f - curSmooth * 820.0f;
            factorAnim.setSpec(new SpringAnimation.SpringSpec(Math.max(220.0f, stiffness), 0.92f));
        }
        factorAnim.setTarget(isEnabled() ? zoomFactor.getFloat() : 1.0f);

        float current = Math.max(1.0f, factorAnim.update(dt));
        if (current <= 1.005f) {
            return baseFov;
        }
        return cinema.get() ? (float)Math.toDegrees(2*Math.atan(Math.tan(Math.toRadians(baseFov)*.5)/current))
                : baseFov/current;
    }
}
