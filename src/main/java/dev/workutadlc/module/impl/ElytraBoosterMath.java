package dev.workutadlc.module.impl;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import java.util.function.UnaryOperator;

/**
 * Port of Dimasik's ElytraMovementMath: elytra firework boost prediction math.
 */
public final class ElytraBoosterMath {
    private ElytraBoosterMath() {
    }

    public record FlightInput(
            Vec3 start,
            Vec3 look,
            Vec3 lastLook,
            float pitch,
            double gravity,
            boolean slowFalling,
            int rockets,
            double residualCap,
            double horizontalExtra,
            double verticalExtra,
            double movementThreshold,
            boolean legacyTrig,
            boolean legacySlowGravity,
            boolean modernClamp,
            boolean hardEntity
    ) {
    }

    public record Candidate(Vec3 velocity, Vec3 movement, Vec3 centre, Vec3 min, Vec3 max, boolean aligned) {
    }

    public record VecInterval(Vec3 min, Vec3 max) {
        public boolean contains(Vec3 value) {
            return value.x >= min.x - 1.0E-10 && value.x <= max.x + 1.0E-10
                    && value.y >= min.y - 1.0E-10 && value.y <= max.y + 1.0E-10
                    && value.z >= min.z - 1.0E-10 && value.z <= max.z + 1.0E-10;
        }
    }

    public static Vec3 clamp(Vec3 value, Vec3 min, Vec3 max) {
        return new Vec3(
                Mth.clamp(value.x, min.x, max.x),
                Mth.clamp(value.y, min.y, max.y),
                Mth.clamp(value.z, min.z, max.z)
        );
    }

    public static boolean isBetter(Candidate candidate, Candidate best, Vec3 look, Double rocketHint) {
        if (best == null) {
            return true;
        }
        if (rocketHint != null) {
            return candidate.movement().distanceToSqr(look.scale(rocketHint))
                    < best.movement().distanceToSqr(look.scale(rocketHint));
        }
        if (candidate.aligned() != best.aligned()) {
            return candidate.aligned();
        }
        Vec3 a = stripHorizontal(candidate.movement(), look);
        Vec3 b = stripHorizontal(best.movement(), look);
        Vec3 unit = stripHorizontal(look, look).normalize();
        double la = a.length();
        double lb = b.length();
        double da = la > 1.0E-10 ? a.dot(unit) / la : -2.0;
        double db = lb > 1.0E-10 ? b.dot(unit) / lb : -2.0;
        if (Math.abs(da - db) > 1.0E-8) {
            return da > db;
        }
        return a.dot(unit) > b.dot(unit);
    }

    public static Vec3 rocketStep(Vec3 velocity, Vec3 look) {
        return velocity.scale(0.5).add(look.scale(0.85));
    }

    public static Vec3 segmentBoxScale(Vec3 direction, Vec3 min, Vec3 max, Double rocketHint) {
        double low = 0.0;
        double high = Double.POSITIVE_INFINITY;
        for (int axis = 0; axis < 3; axis++) {
            double d = axis == 0 ? direction.x : (axis == 1 ? direction.y : direction.z);
            double lo = axis == 0 ? min.x : (axis == 1 ? min.y : min.z);
            double hi = axis == 0 ? max.x : (axis == 1 ? max.y : max.z);
            if (Math.abs(d) < 1.0E-10) {
                if (lo > 0.0 || hi < 0.0) {
                    return null;
                }
            } else {
                low = Math.max(low, Math.min(lo / d, hi / d));
                high = Math.min(high, Math.max(lo / d, hi / d));
            }
        }
        if (Double.isFinite(high) && high > 0.0 && !(high < low)) {
            double scale = rocketHint == null ? high : Mth.clamp(rocketHint, low, high);
            return direction.scale(scale);
        }
        return null;
    }

    public static Vec3 truncate(Vec3 value, boolean keepHorizontal) {
        boolean tinyHorizontal = value.horizontalDistanceSqr() < 9.0E-6;
        return new Vec3(
                keepHorizontal ? (tinyHorizontal ? 0.0 : value.x) : (Math.abs(value.x) < 0.003 ? 0.0 : value.x),
                Math.abs(value.y) < 0.003 ? 0.0 : value.y,
                keepHorizontal ? (tinyHorizontal ? 0.0 : value.z) : (Math.abs(value.z) < 0.003 ? 0.0 : value.z)
        );
    }

