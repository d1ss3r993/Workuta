package dev.workutadlc.module.impl.killaura;

import net.minecraft.util.Mth;

/**
 * Speed-dependent low pass filtering (Casiez, Roussel & Vogel, CHI 2012).
 * https://gery.casiez.net/1euro/ . Yaw differences use the short arc, pitch is linear.
 */
final class AdaptiveAngleFilter {
    private static final float DT = .05f;
    private static final float DERIVATIVE_WEIGHT = weight(1.5f);
    private Rotation previous;
    private float yaw, pitch, dx, dy;

    void reset() {
        previous = null;
        dx = dy = 0;
    }

    Rotation apply(Rotation sample, int percent) {
        if (previous == null || percent == 0) {
            previous = sample;
            yaw = sample.yaw();
            pitch = sample.pitch();
            dx = dy = 0;
            return sample;
        }
        float rawX = Mth.wrapDegrees(sample.yaw() - previous.yaw()) / DT;
        float rawY = (sample.pitch() - previous.pitch()) / DT;
        previous = sample;
        dx += DERIVATIVE_WEIGHT * (rawX - dx);
        dy += DERIVATIVE_WEIGHT * (rawY - dy);
        float mix = Math.clamp(percent * .01f, 0f, 1f);
        float ax = 1 - mix * (1 - weight(.95f + .115f * Math.abs(dx)));
        float ay = 1 - mix * (1 - weight(.75f + .13f * Math.abs(dy)));
        yaw += ax * Mth.wrapDegrees(sample.yaw() - yaw);
        pitch += ay * (sample.pitch() - pitch);
        return new Rotation(yaw, pitch).clamped();
    }

    private static float weight(float cutoff) {
        float ratio = 2 * (float)Math.PI * cutoff * DT;
        return ratio / (1 + ratio);
    }
}
