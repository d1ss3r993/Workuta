package dev.workutadlc.module.impl;

import net.minecraft.world.phys.Vec3;

/**
 * Pure ballistic helpers ported from QuickClient AimBot for bow, crossbow and trident aiming.
 */
public final class AimBotMath {
    public static final double DRAG = 0.99;
    public static final double GRAVITY = 0.05;

    private AimBotMath() {
    }

    public record SimHit(Vec3 arrow, Vec3 target, int ticks) {
    }

    public static double potionSpeedFactor(boolean hasSpeed, int speedAmplifier, boolean hasSlowness, int slownessAmplifier) {
        double factor = 1.0;
        if (hasSpeed) {
            factor *= 1.0 + 0.2 * (speedAmplifier + 1);
        }
        if (hasSlowness) {
            factor *= Math.max(0.0, 1.0 - 0.15 * (slownessAmplifier + 1));
        }
        return factor;
    }

    public static Vec3 leadPosition(Vec3 targetPos, Vec3 targetVel, int waitTicks) {
        if (targetPos == null) {
            return Vec3.ZERO;
        }
        Vec3 vel = targetVel != null ? targetVel : Vec3.ZERO;
        return waitTicks == 0 ? targetPos : targetPos.add(vel.scale(waitTicks));
    }

    /**
     * Iterative ballistic launch-angle solver (drag ignored for the initial estimate, gravity included).
     *
     * @return {@code [yaw, pitch]} or {@code null} if unreachable
     */
    public static float[] solveAngles(
            Vec3 eye, Vec3 targetPos, Vec3 targetVel, Vec3 playerVel, double speed
    ) {
        if (eye == null || targetPos == null || speed <= 0.05) {
            return null;
        }
        Vec3 tv = targetVel != null ? targetVel : Vec3.ZERO;
        Vec3 pv = playerVel != null ? playerVel : Vec3.ZERO;
        Vec3 relativeVel = tv.subtract(pv);
        double v2 = speed * speed;
        double time = eye.distanceTo(targetPos) / speed;
        float yaw = 0.0f;
        float pitch = 0.0f;
        for (int i = 0; i < 6; i++) {
            Vec3 predicted = targetPos.add(relativeVel.scale(time));
            Vec3 delta = predicted.subtract(eye);
            double horizontal = Math.hypot(delta.x, delta.z);
            double discriminant = v2 * v2 - GRAVITY * (GRAVITY * horizontal * horizontal + 2.0 * delta.y * v2);
            if (discriminant < 0.0) {
                return null;
            }
            double root = Math.sqrt(discriminant);
            double angle = Math.atan2(v2 - root, GRAVITY * horizontal);
            double cos = Math.cos(angle);
            if (Math.abs(cos) < 1.0E-6) {
                return null;
            }
            pitch = (float) -Math.toDegrees(angle);
            yaw = (float) (Math.toDegrees(Math.atan2(delta.z, delta.x)) - 90.0);
            time = horizontal / (speed * cos);
        }
        return new float[]{yaw, pitch};
    }

    /**
     * Simulates an arrow/tridant until its closest approach to the moving target point.
     */
    public static SimHit simulateArrow(
            Vec3 eye, float yaw, float pitch, double speed, Vec3 playerVel,
            Vec3 targetPos, Vec3 targetVel
    ) {
        if (eye == null || targetPos == null) {
            return null;
        }
        Vec3 pv = playerVel != null ? playerVel : Vec3.ZERO;
        Vec3 tv = targetVel != null ? targetVel : Vec3.ZERO;
        Vec3 direction = Vec3.directionFromRotation(pitch, yaw);
        Vec3 arrow = eye;
        Vec3 velocity = direction.scale(speed).add(pv);
        double bestDistance = Double.MAX_VALUE;
        Vec3 bestArrow = null;
        Vec3 bestTarget = null;
        int bestTicks = 0;
        for (int tick = 0; tick <= 120; tick++) {
            arrow = arrow.add(velocity);
            velocity = velocity.scale(DRAG).add(0.0, -GRAVITY, 0.0);
            Vec3 target = targetPos.add(tv.scale(tick + 1));
            double distance = arrow.distanceToSqr(target);
            if (distance < bestDistance) {
                bestDistance = distance;
                bestArrow = arrow;
                bestTarget = target;
                bestTicks = tick + 1;
            } else if (bestArrow != null && distance > bestDistance * 4.0) {
                break;
            }
        }
        return bestArrow == null ? null : new SimHit(bestArrow, bestTarget, bestTicks);
    }

    public static float[] refineAngles(
            Vec3 eye, float yaw, float pitch, double speed, Vec3 playerVel,
            Vec3 targetPos, Vec3 targetVel
    ) {
        float currentYaw = yaw;
        float currentPitch = pitch;
        for (int i = 0; i < 6; i++) {
            SimHit hit = simulateArrow(eye, currentYaw, currentPitch, speed, playerVel, targetPos, targetVel);
            if (hit == null) {
                break;
            }
            float[] arrowAngles = RotationUtil.angles(eye, hit.arrow());
            float[] targetAngles = RotationUtil.angles(eye, hit.target());
            float dYaw = net.minecraft.util.Mth.wrapDegrees(targetAngles[0] - arrowAngles[0]);
            float dPitch = net.minecraft.util.Mth.wrapDegrees(targetAngles[1] - arrowAngles[1]);
            currentYaw = net.minecraft.util.Mth.wrapDegrees(currentYaw + dYaw);
            currentPitch = net.minecraft.util.Mth.clamp(currentPitch + dPitch, -90.0f, 90.0f);
            if (Math.abs(dYaw) < 0.05f && Math.abs(dPitch) < 0.05f) {
                break;
            }
        }
        return new float[]{currentYaw, currentPitch};
    }

    public static float[] angles(Vec3 eye, Vec3 point) {
        return RotationUtil.angles(eye, point);
    }

    private static final class RotationUtil {
        static float[] angles(Vec3 from, Vec3 to) {
            Vec3 delta = to.subtract(from);
            double horizontal = Math.hypot(delta.x, delta.z);
            float yaw = (float) (Math.toDegrees(Math.atan2(delta.z, delta.x)) - 90.0);
            float pitch = (float) -Math.toDegrees(Math.atan2(delta.y, horizontal));
            return new float[]{net.minecraft.util.Mth.wrapDegrees(yaw), pitch};
        }
    }
}
