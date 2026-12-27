package dev.workutadlc.module.impl.killaura;

import dev.workutadlc.module.impl.killaura.Rotation;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

final class AimPointTracker {
    private AimPointTracker() {}

    static Vec3 aimPoint(Vec3 vector, AABB bounds, float amount) {
        Vec3 boundsCenter = bounds.getCenter();
        return vector.distanceToSqr(boundsCenter) <= amount * amount
                ? boundsCenter
                : new Vec3(
                        Mth.clamp(vector.x, bounds.minX, bounds.maxX),
                        Mth.clamp(vector.y, bounds.minY, bounds.maxY),
                        Mth.clamp(vector.z, bounds.minZ, bounds.maxZ));
    }
}
