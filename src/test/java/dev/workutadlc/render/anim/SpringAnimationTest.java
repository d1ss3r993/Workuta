package dev.workutadlc.render.anim;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SpringAnimationTest {
    @Test
    void sameMotionAtDifferentRefreshRatesAndAfterRetargeting() {
        for (var spec : new SpringAnimation.SpringSpec[]{SpringAnimation.SPATIAL_FAST,
                SpringAnimation.EFFECTS_DEFAULT, new SpringAnimation.SpringSpec(400, 1.4f)}) {
            var slow = new SpringAnimation(0, spec);
            var fast = new SpringAnimation(0, spec);
            for (float target : new float[]{100, -35, 40, 0}) {
                slow.setTarget(target);
                fast.setTarget(target);
                slow.update(1f / 24);
                for (int i = 0; i < 6; i++) fast.update(1f / 144);
                assertEquals(slow.getValue(), fast.getValue(), .0001f);
            }
            float last = fast.getValue();
            fast.setTarget(Float.NaN);
            assertEquals(0, fast.getTarget());
            assertEquals(last, fast.update(0));
            assertEquals(last, fast.update(Float.NaN));
        }
    }

    @Test
    void springConvergesToTarget() {
        SpringAnimation anim = new SpringAnimation(0.0f, SpringAnimation.SPATIAL_DEFAULT);
        anim.setTarget(1.0f);
        for (int i = 0; i < 180; i++) {
            anim.update(1.0f / 60.0f);
        }
        assertTrue(anim.isSettled());
        assertEquals(1.0f, anim.getValue(), 0.001f);
    }

    @Test
    void expressiveSpatialHasSubtleOvershootWhileEffectsDoesNot() {
        SpringAnimation spatial = new SpringAnimation(0.0f, SpringAnimation.SPATIAL_DEFAULT);
        spatial.setTarget(1.0f);
        float maxSpatial = 0.0f;

        SpringAnimation effects = new SpringAnimation(0.0f, SpringAnimation.EFFECTS_DEFAULT);
        effects.setTarget(1.0f);
        float maxEffects = 0.0f;

        for (int i = 0; i < 120; i++) {
            maxSpatial = Math.max(maxSpatial, spatial.update(1.0f / 60.0f));
            maxEffects = Math.max(maxEffects, effects.update(1.0f / 60.0f));
        }

        assertTrue(maxSpatial > 1.005f, "Expected expressive spatial spring to overshoot slightly: " + maxSpatial);
        assertTrue(maxEffects <= 1.001f, "Expected critically damped effects spring not to overshoot: " + maxEffects);
    }

    @Test
    void springRemainsStableUnderDeltaSpikes() {
        SpringAnimation anim = new SpringAnimation(0.0f, SpringAnimation.SPATIAL_FAST);
        anim.setTarget(100.0f);
        for (int i = 0; i < 60; i++) {
            float v = anim.update(0.25f);
            assertTrue(Float.isFinite(v));
        }
        assertEquals(100.0f, anim.getValue(), 0.05f);
    }
}
