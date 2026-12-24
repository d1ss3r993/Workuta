package dev.workutadlc.module.impl.killaura;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.ClipContext.Block;
import net.minecraft.world.level.ClipContext.Fluid;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult.Type;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

public final class Raycast {
    public static List<Vec3> samplePoints(
            LocalPlayer player,
            Entity entity,
            AABB bounds,
            int index,
            double distance,
            boolean enabled,
            Predicate<BlockState> predicate) {
        ArrayList<Vec3> positions = new ArrayList<>();
        Vec3 vector = player.getEyePosition(1.0f);
        double value = bounds.minX + 0.07999999821186066;
        double maxX = bounds.maxX - 0.07999999821186066;
        double minZ = bounds.minZ + 0.07999999821186066;
        double maxZ = bounds.maxZ - 0.07999999821186066;
        if (value > maxX) {
            double centerX = (bounds.minX + bounds.maxX) * 0.5;
            value = centerX;
            maxX = centerX;
        }

        if (minZ > maxZ) {
            double centerZ = (bounds.minZ + bounds.maxZ) * 0.5;
            minZ = centerZ;
            maxZ = centerZ;
        }

        double horizontalSpan = maxX - value;
        double horizontalStep = horizontalSpan > 1.0E-5 ? horizontalSpan / index : 1.0;
        double verticalSpan = bounds.maxY - bounds.minY;
        double verticalStep = verticalSpan > 1.0E-5 ? verticalSpan / 12.0 : 1.0;

        for (double boundsMinY = bounds.minY;
                boundsMinY < bounds.maxY;
                boundsMinY += verticalStep) {
            if (!(boundsMinY < entity.getY()) && !(boundsMinY > bounds.maxY)) {
                for (double horizontalOffset = 0.0;
                        horizontalOffset < horizontalSpan
                                || horizontalSpan <= 1.0E-5 && horizontalOffset == 0.0;
                        horizontalOffset += horizontalStep) {
                    positions.add(new Vec3(value, boundsMinY, minZ + horizontalOffset));
                    positions.add(new Vec3(maxX, boundsMinY, minZ + horizontalOffset));
                    positions.add(new Vec3(value + horizontalOffset, boundsMinY, minZ));
                    positions.add(new Vec3(value + horizontalOffset, boundsMinY, maxZ));
                    if (horizontalSpan <= 1.0E-5) {
                        break;
                    }
                }

                positions.add(new Vec3(maxX, boundsMinY, maxZ));
            }
        }

        if (positions.isEmpty()) {
            positions.add(bounds.getCenter());
        }

        boolean allowed =
                enabled
                        && positions.stream()
                                .anyMatch(
                                        position ->
                                                unobstructed(player, vector, position, predicate));
        ArrayList<Vec3> points = new ArrayList<>();

        for (Vec3 samplePoint : positions) {
            if ((!enabled || !allowed || unobstructed(player, vector, samplePoint, predicate))
                    && traceEntity(player, entity, vector, samplePoint, distance) != null) {
                points.add(samplePoint);
            }
        }

        return points.isEmpty() ? positions : points;
    }

    public static boolean unobstructed(
            LocalPlayer player, Vec3 vector, Vec3 position, Predicate<BlockState> predicate) {
        BlockHitResult blockHit = traceBlocks(player, vector, position, predicate);
        return blockHit == null || blockHit.getType() == Type.MISS;
    }

    public static EntityHitResult findHit(
            LocalPlayer player,
            Entity entity,
            Vec3 vector,
            Rotation rotation,
            double distance,
            boolean enabled,
            Predicate<BlockState> predicate) {
        if (entity == null) {
            return null;
        }

        Vec3 rotationDirectionVector = rotation.directionVector();
        Vec3 rayEnd = vector.add(rotationDirectionVector.scale(distance));
        double value = distance * distance;
        net.minecraft.world.phys.HitResult hitResult = null;
        if (!enabled) {
            hitResult = traceBlocks(player, vector, rayEnd, predicate);
            if (hitResult != null && hitResult.getType() != Type.MISS) {
                value = hitResult.getLocation().distanceToSqr(vector);
            }
        }

        EntityHitResult entityHit = traceEntity(player, entity, vector, rayEnd, distance);
        if (entityHit == null) {
            return null;
        }

        double distanceToSqr = vector.distanceToSqr(entityHit.getLocation());
        return distanceToSqr <= value && distanceToSqr <= distance * distance ? entityHit : null;
    }

