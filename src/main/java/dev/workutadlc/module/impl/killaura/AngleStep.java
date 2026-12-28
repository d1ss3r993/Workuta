package dev.workutadlc.module.impl.killaura;

import net.minecraft.util.Mth;

@FunctionalInterface
public interface AngleStep {
    AngleStep DEFAULT =
            (amount, targetAngle, maxStep) -> {
                float wrapDegrees = Mth.wrapDegrees(targetAngle - amount);
                if (wrapDegrees > maxStep) {
                    return amount + maxStep;
                }

                return wrapDegrees < -maxStep ? amount - maxStep : targetAngle;
            };

    float step(float amount, float targetAngle, float maxStep);

    static float quantize(float velocity, float error, float step, float limit) {
        if (!Float.isFinite(step) || step <= 0) step = .001f;
        // Rounding to a whole mouse step must not exceed the angular limit.
        int maxSteps = (int)Math.floor(limit/step + 1e-5f);
        int units = Math.round(velocity/step);
        if (units == 0 && Math.abs(error) > step*.5f) units = error > 0 ? 1 : -1;
        return Math.clamp(units, -maxSteps, maxSteps) * step;
    }
}
