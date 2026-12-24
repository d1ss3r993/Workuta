package dev.workutadlc.module.impl.killaura;

import dev.workutadlc.module.impl.killaura.Rotation;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

final class AimPointTracker {
    static final float trackedYaw = 55.0f;
    static final float trackedPitch = 90.0f;
    static final float velocity = 89.5f;
    int ticks;
    float progress = -1.0f;
    boolean aligned;

    static Vec3 aimPoint(Vec3 vector, AABB bounds, float amount) {
        Vec3 boundsCenter = bounds.getCenter();
        return vector.distanceToSqr(boundsCenter) <= amount * amount
                ? boundsCenter
                : new Vec3(
                        Mth.clamp(vector.x, bounds.minX, bounds.maxX),
                        Mth.clamp(vector.y, bounds.minY, bounds.maxY),
                        Mth.clamp(vector.z, bounds.minZ, bounds.maxZ));
    }

    Rotation step(
            Rotation rotation,
            Rotation targetRotation,
            float amount,
            float pitchFactor,
            double distance,
            double targetHeight) {
        this.aligned = true;
        this.ticks++;
        boolean allowed = amount > 0.9f;
        boolean shouldAdjust = !allowed && (this.ticks & 1) == 0;
        if (shouldAdjust) {
            this.progress = -this.progress;
        }

        float yaw =
                targetRotation.yaw()
                        + (float) (distance - 0.5) * 2.0f * (shouldAdjust ? 3.0f : 0.25f);
        float pitch =
                targetRotation.pitch()
                        + (shouldAdjust ? this.progress * 55.0f : 0.0f)
                        + (float) (targetHeight - 0.5) * 2.0f * (shouldAdjust ? 6.0f : 0.25f);
        pitch = Mth.clamp(pitch, -89.5f, 89.5f);
        float targetYaw = rotation.yaw();
        float targetPitch = rotation.pitch();
        yaw = targetYaw + Mth.clamp(Mth.wrapDegrees(yaw - targetYaw), -55.0f, 55.0f);
        pitch = targetPitch + Mth.clamp(pitch - targetPitch, -90.0f, 90.0f);
        float offset = pitchFactor * 0.6f + 0.2f;
        float scaledFactor = offset * offset * offset * 8.0f * 0.15f;
        if (scaledFactor > 0.0f) {
            yaw =
                    targetYaw
                            + Math.round(Mth.wrapDegrees(yaw - targetYaw) / scaledFactor)
                                    * scaledFactor;
            pitch = targetPitch + Math.round((pitch - targetPitch) / scaledFactor) * scaledFactor;
        }

        return new Rotation(yaw, Mth.clamp(pitch, -89.5f, 89.5f));
    }

    boolean aligned() {
        return this.aligned;
    }

    void reset() {
        this.ticks = 0;
        this.progress = -1.0f;
        this.aligned = false;
    }
}
