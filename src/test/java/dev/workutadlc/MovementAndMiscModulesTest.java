package dev.workutadlc;

import dev.workutadlc.gui.PulseLocalization;
import dev.workutadlc.module.Category;
import dev.workutadlc.module.Module;
import dev.workutadlc.module.ModuleManager;
import dev.workutadlc.module.ModuleTier;
import dev.workutadlc.module.impl.AntiAfkModule;
import dev.workutadlc.module.impl.AutoEatModule;
import dev.workutadlc.module.impl.AutoElytraModule;
import dev.workutadlc.module.impl.AutoFishModule;
import dev.workutadlc.module.impl.AutoGGModule;
import dev.workutadlc.module.impl.AutoJumpModule;
import dev.workutadlc.module.impl.AutoLeaveModule;
import dev.workutadlc.module.impl.AutoReconnectModule;
import dev.workutadlc.module.impl.NameProtectModule;
import dev.workutadlc.module.impl.NoSlowModule;
import dev.workutadlc.module.impl.NotifierModule;
import dev.workutadlc.module.impl.ParkourModule;
import dev.workutadlc.module.impl.SafeWalkModule;
import dev.workutadlc.module.impl.StepModule;
import dev.workutadlc.module.impl.StrafeModule;
import dev.workutadlc.module.impl.WaterSpeedModule;
import dev.workutadlc.util.KillFeedParser;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MovementAndMiscModulesTest {

    @Test
    void allSixteenModulesRegisteredWithCorrectCategoryTierAndLocalization() {
        ModuleManager mm = ModuleManager.getInstance();
        mm.init();

        List<Module> movement = List.of(
                mm.getSafeWalk(),
                mm.getParkour(),
                mm.getNoSlow(),
                mm.getStrafe(),
                mm.getStep(),
                mm.getAutoJump(),
                mm.getWaterSpeed(),
                mm.getAutoElytra()
        );
        for (Module m : movement) {
            assertNotNull(m);
            assertEquals(Category.MOVEMENT, m.getCategory());
        }

        List<Module> misc = List.of(
                mm.getAutoLeave(),
                mm.getAutoGg(),
                mm.getAntiAfk(),
                mm.getNameProtect(),
                mm.getAutoEat(),
                mm.getAutoFish(),
                mm.getAutoReconnect(),
                mm.getNotifier()
        );
        for (Module m : misc) {
            assertNotNull(m);
            assertEquals(Category.MISC, m.getCategory());
        }

        assertEquals(ModuleTier.RAGE, mm.getNoSlow().getTier());
        assertEquals(ModuleTier.RAGE, mm.getStrafe().getTier());
        assertEquals(ModuleTier.RAGE, mm.getStep().getTier());
        assertEquals(ModuleTier.RAGE, mm.getWaterSpeed().getTier());

        assertEquals(ModuleTier.LEGIT, mm.getSafeWalk().getTier());
        assertEquals(ModuleTier.LEGIT, mm.getParkour().getTier());
        assertEquals(ModuleTier.LEGIT, mm.getAutoJump().getTier());
        assertEquals(ModuleTier.LEGIT, mm.getAutoElytra().getTier());
        assertEquals(ModuleTier.LEGIT, mm.getAutoLeave().getTier());
        assertEquals(ModuleTier.LEGIT, mm.getAutoGg().getTier());
        assertEquals(ModuleTier.LEGIT, mm.getAntiAfk().getTier());
        assertEquals(ModuleTier.LEGIT, mm.getNameProtect().getTier());
        assertEquals(ModuleTier.LEGIT, mm.getAutoEat().getTier());
        assertEquals(ModuleTier.LEGIT, mm.getAutoFish().getTier());
        assertEquals(ModuleTier.LEGIT, mm.getAutoReconnect().getTier());
        assertEquals(ModuleTier.LEGIT, mm.getNotifier().getTier());

        PulseLocalization.Language prev = PulseLocalization.getLanguage();
        try {
            PulseLocalization.setLanguageQuiet(PulseLocalization.Language.RU);
            for (Module m : movement) {
                assertNotEquals(m.getDescription(), PulseLocalization.moduleDescription(m),
                        "Missing RU description for " + m.getId());
            }
            for (Module m : misc) {
                assertNotEquals(m.getDescription(), PulseLocalization.moduleDescription(m),
                        "Missing RU description for " + m.getId());
            }
        } finally {
            PulseLocalization.setLanguageQuiet(prev);
        }
    }

    @Test
    void movementHelpersBehaveAsExpected() {
        assertTrue(SafeWalkModule.isNearLedge(true, true, 0.1, 0.12));
        assertTrue(SafeWalkModule.isNearLedge(false, true, 0.40, 0.12));
        assertFalse(SafeWalkModule.isNearLedge(false, false, 0.45, 0.12));

        assertTrue(ParkourModule.shouldJumpAtEdge(true, true, true, true, false, true, true));
        assertFalse(ParkourModule.shouldJumpAtEdge(true, true, false, true, false, true, true));
        assertFalse(ParkourModule.shouldJumpAtEdge(true, true, true, true, true, true, true));

        assertEquals(1.0f, NoSlowModule.computeMultiplierForMode("Vanilla", 1.0f, 0.2f, true), 1e-4f);
        assertEquals(0.80f, NoSlowModule.computeMultiplierForMode("Matrix", 1.0f, 0.2f, true), 1e-4f);
        assertEquals(0.85f, NoSlowModule.computeMultiplierForMode("Grim", 1.0f, 0.2f, true), 1e-4f);
        assertEquals(0.2f, NoSlowModule.computeMultiplierForMode("Vanilla", 1.0f, 0.2f, false), 1e-4f);

        double[] strafeVel = StrafeModule.computeStrafeVelocity(0.0, 0.0, 1.0f, 0.0f, 0.0f, 1.0f, 1.0, 0.28);
        assertEquals(0.0, strafeVel[0], 1e-4);
        assertTrue(strafeVel[1] > 0.27);

        assertEquals(1.5f, StepModule.resolveStepHeight(true, true, true, false, true, 1.5f, 0.6f), 1e-4f);
        assertEquals(0.6f, StepModule.resolveStepHeight(true, true, true, true, true, 1.5f, 0.6f), 1e-4f);
        assertEquals(0.6f, StepModule.resolveStepHeight(true, false, true, false, true, 1.5f, 0.6f), 1e-4f);

        assertTrue(AutoJumpModule.shouldJumpPure("Always", true, false, true, false, false, true, 0));
        assertFalse(AutoJumpModule.shouldJumpPure("Sprint Only", true, false, true, false, false, true, 0));
        assertTrue(AutoJumpModule.shouldJumpPure("Sprint Only", true, false, true, true, false, true, 0));

        double[] swim = WaterSpeedModule.computeSwimVelocity(0.0, 0.0, 0.0, 1.0f, 0.0f, 0.0f, true, false, "Burst", 1.5, 0.20);
        assertTrue(swim[2] > 0.15);
        assertTrue(swim[1] > 0.15);

        assertTrue(AutoElytraModule.shouldDeployElytra(false, false, false, false, 4.5, -0.4, 3.5));
        assertFalse(AutoElytraModule.shouldDeployElytra(true, false, false, false, 4.5, -0.4, 3.5));
        assertFalse(AutoElytraModule.shouldDeployElytra(false, true, false, false, 4.5, -0.4, 3.5));
    }

    @Test
    void miscHelpersBehaveAsExpected() {
        assertNotNull(AutoLeaveModule.evaluateTriggerReason(true, 5.0, 6.0, false, false, false, 1, false, false));
        assertEquals("No Totems", AutoLeaveModule.evaluateTriggerReason(false, 20.0, 6.0, false, false, true, 0, false, false));
        assertNull(AutoLeaveModule.evaluateTriggerReason(true, 18.0, 6.0, true, false, true, 2, true, false));

        KillFeedParser.KillEvent winEvent = new KillFeedParser.KillEvent("Self", null, true);
        KillFeedParser.KillEvent killEvent = new KillFeedParser.KillEvent("Self", "Enemy", true);
        assertTrue(AutoGGModule.shouldScheduleGg(winEvent, true, 10_000L, 0L, 4_000L));
        assertFalse(AutoGGModule.shouldScheduleGg(killEvent, true, 10_000L, 0L, 4_000L));
        assertTrue(AutoGGModule.shouldScheduleGg(killEvent, false, 10_000L, 0L, 4_000L));
        assertFalse(AutoGGModule.shouldScheduleGg(winEvent, false, 2_000L, 0L, 4_000L));

        long minMs = AntiAfkModule.computeNextIntervalMs(10.0, 0.0);
        long maxMs = AntiAfkModule.computeNextIntervalMs(10.0, 1.0);
        assertEquals(8500L, minMs);
        assertEquals(11500L, maxMs);

        assertEquals("<WorkutaDLCUser> hello WorkutaDLCUser!",
                NameProtectModule.replaceName("<D1sser> hello d1sser!", "D1sser", "WorkutaDLCUser"));

        int gapScore = AutoEatModule.scoreFoodCandidate(4, 9.6f, true, true, false, true);
        int steakScore = AutoEatModule.scoreFoodCandidate(8, 12.8f, false, true, false, true);
        int badScore = AutoEatModule.scoreFoodCandidate(4, 0.8f, false, false, true, true);
        assertTrue(gapScore > steakScore);
        assertEquals(Integer.MIN_VALUE, badScore);

        assertTrue(AutoFishModule.isSplashSoundPath("entity.fishing_bobber.splash"));
        assertFalse(AutoFishModule.isSplashSoundPath("entity.player.hurt"));

        assertTrue(AutoReconnectModule.shouldAttemptReconnect(true, 0, 5, 5000L, 5000L));
        assertFalse(AutoReconnectModule.shouldAttemptReconnect(true, 5, 5, 5000L, 5000L));
        assertFalse(AutoReconnectModule.shouldAttemptReconnect(true, 0, 5, 2000L, 5000L));

        assertEquals("Enemy popped (3)", NotifierModule.formatTotemPopNotice("Enemy", 3));
    }
}