    public static Entity pickEntity(
            LocalPlayer player,
            Rotation rotation,
            double distance,
            boolean enabled,
            Predicate<Entity> predicate) {
        Vec3 vector = player.getEyePosition(1.0f);
        Vec3 rotationDirectionVector = rotation.directionVector();
        double value = distance * distance;
        if (!enabled) {
            Vec3 rayEnd = vector.add(rotationDirectionVector.scale(distance));
            BlockHitResult blockHit =
                    player.level()
                            .clip(
                                    new ClipContext(
                                            vector, rayEnd, Block.OUTLINE, Fluid.NONE, player));
            if (blockHit.getType() != Type.MISS) {
                value = blockHit.getLocation().distanceToSqr(vector);
            }
        }

        double hitDistance = Math.sqrt(value);
        Vec3 clippedEnd = vector.add(rotationDirectionVector.scale(hitDistance));
        AABB bounds =
                player.getBoundingBox()
                        .expandTowards(rotationDirectionVector.scale(hitDistance))
                        .inflate(1.0);
        EntityHitResult entityHit =
                ProjectileUtil.getEntityHitResult(
                        player,
                        vector,
                        clippedEnd,
                        bounds,
                        entity ->
                                !entity.isSpectator()
                                        && entity.isPickable()
                                        && (predicate == null || predicate.test(entity)),
                        value);
        return entityHit != null ? entityHit.getEntity() : null;
    }

    public static EntityHitResult traceEntity(
            Entity entity, Entity candidateEntity, Vec3 vector, Vec3 position, double distance) {
        Vec3 hitPoint = clipBox(candidateEntity.getBoundingBox(), vector, position, distance);
        return hitPoint != null
                        && (hitPoint.equals(vector)
                                || candidateEntity.getRootVehicle() != entity.getRootVehicle())
                ? new EntityHitResult(candidateEntity, hitPoint)
                : null;
    }

    public static Vec3 clipBox(AABB bounds, Vec3 vector, Vec3 position, double mouseY) {
        if (bounds.contains(vector)) {
            return vector;
        }

        Vec3 intersection = bounds.clip(vector, position).orElse(null);
        return intersection != null && vector.distanceToSqr(intersection) <= mouseY * mouseY
                ? intersection
                : null;
    }

    public static BlockHitResult traceBlocks(
            LocalPlayer player, Vec3 vector, Vec3 position, Predicate<BlockState> predicate) {
        Level level = player.level();
        if (predicate == null) {
            return level.clip(new ClipContext(vector, position, Block.OUTLINE, Fluid.NONE, player));
        } else if (vector.equals(position)) {
            return BlockHitResult.miss(position, Direction.UP, BlockPos.containing(position));
        } else {
            CollisionContext collisionContext = CollisionContext.of(player);
            return BlockGetter.traverseBlocks(
                    vector,
                    position,
                    null,
                    (value, blockPos) -> {
                        BlockState blockState = level.getBlockState(blockPos);
                        if (!blockState.isAir() && !predicate.test(blockState)) {
                            VoxelShape voxelShape =
                                    Block.OUTLINE.get(
                                            blockState, level, blockPos, collisionContext);
                            return level.clipWithInteractionOverride(
                                    vector, position, blockPos, voxelShape, blockState);
                        }

                        return null;
                    },
                    ignoredBlock ->
                            BlockHitResult.miss(
                                    position, Direction.UP, BlockPos.containing(position)));
        }
    }

    public static Vec3 visiblePoint(
            LocalPlayer player,
            Vec3 vector,
            AABB bounds,
            double distance,
            Vec3 position,
            boolean enabled) {
        if (bounds.contains(vector)) {
            return vector.add(player.getLookAngle());
        } else if (bounds.distanceToSqr(vector) > distance * distance) {
            return null;
        } else {
            AABB insetBounds =
                    bounds.deflate(
                            Math.min(
                                    0.001,
                                    Math.min(
                                                    bounds.getXsize(),
                                                    Math.min(bounds.getYsize(), bounds.getZsize()))
                                            * 0.25));
            Vec3 clampedPoint = clampToBox(insetBounds, position);
            Vec3 initialDirection = clampedPoint.subtract(vector).normalize();
            if (nearestPoint(player, vector, bounds, initialDirection, distance, enabled) != null) {
                return clampedPoint;
            }

            Vec3 bestPoint = null;
            double value = -1.7976931348623157E308;

            for (int i = 0; i <= 4; i++) {
                for (int j = 0; j <= 9; j++) {
                    double sampleY =
                            j == 9
                                    ? Mth.clamp(vector.y, insetBounds.minY, insetBounds.maxY)
                                    : Mth.lerp(j / 8.0, insetBounds.minY, insetBounds.maxY);

                    for (int k = 0; k <= 4; k++) {
                        if (i == 0 || i == 4 || j == 0 || j >= 8 || k == 0 || k == 4) {
                            Vec3 candidatePoint =
                                    new Vec3(
                                            Mth.lerp(i / 4.0, insetBounds.minX, insetBounds.maxX),
                                            sampleY,
                                            Mth.lerp(k / 4.0, insetBounds.minZ, insetBounds.maxZ));
                            Vec3 candidateDirection = candidatePoint.subtract(vector).normalize();
                            double dot = initialDirection.dot(candidateDirection);
                            if (dot > value
                                    && nearestPoint(
                                                    player,
                                                    vector,
                                                    bounds,
                                                    candidateDirection,
                                                    distance,
                                                    enabled)
                                            != null) {
                                bestPoint = candidatePoint;
                                value = dot;
                            }
                        }
                    }
                }
            }

            if (bestPoint != null) {
                return bestPoint;
            }

            Vec3 adjustedPoint = clampToBox(insetBounds, vector);
            return nearestPoint(
                                    player,
                                    vector,
                                    bounds,
                                    adjustedPoint.subtract(vector).normalize(),
                                    distance,
                                    enabled)
                            != null
                    ? adjustedPoint
                    : null;
        }
    }