    public static Vec3 boxProjectionScale(Vec3 direction, Vec3 min, Vec3 max, Double rocketHint) {
        if (rocketHint != null) {
            return clamp(direction.scale(rocketHint), min, max);
        }
        if (!(direction.horizontalDistanceSqr() > 0.01)) {
            double lo = 0.0;
            double hi = Math.sqrt(
                    Math.max(min.x * min.x, max.x * max.x)
                            + Math.max(min.y * min.y, max.y * max.y)
                            + Math.max(min.z * min.z, max.z * max.z)
            ) + 1.0;
            for (int i = 0; i < 48; i++) {
                double mid = (lo + hi) * 0.5;
                double x = direction.x * mid;
                double y = direction.y * mid;
                double z = direction.z * mid;
                double dot = (x - Mth.clamp(x, min.x, max.x)) * direction.x
                        + (y - Mth.clamp(y, min.y, max.y)) * direction.y
                        + (z - Mth.clamp(z, min.z, max.z)) * direction.z;
                if (dot <= 1.0E-14) {
                    lo = mid;
                } else {
                    hi = mid;
                }
            }
            return clamp(direction.scale(lo), min, max);
        }
        Vec3 best = null;
        double bestCos = -2.0;
        double bestDot = Double.NEGATIVE_INFINITY;
        double horizontal = direction.horizontalDistance();
        for (int corner = 0; corner < 4; corner++) {
            double x = (corner & 1) == 0 ? min.x : max.x;
            double z = (corner & 2) == 0 ? min.z : max.z;
            double cornerLen = Math.hypot(x, z);
            double dot = (x * direction.x + z * direction.z) / horizontal;
            double cos = cornerLen > 1.0E-10 ? dot / cornerLen : -2.0;
            if (cos > bestCos + 1.0E-12 || Math.abs(cos - bestCos) <= 1.0E-12 && dot > bestDot) {
                bestCos = cos;
                bestDot = dot;
                best = new Vec3(x, Mth.clamp(dot * direction.y / horizontal, min.y, max.y), z);
            }
        }
        return best;
    }

    public static Vec3 stripHorizontal(Vec3 value, Vec3 look) {
        return look.horizontalDistanceSqr() > 0.01 ? new Vec3(value.x, 0.0, value.z) : value;
    }

    public static double residualStep(double current, double previous, int rockets, double cap) {
        return Math.min(cap, Math.max(0.003, 0.5 * Math.abs(current - previous) * 0.85 * (double) Math.min(rockets, 4)));
    }

    public static boolean isFinite(Vec3 v) {
        return v != null && Double.isFinite(v.x) && Double.isFinite(v.y) && Double.isFinite(v.z);
    }

    public static Vec3 advanceGlidingVelocity(
            Vec3 velocity, Vec3 look, float pitch, double startY, double gravity,
            boolean slowFalling, boolean legacyTrig, boolean legacySlowGravity
    ) {
        float pitchRad = pitch * (float) (Math.PI / 180.0);
        double lookHorizontal = look.horizontalDistance();
        double velHorizontal = velocity.horizontalDistance();
        double cos = legacyTrig ? Mth.cos(pitchRad) : Math.cos(pitchRad);
        cos = cos * cos * Math.min(1.0, look.length() / 0.4);
        if (legacyTrig) {
            cos = (float) cos;
        }
        double effectiveGravity = gravity;
        if (startY <= 0.0 && slowFalling) {
            effectiveGravity = legacySlowGravity ? 0.01 : Math.min(gravity, 0.01);
        }
        Vec3 v = velocity.add(0.0, effectiveGravity * (-1.0 + cos * 0.75), 0.0);
        if (v.y < 0.0 && lookHorizontal > 0.0) {
            double drag = v.y * -0.1 * cos;
            v = v.add(look.x * drag / lookHorizontal, drag, look.z * drag / lookHorizontal);
        }
        if (pitchRad < 0.0F && lookHorizontal > 0.0) {
            double boost = velHorizontal * (-Mth.sin(pitchRad)) * 0.04;
            v = v.add(-look.x * boost / lookHorizontal, boost * 3.2, -look.z * boost / lookHorizontal);
        }
        if (lookHorizontal > 0.0) {
            v = v.add((look.x / lookHorizontal * velHorizontal - v.x) * 0.1, 0.0,
                    (look.z / lookHorizontal * velHorizontal - v.z) * 0.1);
        }
        return v.multiply(0.99F, 0.98F, 0.99F);
    }

