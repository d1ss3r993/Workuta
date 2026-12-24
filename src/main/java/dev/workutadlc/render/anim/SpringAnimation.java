package dev.workutadlc.render.anim;

/**
 * Second-order damped harmonic oscillator implementing Material 3 Expressive spring physics.
 */
public final class SpringAnimation {
    public static final SpringSpec SPATIAL_FAST = new SpringSpec(1400.0f, 0.78f);
    public static final SpringSpec SPATIAL_DEFAULT = new SpringSpec(700.0f, 0.75f);
    public static final SpringSpec SPATIAL_SLOW = new SpringSpec(300.0f, 0.85f);
    public static final SpringSpec EFFECTS_FAST = new SpringSpec(1800.0f, 1.0f);
    public static final SpringSpec EFFECTS_DEFAULT = new SpringSpec(800.0f, 1.0f);

    public record SpringSpec(float stiffness, float dampingRatio) {
    }

    private float value;
    private float target;
    private float velocity;
    private SpringSpec spec;

    public SpringAnimation(float initialValue, SpringSpec spec) {
        this.value = initialValue;
        this.target = initialValue;
        this.velocity = 0.0f;
        this.spec = spec;
    }

    public void setTarget(float target) {
        this.target = target;
    }

    public void snapTo(float value) {
        this.value = value;
        this.target = value;
        this.velocity = 0.0f;
    }

    public void setSpec(SpringSpec spec) {
        this.spec = spec;
    }

    public float getValue() {
        return value;
    }

    public float getTarget() {
        return target;
    }

    public boolean isSettled() {
        return Math.abs(target - value) < 0.0005f && Math.abs(velocity) < 0.005f;
    }

    public float update(float deltaSeconds) {
        if (!Float.isFinite(value) || !Float.isFinite(velocity)) {
            snapTo(Float.isFinite(target) ? target : 0.0f);
            return value;
        }
        float rawDt = Float.isFinite(deltaSeconds) ? deltaSeconds : 0.016f;
        float dt = Math.max(0.0001f, Math.min(0.05f, rawDt));
        if (isSettled()) {
            value = target;
            velocity = 0.0f;
            return value;
        }

        // Sub-step high-stiffness springs for unconditional stability across FPS drops
        int steps = Math.max(2, Math.min(8, (int) Math.ceil(dt / 0.008f)));
        float subDt = dt / steps;
        float k = spec.stiffness();
        float c = 2.0f * spec.dampingRatio() * (float) Math.sqrt(k);

        for (int i = 0; i < steps; i++) {
            float displacement = value - target;
            float force = -k * displacement - c * velocity;
            velocity += force * subDt;
            value += velocity * subDt;
        }

        if (!Float.isFinite(value) || !Float.isFinite(velocity) || isSettled()) {
            value = target;
            velocity = 0.0f;
        }
        return value;
    }
}
