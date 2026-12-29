package dev.workutadlc.module.impl.killaura;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * User-editable curve set, easing/interpolation settings and multi-point sampler used by the
 * "Custom" KillAura rotation. Curves are stored as five control points each and evaluated with
 * Catmull-Rom interpolation.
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
    public static final List<String> EASINGS = List.of(
            "Linear", "Ease In", "Ease Out", "Ease In Out", "Sine",
            "Sigmoid", "Smoothstep", "Expo", "Back", "Elastic"
    );

    public static final float MIN_YAW_ACCEL = 0.0f;
    public static final float MAX_YAW_ACCEL = 1.0f;
    public static final float MIN_PITCH_ACCEL = 0.0f;
    public static final float MAX_PITCH_ACCEL = 1.0f;
    public static final float MIN_INTERP_SPEED = 0.2f;
    public static final float MAX_INTERP_SPEED = 2.0f;
    public static final float MIN_SMOOTHNESS = 0.0f;
    public static final float MAX_SMOOTHNESS = 0.9f;
    public static final float MIN_SPEED = 2.0f;
    public static final float MAX_SPEED_MIN = 40.0f;
    public static final float MIN_SPEED_MAX = 20.0f;
    public static final float MAX_SPEED_MAX = 180.0f;
    public static final float MIN_OVERSHOOT = 0.0f;
    public static final float MAX_OVERSHOOT = 1.0f;
    public static final float MIN_NO_STOP = 0.0f;
    public static final float MAX_NO_STOP = 1.0f;
    public static final float MIN_POINT_HOLD = 1.0f;
    public static final float MAX_POINT_HOLD = 20.0f;

    private static final float[][] DEFAULTS = {
            {0.18f, 0.32f, 0.48f, 0.66f, 0.88f},
            {0.14f, 0.25f, 0.39f, 0.56f, 0.80f},
            {0.18f, 0.32f, 0.50f, 0.70f, 0.92f},
            {0.12f, 0.28f, 0.42f, 0.24f, 0.08f}
    };

    /** These templates only replace the four control curves. */
    public enum Template {
        BALANCED(DEFAULTS),
        QUICK(new float[][] {
                {.22f,.55f,.8f,.94f,1f}, {.08f,.18f,.32f,.48f,.62f},
                {.35f,.56f,.8f,.94f,1f}, {.04f,.18f,.25f,.18f,.05f}
        }),
        STEADY(new float[][] {
                {.09f,.17f,.31f,.48f,.72f}, {.06f,.14f,.21f,.39f,.56f},
                {.08f,.17f,.39f,.55f,.72f}, {0,0,0,0,0}
        }),
        VERTICAL(new float[][] {
                {.12f,.23f,.42f,.66f,.86f}, {.19f,.38f,.59f,.78f,.92f},
                {.24f,.36f,.54f,.68f,.83f}, {.02f,.11f,.19f,.11f,.02f}
        });

        private final float[][] points;
        Template(float[][] points) { this.points = points; }
        public float sample(int curve, float x) { return CustomRotationProfile.sample(points[curve],x); }
    }

    public synchronized boolean matches(Template template) {
        return java.util.Arrays.deepEquals(curves,template.points);
    }

    public synchronized void applyTemplate(Template template) {
        for (int i=0;i<CURVE_COUNT;i++) {
            System.arraycopy(template.points[i],0,curves[i],0,CURVE_POINTS);
        }
    }

    private static final String DEFAULT_EASING = "Ease Out";
    private static final float DEFAULT_YAW_ACCEL = 0.55f;
    private static final float DEFAULT_PITCH_ACCEL = 0.50f;
    private static final float DEFAULT_INTERP_SPEED = 1.0f;
    private static final float DEFAULT_SMOOTHNESS = 0.20f;
    private static final float DEFAULT_MIN_SPEED = 8.0f;
    private static final float DEFAULT_MAX_SPEED = 120.0f;
    private static final float DEFAULT_OVERSHOOT = 0.5f;
    private static final float DEFAULT_NO_STOP = 0.35f;
    private static final float DEFAULT_POINT_HOLD = 6.0f;

    private static final CustomRotationProfile INSTANCE = new CustomRotationProfile();

    private final float[][] curves = new float[CURVE_COUNT][CURVE_POINTS];
    private final Set<String> aimZones = new LinkedHashSet<>();
    private String easing = DEFAULT_EASING;
    private float yawAccel = DEFAULT_YAW_ACCEL;
    private float pitchAccel = DEFAULT_PITCH_ACCEL;
    private float interpSpeed = DEFAULT_INTERP_SPEED;
    private float smoothness = DEFAULT_SMOOTHNESS;
    private float minSpeed = DEFAULT_MIN_SPEED;
    private float maxSpeed = DEFAULT_MAX_SPEED;
    private boolean noStop = false;
    private float noStopStrength = DEFAULT_NO_STOP;
    private boolean overshoot = false;
    private float overshootAmount = DEFAULT_OVERSHOOT;
    private boolean wholeHitbox = false;
    private float pointHold = DEFAULT_POINT_HOLD;
    public static final List<String> POINT_PATHS = List.of("Cycle", "Bounce", "Shuffle", "Glide");
    private String pointPath = "Cycle";
    private List<Vec3> localPoints;
    private int[] shuffled;
    private AABB previewBox;
    private List<Vec3> previewPoints;
    private static final AABB UNIT_BOX = new AABB(0,0,0,1,1,1);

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

    static JsonObject normalized(JsonObject input) {
        var isolated = new CustomRotationProfile();
        isolated.fromJson(input);
        return isolated.toJson();
    }

    public synchronized void copyFrom(CustomRotationProfile other) {
        if (other == null || other == this) {
            return;
        }
        for (int i = 0; i < CURVE_COUNT; i++) {
            System.arraycopy(other.curves[i], 0, this.curves[i], 0, CURVE_POINTS);
        }
        this.easing = other.easing;
        this.yawAccel = other.yawAccel;
        this.pitchAccel = other.pitchAccel;
        this.interpSpeed = other.interpSpeed;
        this.smoothness = other.smoothness;
        this.minSpeed = other.minSpeed;
        this.maxSpeed = other.maxSpeed;
        this.noStop = other.noStop;
        this.noStopStrength = other.noStopStrength;
        this.overshoot = other.overshoot;
        this.overshootAmount = other.overshootAmount;
        this.wholeHitbox = other.wholeHitbox;
        this.pointHold = other.pointHold;
        this.pointPath = other.pointPath;
        this.localPoints = null;
        this.aimZones.clear();
        this.aimZones.addAll(other.aimZones);
    }

    public synchronized void resetCurve(int curve) {
        if (curve < 0 || curve >= CURVE_COUNT) {
            return;
        }
        System.arraycopy(DEFAULTS[curve], 0, this.curves[curve], 0, CURVE_POINTS);
    }

    public synchronized void resetCurves() {
        for (int i = 0; i < CURVE_COUNT; i++) {
            System.arraycopy(DEFAULTS[i], 0, this.curves[i], 0, CURVE_POINTS);
        }
    }

    public synchronized void resetSettings() {
        this.easing = DEFAULT_EASING;
        this.yawAccel = DEFAULT_YAW_ACCEL;
        this.pitchAccel = DEFAULT_PITCH_ACCEL;
        this.interpSpeed = DEFAULT_INTERP_SPEED;
        this.smoothness = DEFAULT_SMOOTHNESS;
        this.minSpeed = DEFAULT_MIN_SPEED;
        this.maxSpeed = DEFAULT_MAX_SPEED;
        this.noStop = false;
        this.noStopStrength = DEFAULT_NO_STOP;
        this.overshoot = false;
        this.overshootAmount = DEFAULT_OVERSHOOT;
        this.wholeHitbox = false;
        this.pointHold = DEFAULT_POINT_HOLD;
        this.pointPath = "Cycle";
        this.localPoints = null;
        this.aimZones.clear();
        this.aimZones.addAll(List.of("Head", "Torso", "Arms", "Legs"));
    }

    public synchronized void resetAll() {
        resetCurves();
        resetSettings();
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
        if (Float.isFinite(value)) this.curves[curve][index] = Mth.clamp(value, 0.0f, 1.0f);
    }

    public synchronized float evaluate(int curve, float x) {
        if (curve < 0 || curve >= CURVE_COUNT) {
            return 0.0f;
        }
        return sample(this.curves[curve], x);
    }

    public synchronized String easing() {
        return this.easing;
    }

    public synchronized void setEasing(String easingMode) {
        if (easingMode == null || !EASINGS.contains(easingMode)) {
            return;
        }
        this.easing = easingMode;
    }

    public synchronized float yawAccel() {
        return this.yawAccel;
    }

    public synchronized void setYawAccel(float value) {
        this.yawAccel = Mth.clamp(value, MIN_YAW_ACCEL, MAX_YAW_ACCEL);
    }

    public synchronized float pitchAccel() {
        return this.pitchAccel;
    }

    public synchronized void setPitchAccel(float value) {
        this.pitchAccel = Mth.clamp(value, MIN_PITCH_ACCEL, MAX_PITCH_ACCEL);
    }

    public synchronized float interpSpeed() {
        return this.interpSpeed;
    }

    public synchronized void setInterpSpeed(float value) {
        this.interpSpeed = Mth.clamp(value, MIN_INTERP_SPEED, MAX_INTERP_SPEED);
    }

    public synchronized float smoothness() {
        return this.smoothness;
    }

    public synchronized void setSmoothness(float value) {
        this.smoothness = Mth.clamp(value, MIN_SMOOTHNESS, MAX_SMOOTHNESS);
    }

    public synchronized float minSpeed() {
        return this.minSpeed;
    }

    public synchronized void setMinSpeed(float value) {
        this.minSpeed = Mth.clamp(value, MIN_SPEED, MAX_SPEED_MIN);
        if (this.maxSpeed <= this.minSpeed + 1.0f) {
            this.maxSpeed = Math.min(MAX_SPEED_MAX, this.minSpeed + 1.0f);
        }
    }

    public synchronized float maxSpeed() {
        return this.maxSpeed;
    }

    public synchronized void setMaxSpeed(float value) {
        this.maxSpeed = Mth.clamp(value, MIN_SPEED_MAX, MAX_SPEED_MAX);
        if (this.maxSpeed <= this.minSpeed + 1.0f) {
            this.minSpeed = Math.max(MIN_SPEED, this.maxSpeed - 1.0f);
        }
    }

    public synchronized boolean noStop() {
        return this.noStop;
    }

    public synchronized void setNoStop(boolean value) {
        this.noStop = value;
    }

    public synchronized float noStopStrength() {
        return this.noStopStrength;
    }

    public synchronized void setNoStopStrength(float value) {
        this.noStopStrength = Mth.clamp(value, MIN_NO_STOP, MAX_NO_STOP);
    }

    public synchronized boolean overshoot() {
        return this.overshoot;
    }

    public synchronized void setOvershoot(boolean value) {
        this.overshoot = value;
    }

    public synchronized float overshootAmount() {
        return this.overshootAmount;
    }

    public synchronized void setOvershootAmount(float value) {
        this.overshootAmount = Mth.clamp(value, MIN_OVERSHOOT, MAX_OVERSHOOT);
    }

    public synchronized boolean wholeHitbox() {
        return this.wholeHitbox;
    }

    public synchronized void setWholeHitbox(boolean value) {
        if (this.wholeHitbox != value) localPoints = null;
        this.wholeHitbox = value;
    }

    public synchronized float pointHoldValue() {
        return this.pointHold;
    }

    public synchronized void setPointHold(float value) {
        this.pointHold = Mth.clamp(value, MIN_POINT_HOLD, MAX_POINT_HOLD);
    }

    public synchronized int pointHoldInt() {
        return Math.max(1, Math.round(this.pointHold));
    }

    public synchronized Set<String> aimZones() {
        return Set.copyOf(this.aimZones);
    }

    public synchronized boolean isAimZoneSelected(String zone) {
        return zone != null && this.aimZones.contains(zone);
    }

    public synchronized void toggleAimZone(String zone) {
        if (zone == null || !AIM_ZONES.contains(zone)) {
            return;
        }
        localPoints = null;
        if (!this.aimZones.remove(zone)) {
            this.aimZones.add(zone);
        }
    }

    public synchronized void setAimZones(Set<String> zones) {
        localPoints = null;
        this.aimZones.clear();
        if (zones != null) {
            for (String zone : AIM_ZONES) {
                if (zones.contains(zone)) {
                    this.aimZones.add(zone);
                }
            }
        }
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

    /** Easing functions used to shape interpolation progress. Back/Elastic may overshoot 1. */
    public static float ease(float t, String easingMode) {
        float x = Mth.clamp(t, 0.0f, 1.0f);
        String mode = easingMode == null ? "Linear" : easingMode;
        return switch (mode) {
            case "Ease In" -> x * x;
            case "Ease Out" -> 1.0f - (1.0f - x) * (1.0f - x);
            case "Ease In Out" -> x < 0.5f
                    ? 2.0f * x * x
                    : 1.0f - (float) Math.pow(-2.0f * x + 2.0f, 2.0f) * 0.5f;
            case "Sine" -> 0.5f - 0.5f * (float) Math.cos(Math.PI * x);
            case "Sigmoid" -> {
                float k = 10.0f;
                float low = 1.0f / (1.0f + (float) Math.exp(k * 0.5f));
                float high = 1.0f / (1.0f + (float) Math.exp(-k * 0.5f));
                yield ((1.0f / (1.0f + (float) Math.exp(-k * (x - 0.5f)))) - low) / (high - low);
            }
            case "Smoothstep" -> x * x * (3.0f - 2.0f * x);
            case "Expo" -> x <= 0.0f ? 0.0f : (x >= 1.0f ? 1.0f : 1.0f - (float) Math.pow(2.0f, -10.0f * x));
            case "Back" -> {
                float c1 = 1.70158f;
                float c3 = c1 + 1.0f;
                float u = x - 1.0f;
                yield 1.0f + c3 * u * u * u + c1 * u * u;
            }
            case "Elastic" -> {
                if (x <= 0.0f) {
                    yield 0.0f;
                }
                if (x >= 1.0f) {
                    yield 1.0f;
                }
                float c4 = (2.0f * (float) Math.PI) / 3.0f;
                yield (float) Math.pow(2.0f, -10.0f * x)
                        * (float) Math.sin((x * 10.0f - 0.75f) * c4) + 1.0f;
            }
            default -> x;
        };
    }

    private static float shapeAcceleration(float factor, float acceleration) {
        float t = Mth.clamp(factor, 0.0f, 1.5f);
        if (t > 1.0f) {
            return t;
        }
        float boosted = 1.0f - (1.0f - t) * (1.0f - t);
        return Mth.lerp(Mth.clamp(acceleration, 0.0f, 1.0f), t, boosted);
    }

    private static float applyNoStop(float step, float delta, float minStep, float phase, float freq, float offset) {
        if (minStep <= 0.0f || Math.abs(delta) > 4.5f) {
            return step;
        }
        float wave = (float) Math.sin(phase * freq + offset);
        float magnitude = minStep * (0.55f + 0.45f * Math.abs(wave));
        if (Math.abs(step) >= minStep) {
            float sign = Math.signum(step);
            return sign * (Math.abs(step) + wave * minStep * 0.18f);
        }
        float sign = wave >= 0.0f ? 1.0f : -1.0f;
        return sign * magnitude;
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

        String easingMode = this.easing;
        float rampScale = Mth.lerp(this.smoothness, 1.15f, 0.62f) * this.interpSpeed;

        float yawFactor = ease(evaluate(YAW_CURVE, error), easingMode);
        yawFactor = shapeAcceleration(yawFactor, this.yawAccel) * rampScale;
        float pitchFactor = ease(evaluate(PITCH_CURVE, error), easingMode);
        pitchFactor = shapeAcceleration(pitchFactor, this.pitchAccel) * rampScale;

        float yawGain = Mth.clamp(Mth.lerp(yawFactor, 0.06f, 0.96f), 0.02f, 1.35f);
        float pitchGain = Mth.clamp(Mth.lerp(pitchFactor, 0.05f, 0.92f), 0.02f, 1.35f);

        float speedNorm = ease(evaluate(SPEED_CURVE, Mth.clamp(distanceNorm, 0.0f, 1.0f)), easingMode);
        speedNorm = Mth.clamp(shapeAcceleration(speedNorm, this.yawAccel) * Mth.lerp(this.smoothness, 1.10f, 0.68f),
                0.0f, 1.0f);
        float minSpd = Mth.clamp(this.minSpeed, MIN_SPEED, MAX_SPEED_MIN);
        float maxSpd = Math.max(minSpd + 1.0f, Mth.clamp(this.maxSpeed, MIN_SPEED_MAX, MAX_SPEED_MAX));
        float maxYawStep = Mth.lerp(speedNorm, minSpd, maxSpd);
        float maxPitchStep = maxYawStep * 0.72f;

        float phaseNorm = ((phase * 0.045f) % 1.0f + 1.0f) % 1.0f;
        float noiseAmp = evaluate(NOISE_CURVE, phaseNorm) * 1.1f;
        float noiseYaw = (float) (Math.sin(phase * 0.73f) * 0.65 + Math.sin(phase * 0.29f + 0.9) * 0.35) * noiseAmp;
        float noisePitch = (float) (Math.cos(phase * 0.61f) * 0.60 + Math.sin(phase * 0.37f + 1.7) * 0.40) * noiseAmp * 0.75f;

        float stepYaw = dYaw * yawGain + noiseYaw * Math.min(1.0f, Math.abs(dYaw) / 2.0f + 0.25f);
        float stepPitch = dPitch * pitchGain + noisePitch * Math.min(1.0f, Math.abs(dPitch) / 2.0f + 0.25f);
        stepYaw = Mth.clamp(stepYaw, -maxYawStep, maxYawStep);
        stepPitch = Mth.clamp(stepPitch, -maxPitchStep, maxPitchStep);

        if (this.overshoot) {
            float proximity = 1.0f - error;
            float pulse = 0.75f + 0.25f * (float) Math.sin(phase * 0.41f);
            float boost = this.overshootAmount * (0.35f + 1.65f * proximity) * pulse;
            stepYaw *= 1.0f + boost * 2.2f;
            stepPitch *= 1.0f + boost * 1.7f;
        }

        if (this.noStop) {
            float strength = this.noStopStrength;
            stepYaw = applyNoStop(stepYaw, dYaw, strength * 2.2f, phase, 0.23f, 0.4f);
            stepPitch = applyNoStop(stepPitch, dPitch, strength * 1.4f, phase, 0.19f, 1.3f);
        }

        // The speed curve also caps overshoot and continuous movement.
        stepYaw = Mth.clamp(stepYaw, -maxYawStep, maxYawStep);
        stepPitch = Mth.clamp(stepPitch, -maxPitchStep, maxPitchStep);
        double gcd = RotationSmoother.sensitivityStep(Double.isFinite(sensitivity) ? Math.clamp(sensitivity,0,1) : .5);
        if (gcd > 1.0e-5) {
            double yawUnits = Math.floor(maxYawStep / gcd);
            double pitchUnits = Math.floor(maxPitchStep / gcd);
            stepYaw = (float) (Math.clamp(Math.round(stepYaw / gcd), -yawUnits, yawUnits) * gcd);
            stepPitch = (float) (Math.clamp(Math.round(stepPitch / gcd), -pitchUnits, pitchUnits) * gcd);
            if (Math.abs(stepYaw) < 1.0e-5 && (Math.abs(dYaw) > gcd * 0.75 || this.noStop)) {
                stepYaw = Math.copySign((float) gcd, dYaw != 0.0f ? dYaw : 1.0f);
            }
            if (Math.abs(stepPitch) < 1.0e-5 && (Math.abs(dPitch) > gcd * 0.75 || this.noStop)) {
                stepPitch = Math.copySign((float) gcd, dPitch != 0.0f ? dPitch : 1.0f);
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

    public synchronized String pointPath() { return pointPath; }

    public synchronized void setPointPath(String value) {
        if (value != null && POINT_PATHS.contains(value)) pointPath = value;
    }

    private void preparePoints() {
        if (localPoints != null) return;
        previewBox = null;
        localPoints = List.copyOf(multiPoints(UNIT_BOX,aimZones,wholeHitbox));
        shuffled = new int[localPoints.size()];
        // One reproducible permutation per cloud. Every point is visited once before a repeat.
        var rng = new java.util.Random(4269L + shuffled.length);
        for (int i=0; i<shuffled.length; i++) {
            int index = rng.nextInt(i+1);
            shuffled[i] = shuffled[index];
            shuffled[index] = i;
        }
    }

    public synchronized int pointIndex(long tick) {
        preparePoints();
        int count = localPoints.size();
        if (count == 1) return 0;
        int hold = pointHoldInt();
        if ("Bounce".equals(pointPath)) {
            int segment = multiPointIndex(2*count-2,tick,hold);
            return segment < count ? segment : 2*count-2-segment;
        }
        int index = multiPointIndex(count,tick,hold);
        return "Shuffle".equals(pointPath) ? shuffled[index] : index;
    }

    /** Only the chosen point needs transforming when the entity moves or crouches. */
    public synchronized Vec3 aimPoint(AABB box, long tick) {
        int index = pointIndex(tick);
        Vec3 point = localPoints.get(index);
        if ("Glide".equals(pointPath) && localPoints.size() > 1) {
            int hold = pointHoldInt();
            double t = Math.floorMod(tick,hold)/(double)hold;
            point = point.lerp(localPoints.get((index+1)%localPoints.size()), t*t*(3-2*t));
        }
        return new Vec3(box.minX + point.x*box.getXsize(),box.minY + point.y*box.getYsize(),
                box.minZ + point.z*box.getZsize());
    }

    /** Builds the active multi-point aim cloud across the selected hitbox zones. */
    public static List<Vec3> multiPoints(AABB box, Set<String> zones) {
        return multiPoints(box, zones, false);
    }

    /** Full-hitbox mode samples a 3x4x3 grid covering the whole bounding box. */
    public static List<Vec3> multiPoints(AABB box, Set<String> zones, boolean wholeHitbox) {
        if (box == null) {
            return List.of(Vec3.ZERO);
        }
        if (wholeHitbox) {
            return fullHitboxPoints(box);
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

    private static List<Vec3> fullHitboxPoints(AABB box) {
        double[] xy = {0.14, 0.50, 0.86};
        double[] zs = {0.14, 0.50, 0.86};
        double[] ys = {0.10, 0.36, 0.62, 0.88};
        ArrayList<Vec3> points = new ArrayList<>(xy.length * ys.length * zs.length);
        for (double y : ys) {
            for (double x : xy) {
                for (double z : zs) {
                    add(points, box,
                            box.minX + box.getXsize() * x,
                            box.minY + box.getYsize() * y,
                            box.minZ + box.getZsize() * z);
                }
            }
        }
        return points;
    }

    public synchronized List<Vec3> multiPoints(AABB box) {
        preparePoints();
        if (box == null) return List.of(Vec3.ZERO);
        if (!box.equals(previewBox)) {
            previewBox = box;
            previewPoints = List.copyOf(multiPoints(box,aimZones,wholeHitbox));
        }
        return previewPoints;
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
        root.addProperty("easing", this.easing);
        root.addProperty("yawAccel", this.yawAccel);
        root.addProperty("pitchAccel", this.pitchAccel);
        root.addProperty("interpSpeed", this.interpSpeed);
        root.addProperty("smoothness", this.smoothness);
        root.addProperty("minSpeed", this.minSpeed);
        root.addProperty("maxSpeed", this.maxSpeed);
        root.addProperty("noStop", this.noStop);
        root.addProperty("noStopStrength", this.noStopStrength);
        root.addProperty("overshoot", this.overshoot);
        root.addProperty("overshootAmount", this.overshootAmount);
        root.addProperty("wholeHitbox", this.wholeHitbox);
        root.addProperty("pointHold", this.pointHold);
        root.addProperty("pointPath", pointPath);
        JsonArray zones = new JsonArray();
        for (String zone : AIM_ZONES) {
            if (this.aimZones.contains(zone)) {
                zones.add(zone);
            }
        }
        root.add("zones", zones);
        return root;
    }

    public synchronized void fromJson(JsonObject root) {
        resetAll();
        if (root == null) {
            return;
        }
        if (root.has("curves") && root.get("curves").isJsonArray()) {
            JsonArray all = root.getAsJsonArray("curves");
            for (int i = 0; i < CURVE_COUNT && i < all.size(); i++) {
                JsonElement element = all.get(i);
                if (!element.isJsonArray()) {
                    continue;
                }
                JsonArray curve = element.getAsJsonArray();
                for (int j = 0; j < CURVE_POINTS && j < curve.size(); j++) {
                    try {
                        setPoint(i, j, curve.get(j).getAsFloat());
                    } catch (Exception ignored) {
                    }
                }
            }
        }
        if (root.has("easing")) {
            try {
                setEasing(root.get("easing").getAsString());
            } catch (Exception ignored) {
            }
        }
        if (root.has("yawAccel")) setYawAccel(readFloat(root, "yawAccel", this.yawAccel));
        if (root.has("pitchAccel")) setPitchAccel(readFloat(root, "pitchAccel", this.pitchAccel));
        if (root.has("interpSpeed")) setInterpSpeed(readFloat(root, "interpSpeed", this.interpSpeed));
        if (root.has("smoothness")) setSmoothness(readFloat(root, "smoothness", this.smoothness));
        if (root.has("minSpeed")) setMinSpeed(readFloat(root, "minSpeed", this.minSpeed));
        if (root.has("maxSpeed")) setMaxSpeed(readFloat(root, "maxSpeed", this.maxSpeed));
        if (root.has("noStop")) {
            try {
                this.noStop = root.get("noStop").getAsBoolean();
            } catch (Exception ignored) {
            }
        }
        if (root.has("noStopStrength")) setNoStopStrength(readFloat(root, "noStopStrength", this.noStopStrength));
        if (root.has("overshoot")) {
            try {
                this.overshoot = root.get("overshoot").getAsBoolean();
            } catch (Exception ignored) {
            }
        }
        if (root.has("overshootAmount")) setOvershootAmount(readFloat(root, "overshootAmount", this.overshootAmount));
        if (root.has("wholeHitbox")) {
            try {
                this.wholeHitbox = root.get("wholeHitbox").getAsBoolean();
            } catch (Exception ignored) {
            }
        }
        if (root.has("pointHold")) setPointHold(readFloat(root, "pointHold", this.pointHold));
        if (root.has("pointPath") && root.get("pointPath").isJsonPrimitive()) {
            setPointPath(root.get("pointPath").getAsString());
        }
        if (root.has("zones") && root.get("zones").isJsonArray()) {
            Set<String> loaded = new LinkedHashSet<>();
            for (JsonElement element : root.getAsJsonArray("zones")) {
                try {
                    String zone = element.getAsString();
                    if (AIM_ZONES.contains(zone)) {
                        loaded.add(zone);
                    }
                } catch (Exception ignored) {
                }
            }
            setAimZones(loaded);
        }
    }

    private static float readFloat(JsonObject root, String key, float fallback) {
        try {
            float read = root.get(key).getAsFloat();
            return Float.isFinite(read) ? read : fallback;
        } catch (Exception ignored) {
            return fallback;
        }
    }
}
