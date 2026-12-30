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

    @Test void teachingNeverResumesAsAutomaticCombat() {
        var aura=new KillAuraModule();
        aura.getRotationSetting().setValueQuiet("Neuro");
        aura.startTeaching();
        assertTrue(aura.neuroSettings().training.teaching());
        assertTrue(aura.isEnabled());
        aura.finishTeaching();
        assertFalse(aura.isEnabled());
        assertFalse(aura.neuroSettings().training.teaching());
    }
}
