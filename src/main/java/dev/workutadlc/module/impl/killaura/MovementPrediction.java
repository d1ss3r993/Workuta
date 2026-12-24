package dev.workutadlc.module.impl.killaura;

import dev.workutadlc.module.impl.killaura.Raycast;
import dev.workutadlc.module.impl.killaura.Rotation;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.function.Predicate;

final class MovementPrediction {
    MovementPrediction() {}

    static Rotation predictRotation(
            Rotation rotation,
            Vec3 vector,
            Vec3 position,
            AABB bounds,
            Vec3 motion,
            boolean enabled,
            double distance,
            float amount) {
        if (!enabled) {
            vector = vector.add(position);
            if (motion.lengthSqr() <= 1.0) {
                bounds = bounds.move(motion.scale(0.5));
            }
        }

        if (bounds.contains(vector)) {
            return rotation;
        }

        Vec3 predictedPositionVector = predictedPosition(vector, bounds);
        Vec3 boundsCenter = bounds.getCenter();
        Vec3 aimPoint =
                enabled
                        ? predictedPositionVector
                        : new Vec3(boundsCenter.x, predictedPositionVector.y, boundsCenter.z);
        Vec3 closestPoint = Raycast.closestIntersection(vector, bounds, aimPoint, distance);
        float subtract =
                closestPoint.subtract(vector).horizontalDistanceSqr() < 1.0E-8
                        ? rotation.yaw()
                        : Rotation.yawTo(vector, closestPoint);
        return AimPointSampler.smoothRotation(
                rotation,
                new Rotation(subtract, Rotation.pitchTo(vector, closestPoint)),
                180.0f,
                180.0f,
                amount);
    }

    static Rotation rotationTo(
            LocalPlayer player,
            AABB bounds,
            Rotation rotation,
            double distance,
            double reach,
            boolean enabled,
            float amount) {
        Vec3 playerEyePosition = player.getEyePosition();
        if (bounds.contains(playerEyePosition)) {
            return rotation;
        }

        double distanceToSqr =
                bounds.distanceToSqr(playerEyePosition) <= distance * distance ? distance : reach;
        Vec3 position = predictedPosition(playerEyePosition, bounds);
        Vec3 visiblePoint =
                Raycast.visiblePoint(
                        player, playerEyePosition, bounds, distanceToSqr, position, enabled);
        if (visiblePoint == null) {
            visiblePoint = position;
        }

        return adjustRotation(
                rotation,
                playerEyePosition,
                visiblePoint,
                amount,
                directionRotation ->
                        distanceToSqr != distance
                                || Raycast.nearestPoint(
                                                player,
                                                playerEyePosition,
                                                bounds,
                                                directionRotation.directionVector(),
                                                distance,
                                                enabled)
                                        != null);
    }

    static Rotation adjustRotation(
            Rotation rotation,
            Vec3 vector,
            Vec3 position,
            float amount,
            Predicate<Rotation> predicate) {
        Rotation adjustedRotation = rotation.withPitch(Rotation.pitchTo(vector, position));
        Rotation smoothedRotation =
                AimPointSampler.smoothRotation(rotation, adjustedRotation, 0.0f, 180.0f, amount);
        if (predicate.test(smoothedRotation)) {
            return smoothedRotation;
        }

        return predicate.test(rotation) ? rotation : adjustedRotation;
    }

    static Vec3 predictedPosition(Vec3 vector, AABB bounds) {
        Vec3 position =
                new Vec3(
                        Math.clamp(vector.x, bounds.minX, bounds.maxX),
                        Math.clamp(vector.y, bounds.minY, bounds.maxY),
                        Math.clamp(vector.z, bounds.minZ, bounds.maxZ));
        return position.lerp(bounds.getCenter(), 0.1);
    }
}
