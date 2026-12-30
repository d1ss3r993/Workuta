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

    @Test void lodAndSeasonalOverlaysFollowBothVanillaFogDistances() {
        var fog=new TerrainFog(10,90,40,80,1);
        assertEquals(1f,fog.visibility(0,0,10));
        assertEquals(.5f,fog.visibility(30,40,0),.0001f);
        assertEquals(.25f,fog.visibility(70,0,0),.0001f);
        assertEquals(0f,fog.visibility(0,80,0));
        assertTrue(fog.hiddenBeyond(81));
        assertFalse(fog.hiddenBeyond(79));
        var translucent=new TerrainFog(0,96,0,96,.6f);
        assertFalse(translucent.hiddenBeyond(180));
        assertEquals(.4f,translucent.visibility(180,0,0),.0001f);
        assertEquals(1f,TerrainFog.from(null).visibility(100,200,300));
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
        assertEquals(15, scenes.size());
    }

    @Test void sceneOptionsKeepTheirValuesAndAreOnlyShownWhenApplicable() {
        var sky = new AmbienceModule();
        var mode = setting(sky, "Atmosphere", ModeSetting.class);
        var snow = setting(sky,"Толщина снега",NumberSetting.class);
        var petals = setting(sky,"Цветение",NumberSetting.class);
        var ids = new java.util.HashSet<String>();
        for (Setting<?> s : sky.getSettings()) assertTrue(ids.add(s.getName()),s.getName());
        mode.setValueQuiet("Зима");
        snow.setValueQuiet(87d);
        assertTrue(snow.isVisible());
        assertFalse(petals.isVisible());
        mode.setValueQuiet("Япония");
        assertFalse(snow.isVisible());
        assertTrue(petals.isVisible());
        mode.setValueQuiet("Зима");
        assertEquals(87,snow.getInt());
    }

    @Test void precipitationAndLightningCanBeDisabledSeparately() {
        var sky = new AmbienceModule();
        sky.setEnabledQuiet(true);
        var mode = setting(sky, "Atmosphere", ModeSetting.class);
        mode.setValueQuiet("Гроза");
        assertTrue(sky.stormScene());
        assertTrue(sky.rainScale()>0);
        setting(sky,"Дождь",dev.workutadlc.module.setting.BooleanSetting.class).setValueQuiet(false);
        assertEquals(0f,sky.rainScale());
        assertTrue(sky.lightning(0)>0);
        assertEquals(0f,sky.lightning(500));
        setting(sky,"Частота молний",NumberSetting.class).setValueQuiet(0d);
        assertEquals(0f,sky.lightning(0));
        mode.setValueQuiet("Светлячки");
        assertFalse(sky.stormScene());
    }

    @Test void skyControlsDoNotLeakIntoOtherScenes() {
        var sky = new AmbienceModule();
        var mode = setting(sky, "Atmosphere", ModeSetting.class);
        mode.setValueQuiet("Зима");
        setting(sky,"Сияние",NumberSetting.class).setValueQuiet(18d);
        var matrix = new Matrix4f();
        sky.populateSkyUniforms(new Vector4f(),new Vector3f(),matrix);
        assertEquals(.18f,matrix.m31(),.001f);
        mode.setValueQuiet("Рассвет");
        sky.populateSkyUniforms(new Vector4f(),new Vector3f(),matrix);
        assertEquals(.6f,matrix.m31(),.001f);
        assertEquals(.75f,matrix.m32(),.001f);
    }
}
