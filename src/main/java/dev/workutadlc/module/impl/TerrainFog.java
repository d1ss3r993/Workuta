package dev.workutadlc.module.impl;

import net.minecraft.client.renderer.fog.FogData;

/** Snapshot of Minecraft fog.glsl for geometry drawn with the unfogged debug quad pipeline. */
record TerrainFog(float near, float far, float renderNear, float renderFar, float opacity) {
    static TerrainFog from(FogData data) {
        if (data == null || data.color == null) return new TerrainFog(0,0,0,0,0);
        return new TerrainFog(data.environmentalStart, data.environmentalEnd,
                data.renderDistanceStart, data.renderDistanceEnd, Math.clamp(data.color.w,0f,1f));
    }

    private static float ramp(float distance, float start, float end) {
        if (distance <= start) return 0;
        if (distance >= end) return 1;
        return (distance-start)/(end-start);
    }

    float visibility(float x, float y, float z) {
        if (opacity == 0) return 1;
        float horizontal=x*x+z*z;
        float spherical=(float)Math.sqrt(horizontal+y*y);
        float cylindrical=Math.max((float)Math.sqrt(horizontal),Math.abs(y));
        return 1-opacity*Math.max(ramp(spherical,near,far),ramp(cylindrical,renderNear,renderFar));
    }

    boolean hiddenBeyond(float distance) {
        return opacity>=1 && distance>Math.min(Math.max(near,far),Math.max(renderNear,renderFar));
    }
}
