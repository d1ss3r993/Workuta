package dev.workutadlc.render.anim;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class MotionTest {
    @Test void staggerIsBoundedAndFinishesEvenForLastVisibleRow() {
        for (float delay : new float[] {0f, .15f, .5f, 1f}) {
            float last = 0;
            for (int step = -10; step <= 110; step++) {
                float amount = Motion.stagger(step / 100f, delay);
                assertTrue(amount >= last && amount <= 1f);
                last = amount;
            }
            assertEquals(0, Motion.stagger(Math.min(delay, .5f), delay));
            assertEquals(1, Motion.stagger(1, delay));
        }
    }

    @Test void rippleIsIndependentOfStepCount() {
        assertEquals(0, Motion.easeOut(-1));
        assertEquals(1, Motion.easeOut(2));
        assertTrue(Motion.easeOut(.5f) > Motion.smooth(.5f));
        for (int fps : new int[]{30, 60, 144, 240}) {
            var ripple = new RippleEffect(0, 0, 0, 0, 30, 10, 3, 3, -1, false);
            assertFalse(ripple.update(Float.NaN));
            int frames = 1;
            while (!ripple.update(1f/fps)) assertTrue(++frames < fps);
            assertEquals(.37f, (float)frames/fps, .04f);
        }
    }
}
