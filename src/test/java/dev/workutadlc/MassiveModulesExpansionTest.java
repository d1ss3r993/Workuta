package dev.workutadlc;

import dev.workutadlc.gui.PulseLocalization;
import dev.workutadlc.module.Category;
import dev.workutadlc.module.Module;
import dev.workutadlc.module.ModuleManager;
import dev.workutadlc.module.ModuleTier;
import dev.workutadlc.module.impl.AutoArmorModule;
import dev.workutadlc.module.impl.AutoAuthModule;
import dev.workutadlc.module.impl.AutoShieldModule;
import dev.workutadlc.module.impl.BlinkModule;
import dev.workutadlc.module.impl.BlockEspModule;
import dev.workutadlc.module.impl.CriticalsModule;
import dev.workutadlc.module.impl.DeathCoordsModule;
import dev.workutadlc.module.impl.FastBreakModule;
import dev.workutadlc.module.impl.FastLadderModule;
import dev.workutadlc.module.impl.FastPlaceModule;
import dev.workutadlc.module.impl.HitBoxesModule;
import dev.workutadlc.module.impl.InvCleanerModule;
import dev.workutadlc.module.impl.JesusModule;
import dev.workutadlc.module.impl.NoFallModule;
import dev.workutadlc.module.impl.PingSpoofModule;
import dev.workutadlc.module.impl.SpeedModule;
import dev.workutadlc.module.impl.SpiderModule;
import dev.workutadlc.module.impl.TimerModule;
import dev.workutadlc.module.impl.TracersModule;
import dev.workutadlc.module.impl.VelocityModule;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MassiveModulesExpansionTest {

    @Test
    void allTwentyNewModulesRegisteredWithCorrectCategoryTierAndLocalization() {
        ModuleManager mm = ModuleManager.getInstance();
        mm.init();

        List<Module> combat = List.of(mm.getVelocity(), mm.getCriticals(), mm.getHitBoxes(), mm.getAutoShield());
        List<Module> movement = List.of(mm.getFastLadder(), mm.getSpeed(), mm.getSpider(), mm.getJesus());
        List<Module> player = List.of(mm.getAutoArmor(), mm.getFastPlace(), mm.getNoFall(), mm.getFastBreak(), mm.getBlink(), mm.getInvCleaner());
        List<Module> render = List.of(mm.getBlockEsp(), mm.getTracers());
        List<Module> misc = List.of(mm.getTimer(), mm.getPingSpoof(), mm.getAutoAuth(), mm.getDeathCoords());

        for (Module m : combat) { assertNotNull(m); assertEquals(Category.COMBAT, m.getCategory()); }
        for (Module m : movement) { assertNotNull(m); assertEquals(Category.MOVEMENT, m.getCategory()); }
        for (Module m : player) { assertNotNull(m); assertEquals(Category.PLAYER, m.getCategory()); }
        for (Module m : render) { assertNotNull(m); assertEquals(Category.RENDER, m.getCategory()); }
        for (Module m : misc) { assertNotNull(m); assertEquals(Category.MISC, m.getCategory()); }

        assertEquals(ModuleTier.RAGE, mm.getVelocity().getTier());
        assertEquals(ModuleTier.RAGE, mm.getCriticals().getTier());
        assertEquals(ModuleTier.RAGE, mm.getHitBoxes().getTier());
        assertEquals(ModuleTier.LEGIT, mm.getAutoShield().getTier());

        assertEquals(ModuleTier.RAGE, mm.getFastLadder().getTier());
        assertEquals(ModuleTier.RAGE, mm.getSpeed().getTier());
        assertEquals(ModuleTier.RAGE, mm.getSpider().getTier());
        assertEquals(ModuleTier.RAGE, mm.getJesus().getTier());

        assertEquals(ModuleTier.LEGIT, mm.getAutoArmor().getTier());
        assertEquals(ModuleTier.LEGIT, mm.getFastPlace().getTier());
        assertEquals(ModuleTier.RAGE, mm.getNoFall().getTier());
        assertEquals(ModuleTier.RAGE, mm.getFastBreak().getTier());
        assertEquals(ModuleTier.RAGE, mm.getBlink().getTier());
        assertEquals(ModuleTier.LEGIT, mm.getInvCleaner().getTier());

        assertEquals(ModuleTier.LEGIT, mm.getBlockEsp().getTier());
        assertEquals(ModuleTier.LEGIT, mm.getTracers().getTier());

        assertEquals(ModuleTier.RAGE, mm.getTimer().getTier());
        assertEquals(ModuleTier.RAGE, mm.getPingSpoof().getTier());
        assertEquals(ModuleTier.LEGIT, mm.getAutoAuth().getTier());
        assertEquals(ModuleTier.LEGIT, mm.getDeathCoords().getTier());

        PulseLocalization.Language prev = PulseLocalization.getLanguage();
        try {
            PulseLocalization.setLanguageQuiet(PulseLocalization.Language.RU);
            for (List<Module> group : List.of(combat, movement, player, render, misc)) {
                for (Module m : group) {
                    assertNotEquals(m.getDescription(), PulseLocalization.moduleDescription(m),
                            "Missing RU description for " + m.getId());
                }
            }
        } finally {
            PulseLocalization.setLanguageQuiet(prev);
        }
    }

    @Test
    void combatAndMovementHelpersBehaveAsExpected() {
        double[] cancelVel = VelocityModule.computeScaledVelocity("Cancel", 0.4, 0.35, -0.2, 0.0, 0.0, true, false, false, true);
        assertEquals(0.0, cancelVel[0], 1e-6);
        assertEquals(0.0, cancelVel[1], 1e-6);
        assertNull(VelocityModule.computeScaledVelocity("Grim Jump", 0.4, 0.35, -0.2, 0.0, 0.0, true, false, false, true));

        assertEquals(2, CriticalsModule.computePacketOffsets("Packet").length);
        assertEquals(3, CriticalsModule.computePacketOffsets("Strict").length);
        assertTrue(CriticalsModule.canTriggerCritical(true, false, true, false, false, false, 300L, 250L));
        assertFalse(CriticalsModule.canTriggerCritical(false, false, true, false, false, false, 300L, 250L));

        assertEquals(0.25f, HitBoxesModule.computeExpandedMargin(true, true, false, true, true, true, 0.25f), 1e-4f);
        assertEquals(0.0f, HitBoxesModule.computeExpandedMargin(true, true, true, true, true, true, 0.25f), 1e-4f);

        assertTrue(AutoShieldModule.shouldRaiseShield(true, true, false, true, false, true));
        assertFalse(AutoShieldModule.shouldRaiseShield(true, true, true, true, false, true));
        assertTrue(AutoShieldModule.shouldRaiseShield(true, false, false, true, true, true));

        assertEquals(0.30, FastLadderModule.computeClimbVy("Vanilla", 0.30, true, 0.0f, false), 1e-4);
        assertEquals(0.0, FastLadderModule.computeClimbVy("Vanilla", 0.30, true, 10.0f, true), 1e-4);

        assertTrue(SpeedModule.computeTargetSpeed("BHop", 1.5, true, true) > 0.40);
        assertTrue(SpeedModule.computeTargetSpeed("Matrix", 2.0, true, true) < 0.35);

        assertEquals(0.25, SpiderModule.computeWallClimbVy(true, true, true, "Vanilla", 0.25, 1), 1e-4);
        assertEquals(0.0, SpiderModule.computeWallClimbVy(true, true, true, "Matrix", 0.25, 1), 1e-4);
        assertEquals(0.25, SpiderModule.computeWallClimbVy(true, true, true, "Matrix", 0.25, 2), 1e-4);

        assertEquals(0.18, JesusModule.computeSurfaceVy("Bounce", true, false, true, -0.05), 1e-4);
        assertEquals(-0.05, JesusModule.computeSurfaceVy("Bounce", true, true, true, -0.05), 1e-4);
    }

    @Test
    void playerRenderAndMiscHelpersBehaveAsExpected() {
        double diamondChest = AutoArmorModule.scoreArmorPiece(8.0, 2.0, 8, 3, true, 0.9, 0.05);
        double ironChest = AutoArmorModule.scoreArmorPiece(6.0, 0.0, 4, 1, false, 0.9, 0.05);
        assertTrue(diamondChest > ironChest);
        assertEquals(-1.0, AutoArmorModule.scoreArmorPiece(8.0, 2.0, 8, 3, true, 0.02, 0.05), 1e-4);

        assertEquals(0, FastPlaceModule.computeNextDelay(4, 0, true));
        assertEquals(4, FastPlaceModule.computeNextDelay(4, 0, false));

        assertTrue(NoFallModule.shouldTriggerNoFall(3.5, 3.0, false, false, false, true));
        assertFalse(NoFallModule.shouldTriggerNoFall(5.0, 3.0, false, false, true, true));

        assertTrue(FastBreakModule.computeNextDestroyProgress(0.5f, 2.0f, 0.75f) > 0.5f);
        assertEquals(1.0f, FastBreakModule.computeNextDestroyProgress(0.74f, 2.0f, 0.75f), 1e-4f);
        assertEquals(0, FastBreakModule.computeDestroyDelay(5, true));

        assertTrue(BlinkModule.shouldFlushQueue(60, 60, false, 100L, 800L));
        assertTrue(BlinkModule.shouldFlushQueue(5, 60, true, 800L, 800L));
        assertFalse(BlinkModule.shouldFlushQueue(5, 60, false, 1000L, 800L));

        assertTrue(InvCleanerModule.isJunkItemPath("rotten_flesh"));
        assertFalse(InvCleanerModule.isJunkItemPath("diamond_sword"));

        assertNotEquals(0, BlockEspModule.classifyBlockColor("deepslate_diamond_ore", Set.of("Diamond")));
        assertEquals(0, BlockEspModule.classifyBlockColor("deepslate_diamond_ore", Set.of("Gold")));

        assertTrue(TracersModule.computeDistanceAlpha(10.0, 128.0, 0.8f) > TracersModule.computeDistanceAlpha(120.0, 128.0, 0.8f));
        assertEquals(0.0f, TracersModule.computeDistanceAlpha(150.0, 128.0, 0.8f), 1e-4f);

        assertEquals(2.0f, TimerModule.resolveTickMultiplier(true, 3.0, false, true, true), 1e-4f);
        assertEquals(1.0f, TimerModule.resolveTickMultiplier(true, 2.0, true, false, true), 1e-4f);

        assertEquals(1220L, PingSpoofModule.computeReleaseAtMs(1000L, 200, 20, 1.0));
        assertEquals(1180L, PingSpoofModule.computeReleaseAtMs(1000L, 200, 20, -1.0));

        assertEquals("register", AutoAuthModule.detectAuthAction("Please use /register <password>"));
        assertEquals("login", AutoAuthModule.detectAuthAction("Авторизуйтесь: /login <пароль>"));
        assertEquals("register pass123 pass123", AutoAuthModule.buildAuthCommand("register", "pass123", true));
        assertEquals("login pass123", AutoAuthModule.buildAuthCommand("login", "pass123", true));
        assertTrue(AutoAuthModule.isAuthChatCommand(".auth mySecret"));

        assertEquals("Death: 80, 64, -160 (Overworld | Nether: 10, -20)",
                DeathCoordsModule.formatDeathMessage(80, 64, -160, "overworld", true));
        assertEquals("Death: 10, 70, -20 (Nether | OW: 80, -160)",
                DeathCoordsModule.formatDeathMessage(10, 70, -20, "the_nether", true));
    }
}