    public static Vec3 projectDirectionIntoBounds(Vec3 direction, Vec3 min, Vec3 max) {
        double horizontal = direction.horizontalDistance();
        Vec3 flat = new Vec3(direction.x / horizontal, 0.0, direction.z / horizontal);
        Vec3 scale = segmentBoxScale(
                flat,
                new Vec3(min.x, Double.NEGATIVE_INFINITY, min.z),
                new Vec3(max.x, Double.POSITIVE_INFINITY, max.z),
                null
        );
        if (scale == null) {
            return null;
        }
        double y = scale.horizontalDistance() * direction.y / horizontal;
        return new Vec3(scale.x, Mth.clamp(y, min.y, max.y), scale.z);
    }

    public static Candidate solve(FlightInput input, Double rocketHint, UnaryOperator<Vec3> collision) {
        if (!isFinite(input.start()) || !isFinite(input.look()) || !isFinite(input.lastLook())
                || input.look().lengthSqr() < 1.0E-12 || input.rockets() <= 0
                || !Double.isFinite(input.gravity()) || !Double.isFinite(input.residualCap())) {
            return null;
        }
        Vec3 lookUnit = input.look().normalize();
        Vec3 margin = new Vec3(
                Math.max(0.0, residualStep(input.look().x, input.lastLook().x, input.rockets(), input.residualCap())
                        + input.horizontalExtra() - 1.0E-4),
                Math.max(0.0, residualStep(input.look().y, input.lastLook().y, input.rockets(), input.residualCap())
                        + input.verticalExtra() - 1.0E-4),
                Math.max(0.0, residualStep(input.look().z, input.lastLook().z, input.rockets(), input.residualCap())
                        + input.horizontalExtra() - 1.0E-4)
        );
        Candidate best = null;
        boolean slowStart = input.start().lengthSqr() < input.movementThreshold() * input.movementThreshold();
        int startVariants = slowStart ? 3 : 1;
        for (int variant = 0; variant < startVariants; variant++) {
            Vec3 start = variant == 0 ? truncate(input.start(), input.modernClamp())
                    : (variant == 1 ? Vec3.ZERO : new Vec3(0.0, input.start().y, 0.0));
            Vec3 box = variant == 0 ? margin : margin.add(
                    0.99 * input.movementThreshold() * 2.0 + input.movementThreshold(),
                    input.movementThreshold() * 2.0,
                    0.99 * input.movementThreshold() * 2.0 + input.movementThreshold()
            );
            for (int lookIdx = 0; lookIdx < 2; lookIdx++) {
                Vec3 v = start;
                Vec3 look = lookIdx == 0 ? input.look() : input.lastLook();
                for (int rocket = 0; rocket <= input.rockets(); rocket++) {
                    if (rocket > 0) {
                        v = rocketStep(v, look);
                    }
                    Vec3 centre = advanceGlidingVelocity(
                            v, input.look(), input.pitch(), input.start().y, input.gravity(),
                            input.slowFalling(), input.legacyTrig(), input.legacySlowGravity()
                    );
                    Vec3 min = centre.subtract(box);
                    Vec3 max = centre.add(box);
                    if (input.hardEntity()) {
                        min = new Vec3(Math.min(min.x, 0.0) - 0.05, Math.min(min.y, 0.0), Math.min(min.z, 0.0) - 0.05);
                        max = new Vec3(Math.max(max.x, 0.0) + 0.05, Math.max(max.y, 0.0), Math.max(max.z, 0.0) + 0.05);
                    }
                    Vec3 movement = rocketHint == null && lookUnit.horizontalDistanceSqr() > 0.01
                            ? projectDirectionIntoBounds(lookUnit, min, max)
                            : segmentBoxScale(lookUnit, min, max, rocketHint);
                    if (movement == null) {
                        movement = boxProjectionScale(lookUnit, min, max, rocketHint);
                    }
                    Vec3 actual = collision.apply(movement);
                    if (isFinite(actual)) {
                        Vec3 flatActual = stripHorizontal(actual, lookUnit);
                        Vec3 flatLook = stripHorizontal(lookUnit, lookUnit);
                        boolean aligned = flatActual.lengthSqr() > 1.0E-12
                                && flatActual.dot(flatLook) > 0.0
                                && flatActual.cross(flatLook).lengthSqr() <= 1.0E-12;
                        Candidate candidate = new Candidate(movement, actual, centre, min, max, aligned);
                        if (isBetter(candidate, best, lookUnit, rocketHint)) {
                            best = candidate;
                        }
                        if (rocket > 0 && v.distanceToSqr(rocketStep(v, look)) < 1.0E-24) {
                            break;
                        }
                    }
                }
                if (input.look().distanceToSqr(input.lastLook()) < 1.0E-24) {
                    break;
                }
            }
        }
        return best;
    }
}
