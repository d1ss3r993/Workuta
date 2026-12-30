package dev.workutadlc.module.impl.killaura;

import com.google.gson.JsonObject;
import dev.workutadlc.config.PulseConfig;
import dev.workutadlc.module.ModuleManager;
import dev.workutadlc.module.impl.KillAuraModule;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class RotationPresetsTest {
    @Test void applyingOneSlotRestoresAllRotationsAndNothingElse() {
        var aura=new KillAuraModule();
        var presets=aura.rotationPresets();
        var custom=CustomRotationProfile.get();
        var original=custom.toJson();
        try {
            custom.resetAll();
            var neuro=aura.neuroSettings();
            var profile=neuro.profile();
            aura.matrixSettings().yaw.setValueQuiet(30d);
            aura.getRotationSetting().setValueQuiet("Matrix");
            custom.setPointPath("Glide");
            custom.applyTemplate(CustomRotationProfile.Template.QUICK);
            presets.save(0);
            var saved=presets.toJson();
            aura.resetToDefaults();
            custom.resetAll();
            aura.getRangeSetting().setValueQuiet(4.5);
            presets.save(1);
            var second=presets.slot(1);
            assertNotEquals(presets.slot(0),second);
            presets.fromJson(saved);
            assertNull(presets.slot(1));
            saved.getAsJsonObject("0").addProperty("Rotation","Custom");
            assertEquals("Matrix",presets.slot(0).mode());
            assertFalse(saved.getAsJsonObject("0").has("Neuro profile"));
            assertEquals("Nearest",presets.slot(0).matrixFocus());
            assertEquals("Glide",presets.slot(0).customPath());
            assertTrue(custom.matches(CustomRotationProfile.Template.BALANCED));
            presets.apply(presets.slot(0));
            assertEquals(presets.slot(0),presets.capture());
            assertFalse(aura.isEnabled());
            assertEquals(4.5,aura.getRangeSetting().get());
            assertEquals(30,aura.matrixSettings().yaw.getInt());
            assertEquals(profile,neuro.profile());
            assertTrue(aura.getRotationSetting().is("Matrix"));
            assertTrue(custom.matches(CustomRotationProfile.Template.QUICK));
            presets.clear(0);
            assertNull(presets.slot(0));
            assertEquals("Glide",custom.pointPath());
        } finally {
            custom.fromJson(original);
        }
    }

    @Test void namesSurviveReplacementsButAreKeptSeparateFromTheUndoHistory() {
        var aura=new KillAuraModule();
        var presets=aura.rotationPresets();
        var before=presets.capture();
        presets.save(0);
        presets.rename(0,"  Рывок + прыжок\n\u00a7\u202e  ");
        assertEquals("Рывок + прыжок",presets.name(0));
        assertEquals(before,presets.slot(0));
        assertEquals(before,presets.capture());
        aura.getRotationSetting().setValueQuiet("Custom");
        presets.save(0);
        presets.save(2);
        presets.rename(2,"б".repeat(40));
        presets.fromJson(presets.toJson());
        assertEquals("Рывок + прыжок",presets.name(0));
        assertEquals("Custom",presets.slot(0).mode());
        assertEquals(24,presets.name(2).length());
        presets.clear(0);
        assertEquals("",presets.name(0));
        assertFalse(presets.toJson().has("0"));
    }

    @Test void retiredRotationsKeepTheirPresetNameAndOtherSettings() {
        var aura = new KillAuraModule();
        var presets = aura.rotationPresets();
        presets.save(0);
        presets.rename(0, "Duels");
        var original = presets.toJson();
        for (var name : java.util.List.of("Shard", "Spooky", "SpookyTime", "FunTime", "Smooth", "Плавный")) {
            var data = original.deepCopy();
            data.getAsJsonObject("0").addProperty("Rotation", name);
            data.getAsJsonObject("0").addProperty("Neuro profile","Manual");
            data.getAsJsonObject("0").addProperty("Neuro reaction",250);
            presets.fromJson(data);
            assertEquals(original, presets.toJson(), name);
            assertEquals("Grim", KillAuraRotationEngine.savedMode(name));
        }
    }

    @Test void malformedPresetDoesNotOverwriteItsNeighborsOrTheRunningControls() {
        var aura=new KillAuraModule();
        var presets=aura.rotationPresets();
        for (int i=0;i<3;i++) presets.save(i);
        var before=presets.capture();
        var data=presets.toJson();
        data.getAsJsonObject("0").addProperty("Matrix yaw",Double.NaN);
        data.getAsJsonObject("1").addProperty("Rotation","Other");
        data.getAsJsonObject("2").addProperty("attackRange",4.5);
        data.getAsJsonObject("2").getAsJsonObject("custom").addProperty("easing","Unlisted");
        presets.fromJson(data);
        assertNull(presets.slot(0));
        assertNull(presets.slot(1));
        assertNotNull(presets.slot(2));
        assertFalse(presets.toJson().getAsJsonObject("2").has("attackRange"));
        assertEquals(before,presets.capture());
        presets.fromJson(new JsonObject());
        assertNull(presets.slot(2));
    }

    @Test void personalSlotsSurviveStartupButAreIgnoredBySharedConfigs() {
        var modules=ModuleManager.getInstance();
        modules.init();
        var aura=modules.getKillAura();
        var presets=aura.rotationPresets();
        var config=PulseConfig.getInstance();
        var original=config.serialize(true);
        try {
            aura.getRotationSetting().setValueQuiet("Custom");
            presets.save(2);
            var expected=presets.slot(2);
            var local=config.serialize(true);
            var shared=config.serialize(false);
            assertTrue(local.has("rotationPresets"));
            assertFalse(shared.has("rotationPresets"));
            presets.clear(2);
            config.deserialize(local,true);
            assertEquals(expected,presets.slot(2));
            shared.add("rotationPresets",new JsonObject());
            config.deserialize(shared,false);
            assertEquals(expected,presets.slot(2));
            local.remove("rotationPresets");
            config.deserialize(local,true);
            assertNull(presets.slot(2));
        } finally {
            config.deserialize(original,true);
        }
    }
}
