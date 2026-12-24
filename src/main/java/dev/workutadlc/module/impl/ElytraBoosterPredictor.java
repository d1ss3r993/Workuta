package dev.workutadlc.module.impl;

import dev.workutadlc.event.FireworkBoostEvent;
import dev.workutadlc.mixin.LivingEntityGravityAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * Port of Dimasik's ElytraBoostPredictor (ReallyWorld boost replacement).
 */
public final class ElytraBoosterPredictor {
    private static final double MIN_STEP = 0.05;
    private static final double MAX_STEP = 1.7;

    private final TickPositionCache positionCache = new TickPositionCache();
    private Player trackedPlayer;
    private Vec3 referencePos;

    private static final class TickPositionCache {
        private Object fallbackOwner;
        private int fallbackTick;
        private Vec3 fallbackPosition;
        private Object currentOwner;
        private int currentTick;
        private Vec3 currentPosition;

        void storeFallback(Object owner, int tick, Vec3 position) {
            if (owner != null && position != null) {
                fallbackOwner = owner;
                fallbackTick = tick;
                fallbackPosition = position;
            }
        }

        void clear() {
            fallbackOwner = null;
            fallbackPosition = null;
            currentOwner = null;
            currentPosition = null;
        }

        Vec3 getPrevious(Object owner, int tick) {
            if (owner == currentOwner && (long) tick - (long) currentTick == 1L) {
                return currentPosition;
            }
            return null;
        }

        void storeCurrent(Object owner, int tick, Vec3 position) {
            currentOwner = owner;
            currentTick = tick;
            currentPosition = position;
        }

        Vec3 get(Object owner, int tick) {
            if (owner == currentOwner && tick == currentTick) {
                return currentPosition;
            }
            if (owner == fallbackOwner) {
                long age = (long) tick - (long) fallbackTick;
                if (age >= 0L && age <= 1L) {
                    return fallbackPosition;
                }
            }
            return null;
        }
    }

    private static double gravity(Player player) {
        return ((LivingEntityGravityAccessor) player).pulse$getEffectiveGravity();
    }

    private static double minBound(double a, double b) {
        return Math.max(-MAX_STEP, MAX_STEP * (Math.min(-MIN_STEP, a) + Math.min(-MIN_STEP, b))) + 0.003;
    }

    private static double maxBound(double a, double b) {
        return Math.min(MAX_STEP, MAX_STEP * (Math.max(MIN_STEP, a) + Math.max(MIN_STEP, b))) - 0.003;
    }

    static ElytraBoosterMath.VecInterval velocityInterval(Vec3 a, Vec3 b) {
        return new ElytraBoosterMath.VecInterval(
                new Vec3(minBound(a.x, b.x), minBound(a.y, b.y), minBound(a.z, b.z)),
                new Vec3(maxBound(a.x, b.x), maxBound(a.y, b.y), maxBound(a.z, b.z))
        );
    }

    private static Vec3 vanillaRocketStep(Vec3 look, Vec3 velocity) {
        if (!ElytraBoosterMath.isFinite(look) || !ElytraBoosterMath.isFinite(velocity)) {
            return null;
        }
        Vec3 next = velocity.add(
                look.x * 0.1 + (look.x * 1.5 - velocity.x) * 0.5,
                look.y * 0.1 + (look.y * 1.5 - velocity.y) * 0.5,
                look.z * 0.1 + (look.z * 1.5 - velocity.z) * 0.5
        );
        return next.lengthSqr() >= velocity.lengthSqr() ? next : velocity;
    }

    private static Vec3 solveWithLook(
            Vec3 desiredLook, Vec3 observedLook, Vec3 velocity, float pitch, double gravity, boolean slowFalling
    ) {
        if (!ElytraBoosterMath.isFinite(desiredLook) || !ElytraBoosterMath.isFinite(observedLook)
                || !ElytraBoosterMath.isFinite(velocity) || !Float.isFinite(pitch)
                || !Double.isFinite(gravity) || gravity < 0.0 || desiredLook.lengthSqr() < 1.0E-10) {
            return null;
        }
        Vec3 dir = desiredLook.normalize();
        Vec3 obs = observedLook.lengthSqr() < 1.0E-10 ? dir : observedLook.normalize();
        ElytraBoosterMath.VecInterval interval = advancedInterval(dir, obs, velocity, pitch, gravity, slowFalling);
        double grav = slowFalling && dir.y <= 0.0 ? Math.min(gravity, 0.01) : gravity;
        double pitchRad = pitch * (float) (Math.PI / 180.0);
        double cos = Math.cos(pitchRad);
        double vertical = grav * (-1.0 + cos * cos * 0.75);
        double maxScale = dir.y > 1.0E-10 ? Math.clamp(-vertical / dir.y, 0.0, 4.0) : 4.0;
        double found = planeInterval(dir, pitch, grav, interval, 0.0, maxScale);
        if (maxScale < 4.0) {
            found = Math.max(found, planeInterval(dir, pitch, grav, interval, maxScale, 4.0));
        }
        return found > 0.0 ? dir.scale(found * 0.9999999999) : null;
    }

