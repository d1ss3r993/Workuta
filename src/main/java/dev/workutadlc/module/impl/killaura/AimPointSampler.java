package dev.workutadlc.module.impl.killaura;

import dev.workutadlc.module.impl.killaura.Rotation;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.security.SecureRandom;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.LongSupplier;
import java.util.function.Supplier;
import java.util.random.RandomGenerator;

final class AimPointSampler {
    final RandomGenerator random;
    final Supplier<? extends RandomGenerator> timeSource;
    float yawOffset;
    float pitchOffset;
    float speedFactor;
    long lastUpdate;
    long nextUpdate;
    float horizontalOffset;
    float verticalOffset;
    float depthOffset;
    float previousYaw;
    float previousPitch;
    float yawVelocity;
    float pitchVelocity;
    long lastTargetTime;
    long lastAttackTime;
    long holdUntil;
    long lastSample;
    float yawSpeed;
    float pitchSpeed;
    float horizontalSpeed;
    float verticalSpeed;

    AimPointSampler() {
        this(ThreadLocalRandom.current(), SecureRandom::new);
    }

    AimPointSampler(RandomGenerator random, Supplier<? extends RandomGenerator> timeSource) {
        this.random = random;
        this.timeSource = timeSource;
    }

    AimStep sample(AimSample aimSample, long lastSample) {
        Rotation aimSampleRotation = aimSample.rotation();
        boolean visible = aimSample.visible();
        float distanceFactor = aimSample.distanceFactor();
        float offset = angleFactor(aimSample.distance());
        if (this.holdUntil == 0L) {
            this.holdUntil = lastSample;
        }

        if (this.pitchSpeed == 0.0f) {
            this.pitchSpeed = this.randomBetween(0.34f, 0.65f);
        }

        if (lastSample - this.lastTargetTime > this.lastAttackTime) {
            this.lastTargetTime = lastSample;
            this.lastAttackTime = (long) this.randomBetween(25.0f, 50.0f);
            this.depthOffset = this.randomBetween(142.0f, 200.0f);
            this.previousYaw = this.randomBetween(34.0f, 54.0f);
            this.previousPitch = this.randomBetween(7.0f, 14.0f);
            this.yawVelocity =
                    this.randomBetween(0.04f, 0.12f) * (this.random.nextBoolean() ? 1.0f : -1.0f);
            this.pitchVelocity = this.randomBetween(0.4f, 0.9f);
        }

        boolean allowed =
                visible
                        && (aimSample.targetPosition().y >= aimSample.reach() - 0.3
                                || aimSample.targetPosition().y - aimSample.height() > 0.05);
        double value = visible ? (allowed ? 0.25 : 0.9) : this.pitchSpeed;
        Vec3 aimSampleOrigin = aimSample.origin();
        Vec3 position =
                offsetPoint(
                                aimSample.targetPosition(),
                                aimSample.pitchFactor(),
                                value,
                                visible ? 0.0 : this.horizontalSpeed,
                                0.0,
                                visible ? 0.0 : this.verticalSpeed)
                        .subtract(aimSampleOrigin)
                        .normalize();
        float angle = (float) Math.toDegrees(Math.atan2(-position.x, position.z));
        float targetPitch =
                (float)
                        Mth.clamp(
                                -Math.toDegrees(
                                        Math.atan2(position.y, Math.hypot(position.x, position.z))),
                                -90.0,
                                90.0);
        float yaw = aimSampleRotation.yaw();
        float pitch = aimSampleRotation.pitch();
        boolean accelerated = false;
        if (this.yawOffset > this.sampleRange(0.43f, 0.75f)) {
            accelerated = true;
            this.yawOffset = this.sampleRange(0.13f, 0.25f);
        }

        if (accelerated) {
            this.pitchOffset = angle;
            this.speedFactor = targetPitch;
        } else if (lastSample - this.lastUpdate < this.nextUpdate) {
            angle = this.pitchOffset;
            targetPitch = this.speedFactor;
        }

        if (isVisible(
                aimSample.direction(),
                lookVector(aimSampleRotation),
                aimSample.hitbox(),
                distanceFactor + 1.0)) {
            if (this.lastSample == 0L) {
                this.lastSample = lastSample;
            }
        } else {
            this.lastSample = 0L;
        }

        float targetYawSpeed =
                Mth.clamp(
                        ((float) (this.lastSample == 0L ? 0L : lastSample - this.lastSample)
                                        - 250.0f)
                                / 300.0f,
                        0.0f,
                        1.0f);
        if (targetYawSpeed >= this.yawSpeed) {
            this.yawSpeed = targetYawSpeed;
        } else {
            this.yawSpeed = this.yawSpeed + (targetYawSpeed - this.yawSpeed) * 4.0f;
        }

        float wrapDegrees = Mth.wrapDegrees(angle - yaw);
        float pitchDelta = targetPitch - pitch;
        float angularDistance = (float) Math.hypot(wrapDegrees, pitchDelta);
        float stepMagnitude =
                this.depthOffset
                        * Mth.clamp(angularDistance / this.previousYaw, 0.0f, 1.0f)
                        * Mth.lerp(
                                Mth.clamp(
                                        (float) (lastSample - this.holdUntil) / 220.0f, 0.0f, 1.0f),
                                0.78f,
                                1.0f)
                        * (1.0f - Mth.clamp(this.yawSpeed, 0.0f, 1.0f) * (visible ? 0.35f : 1.0f))
                        * (accelerated ? 1.25f : 1.0f)
                        * (allowed ? 2.2f : (visible ? 1.8f : 1.0f))
                        * (aimSample.tick() > this.sampleRange(0.2f, 0.4f) && !visible
                                ? 0.5f
                                : 1.0f);
        float stepLimit =
                this.previousPitch
                        * (accelerated ? 4.0f : 1.0f)
                        * (allowed ? 2.0f : (visible ? 1.5f : 1.0f));
        float overlapFactor = intersects(aimSample.bounds(), aimSample.hitbox()) ? 2.0f : 1.0f;
        float yawDirection = angularDistance < 0.001f ? 0.0f : wrapDegrees / angularDistance;
        float pitchDirection = angularDistance < 0.001f ? 0.0f : pitchDelta / angularDistance;
        this.horizontalOffset =
                this.horizontalOffset
                        + Mth.clamp(
                                stepMagnitude * yawDirection * 1.25f / overlapFactor
                                        - this.horizontalOffset,
                                -stepLimit * (visible ? 0.6f : 1.2f),
                                stepLimit * (visible ? 0.6f : 1.2f));
        this.verticalOffset =
                this.verticalOffset
                        + Mth.clamp(
                                stepMagnitude * pitchDirection
                                        + this.horizontalOffset * this.yawVelocity
                                        - this.verticalOffset,
                                -stepLimit * 0.68f,
                                stepLimit * 0.68f);
        this.horizontalOffset =
                Mth.clamp(this.horizontalOffset, -Math.abs(wrapDegrees), Math.abs(wrapDegrees));
        this.verticalOffset =
                Mth.clamp(
                        this.verticalOffset,
                        -Math.abs(pitchDelta) - Math.abs(this.horizontalOffset * this.yawVelocity),
                        Math.abs(pitchDelta) + Math.abs(this.horizontalOffset * this.yawVelocity));
        if (angularDistance < this.pitchVelocity) {
            this.horizontalOffset = this.verticalOffset = 0.0f;
        }

        Rotation nextRotation = new Rotation(angle, targetPitch);
        float yawLimit =
                Math.min(
                                Math.abs(this.horizontalOffset),
                                this.clampYaw(
                                        nextRotation,
                                        aimSampleRotation,
                                        offset,
                                        visible ? 0.8f : 1.0f,
                                        visible ? 1.2f : 1.5f))
                        * (allowed ? 2.2f : (visible ? 1.9f : 1.0f));
        float pitchLimit =
                Math.min(
                                Math.abs(this.verticalOffset),
                                this.clampPitch(
                                        nextRotation,
                                        aimSampleRotation,
                                        offset,
                                        allowed ? 1.0f : (visible ? 1.5f : 2.5f),
                                        allowed ? 1.8f : (visible ? 2.5f : 4.0f)))
                        * (allowed ? 2.4f : (visible ? 1.9f : 1.0f));
        if (visible && !allowed) {
            yawLimit *= 2.0f;
            pitchLimit *= 2.0f;
        }

        return new AimStep(
                nextRotation,
                yawLimit,
                pitchLimit,
                smoothRotation(aimSampleRotation, nextRotation, yawLimit, pitchLimit, offset));
    }

