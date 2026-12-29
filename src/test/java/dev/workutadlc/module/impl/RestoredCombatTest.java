package dev.workutadlc.module.impl;

import dev.workutadlc.module.impl.killaura.KillAuraRotationEngine;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class RestoredCombatTest {
    @Test void classicProfilesAndEditorModesKeepTheirOwnNames() {
        var aura = new KillAuraModule();
        assertEquals("Grim", aura.getRotationSetting().get());
        assertEquals("Free", KillAuraModule.resolveEffectiveMoveFixMode("Grim", "Off"));
        for (var mode : aura.getRotationSetting().getModes()) {
            assertEquals(mode, KillAuraRotationEngine.savedMode(mode));
            aura.getRotationSetting().setValueQuiet(mode);
            assertEquals(mode, aura.rotationPresets().capture().mode());
        }
    }

    @Test void classicTriggerWaitsForStrengthExceptWithMaceOverride() {
        assertFalse(TriggerBotModule.isAttackCooldownReady(false, true, .89f, .9f));
        assertTrue(TriggerBotModule.isAttackCooldownReady(false, false, .9f, .9f));
        assertFalse(TriggerBotModule.isAttackCooldownReady(true, false, .1f, .9f));
        assertTrue(TriggerBotModule.isAttackCooldownReady(true, true, .1f, .9f));
    }

    @Test void classicMaceRequiresHeightAndProximity() {
        assertFalse(AutoMaceModule.shouldTriggerAutoMaceSmash(2, 1, .79, -.8));
        assertTrue(AutoMaceModule.shouldTriggerAutoMaceSmash(2.85, 1, .8, -.8));
        assertFalse(AutoMaceModule.shouldTriggerAutoMaceSmash(4, 3, 2, -.8));
        assertTrue(AutoMaceModule.shouldTriggerAutoMaceSmash(3, 2, 2, -.8));
    }

    @Test void velocityUsesSeparateAxesAndRespectsLiquidPause() {
        assertArrayEquals(new double[]{.5, 2, -1.5},
                VelocityModule.computeScaledVelocity("Reduce", 2, 4, -6, 25, 50, true, false, false, true));
        assertNull(VelocityModule.computeScaledVelocity("Cancel", 2, 4, -6, 0, 0, true, false, true, true));
    }
}
