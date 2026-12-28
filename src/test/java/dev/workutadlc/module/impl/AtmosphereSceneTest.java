package dev.workutadlc.module.impl;

import dev.workutadlc.module.setting.ColorSetting;
import dev.workutadlc.module.setting.ModeSetting;
import dev.workutadlc.module.setting.Setting;
import dev.workutadlc.module.setting.NumberSetting;
import net.minecraft.client.renderer.fog.FogData;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class AtmosphereSceneTest {
    private static <T extends Setting<?>> T setting(AmbienceModule module, String name, Class<T> type) {
        return module.getSettings().stream().filter(s -> s.getName().equals(name))
                .map(type::cast).findFirst().orElseThrow();
    }

    @Test void presetSkyAndFogCanUseIndependentColors() {
        var sky = new AmbienceModule();
        sky.setEnabledQuiet(true);
        setting(sky, "Atmosphere", ModeSetting.class).setValueQuiet("Снег");
        var tint = setting(sky, "Цвет тумана", ColorSetting.class);
        var horizon = setting(sky, "Первый цвет", ColorSetting.class);
        assertFalse(tint.isVisible());
        assertFalse(horizon.isVisible());
        setting(sky, "Палитра неба", ModeSetting.class).setValueQuiet("Свои цвета");
        assertTrue(horizon.isVisible());
        horizon.setValueQuiet(0xff00ff00);
        var baseSky = new Vector4f();
        sky.populateSkyUniforms(baseSky, new Vector3f(), new Matrix4f());
        assertEquals(new Vector4f(0, 1, 0, 1), baseSky);
        setting(sky, "Палитра тумана", ModeSetting.class).setValueQuiet("Свой цвет");
        assertTrue(tint.isVisible());
        tint.setValueQuiet(0xff0000ff);
        var fog = new FogData();
        fog.color = new Vector4f(0, 0, 0, 1);
        sky.applyFog(fog);
        assertEquals(0f, fog.color.y);
        assertTrue(fog.color.z > .7f);
        var unchanged = new Vector4f();
        sky.populateSkyUniforms(unchanged, new Vector3f(), new Matrix4f());
        assertEquals(baseSky, unchanged);
        setting(sky, "Палитра тумана", ModeSetting.class).setValueQuiet("Как небо");
        fog.color.zero();
        sky.applyFog(fog);
        assertTrue(fog.color.y > .7f);
        assertEquals(0f, fog.color.z);
    }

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
