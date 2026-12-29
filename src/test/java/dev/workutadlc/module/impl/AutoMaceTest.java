package dev.workutadlc.module.impl;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class AutoMaceTest {
    @Test void oldConfigsDefaultToAutoAndKeepBothManualChoices() {
        var module = new AutoMaceModule();
        var mode = module.getModeSetting();
        for (String value : List.of("Elytra", "SpearMace")) {
            mode.setValueQuiet(value);
            assertEquals(value, mode.get());
        }
        mode.setValueQuiet("Mace Spam");
        assertEquals("Auto", mode.get());
        assertFalse(module.getSettings().stream().anyMatch(s ->
                List.of("Rocket Reserve", "Boost Speed", "Smash Bonus").contains(s.getName())));
        assertFalse(module.isActive());
    }

    @Test void foldWingsOnApproachOnlyWhenDescendingAndOverTarget() {
        assertFalse(AutoMaceModule.shouldTriggerAutoMaceSmash(2, 1, 2, 0.1));
        assertFalse(AutoMaceModule.shouldTriggerAutoMaceSmash(2, 1, 2, 0));
        assertTrue(AutoMaceModule.shouldTriggerAutoMaceSmash(4.2, 1, 4.3, -0.5));
        assertFalse(AutoMaceModule.shouldTriggerAutoMaceSmash(4.2, 4, 4.3, -0.5));
        assertFalse(AutoMaceModule.shouldTriggerAutoMaceSmash(1, 1, 0.5, -0.5));
    }
}
