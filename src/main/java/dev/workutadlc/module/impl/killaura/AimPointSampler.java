package dev.workutadlc.module.impl.killaura;

import net.minecraft.util.Mth;

final class AimPointSampler {
    private AimPointSampler() {}

    static float quantize(float amount, float stepSize) {
        return stepSize <= 0.0f ? amount : Math.round(amount / stepSize) * stepSize;
    }

    static Rotation smoothRotation(
            Rotation rotation,
            Rotation targetRotation,
            float amount,
            float pitchLimit,
            float sensitivityStep) {
        float wrapDegrees = Mth.wrapDegrees(targetRotation.yaw() - rotation.yaw());
        float pitch = targetRotation.pitch() - rotation.pitch();
        float offset = Math.min(Math.abs(wrapDegrees), amount);
        float pitchStep = Math.min(Math.abs(pitch), pitchLimit);
        float clampedYaw = quantize(Mth.clamp(wrapDegrees, -offset, offset), sensitivityStep);
        float clampedPitch = quantize(Mth.clamp(pitch, -pitchStep, pitchStep), sensitivityStep);
        return new Rotation(
                rotation.yaw() + clampedYaw,
                Mth.clamp(rotation.pitch() + clampedPitch, -90.0f, 90.0f));
    }
}