    private static ElytraBoosterMath.VecInterval advancedInterval(
            Vec3 dir, Vec3 observedLook, Vec3 velocity, float pitch, double gravity, boolean slowFalling
    ) {
        ElytraBoosterMath.VecInterval residual = velocityInterval(dir, observedLook);
        double grav = slowFalling && velocity.y <= 0.0 ? Math.min(gravity, 0.01) : gravity;
        Vec3 predicted = ElytraBoosterMath.advanceGlidingVelocity(velocity, dir, pitch, grav, grav, false, false, false);
        return new ElytraBoosterMath.VecInterval(
                predicted.add(
                        Math.min(0.0, residual.min().x - velocity.x),
                        Math.min(0.0, residual.min().y - velocity.y),
                        Math.min(0.0, residual.min().z - velocity.z)),
                predicted.add(
                        Math.max(0.0, residual.max().x - velocity.x),
                        Math.max(0.0, residual.max().y - velocity.y),
                        Math.max(0.0, residual.max().z - velocity.z))
        );
    }

    private static double planeInterval(
            Vec3 dir, float pitch, double gravity, ElytraBoosterMath.VecInterval bounds, double minScale, double maxScale
    ) {
        if (maxScale - minScale < 1.0E-10) {
            return -1.0;
        }
        Vec3 atMin = ElytraBoosterMath.advanceGlidingVelocity(dir.scale(minScale), dir, pitch, 0.0, gravity, false, false, false);
        Vec3 atMax = ElytraBoosterMath.advanceGlidingVelocity(dir.scale(maxScale), dir, pitch, 0.0, gravity, false, false, false);
        Vec3 slope = atMax.subtract(atMin).scale(1.0 / (maxScale - minScale));
        Vec3 intercept = atMin.subtract(slope.scale(minScale));
        double[] range = new double[]{minScale, maxScale};
        boolean ok = clipAxis(range, slope.x, intercept.x, bounds.min().x, bounds.max().x)
                && clipAxis(range, slope.y, intercept.y, bounds.min().y, bounds.max().y)
                && clipAxis(range, slope.z, intercept.z, bounds.min().z, bounds.max().z);
        return ok ? range[1] : -1.0;
    }

    private static boolean clipAxis(double[] range, double slope, double intercept, double lo, double hi) {
        if (!(Math.abs(slope) < 1.0E-10)) {
            double a = (lo - intercept) / slope;
            double b = (hi - intercept) / slope;
            range[0] = Math.max(range[0], Math.min(a, b));
            range[1] = Math.min(range[1], Math.max(a, b));
        }
        return range[0] <= range[1];
    }

    private static Vec3 computePrediction(Player player, Vec3 look, Vec3 velocity) {
        Vec3 observedLook = look;
        if (player instanceof LocalPlayer local && local.connection != null) {
            observedLook = Vec3.directionFromRotation(local.getXRot(), local.getYRot());
        }
        return solveWithLook(look, observedLook, velocity, player.getXRot(), gravity(player),
                player.hasEffect(MobEffects.SLOW_FALLING));
    }

    public void onFireworkBoost(FireworkBoostEvent event, Player player) {
        if (!player.isFallFlying()) {
            return;
        }
        Vec3 cached = positionCache.get(player, player.tickCount);
        if (cached == null) {
            event.setReplacementVelocity(vanillaRocketStep(event.getLookVector(), event.getCurrentVelocity()));
        } else {
            Vec3 result = computePrediction(player, event.getLookVector(), cached);
            if (result != null) {
                event.setReplacementVelocity(result);
                positionCache.storeCurrent(player, player.tickCount, cached);
            } else {
                event.setReplacementVelocity(vanillaRocketStep(event.getLookVector(), event.getCurrentVelocity()));
            }
        }
    }

    public Vec3 onGlidingVelocity(Vec3 currentVelocity, Player player) {
        Vec3 previous = positionCache.getPrevious(player, player.tickCount);
        if (previous == null || !player.isFallFlying()) {
            return currentVelocity;
        }
        Vec3 look = player.getLookAngle();
        Vec3 result = computePrediction(player, look, previous);
        if (result == null) {
            return currentVelocity;
        }
        double grav = result.y <= 0.0 && player.hasEffect(MobEffects.SLOW_FALLING)
                ? Math.min(gravity(player), 0.01)
                : gravity(player);
        return ElytraBoosterMath.advanceGlidingVelocity(result, look.normalize(), player.getXRot(), result.y, grav, false, false, false);
    }

    public void reset() {
        positionCache.clear();
        trackedPlayer = null;
        referencePos = null;
    }

    public void trackPlayer(Player player) {
        trackedPlayer = player;
        referencePos = player.position();
    }

    public void onSyncPost(Player player, Vec3 position, boolean connectionOpen, boolean positionMatched, boolean movementObserved) {
        if (player == trackedPlayer && referencePos != null && connectionOpen && positionMatched && movementObserved) {
            positionCache.storeFallback(player, player.tickCount, position.subtract(referencePos));
        }
    }

    /** Helper used by the module's test surface. */
    public static double[] computeBoostDebug(float yaw, float pitch) {
        return new double[]{yaw, pitch};
    }
}
