package dev.workutadlc.module.impl.killaura;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;

public class RotationSmoother {
    final RotationStrategy strategy;
    final RotationRandom random;
    final Double cachedSensitivity;

    public RotationSmoother(RotationStrategy rotationStrategy) {
        this(rotationStrategy, null);
    }

    public RotationSmoother(RotationStrategy strategy, Double cachedSensitivity) {
        this.strategy = strategy;
        this.random = new RotationRandom();
        this.cachedSensitivity = cachedSensitivity;
    }

    public RotationRandom random() {
        return this.random;
    }

    public double sensitivity() {
        if (this.cachedSensitivity != null) {
            return this.cachedSensitivity;
        }

        Minecraft client = Minecraft.getInstance();
        return client.options != null ? client.options.sensitivity().get() : 0.5;
    }

    public float sensitivityStep() {
        return sensitivityStep(this.sensitivity());
    }

    public static float sensitivityStep(double value) {
        double sensitivity = value * 0.6000000238418579 + 0.20000000298023224;
        return (float) (sensitivity * sensitivity * sensitivity * 8.0) * 0.15f;
    }

    public float quantize(float amount, float targetAngle) {
        float sensitivityStep = this.sensitivityStep();
        if (sensitivityStep <= 1.0E-7f) {
            return targetAngle;
        }

        long timestamp = Math.round((targetAngle - amount) / sensitivityStep);
        double sensitivity = this.sensitivity() * 0.6000000238418579 + 0.20000000298023224;
        return amount + (float) (timestamp * sensitivity * sensitivity * sensitivity * 8.0) * 0.15f;
    }

    public Rotation smooth(LocalPlayer player, Rotation rotation, Rotation targetRotation) {
        float yaw = rotation.yaw();
        float pitch = rotation.pitch();
        float targetYaw = targetRotation.yaw();
        float targetPitch = targetRotation.pitch();
        float yawSpeed = this.strategy.yawSpeed();
        float pitchSpeed = this.strategy.pitchSpeed();
        if (yawSpeed != -1.0f) {
            targetYaw = this.strategy.yawStep().step(yaw, targetYaw, yawSpeed);
        }

        if (pitchSpeed != -1.0f) {
            targetPitch = this.strategy.pitchStep().step(pitch, targetPitch, pitchSpeed);
        }

        RotationTransform rotationTransform = this.strategy.rotationTransform();
        if (rotationTransform != null) {
            Rotation transformedRotation =
                    rotationTransform.apply(rotation, new Rotation(targetYaw, targetPitch));
            targetYaw = transformedRotation.yaw();
            targetPitch = transformedRotation.pitch();
        }

        float resolvePlayerYaw = AimRotation.resolvePlayerYaw(player);
        targetYaw = resolvePlayerYaw + Mth.wrapDegrees(targetYaw - resolvePlayerYaw);
        float quantize = this.quantize(yaw, yaw + Mth.wrapDegrees(targetYaw - yaw));
        float quantizedPitch = this.quantize(pitch, targetPitch);
        return new Rotation(quantize, Rotation.clampScore(quantizedPitch));
    }
}
