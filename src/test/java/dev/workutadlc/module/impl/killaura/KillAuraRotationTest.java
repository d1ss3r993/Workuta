package dev.workutadlc.module.impl.killaura;

import com.google.gson.JsonObject;
import dev.workutadlc.config.PulseConfig;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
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

    @Test
    void customCurveInterpolationAndPersistenceWork() {
        float[] rising = {0.0f, 0.25f, 0.5f, 0.75f, 1.0f};
        assertEquals(0.0f, CustomRotationProfile.sample(rising, 0.0f), 1.0e-4f);
        assertEquals(1.0f, CustomRotationProfile.sample(rising, 1.0f), 1.0e-4f);
        assertEquals(0.5f, CustomRotationProfile.sample(rising, 0.5f), 1.0e-4f);
        assertEquals(0.0f, CustomRotationProfile.sample(rising, -2.0f), 1.0e-4f);
        assertEquals(1.0f, CustomRotationProfile.sample(rising, 2.0f), 1.0e-4f);

        CustomRotationProfile profile = CustomRotationProfile.get();
        JsonObject backup = profile.toJson().deepCopy();
        try {
            profile.resetAll();
            profile.setPoint(CustomRotationProfile.YAW_CURVE, 2, 0.93f);
            assertTrue(profile.evaluate(CustomRotationProfile.YAW_CURVE, 0.5f) > 0.8f);
            var json = profile.toJson();
            profile.resetAll();
            profile.fromJson(json);
            assertEquals(0.93f, profile.point(CustomRotationProfile.YAW_CURVE, 2), 1.0e-4f);
        } finally {
            profile.fromJson(backup);
        }
    }

    @Test
    void customRotationEasingAccelerationNoStopAndOvershootWork() {
        CustomRotationProfile profile = CustomRotationProfile.get();
        JsonObject backup = profile.toJson().deepCopy();
        try {
            assertEquals(0.0f, CustomRotationProfile.ease(0.0f, "Sigmoid"), 1.0e-3f);
            assertEquals(1.0f, CustomRotationProfile.ease(1.0f, "Sigmoid"), 1.0e-3f);
            assertEquals(0.5f, CustomRotationProfile.ease(0.5f, "Sigmoid"), 1.0e-2f);
            assertTrue(CustomRotationProfile.ease(0.25f, "Ease In") < CustomRotationProfile.ease(0.25f, "Ease Out"));
            assertTrue(CustomRotationProfile.ease(0.7f, "Back") > 1.0f);

            profile.resetAll();
            profile.setOvershoot(true);
            profile.setOvershootAmount(0.8f);
            float overYaw = 0.0f;
            boolean overshot = false;
            for (int i = 0; i < 80; i++) {
                var over = profile.step(overYaw, 0.0f, 10.0f, 0.0f, 0.5f, 0.5, i);
                overYaw = over.rotation().yaw();
                if (overYaw > 10.05f) {
                    overshot = true;
                    break;
                }
            }
            assertTrue(overshot, "Overshoot should fly past target yaw, got " + overYaw);

            profile.resetAll();
            profile.setNoStop(true);
            profile.setNoStopStrength(0.6f);
            float yaw = 20.0f;
            float pitch = 10.0f;
            boolean movedNearTarget = false;
            for (int i = 0; i < 40; i++) {
                var step = profile.step(yaw, pitch, 20.0f, 10.0f, 0.2f, 0.5, i);
                yaw = step.rotation().yaw();
                pitch = step.rotation().pitch();
                if (Math.abs(step.yawStep()) > 0.01f || Math.abs(step.pitchStep()) > 0.01f) {
                    movedNearTarget = true;
                }
            }
            assertTrue(movedNearTarget, "No Stop should keep rotation moving even on target");
            assertTrue(Math.abs(yaw - 20.0f) < 12.0f, "No Stop micro-movement must stay near target");

            profile.resetAll();
            profile.setMinSpeed(4.0f);
            profile.setMaxSpeed(30.0f);
            profile.setYawAccel(1.0f);
            profile.setInterpSpeed(0.5f);
            assertEquals("Ease Out", profile.easing());
            profile.setEasing("Sigmoid");
            assertEquals("Sigmoid", profile.easing());
        } finally {
            profile.fromJson(backup);
        }
    }

    @Test
    void customRotationStepsConvergeAndMultiPointsStayInsideBox() {
        CustomRotationProfile profile = CustomRotationProfile.get();
        JsonObject backup = profile.toJson().deepCopy();
        try {
            profile.resetAll();
            float yaw = 10.0f;
            float pitch = 5.0f;
            for (int i = 0; i < 220; i++) {
                var step = profile.step(yaw, pitch, 60.0f, 25.0f, 0.5f, 0.5, i);
                yaw = step.rotation().yaw();
                pitch = step.rotation().pitch();
            }
            assertEquals(60.0f, yaw, 6.0f);
            assertEquals(25.0f, pitch, 6.0f);

            AABB box = new AABB(-0.3, 0.0, 2.0, 0.3, 1.8, 2.6);
            List<Vec3> headOnly = CustomRotationProfile.multiPoints(box, Set.of("Head"));
            List<Vec3> all = CustomRotationProfile.multiPoints(box, Set.of("Head", "Torso", "Arms", "Legs", "Feet", "Sides"));
            assertTrue(headOnly.size() >= 1);
            assertTrue(all.size() > headOnly.size());
            for (Vec3 point : all) {
                assertTrue(point.x >= box.minX && point.x <= box.maxX);
                assertTrue(point.y >= box.minY && point.y <= box.maxY);
                assertTrue(point.z >= box.minZ && point.z <= box.maxZ);
            }

            profile.setWholeHitbox(true);
            profile.setAimZones(Set.of("Head"));
            List<Vec3> whole = profile.multiPoints(box);
            assertTrue(whole.size() >= 27, "Whole hitbox mode should cover the full box grid");
            for (Vec3 point : whole) {
                assertTrue(point.x >= box.minX && point.x <= box.maxX);
                assertTrue(point.y >= box.minY && point.y <= box.maxY);
                assertTrue(point.z >= box.minZ && point.z <= box.maxZ);
            }
            assertFalse(profile.isAimZoneSelected("Torso"));
            profile.toggleAimZone("Torso");
            assertTrue(profile.isAimZoneSelected("Torso"));

            assertEquals(0, CustomRotationProfile.multiPointIndex(5, 0, 6));
            assertEquals(1, CustomRotationProfile.multiPointIndex(5, 6, 6));
            assertEquals(0, CustomRotationProfile.multiPointIndex(5, 30, 6));
        } finally {
            profile.fromJson(backup);
        }
    }

    @Test
    void customRotationConfigRoundTripsAndModeAliasResolves() {
        assertEquals("custom", KillAuraRotationEngine.resolveModeKey("Custom"));
        CustomRotationProfile profile = CustomRotationProfile.get();
        JsonObject backup = profile.toJson().deepCopy();
        PulseConfig config = PulseConfig.getInstance();
        var original = config.serialize(false);
        try {
            profile.resetAll();
            profile.setPoint(CustomRotationProfile.NOISE_CURVE, 4, 0.77f);
            profile.setEasing("Sigmoid");
            profile.setYawAccel(0.82f);
            profile.setPitchAccel(0.37f);
            profile.setInterpSpeed(1.45f);
            profile.setSmoothness(0.55f);
            profile.setMinSpeed(5.0f);
            profile.setMaxSpeed(64.0f);
            profile.setNoStop(true);
            profile.setNoStopStrength(0.63f);
            profile.setOvershoot(true);
            profile.setOvershootAmount(0.52f);
            profile.setWholeHitbox(true);
            profile.setPointHold(11.0f);
            profile.setAimZones(Set.of("Head", "Sides"));
            var saved = config.serialize(false);
            profile.resetAll();
            config.deserialize(saved, false);
            assertEquals(0.77f, profile.point(CustomRotationProfile.NOISE_CURVE, 4), 1.0e-4f);
            assertEquals("Sigmoid", profile.easing());
            assertEquals(0.82f, profile.yawAccel(), 1.0e-4f);
            assertEquals(0.37f, profile.pitchAccel(), 1.0e-4f);
            assertEquals(1.45f, profile.interpSpeed(), 1.0e-4f);
            assertEquals(0.55f, profile.smoothness(), 1.0e-4f);
            assertEquals(5.0f, profile.minSpeed(), 1.0e-4f);
            assertEquals(64.0f, profile.maxSpeed(), 1.0e-4f);
            assertTrue(profile.noStop());
            assertEquals(0.63f, profile.noStopStrength(), 1.0e-4f);
            assertTrue(profile.overshoot());
            assertEquals(0.52f, profile.overshootAmount(), 1.0e-4f);
            assertTrue(profile.wholeHitbox());
            assertEquals(11.0f, profile.pointHoldValue(), 1.0e-4f);
            assertTrue(profile.isAimZoneSelected("Head"));
            assertTrue(profile.isAimZoneSelected("Sides"));
            assertFalse(profile.isAimZoneSelected("Torso"));
        } finally {
            config.deserialize(original, false);
            profile.fromJson(backup);
        }
    }
}