    public static Vec3 closestIntersection(
            Vec3 vector, AABB bounds, Vec3 position, double distance) {
        Vec3 nearestPoint = clampToBox(bounds, position);
        if (!(bounds.distanceToSqr(vector) > distance * distance) && !bounds.contains(vector)) {
            Vec3 rayEnd = vector.add(nearestPoint.subtract(vector).normalize().scale(distance));
            if (clipBox(bounds, vector, rayEnd, distance) != null) {
                return nearestPoint;
            }

            double value =
                    Math.min(
                            0.001,
                            Math.min(
                                            bounds.getXsize(),
                                            Math.min(bounds.getYsize(), bounds.getZsize()))
                                    * 0.25);
            return clampToBox(bounds.deflate(value), vector);
        }

        return nearestPoint;
    }

    static Vec3 clampToBox(AABB bounds, Vec3 vector) {
        return new Vec3(
                Mth.clamp(vector.x, bounds.minX, bounds.maxX),
                Mth.clamp(vector.y, bounds.minY, bounds.maxY),
                Mth.clamp(vector.z, bounds.minZ, bounds.maxZ));
    }

    public static Vec3 nearestPoint(
            LocalPlayer player,
            Vec3 vector,
            AABB bounds,
            Vec3 position,
            double distance,
            boolean enabled) {
        Vec3 clippedPoint = clipBox(bounds, vector, vector.add(position.scale(distance)), distance);
        return clippedPoint == null || !enabled && hasLineOfSight(player, vector, clippedPoint)
                ? null
                : clippedPoint;
    }

    static boolean hasLineOfSight(LocalPlayer player, Vec3 vector, Vec3 position) {
        Vec3 rayDirection = position.subtract(vector).normalize();
        Vec3 referenceAxis =
                Math.abs(rayDirection.y) > 0.99 ? new Vec3(1.0, 0.0, 0.0) : new Vec3(0.0, 1.0, 0.0);
        Vec3 horizontalAxis = rayDirection.cross(referenceAxis).normalize().scale(0.05);
        Vec3 verticalAxis = rayDirection.cross(horizontalAxis);
        CollisionContext collisionContext = CollisionContext.of(player);

        for (Vec3 rayOffset :
                new Vec3[] {
                    Vec3.ZERO,
                    horizontalAxis,
                    horizontalAxis.reverse(),
                    verticalAxis,
                    verticalAxis.reverse()
                }) {
            Vec3 shiftedOrigin = vector.add(rayOffset);
            Vec3 shiftedTarget = position.add(rayOffset);
            boolean present =
                    BlockGetter.traverseBlocks(
                            shiftedOrigin,
                            shiftedTarget,
                            player.level(),
                            (level, blockPos) -> {
                                BlockState blockState = level.getBlockState(blockPos);
                                return !blockState
                                                        .getCollisionShape(
                                                                level, blockPos, collisionContext)
                                                        .isEmpty()
                                                && blockState
                                                                .getShape(
                                                                        level,
                                                                        blockPos,
                                                                        collisionContext)
                                                                .clip(
                                                                        shiftedOrigin,
                                                                        shiftedTarget,
                                                                        blockPos)
                                                        != null
                                        ? Boolean.TRUE
                                        : null;
                            },
                            ignoredLevel -> false);
            if (present) {
                return true;
            }
        }

        return false;
    }

    Raycast() {}
}
