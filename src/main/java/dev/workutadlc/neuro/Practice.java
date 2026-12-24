package dev.workutadlc.neuro;

import static dev.workutadlc.neuro.NeuroModel.Scene;

/** One accepted hit per position. Waiting ticks are excluded from training. */
final class Practice {
    static final int RECOMMENDED=2_000;
    static final double CAMERA_LIFT=48;
    static final double RANGE=9;
    static final int DELAY=5;
    private int cooldown;
    private int round;

    // Interleave tracking, cover and quick flicks.
    private static final Scene[] PATTERN={Scene.OPEN,Scene.MOVING,Scene.SLAB,Scene.ANGLES,
            Scene.WALL,Scene.MOVING,Scene.DISTANCE,Scene.STAIRS,Scene.OPEN,Scene.MOVING};
    Scene scene() { return PATTERN[round%PATTERN.length]; }
    int round() { return round; }
    boolean waiting() { return cooldown>0; }

    boolean strike() {
        if (waiting()) return false;
        cooldown=DELAY;
        return true;
    }

    boolean advance() {
        if (!waiting() || --cooldown>0) return false;
        round++;
        return true;
    }

    // The feet and head both stay inside the camera's vertical +/-2 block band.
    double height() {
        return switch (scene()) {
            case OPEN -> round==0 ? -.9 : -.35;
            case SLAB -> -1.65;
            case STAIRS -> -1.3;
            case WALL -> -.65;
            case MOVING -> -1.15;
            case DISTANCE -> -2;
            case ANGLES -> .15;
        };
    }

    double radius() {
        return switch (scene()) {
            case DISTANCE -> (round/10)%2==0 ? 5.25 : 7;
            case MOVING -> 5.85;
            case ANGLES -> 6.6;
            default -> 6;
        };
    }

    double angle(double initial, int age) {
        double sign=round%2==0 ? 1 : -1;
        return scene()==Scene.MOVING ? initial+sign*.39*Math.sin(.15*age+.45*Math.sin(.08*age)) : initial;
    }

    // Project camera-relative coordinates. Keep a margin for the HUD and view bob.
    static boolean visible(org.joml.Matrix4fc projection, double x, double y, double z, boolean full) {
        var point=new org.joml.Vector4f();
        for (float dx:new float[]{-.30f,.30f}) {
            for (float dz:new float[]{-.30f,.30f}) {
                for (float dy:new float[]{full ? 0f : 1.05f, full ? 1.8f : 1.55f}) {
                    point.set((float)x+dx,(float)y+dy,(float)z+dz,1).mul(projection);
                    if (!(point.w>.05f && Math.abs(point.x)<.94f*point.w &&
                            Math.abs(point.y)<.94f*point.w)) return false;
                }
            }
        }
        return true;
    }

    double jump(int age) {
        if (scene()!=Scene.MOVING) return 0;
        double t=(age%29)/13.0;
        return t<1 ? 1.92*t*(1-t) : 0;
    }
}