package dev.workutadlc.module.impl;

import dev.workutadlc.event.MovementInput;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class AutoSprintTest {
    private static MovementInput forward() {
        return new MovementInput(1, 0, true, false, false, false, false, false, false);
    }

    @Test void restartNeedsOnlyCurrentForwardInput() {
        var input = forward();
        assertTrue(AutoSprintModule.wantsSprint(input, true, false, 7, 6, false));
        input.setSneaking(true);
        assertFalse(AutoSprintModule.wantsSprint(input, true, false, 20, 6, false));
        input.setSneaking(false);
        input.zeroMovement(false);
        assertFalse(AutoSprintModule.wantsSprint(input, true, false, 20, 6, false));
        assertTrue(AutoSprintModule.wantsSprint(forward(), true, false, 20, 6, false));
    }

    @Test void respectsManualInputAndCancellation() {
        var input = forward();
        input.setSprinting(true);
        assertFalse(AutoSprintModule.wantsSprint(input, true, true, 20, 6, false));
        assertTrue(input.isSprinting());
        input.setSprinting(false);
        input.setCancelled(true);
        assertFalse(AutoSprintModule.wantsSprint(input, true, true, 20, 6, false));
    }

    @Test void respectsAirAndFoodSettings() {
        assertFalse(AutoSprintModule.wantsSprint(forward(), false, false, 20, 6, false));
        assertTrue(AutoSprintModule.wantsSprint(forward(), false, true, 20, 6, false));
        assertFalse(AutoSprintModule.wantsSprint(forward(), true, true, 6, 6, false));
        assertTrue(AutoSprintModule.wantsSprint(forward(), true, true, 6, 6, true));
    }
}
