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
}
