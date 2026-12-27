package dev.workutadlc.module.impl;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class SprintResetTest {
    @Test void exposesThreeResetModes() {
        var setting = new KillAuraModule().getSettings().stream()
                .filter(s -> s.getName().equals("Sprint Reset")).findFirst().orElseThrow();
        var modes = (dev.workutadlc.module.setting.ModeSetting) setting;
        assertEquals(java.util.List.of("No Reset","Rage","Legit"), modes.getModes());
        assertEquals("Rage", modes.get());
    }

    @Test void anticipatesDescentOnlyWhenAttackIsNearlyReady() {
        assertFalse(KillAuraModule.resetWindow(true,0,-.08,1));
        assertFalse(KillAuraModule.resetWindow(false,0,.2,1));
        assertFalse(KillAuraModule.resetWindow(false,.4,-.2,.92f));
        assertTrue(KillAuraModule.resetWindow(false,0,-.08,.93f));
        assertTrue(KillAuraModule.resetWindow(false,.3,-.2,1));
    }
}
