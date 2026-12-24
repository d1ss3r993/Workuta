package dev.workutadlc.module.impl.killaura;

import dev.workutadlc.module.impl.killaura.Rotation;
import dev.workutadlc.module.impl.killaura.RotationRandom;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

final class RotationAdjustment {
    static final float yawOffset = 360000.0f;
    final RotationRandom history;
    float pitchOffset;
    Vec3 lastPoint;
    float yawStep;
    float pitchStep;
    int ticks;

    RotationAdjustment(RotationRandom history) {
        this.history = history;
    }

    Rotation adjustPitch(Rotation rotation, Rotation baseRotation) {
        this.pitchOffset = rotation.yaw() >= 180000.0f ? -360000.0f : 360000.0f;
        return baseRotation.withYaw(baseRotation.yaw() + this.pitchOffset);
    }

    float angleDelta(float amount, float pitchDelta) {
        return Rotation.wrapDegrees(amount)
                + (float) ((double) this.pitchOffset * pitchDelta % 360.0);
    }

    Rotation updateRotation(Vec3 vector, AABB bounds) {
        this.lastPoint = null;
        if (this.ticks == 0) {
            float sampleFloat = this.history.sampleFloat(105.0f, 165.0f);
            if (this.history.nextDouble() < 0.5) {
                sampleFloat = -sampleFloat;
            }

            if (Math.abs(sampleFloat - this.yawStep) < 25.0f) {
                sampleFloat = -sampleFloat;
            }

            this.yawStep = sampleFloat;
            this.pitchStep =
                    this.history.sampleFloat(15.0f, 65.0f)
                            * (this.history.nextDouble() < 0.5 ? -1 : 1);
            this.ticks = 2 + (int) (this.history.nextDouble() * 3.0);
        }

        this.ticks--;
        return new Rotation(
                Rotation.yawTo(vector, bounds.getCenter()) + this.yawStep, this.pitchStep);
    }

    Vec3 aimPoint(AABB bounds) {
        this.ticks = 0;
        if (this.lastPoint == null) {
            this.lastPoint =
                    new Vec3(
                            this.history.sampleDouble(0.3, 0.7),
                            this.history.sampleDouble(0.5, 0.83),
                            this.history.sampleDouble(0.3, 0.7));
        }

        return new Vec3(
                bounds.minX + bounds.getXsize() * this.lastPoint.x,
                bounds.minY + bounds.getYsize() * this.lastPoint.y,
                bounds.minZ + bounds.getZsize() * this.lastPoint.z);
    }

    void reset() {
        this.pitchOffset = 0.0f;
        this.lastPoint = null;
        this.ticks = 0;
        this.yawStep = 0.0f;
    }
}
