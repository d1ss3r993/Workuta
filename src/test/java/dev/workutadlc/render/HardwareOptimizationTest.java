package dev.workutadlc.render;

import com.google.gson.JsonObject;
import dev.workutadlc.config.PulseConfig;
import dev.workutadlc.module.impl.AmbienceModule;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class HardwareOptimizationTest {

    @Test
    void starrySunsetPacksCloudControlsAndWarmHorizon() {
        var ambience = new AmbienceModule();
        ambience.getSkyStyleSetting().setValueQuiet("Starry Sunset");
        var tint = new Vector4f();
        var mode = new org.joml.Vector3f();
        var params = new Matrix4f();
        ambience.populateSkyUniforms(tint, mode, params);
        assertEquals(5f, mode.y);
        assertEquals(.5f, params.m20(), .001f);
        assertEquals(.945f, tint.w, .001f);
        assertEquals(249f / 255, tint.x, .001f);
        assertEquals(131f / 255, params.m02(), .001f);
    }

    @Test
    void detectsGpuVendorsAndBackendsCorrectly() {
        assertEquals(HardwareProfile.GpuVendor.AMD,
                HardwareProfile.detectVendor("ATI Technologies Inc.", "AMD Radeon RX 7800 XT"));
        assertEquals(HardwareProfile.GpuVendor.AMD,
                HardwareProfile.detectVendor("Advanced Micro Devices", "Radeon(TM) Graphics"));
        assertEquals(HardwareProfile.GpuVendor.NVIDIA,
                HardwareProfile.detectVendor("NVIDIA Corporation", "NVIDIA GeForce RTX 4070"));
        assertEquals(HardwareProfile.GpuVendor.INTEL,
                HardwareProfile.detectVendor("Intel Corporation", "Intel(R) Arc(TM) A770 Graphics"));
        assertEquals(HardwareProfile.GpuVendor.INTEL,
                HardwareProfile.detectVendor("Intel", "Intel(R) Iris(R) Xe Graphics"));
        assertEquals(HardwareProfile.GpuVendor.UNKNOWN,
                HardwareProfile.detectVendor("Generic", "Custom Accelerator"));

        assertEquals(HardwareProfile.GraphicsBackend.VULKAN, HardwareProfile.detectBackend("Vulkan 1.3"));
        assertEquals(HardwareProfile.GraphicsBackend.OPENGL, HardwareProfile.detectBackend("OpenGL 4.6"));
        assertEquals(HardwareProfile.GraphicsBackend.UNKNOWN, HardwareProfile.detectBackend("Other"));
    }

    @Test
    void distinguishesIntegratedFromDiscreteGpus() {
        assertTrue(HardwareProfile.detectIntegrated(false, "Intel(R) UHD Graphics 770"));
        assertTrue(HardwareProfile.detectIntegrated(false, "Intel(R) Iris(R) Xe Graphics"));
        assertTrue(HardwareProfile.detectIntegrated(false, "AMD Radeon(TM) Graphics"));
        assertTrue(HardwareProfile.detectIntegrated(false, "AMD Radeon(TM) Vega 8 Graphics"));
        assertTrue(HardwareProfile.detectIntegrated(true, "Unknown Device"));

        assertFalse(HardwareProfile.detectIntegrated(false, "AMD Radeon RX 7800 XT"));
        assertFalse(HardwareProfile.detectIntegrated(false, "NVIDIA GeForce RTX 4070"));
        assertFalse(HardwareProfile.detectIntegrated(false, "Intel(R) Arc(TM) A770 Graphics"));
    }

    @Test
    void performanceModesAndConfigRoundtripWork() {
        HardwareProfile hw = HardwareProfile.getInstance();
        HardwareProfile.PerformanceMode prev = hw.getMode();
        try {
            hw.setModeQuiet(HardwareProfile.PerformanceMode.QUALITY);
            assertEquals(1.0f, hw.getSegmentScale(), 1e-5f);
            assertEquals(1.0f, hw.getParticleScale(), 1e-5f);
            assertEquals(2, hw.effectiveShadowLayers(2));
            assertTrue(hw.allowHeavyGlow());

            hw.setModeQuiet(HardwareProfile.PerformanceMode.BALANCED);
            assertEquals(0.72f, hw.getSegmentScale(), 1e-5f);
            assertEquals(0.65f, hw.getParticleScale(), 1e-5f);
            assertEquals(1, hw.effectiveShadowLayers(2));
            assertTrue(hw.allowHeavyGlow());

            hw.setModeQuiet(HardwareProfile.PerformanceMode.MAX_FPS);
            assertEquals(0.50f, hw.getSegmentScale(), 1e-5f);
            assertEquals(0.40f, hw.getParticleScale(), 1e-5f);
            assertEquals(0, hw.effectiveShadowLayers(2));
            assertFalse(hw.allowHeavyGlow());

            JsonObject serialized = PulseConfig.getInstance().serialize(false);
            assertEquals("MAX_FPS", serialized.get("performanceMode").getAsString());

            hw.setModeQuiet(HardwareProfile.PerformanceMode.QUALITY);
            PulseConfig.getInstance().deserialize(serialized, false);
            assertEquals(HardwareProfile.PerformanceMode.MAX_FPS, hw.getMode());
        } finally {
            hw.setModeQuiet(prev);
        }
    }

    @Test
    void worldProjectionMatchesJomlMatrixAndZeroAllocOverload() {
        Vec3 camPos = new Vec3(10.5, 64.25, -42.75);
        Matrix4f viewProj = new Matrix4f()
                .perspective((float) Math.toRadians(75.0), 16.0f / 9.0f, 0.05f, 512.0f)
                .lookAt(0.0f, 0.0f, 0.0f, 0.6f, -0.25f, -0.75f, 0.0f, 1.0f, 0.0f);

        double wx = 15.25;
        double wy = 62.5;
        double wz = -50.1;
        float lw = 960.0f;
        float lh = 540.0f;

        Vector4f ref = new Vector4f((float) (wx - camPos.x), (float) (wy - camPos.y), (float) (wz - camPos.z), 1.0f)
                .mul(viewProj);
        assertTrue(ref.w > 0.02f);
        float expectedX = ((ref.x / ref.w) * 0.5f + 0.5f) * lw;
        float expectedY = (0.5f - (ref.y / ref.w) * 0.5f) * lh;
        double expectedDist = Math.sqrt(
                Math.pow((float) (wx - camPos.x), 2)
                        + Math.pow((float) (wy - camPos.y), 2)
                        + Math.pow((float) (wz - camPos.z), 2));

        WorldProjection.Projected projected = WorldProjection.project(wx, wy, wz, camPos, viewProj, lw, lh);
        assertNotNull(projected);
        assertEquals(expectedX, projected.x(), 1e-3f);
        assertEquals(expectedY, projected.y(), 1e-3f);
        assertEquals(ref.w, projected.w(), 1e-4f);
        assertEquals(expectedDist, projected.distance(), 1e-4);

        float[] buf = new float[6];
        assertTrue(WorldProjection.projectInto(wx, wy, wz, camPos, viewProj, lw, lh, buf, 2));
        assertEquals(projected.x(), buf[2], 1e-4f);
        assertEquals(projected.y(), buf[3], 1e-4f);
        assertEquals((float) projected.distance(), buf[4], 1e-4f);

        // Point behind camera returns null / false
        assertNull(WorldProjection.project(camPos.x - 3.0, camPos.y + 1.0, camPos.z + 4.0, camPos, viewProj, lw, lh));
        assertFalse(WorldProjection.projectInto(camPos.x - 3.0, camPos.y + 1.0, camPos.z + 4.0, camPos, viewProj, lw, lh, buf, 0));
    }

    @Test
    void ambienceSkyCacheSizingThrottlingAndLightmapSignatureWork() {
        assertArrayEquals(new int[]{640, 320}, AmbienceModule.resolveSkyCacheDimensions("1x"));
        assertArrayEquals(new int[]{448, 224}, AmbienceModule.resolveSkyCacheDimensions("2x"));
        assertArrayEquals(new int[]{256, 128}, AmbienceModule.resolveSkyCacheDimensions("4x"));

        long interval = AmbienceModule.resolveSkyCacheIntervalNanos(1.0);
        assertEquals(33_333_333L, interval);
        assertEquals(22_000_000L, AmbienceModule.resolveSkyCacheIntervalNanos(2.5));

        assertTrue(AmbienceModule.shouldRebakeSkyCache(false, 640, 320, 640, 320, 1, 1, 0L, interval));
        assertFalse(AmbienceModule.shouldRebakeSkyCache(true, 640, 320, 640, 320, 42, 42, 8_000_000L, interval));
        assertTrue(AmbienceModule.shouldRebakeSkyCache(true, 640, 320, 448, 224, 42, 42, 8_000_000L, interval));
        assertTrue(AmbienceModule.shouldRebakeSkyCache(true, 640, 320, 640, 320, 42, 99, 8_000_000L, interval));
        assertTrue(AmbienceModule.shouldRebakeSkyCache(true, 640, 320, 640, 320, 42, 42, interval, interval));

        AmbienceModule ambience = new AmbienceModule();
        assertEquals(0, ambience.getWorldColorSignature());
        ambience.setEnabled(true);
        int sig1 = ambience.getWorldColorSignature();
        assertNotEquals(0, sig1);
        assertEquals(sig1, ambience.getWorldColorSignature());
        ambience.setEnabled(false);
        assertEquals(0, ambience.getWorldColorSignature());
    }
}
