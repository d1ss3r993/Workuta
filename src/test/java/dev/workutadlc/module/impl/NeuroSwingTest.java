package dev.workutadlc.module.impl;

import net.minecraft.world.item.ItemUseAnimation;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class NeuroSwingTest {
    @Test void consumptionPausesOnlyNeuro() {
        assertTrue(KillAuraModule.pausesForFood("Neuro",ItemUseAnimation.EAT));
        assertTrue(KillAuraModule.pausesForFood("Neuro",ItemUseAnimation.DRINK));
        assertFalse(KillAuraModule.pausesForFood("Neuro",ItemUseAnimation.BLOCK));
        assertFalse(KillAuraModule.pausesForFood("Matrix",ItemUseAnimation.EAT));
    }

    @Test void missChanceCanBeDisabledAndNeverRepeats() {
        for (int roll=0;roll<100;roll++) {
            assertFalse(KillAuraModule.missSwing(0,false,roll));
            assertFalse(KillAuraModule.missSwing(6,true,roll));
            assertEquals(roll<6,KillAuraModule.missSwing(6,false,roll));
        }
    }
}