    double sampleRadius() {
        return 1.5;
    }

    void resetSampling(LongSupplier longSupplier) {
        this.yawOffset = this.sampleRange(1.9f, 2.3f);
        this.lastUpdate = longSupplier.getAsLong();
        this.nextUpdate = (long) this.random.nextDouble(180.0, 240.0);
        this.pitchSpeed = this.randomBetween(0.54f, 0.72f);
        this.horizontalSpeed = this.randomBetween(-0.12f, 0.12f);
        this.verticalSpeed = this.randomBetween(-0.12f, 0.12f);
    }

    void reset() {
        this.yawOffset = 0.0f;
        this.pitchOffset = this.speedFactor = 0.0f;
        this.lastUpdate = this.nextUpdate = 0L;
        this.horizontalOffset = this.verticalOffset = 0.0f;
        this.lastTargetTime = this.lastAttackTime = 0L;
        this.holdUntil = 0L;
        this.lastSample = 0L;
        this.yawSpeed = 0.0f;
        this.pitchSpeed = 0.0f;
        this.horizontalSpeed = this.verticalSpeed = 0.0f;
    }

    static Vec3 offsetPoint(
            Vec3 vector,
            float amount,
            double distance,
            double offsetX,
            double heightFraction,
            double offsetZ) {
        return vector.add(
                offsetX,
                Mth.clamp(amount * distance + heightFraction, 0.1, Math.max(0.1, amount - 0.1)),
                offsetZ);
    }

