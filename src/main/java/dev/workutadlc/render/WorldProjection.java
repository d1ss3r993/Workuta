package dev.workutadlc.render;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/**
 * Shared 3D world-to-logical-dp projection helper for Material You Expressive world visuals.
 * Uses scalar matrix multiplication to guarantee zero heap allocations per vertex on hot paths.
 */
public final class WorldProjection {
    public record Projected(float x, float y, float w, double distance) {
    }

    private WorldProjection() {
    }

    public static Projected project(
            double wx,
            double wy,
            double wz,
            Vec3 camPos,
            Matrix4f viewProj,
            float logicalW,
            float logicalH
    ) {
        float rx = (float) (wx - camPos.x);
        float ry = (float) (wy - camPos.y);
        float rz = (float) (wz - camPos.z);
        float clipX = viewProj.m00() * rx + viewProj.m10() * ry + viewProj.m20() * rz + viewProj.m30();
        float clipY = viewProj.m01() * rx + viewProj.m11() * ry + viewProj.m21() * rz + viewProj.m31();
        float clipW = viewProj.m03() * rx + viewProj.m13() * ry + viewProj.m23() * rz + viewProj.m33();
        if (clipW <= 0.02f) {
            return null;
        }
        float invW = 1.0f / clipW;
        float sx = ((clipX * invW) * 0.5f + 0.5f) * logicalW;
        float sy = (0.5f - (clipY * invW) * 0.5f) * logicalH;
        double dist = Math.sqrt((double) rx * rx + (double) ry * ry + (double) rz * rz);
        return new Projected(sx, sy, clipW, dist);
    }

    /**
     * Zero-allocation projection into {@code outXYD[offset .. offset+2]} (screenX, screenY, distance).
     */
    public static boolean projectInto(
            double wx,
            double wy,
            double wz,
            Vec3 camPos,
            Matrix4f viewProj,
            float logicalW,
            float logicalH,
            float[] outXYD,
            int offset
    ) {
        float rx = (float) (wx - camPos.x);
        float ry = (float) (wy - camPos.y);
        float rz = (float) (wz - camPos.z);
        float clipX = viewProj.m00() * rx + viewProj.m10() * ry + viewProj.m20() * rz + viewProj.m30();
        float clipY = viewProj.m01() * rx + viewProj.m11() * ry + viewProj.m21() * rz + viewProj.m31();
        float clipW = viewProj.m03() * rx + viewProj.m13() * ry + viewProj.m23() * rz + viewProj.m33();
        if (clipW <= 0.02f) {
            return false;
        }
        float invW = 1.0f / clipW;
        outXYD[offset] = ((clipX * invW) * 0.5f + 0.5f) * logicalW;
        outXYD[offset + 1] = (0.5f - (clipY * invW) * 0.5f) * logicalH;
        outXYD[offset + 2] = (float) Math.sqrt((double) rx * rx + (double) ry * ry + (double) rz * rz);
        return true;
    }

    public static float perspectiveSize(double dist, float baseSize, float minSize, float maxSize) {
        return Mth.clamp((float) (baseSize * 6.0 / Math.max(1.2, dist)), minSize, maxSize);
    }

    public static boolean isOnScreen(Projected p, float logicalW, float logicalH, float margin) {
        if (p == null || !Float.isFinite(p.x()) || !Float.isFinite(p.y())) {
            return false;
        }
        return p.x() >= -margin && p.x() <= logicalW + margin
                && p.y() >= -margin && p.y() <= logicalH + margin;
    }
}
