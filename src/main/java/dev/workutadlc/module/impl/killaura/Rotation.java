package dev.workutadlc.module.impl.killaura;

import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

public record Rotation(float yaw, float pitch) {
    public Rotation withYaw(float amount) {
        return new Rotation(amount, this.pitch);
    }

    public Rotation withPitch(float amount) {
        return new Rotation(this.yaw, amount);
    }

    public Rotation clamped() {
        return new Rotation(this.yaw, clampScore(this.pitch));
    }

    public Rotation wrapped() {
        return new Rotation(wrapDegrees(this.yaw), this.pitch);
    }

    public Rotation normalized() {
        return new Rotation(wrapDegrees(this.yaw), clampScore(this.pitch));
    }

    public Rotation add(Rotation rotation) {
        return new Rotation(this.yaw + rotation.yaw, this.pitch + rotation.pitch);
    }

    public Rotation subtract(Rotation rotation) {
        return new Rotation(this.yaw - rotation.yaw, this.pitch - rotation.pitch);
    }

    public Vec3 directionVector() {
        return Vec3.directionFromRotation(clampScore(this.pitch), this.yaw);
    }

    public void applyTo(Entity entity) {
        entity.setYRot(this.yaw);
        entity.setXRot(clampScore(this.pitch));
    }

    public boolean closeTo(Rotation rotation, float amount) {
        return this.closeTo(rotation.yaw, rotation.pitch, amount);
    }

    public boolean closeTo(float targetYaw, float targetPitch, float tolerance) {
        return angleDistance(this.yaw, targetYaw) < tolerance
                && Math.abs(this.pitch - targetPitch) < tolerance;
    }

    public static Rotation fromDelta(double deltaX, double deltaY, double deltaZ) {
        double horizontalDistance = Math.sqrt(deltaX * deltaX + deltaZ * deltaZ);
        float angle = wrapDegrees((float) (Mth.atan2(deltaZ, deltaX) * 57.29577951308232 - 90.0));
        float pitch = (float) (-Mth.atan2(deltaY, (float) horizontalDistance) * 57.29577951308232);
        return new Rotation(angle, pitch);
    }

    public static Rotation between(Vec3 vector, Vec3 position) {
        return fromDelta(position.x - vector.x, position.y - vector.y, position.z - vector.z);
    }

    public static Rotation lookAt(Vec3 vector, Entity entity) {
        return fromDelta(
                entity.getX() - vector.x,
                entity.getY() + entity.getBbHeight() * 0.5 - vector.y,
                entity.getZ() - vector.z);
    }

    public static float yawTo(Vec3 vector, Vec3 position) {
        return (float)
                (Math.atan2(position.z - vector.z, position.x - vector.x)
                                * 180.0
                                / 3.141592653589793
                        - 90.0);
    }

    public static float pitchTo(Vec3 vector, Vec3 position) {
        double value = position.x - vector.x;
        double deltaY = position.y - vector.y;
        double deltaZ = position.z - vector.z;
        return (float)
                (-Math.atan2(deltaY, Math.sqrt(value * value + deltaZ * deltaZ))
                        * 180.0
                        / 3.141592653589793);
    }

    public static double angleDistance(float sourceAngle, float targetAngle) {
        double value = Math.abs(wrapDegrees(sourceAngle) - wrapDegrees(targetAngle)) % 360.0;
        return Math.min(value, 360.0 - value);
    }

    public static double distance(float sourceValue, float targetValue) {
        return Math.abs(sourceValue - targetValue);
    }

    public static float wrapDegrees(float amount) {
        float offset = amount % 360.0f;
        if (offset < -180.0f) {
            offset += 360.0f;
        }

        if (offset > 180.0f) {
            offset -= 360.0f;
        }

        return offset;
    }

    public static float clampScore(float value) {
        return Math.clamp(value, -90.0f, 90.0f);
    }
}
