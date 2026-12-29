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
        assertNotNull(mm.getDragonFly());
        assertEquals(List.of("Grim 72", "Collision", "Grim Flag", "MetaHvH", "HVH", "Vanilla", "Grim73"),
                mm.getSpeed().getModeSetting().getModes());
    }
}
