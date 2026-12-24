package dev.workutadlc.module.impl.killaura;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * User-editable curve set and multi-point sampler used by the "Custom" KillAura rotation.
 * The curves are stored as five control points each and evaluated with Catmull-Rom interpolation.
 */
public final class CustomRotationProfile {
    public static final int CURVE_POINTS = 5;
    public static final int YAW_CURVE = 0;
    public static final int PITCH_CURVE = 1;
    public static final int SPEED_CURVE = 2;
    public static final int NOISE_CURVE = 3;
    public static final int CURVE_COUNT = 4;

    public static final List<String> CURVE_NAMES = List.of("Yaw Gain", "Pitch Gain", "Speed", "Noise");
    public static final List<String> AIM_ZONES = List.of("Head", "Torso", "Arms", "Legs", "Feet", "Sides");

    private static final float[][] DEFAULTS = {
            {0.18f, 0.32f, 0.48f, 0.66f, 0.88f},
            {0.14f, 0.25f, 0.39f, 0.56f, 0.80f},
            {0.18f, 0.32f, 0.50f, 0.70f, 0.92f},
            {0.12f, 0.28f, 0.42f, 0.24f, 0.08f}
    };

    private static final CustomRotationProfile INSTANCE = new CustomRotationProfile();

    private final float[][] curves = new float[CURVE_COUNT][CURVE_POINTS];

    public record StepResult(
            Rotation rotation,
            float yawGain,
            float pitchGain,
            float yawStep,
            float pitchStep,
            float error,
            float noise
    ) {
    }

    private CustomRotationProfile() {
        resetAll();
    }

    public static CustomRotationProfile get() {
        return INSTANCE;
    }

    public synchronized void copyFrom(CustomRotationProfile other) {
        if (other == null || other == this) {
            return;
        }
        for (int i = 0; i < CURVE_COUNT; i++) {
            System.arraycopy(other.curves[i], 0, this.curves[i], 0, CURVE_POINTS);
        }
    }

    public synchronized void resetCurve(int curve) {
        if (curve < 0 || curve >= CURVE_COUNT) {
            return;
        }
        System.arraycopy(DEFAULTS[curve], 0, this.curves[curve], 0, CURVE_POINTS);
    }

    public synchronized void resetAll() {
        for (int i = 0; i < CURVE_COUNT; i++) {
            System.arraycopy(DEFAULTS[i], 0, this.curves[i], 0, CURVE_POINTS);
        }
    }

    public synchronized float[] curve(int curve) {
        if (curve < 0 || curve >= CURVE_COUNT) {
            return new float[CURVE_POINTS];
        }
        return this.curves[curve].clone();
    }

    public synchronized float point(int curve, int index) {
        if (curve < 0 || curve >= CURVE_COUNT || index < 0 || index >= CURVE_POINTS) {
            return 0.0f;
        }
        return this.curves[curve][index];
    }

    public synchronized void setPoint(int curve, int index, float value) {
        if (curve < 0 || curve >= CURVE_COUNT || index < 0 || index >= CURVE_POINTS) {
            return;
        }
        this.curves[curve][index] = Mth.clamp(value, 0.0f, 1.0f);
    }

    public synchronized float evaluate(int curve, float x) {
        if (curve < 0 || curve >= CURVE_COUNT) {
            return 0.0f;
        }
        return sample(this.curves[curve], x);
    }

    /** Catmull-Rom evaluation over evenly spaced control points, clamped to [0, 1]. */
    public static float sample(float[] curve, float x) {
        if (curve == null || curve.length == 0) {
            return 0.0f;
        }
        if (curve.length == 1) {
            return Mth.clamp(curve[0], 0.0f, 1.0f);
        }
        float t = Mth.clamp(x, 0.0f, 1.0f) * (curve.length - 1);
        int i = Math.min(curve.length - 2, (int) Math.floor(t));
        float f = t - i;
        float p0 = curve[Math.max(0, i - 1)];
        float p1 = curve[i];
        float p2 = curve[i + 1];
        float p3 = curve[Math.min(curve.length - 1, i + 2)];
        float f2 = f * f;
        float f3 = f2 * f;
        float value = 0.5f * (
                2.0f * p1
                        + (-p0 + p2) * f
                        + (2.0f * p0 - 5.0f * p1 + 4.0f * p2 - p3) * f2
                        + (-p0 + 3.0f * p1 - 3.0f * p2 + p3) * f3
        );
        return Mth.clamp(value, 0.0f, 1.0f);
    }

