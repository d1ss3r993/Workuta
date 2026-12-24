package dev.workutadlc.module.impl;

import dev.workutadlc.bind.Bind;
import dev.workutadlc.module.Category;
import dev.workutadlc.module.Module;
import dev.workutadlc.module.ModuleTier;
import dev.workutadlc.module.setting.BooleanSetting;
import dev.workutadlc.module.setting.NumberSetting;
import net.minecraft.util.Mth;

/**
 * Player module: accelerates block breaking progress and eliminates post-break swing cooldown.
 */
public final class FastBreakModule extends Module {
    private final NumberSetting speed = addSetting(new NumberSetting(
            "Speed", "Block mining speed multiplier", 1.0, 3.0, 0.1, 1.35, "x"
    ));
    private final BooleanSetting noDelay = addSetting(new BooleanSetting(
            "No Delay", "Remove 5-tick cooldown after breaking a block", true
    ));
    private final NumberSetting instantThreshold = addSetting(new NumberSetting(
            "Instant Threshold", "Progress fraction at which block break completes immediately", 0.50, 1.0, 0.05, 0.75, ""
    ));

    public FastBreakModule() {
        super("fast_break", "FastBreak", "Mines blocks faster and removes the delay between consecutive breaks",
                Category.PLAYER, Bind.NONE, false, ModuleTier.RAGE);
    }

    public static float computeNextDestroyProgress(float currentProgress, float speedMul, float instantThreshold) {
        if (currentProgress <= 0.0f) {
            return 0.0f;
        }
        float mul = Mth.clamp(speedMul, 1.0f, 3.0f);
        float extra = Math.max(0.0f, (mul - 1.0f) * 0.035f);
        float next = currentProgress + extra;
        float thresh = Mth.clamp(instantThreshold, 0.50f, 1.0f);
        return next >= thresh ? 1.0f : Math.min(1.0f, next);
    }

    public static int computeDestroyDelay(int vanillaDelay, boolean noDelay) {
        return noDelay ? 0 : Math.max(0, vanillaDelay);
    }

    public float modifyDestroyProgress(float currentProgress) {
        if (!isEnabled()) {
            return currentProgress;
        }
        return computeNextDestroyProgress(currentProgress, speed.getFloat(), instantThreshold.getFloat());
    }

    public int modifyDestroyDelay(int vanillaDelay) {
        if (!isEnabled()) {
            return vanillaDelay;
        }
        return computeDestroyDelay(vanillaDelay, noDelay.get());
    }
}
