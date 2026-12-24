package dev.workutadlc.module.impl;

import org.junit.jupiter.api.Test;
import static dev.workutadlc.module.impl.TriggerBotModule.readyForSwing;
import static org.junit.jupiter.api.Assertions.*;

class TriggerCooldownTest {
    @Test void repeatedSwingsWaitForWholeTicksEvenWithNegativeDelay() {
        for (float period : new float[]{5f, 12.5f, 20f, 33.33f}) {
            int elapsed = 0, swings = 0;
            int interval = (int)Math.ceil(period);
            for (int tick = 1; tick <= interval * 6; tick++) {
                float strength = Math.min(1f, ++elapsed / period);
                if (readyForSwing(true, false, false, strength, -2, period)) {
                    assertEquals(interval, elapsed);
                    elapsed = 0;
                    swings++;
                }
            }
            assertEquals(6, swings);
        }
    }

    @Test void serverChargeTakesPrecedenceWithoutChangingOtherModes() {
        assertFalse(readyForSwing(true, true, true, .1f, -5, 20));
        assertTrue(readyForSwing(true, true, true, 1f, -5, 20));
        assertTrue(readyForSwing(false, true, true, .1f, -5, 20));
        assertTrue(readyForSwing(false, false, false, .85f, -2, 12.5f));
        assertFalse(readyForSwing(false, false, false, .85f, 0, 12.5f));
    }
}