    public synchronized StepResult step(
            float curYaw,
            float curPitch,
            float tgtYaw,
            float tgtPitch,
            float distanceNorm,
            double sensitivity,
            float phase
    ) {
        float dYaw = Mth.wrapDegrees(tgtYaw - curYaw);
        float clampedTgtPitch = Mth.clamp(tgtPitch, -89.0f, 89.0f);
        float dPitch = clampedTgtPitch - curPitch;
        float error = (float) Math.min(1.0, Math.hypot(dYaw, dPitch) / 160.0);

        float yawGain = Mth.lerp(evaluate(YAW_CURVE, error), 0.06f, 0.96f);
        float pitchGain = Mth.lerp(evaluate(PITCH_CURVE, error), 0.05f, 0.92f);

        float speedNorm = evaluate(SPEED_CURVE, Mth.clamp(distanceNorm, 0.0f, 1.0f));
        float maxYawStep = Mth.lerp(speedNorm, 8.0f, 120.0f);
        float maxPitchStep = maxYawStep * 0.72f;

        float phaseNorm = ((phase * 0.045f) % 1.0f + 1.0f) % 1.0f;
        float noiseAmp = evaluate(NOISE_CURVE, phaseNorm) * 1.1f;
        float noiseYaw = (float) (Math.sin(phase * 0.73f) * 0.65 + Math.sin(phase * 0.29f + 0.9) * 0.35) * noiseAmp;
        float noisePitch = (float) (Math.cos(phase * 0.61f) * 0.60 + Math.sin(phase * 0.37f + 1.7) * 0.40) * noiseAmp * 0.75f;

        float stepYaw = dYaw * yawGain + noiseYaw * Math.min(1.0f, Math.abs(dYaw) / 2.0f + 0.25f);
        float stepPitch = dPitch * pitchGain + noisePitch * Math.min(1.0f, Math.abs(dPitch) / 2.0f + 0.25f);
        stepYaw = Mth.clamp(stepYaw, -maxYawStep, maxYawStep);
        stepPitch = Mth.clamp(stepPitch, -maxPitchStep, maxPitchStep);

        double s = Mth.clamp(sensitivity, 0.05, 2.0) * 0.6 + 0.2;
        double gcd = s * s * s * 8.0 * 0.15;
        if (gcd > 1.0e-5) {
            stepYaw = (float) (Math.round(stepYaw / gcd) * gcd);
            stepPitch = (float) (Math.round(stepPitch / gcd) * gcd);
            if (Math.abs(stepYaw) < 1.0e-5 && Math.abs(dYaw) > gcd * 0.75) {
                stepYaw = Math.copySign((float) gcd, dYaw);
            }
            if (Math.abs(stepPitch) < 1.0e-5 && Math.abs(dPitch) > gcd * 0.75) {
                stepPitch = Math.copySign((float) gcd, dPitch);
            }
        }

        float nextYaw = Mth.wrapDegrees(curYaw + stepYaw);
        float nextPitch = Mth.clamp(curPitch + stepPitch, -89.5f, 89.5f);
        return new StepResult(
                new Rotation(nextYaw, nextPitch),
                yawGain,
                pitchGain,
                stepYaw,
                stepPitch,
                error,
                noiseAmp
        );
    }

    public static int multiPointIndex(int count, long tick, int holdTicks) {
        if (count <= 0) {
            return 0;
        }
        int hold = Math.max(1, holdTicks);
        long segment = Math.floorDiv(tick, hold);
        return (int) Math.floorMod(segment, count);
    }

