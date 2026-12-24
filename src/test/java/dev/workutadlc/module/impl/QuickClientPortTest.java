package dev.workutadlc.module.impl;

import dev.workutadlc.module.ModuleManager;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class QuickClientPortTest {
    @Test
    void aimBotBallisticSolverAndSimulationConverge() {
        Vec3 eye = new Vec3(0.0, 1.62, 0.0);
        Vec3 target = new Vec3(0.0, 1.2, 6.0);
        Vec3 zero = Vec3.ZERO;
        float[] angles = AimBotMath.solveAngles(eye, target, zero, zero, 3.15);
        assertNotNull(angles);
        float[] refined = AimBotMath.refineAngles(eye, angles[0], angles[1], 3.15, zero, target, zero);
        AimBotMath.SimHit hit = AimBotMath.simulateArrow(eye, refined[0], refined[1], 3.15, zero, target, zero);
        assertNotNull(hit);
        assertTrue(hit.arrow().distanceTo(hit.target()) < 1.0, "Projectile should pass close to target: " + hit.arrow().distanceTo(hit.target()));
        assertEquals(0.2, AimBotMath.leadPosition(target, new Vec3(0.1, 0.0, 0.0), 2).x, 1.0e-6);
        assertTrue(AimBotMath.potionSpeedFactor(true, 1, false, 0) > 1.0);
        assertTrue(AimBotMath.potionSpeedFactor(false, 0, true, 0) < 1.0);
    }

    @Test
    void timerSmartMultiplierRampsAndDecays() {
        float activity = 0.0f;
        for (int i = 0; i < 5; i++) {
            activity = TimerModule.updateSmartActivity(activity, true, true, 1.8, 1.0);
        }
        assertEquals(10.0f, activity, 1.0e-4f);
        assertEquals(1.0f, TimerModule.resolveSmartMultiplier(true, true, 1.8, activity), 1.0e-4f);
        activity = TimerModule.updateSmartActivity(activity, true, true, 1.8, 1.0);
        assertEquals(12.0f, activity, 1.0e-4f);
        assertEquals(1.8f, TimerModule.resolveSmartMultiplier(true, true, 1.8, activity), 1.0e-4f);
        activity = TimerModule.updateSmartActivity(activity, false, true, 1.8, 1.0);
        assertTrue(activity < 12.0f);
        assertEquals(1.8f, TimerModule.resolveSmartMultiplier(true, false, 1.8, 0.0f), 1.0e-4f);
        assertEquals(1.0f, TimerModule.resolveSmartMultiplier(false, false, 1.8, 100.0f), 1.0e-4f);
    }

    @Test
    void dragonFlyOverridesCreativeFlightVelocity() {
        DragonFlyModule dragon = new DragonFlyModule();
        Vec2 forward = new Vec2(0.0f, 1.0f);
        Input horizontal = new Input(true, false, false, false, false, false, false);
        Vec3 out = dragon.modifyTravelVelocity(
                new Vec3(0.1, 0.2, 0.1), 0.0f, forward, horizontal, 0.05f, false, 1.0, 1.0
        );
        assertEquals(0.0, out.x, 1.0e-4);
        assertEquals(0.0, out.y, 1.0e-4);
        assertEquals(1.0, out.z, 1.0e-4);

        Input vertical = new Input(false, false, false, false, true, false, false);
        Vec3 up = dragon.modifyTravelVelocity(
                new Vec3(0.0, 0.0, 0.0), 0.0f, Vec2.ZERO, vertical, 0.05f, false, 1.0, 2.0
        );
        assertEquals(2.0, up.y, 1.0e-4);
        assertEquals(0.0, up.x, 1.0e-4);
        assertTrue(DragonFlyModule.flyingLimit(0.05, true) > DragonFlyModule.flyingLimit(0.05, false));
    }

    @Test
    void quickClientPortsRegisterAndExposeExpectedModes() {
        ModuleManager mm = ModuleManager.getInstance();
        mm.init();
        assertNotNull(mm.getAimBot());
        assertNotNull(mm.getWebTrap());
        assertNotNull(mm.getDragonFly());
        assertEquals(List.of("Smooth", "Snap"), mm.getAimBot().getRotationModeSetting().getModes());
        assertTrue(mm.getAimBot().getWeaponSetting().isSelected("Bow"));
        assertTrue(mm.getAimBot().getWeaponSetting().isSelected("Crossbow"));
        assertFalse(mm.getAimBot().getWeaponSetting().isSelected("Trident"));
        assertEquals(List.of("Solo", "Multi"), mm.getWebTrap().getModeSetting().getModes());
        assertEquals(List.of("Grim 72", "Collision", "Grim Flag", "MetaHvH", "HVH", "Vanilla", "Grim73"),
                mm.getSpeed().getModeSetting().getModes());
    }

    @Test
    void elytraPursuitAndMacePredictionMathWorks() {
        Vec3 targetPos = new Vec3(10.0, 64.0, 0.0);
        Vec3 predicted = ElytraTargetModule.predictPursuitTarget(
                targetPos, new Vec3(0.5, 0.0, 0.0), new Vec3(1.0, 0.0, 0.0), "From Speed", 15.0, 3.0
        );
        assertTrue(predicted.x > targetPos.x);
        Vec3 lookPredicted = ElytraTargetModule.predictPursuitTarget(
                targetPos, new Vec3(0.5, 0.0, 0.0), new Vec3(1.0, 0.0, 0.0), "From Rotation", 15.0, 3.0
        );
        assertTrue(lookPredicted.distanceTo(targetPos) > predicted.distanceTo(targetPos));

        Vec3 targetEye = new Vec3(10.0, 65.6, 0.0);
        Vec3 point = ElytraTargetModule.computePursuitPoint(
                null, null, targetEye, new Vec3(0.4, 0.0, 0.0), new Vec3(0.0, 0.0, 1.0),
                new Vec3(0.0, 65.0, 0.0), new Vec3(0.2, 0.0, 0.0),
                0.0f, 0.0f, 7.0, "Legit", 1
        );
        assertNotNull(point);
        assertTrue(point.y > targetEye.y);
        assertTrue(point.distanceTo(targetEye) > 2.0);

        assertEquals(65.0, MaceHelperModule.predictVerticalEntityY(65.0, 0.0, true, 10.0), 1.0e-6);
        assertTrue(MaceHelperModule.predictVerticalEntityY(65.0, -0.4, false, 10.0) < 65.0);
    }
}
