package dev.workutadlc.module.impl;

import dev.workutadlc.module.setting.ModeSetting;
import dev.workutadlc.module.setting.NumberSetting;
import net.minecraft.client.renderer.fog.FogData;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class AtmosphereSceneTest {
    @Test void presetsPreserveTheFogRangeAndSignalTheirOwnSky() {
        var sky = new AmbienceModule();
        var mode = (ModeSetting) sky.getSettings().stream().filter(s -> s.getName().equals("Atmosphere")).findFirst().orElseThrow();
        for (var setting : sky.getSettings()) {
            if (setting instanceof NumberSetting n) {
                if (n.getName().equals("Fog Start")) n.setValueQuiet(60d);
                if (n.getName().equals("Fog End")) n.setValueQuiet(208d);
            }
        }
        sky.setEnabledQuiet(true);
        var scenes = new java.util.HashSet<Integer>();
        for (String preset : mode.getModes()) {
            if (preset.equals("Вручную")) continue;
            mode.setValueQuiet(preset);
            var fog = new FogData();
            sky.applyFog(fog);
            assertEquals(60f, fog.environmentalStart);
            assertEquals(208f, fog.environmentalEnd);
            var offsets = new Vector3f();
            sky.populateSkyUniforms(new Vector4f(), offsets, new Matrix4f());
            assertTrue(scenes.add(Math.round(offsets.y)),preset);
        }
        assertEquals(12, scenes.size());
    }
}
