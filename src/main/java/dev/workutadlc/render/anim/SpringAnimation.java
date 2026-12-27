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
        if (Float.isFinite(target)) this.target = target;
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
        if (!Float.isFinite(deltaSeconds) || deltaSeconds <= 0) return value;
        if (isSettled()) {
            snapTo(target);
            return value;
        }

        // Exact damped oscillator over this frame. No FPS-dependent Euler damping,
        // and retargeting mid-flight keeps the current velocity.
        double dt = Math.min(.1, deltaSeconds);
        double k = spec.stiffness();
        double decay = Math.sqrt(k) * spec.dampingRatio();
        double offset = value - target;
        double c, s;
        if (spec.dampingRatio() == 1f) {
            c = Math.exp(-decay * dt);
            s = c * dt;
        } else if (spec.dampingRatio() < 1f) {
            double frequency = Math.sqrt(k - decay * decay);
            double envelope = Math.exp(-decay * dt);
            c = envelope * Math.cos(frequency * dt);
            s = envelope * Math.sin(frequency * dt) / frequency;
        } else {
            double rate = Math.sqrt(decay * decay - k);
            double slow = Math.exp((-decay + rate) * dt);
            double fast = Math.exp((-decay - rate) * dt);
            c = (slow + fast) / 2;
            s = (slow - fast) / (2 * rate);
        }
        value = (float)(target + offset * c + (velocity + decay * offset) * s);
        velocity = (float)(velocity * c - (k * offset + decay * velocity) * s);

        if (!Float.isFinite(value) || !Float.isFinite(velocity) || isSettled()) {
            value = target;
            velocity = 0.0f;
        }
        return value;
    }
}
