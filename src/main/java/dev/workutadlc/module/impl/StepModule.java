package dev.workutadlc.module.impl;

import dev.workutadlc.bind.Bind;
import dev.workutadlc.module.Category;
import dev.workutadlc.module.Module;
import dev.workutadlc.module.ModuleTier;
import dev.workutadlc.module.setting.BooleanSetting;
import dev.workutadlc.module.setting.NumberSetting;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;

/**
 * Movement module (Rage): increases automatic step-up height over blocks without jumping.
 */
public final class StepModule extends Module {
    private final NumberSetting height = addSetting(new NumberSetting(
            "Height", "Maximum block step-up height", 1.0, 2.5, 0.5, 1.0, "m"
    ));
    private final BooleanSetting onlyOnGround = addSetting(new BooleanSetting(
            "Only On Ground", "Only apply increased step height while grounded", true
    ));
    private final BooleanSetting pauseOnSneak = addSetting(new BooleanSetting(
            "Pause On Sneak", "Revert to vanilla step height while sneaking", true
    ));

    public StepModule() {
        super("step", "Step", "Allows stepping up full blocks without jumping",
                Category.MOVEMENT, Bind.NONE, false, ModuleTier.RAGE);
    }

    public static float resolveStepHeight(
            boolean enabled,
            boolean onGround,
            boolean requireGround,
            boolean sneaking,
            boolean pauseSneak,
            float targetHeight,
            float vanillaStep
    ) {
        if (!enabled) {
            return vanillaStep;
        }
        if (requireGround && !onGround) {
            return vanillaStep;
        }
        if (pauseSneak && sneaking) {
            return vanillaStep;
        }
        return Math.max(vanillaStep, Mth.clamp(targetHeight, 0.6f, 2.5f));
    }

    public float getStepHeight(LocalPlayer player, float vanillaStep) {
        if (player == null) {
            return vanillaStep;
        }
        return resolveStepHeight(
                isEnabled(),
                player.onGround(),
                onlyOnGround.get(),
                player.isShiftKeyDown(),
                pauseOnSneak.get(),
                height.getFloat(),
                vanillaStep
        );
    }
}