    static boolean intersects(AABB bounds, AABB hitbox) {
        return bounds.intersects(hitbox);
    }

    float clampYaw(Rotation rotation, Rotation targetRotation, float min, float max, float amount) {
        return Math.max(
                min,
                Math.abs(Mth.wrapDegrees(rotation.yaw() - targetRotation.yaw()))
                        / Math.max(1.0f, this.randomBetween(max, amount)));
    }

    float clampPitch(
            Rotation rotation, Rotation targetRotation, float min, float max, float amount) {
        return Math.max(
                min,
                Math.abs(rotation.pitch() - targetRotation.pitch())
                        / Math.max(1.0f, this.randomBetween(max, amount)));
    }

    static Vec3 lookVector(Rotation rotation) {
        float pitch = rotation.pitch() * 0.017453292f;
        float offset = -rotation.yaw() * 0.017453292f;
        float cosine = Mth.cos(pitch);
        return new Vec3(Mth.sin(offset) * cosine, -Mth.sin(pitch), Mth.cos(offset) * cosine);
    }

    static float angleFactor(double distance) {
        double value = distance * 0.6000000238418579 + 0.20000000298023224;
        return (float) ((float) (value * value * value * 8.0) * 0.15);
    }

    static float quantize(float amount, float stepSize) {
        return (stepSize <= 0.0f ? amount : Math.round(amount / stepSize)) * stepSize;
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

    static boolean isVisible(Vec3 origin, Vec3 direction, AABB bounds, double maxDistance) {
        double entryDistance = 0.0;
        double exitDistance = maxDistance;

        for (int axis = 0; axis < 3; axis++) {
            double axisDirection =
                    axis == 0 ? direction.x : (axis == 1 ? direction.y : direction.z);
            double axisOrigin = axis == 0 ? origin.x : (axis == 1 ? origin.y : origin.z);
            double axisMin = axis == 0 ? bounds.minX : (axis == 1 ? bounds.minY : bounds.minZ);
            double axisMax = axis == 0 ? bounds.maxX : (axis == 1 ? bounds.maxY : bounds.maxZ);
            if (Math.abs(axisDirection) < 1.0E-9) {
                if (axisOrigin < axisMin || axisOrigin > axisMax) {
                    return false;
                }
            } else {
                double inverseDirection = 1.0 / axisDirection;
                double nearDistance = (axisMin - axisOrigin) * inverseDirection;
                double farDistance = (axisMax - axisOrigin) * inverseDirection;
                if (nearDistance > farDistance) {
                    double swapDistance = nearDistance;
                    nearDistance = farDistance;
                    farDistance = swapDistance;
                }

                entryDistance = Math.max(entryDistance, nearDistance);
                exitDistance = Math.min(exitDistance, farDistance);
                if (entryDistance > exitDistance) {
                    return false;
                }
            }
        }

        return exitDistance >= 0.0 && entryDistance <= maxDistance;
    }

    float randomBetween(float amount, float maximum) {
        return amount + this.random.nextFloat() * (maximum - amount);
    }

    float sampleRange(float amount, float upperBound) {
        return (float)
                (upperBound + this.timeSource.get().nextFloat() * ((double) amount - upperBound));
    }
}
