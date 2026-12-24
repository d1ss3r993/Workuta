package dev.workutadlc.module.impl;

import dev.workutadlc.bind.Bind;
import dev.workutadlc.module.Category;
import dev.workutadlc.module.Module;
import dev.workutadlc.module.ModuleTier;
import dev.workutadlc.module.setting.BooleanSetting;
import dev.workutadlc.module.setting.NumberSetting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;

/**
 * Port of QuickClient Timer: direct tick multiplier with optional smart movement decay.
 */
public final class TimerModule extends Module {
    public static final float SMART_MAX = 100.0f;
    public static final float SMART_THRESHOLD = 10.0f;

    private final NumberSetting speed = addSetting(new NumberSetting(
            "Speed", "Client game tick speed multiplier", 1.0, 5.0, 0.1, 1.8, "x"
    ));
    private final BooleanSetting smart = addSetting(new BooleanSetting(
            "Smart", "Only speed up the timer while actively moving; decay when standing still", true
    ));
    private final NumberSetting decaySpeed = addSetting(new NumberSetting(
            "Decay Speed", "How fast smart activity decays while standing still", 0.5, 3.0, 0.1, 1.0, "x"
    ), smart::get);

    private float smartActivity;
    private double lastX, lastY, lastZ;
    private float lastYaw, lastPitch;
    private boolean hasLast;

    public TimerModule() {
        super("timer", "Timer", "Modifies the client tick timer speed multiplier",
                Category.MISC, Bind.NONE, false, ModuleTier.RAGE);
    }

    public NumberSetting getSpeedSetting() {
        return speed;
    }

    public BooleanSetting getSmartSetting() {
        return smart;
    }

    public NumberSetting getDecaySpeedSetting() {
        return decaySpeed;
    }

    /** Legacy helper retained for older callers/tests. */
    public static float resolveTickMultiplier(
            boolean enabled,
            double speed,
            boolean movingOnly,
            boolean moving,
            boolean smartCap
    ) {
        if (!enabled || (movingOnly && !moving)) {
            return 1.0f;
        }
        double clamped = Mth.clamp(speed, 0.1, smartCap ? 2.0 : 3.5);
        return (float) clamped;
    }

    public static float updateSmartActivity(
            float activity, boolean moved, boolean enabled, double speed, double decaySpeed
    ) {
        if (moved) {
            activity += 2.0f;
        } else if (enabled) {
            activity -= (float) (speed * 2.0 * decaySpeed);
        }
        return Mth.clamp(activity, 0.0f, SMART_MAX);
    }

    public static float resolveSmartMultiplier(
            boolean enabled, boolean smart, double speed, float smartActivity
    ) {
        if (!enabled) {
            return 1.0f;
        }
        double clamped = Mth.clamp(speed, 1.0, 5.0);
        if (!smart) {
            return (float) clamped;
        }
        return smartActivity > SMART_THRESHOLD ? (float) clamped : 1.0f;
    }

    @Override
    protected void onDisable() {
        smartActivity = 0.0f;
        hasLast = false;
    }

    @Override
    public void onTick(Minecraft mc) {
        LocalPlayer player = mc != null ? mc.player : null;
        if (player == null) {
            hasLast = false;
            return;
        }
        boolean moved = !hasLast
                || player.getX() != lastX || player.getY() != lastY || player.getZ() != lastZ
                || player.getYRot() != lastYaw || player.getXRot() != lastPitch;
        if (!moved && player.input != null && player.input.getMoveVector().lengthSquared() > 0.0001f) {
            moved = true;
        }
        lastX = player.getX();
        lastY = player.getY();
        lastZ = player.getZ();
        lastYaw = player.getYRot();
        lastPitch = player.getXRot();
        hasLast = true;
        boolean active = isEnabled();
        smartActivity = updateSmartActivity(smartActivity, moved, active, speed.get(), decaySpeed.get());
    }

    public float getSmartActivity() {
        return smartActivity;
    }

    public float getEffectiveMultiplier() {
        return resolveSmartMultiplier(isEnabled(), smart.get(), speed.get(), smartActivity);
    }
}
