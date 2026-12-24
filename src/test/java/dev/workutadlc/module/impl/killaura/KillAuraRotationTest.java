package dev.workutadlc.module.impl.killaura;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class KillAuraRotationTest {
    private static final class DummyStrategy implements RotationStrategy {
        @Override
        public float yawSpeed() {
            return -1.0f;
        }

        @Override
        public float pitchSpeed() {
            return -1.0f;
        }

        @Override
        public RotationMode rotationMode() {
            return RotationMode.SILENT;
        }

        @Override
        public AimRay aimRay(net.minecraft.client.player.LocalPlayer player, net.minecraft.world.entity.Entity entity, Rotation rotation) {
            return null;
        }
    }

    @Test
    void rotationMathMatchesMinecraftAngles() {
        Rotation forward = Rotation.between(new Vec3(0.0, 0.0, 0.0), new Vec3(0.0, 0.0, 1.0));
        assertEquals(0.0f, forward.yaw(), 1.0e-4f);
        assertEquals(0.0f, forward.pitch(), 1.0e-4f);
        assertEquals(20.0, Rotation.angleDistance(350.0f, 10.0f), 1.0e-4);
        assertEquals(-170.0f, Rotation.wrapDegrees(190.0f), 1.0e-4f);
        assertEquals(90.0f, new Rotation(0.0f, 120.0f).clamped().pitch(), 1.0e-4f);
    }

    @Test
    void randomAndSmootherQuantizeToSensitivityStep() {
        RotationRandom first = new RotationRandom(1234L);
        RotationRandom second = new RotationRandom(1234L);
        for (int i = 0; i < 8; i++) {
            float a = first.sampleFloat(-0.5f, 0.5f);
            float b = second.sampleFloat(-0.5f, 0.5f);
            assertEquals(a, b, 0.0f);
            assertTrue(a >= -0.5f && a <= 0.5f);
        }

        RotationSmoother smoother = new RotationSmoother(new DummyStrategy(), 0.5);
        assertEquals(0.15f, smoother.sensitivityStep(), 1.0e-4f);
        assertEquals(10.30f, smoother.quantize(10.0f, 10.37f), 1.0e-4f);
        assertEquals(10.0f, smoother.quantize(10.0f, 10.07f), 1.0e-4f);
    }

    @Test
    void controllerTracksClampedTargetRotation() {
        RotationController controller = new RotationController(new DummyStrategy());
        controller.updateTarget(null, new Rotation(10.0f, 5.0f), new Rotation(20.0f, 120.0f), RotationPriority.FORCE);
        assertNotNull(controller.currentRotation());
        assertEquals(20.0f, controller.currentRotation().yaw(), 1.0e-4f);
        assertEquals(90.0f, controller.currentRotation().pitch(), 1.0e-4f);
        assertEquals(RotationPriority.FORCE, controller.priority());
        assertEquals(controller, AimRotation.controller());
        controller.clearRotation(null);
        assertNull(AimRotation.controller());
    }

    @Test
    void aimPointTrackerClampsOutsideRangeAndCentersInside() {
        AABB box = new AABB(-0.3, 0.0, 2.0, 0.3, 1.8, 2.6);
        Vec3 near = new Vec3(0.0, 1.62, 0.0);
        assertEquals(box.getCenter(), AimPointTracker.aimPoint(near, box, 3.0f));

        Vec3 far = new Vec3(10.0, 1.0, 10.0);
        Vec3 clamped = AimPointTracker.aimPoint(far, box, 3.0f);
        assertEquals(box.maxX, clamped.x, 1.0e-4);
        assertEquals(1.0, clamped.y, 1.0e-4);
        assertEquals(box.maxZ, clamped.z, 1.0e-4);
    }
}