    public static Vec3 selectMultiPoint(AABB box, Set<String> zones, long tick, int holdTicks) {
        List<Vec3> points = multiPoints(box, zones);
        return points.get(multiPointIndex(points.size(), tick, holdTicks));
    }

    /** Builds the active multi-point aim cloud across the selected hitbox zones. */
    public static List<Vec3> multiPoints(AABB box, Set<String> zones) {
        if (box == null) {
            return List.of(Vec3.ZERO);
        }
        double cx = box.getCenter().x;
        double cz = box.getCenter().z;
        double w = Math.max(0.01, box.getXsize());
        double h = Math.max(0.01, box.getYsize());
        double d = Math.max(0.01, box.getZsize());

        ArrayList<Vec3> points = new ArrayList<>();
        if (zones == null || zones.isEmpty()) {
            points.add(box.getCenter());
            return points;
        }
        if (zones.contains("Head")) {
            add(points, box, cx, box.minY + h * 0.86, cz);
            add(points, box, cx - w * 0.11, box.minY + h * 0.84, cz + d * 0.08);
            add(points, box, cx + w * 0.11, box.minY + h * 0.84, cz - d * 0.08);
        }
        if (zones.contains("Torso")) {
            add(points, box, cx, box.minY + h * 0.62, cz);
            add(points, box, cx - w * 0.16, box.minY + h * 0.60, cz);
            add(points, box, cx + w * 0.16, box.minY + h * 0.60, cz);
        }
        if (zones.contains("Arms")) {
            add(points, box, cx - w * 0.38, box.minY + h * 0.58, cz);
            add(points, box, cx + w * 0.38, box.minY + h * 0.58, cz);
        }
        if (zones.contains("Legs")) {
            add(points, box, cx - w * 0.16, box.minY + h * 0.28, cz);
            add(points, box, cx + w * 0.16, box.minY + h * 0.28, cz);
        }
        if (zones.contains("Feet")) {
            add(points, box, cx - w * 0.12, box.minY + h * 0.07, cz + d * 0.16);
            add(points, box, cx + w * 0.12, box.minY + h * 0.07, cz - d * 0.16);
        }
        if (zones.contains("Sides")) {
            add(points, box, cx - w * 0.44, box.minY + h * 0.46, cz + d * 0.22);
            add(points, box, cx + w * 0.44, box.minY + h * 0.46, cz - d * 0.22);
        }
        if (points.isEmpty()) {
            points.add(box.getCenter());
        }
        return points;
    }

    private static void add(List<Vec3> points, AABB box, double x, double y, double z) {
        points.add(new Vec3(
                Mth.clamp(x, box.minX, box.maxX),
                Mth.clamp(y, box.minY, box.maxY),
                Mth.clamp(z, box.minZ, box.maxZ)
        ));
    }

    public synchronized JsonObject toJson() {
        JsonObject root = new JsonObject();
        JsonArray all = new JsonArray();
        for (int i = 0; i < CURVE_COUNT; i++) {
            JsonArray curve = new JsonArray();
            for (int j = 0; j < CURVE_POINTS; j++) {
                curve.add(this.curves[i][j]);
            }
            all.add(curve);
        }
        root.add("curves", all);
        return root;
    }

    public synchronized void fromJson(JsonObject root) {
        resetAll();
        if (root == null || !root.has("curves") || !root.get("curves").isJsonArray()) {
            return;
        }
        JsonArray all = root.getAsJsonArray("curves");
        for (int i = 0; i < CURVE_COUNT && i < all.size(); i++) {
            JsonElement element = all.get(i);
            if (!element.isJsonArray()) {
                continue;
            }
            JsonArray curve = element.getAsJsonArray();
            for (int j = 0; j < CURVE_POINTS && j < curve.size(); j++) {
                try {
                    this.curves[i][j] = Mth.clamp(curve.get(j).getAsFloat(), 0.0f, 1.0f);
                } catch (Exception ignored) {
                }
            }
        }
    }
}
