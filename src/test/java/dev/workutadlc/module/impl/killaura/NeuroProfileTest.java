package dev.workutadlc.module.impl.killaura;

import dev.workutadlc.module.impl.KillAuraModule;
import java.util.Random;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class NeuroProfileTest {
    @Test void profileEditsPreservePresetsAndVisibility() {
        var aura = new KillAuraModule();
        aura.getRotationSetting().setValueQuiet("Neuro");
        var settings = aura.neuroSettings();
        assertSame(NeuroProfile.BALANCED, settings.profile());
        settings.style.setValueQuiet("Sharp");
        assertFalse(settings.controls.getFirst().setting().isVisible());
        settings.edit(settings.controls.getFirst(), 18);
        assertEquals(18, settings.profile().yaw());
        assertEquals(NeuroProfile.SHARP.pitch(), settings.profile().pitch());
        assertTrue(settings.controls.stream().noneMatch(c -> c.setting().isVisible()));
        assertFalse(settings.reaction.isVisible());
        assertFalse(settings.missChance.isVisible());
        settings.style.setValueQuiet("Sharp");
        assertSame(NeuroProfile.SHARP, settings.profile());
        settings.style.setValueQuiet("Manual");
        assertEquals(18, settings.profile().yaw());
        aura.getRotationSetting().setValueQuiet("Custom");
        assertFalse(settings.focus.isVisible());
        assertFalse(settings.style.isVisible());
        assertFalse(settings.controls.getFirst().setting().isVisible());
        aura.resetToDefaults();
        assertSame(NeuroProfile.BALANCED, settings.profile());
        settings.style.setValueQuiet("Manual");
        assertEquals(NeuroProfile.BALANCED, settings.profile());
    }

    @Test void inactiveControlsAlsoRoundTripWithTheGameConfig() {
        var modules = dev.workutadlc.module.ModuleManager.getInstance();
        modules.init();
        var aura = modules.getKillAura();
        var config = dev.workutadlc.config.PulseConfig.getInstance();
        var original = config.serialize(false);
        try {
            aura.resetToDefaults();
            var style = aura.neuroSettings();
            style.style.setValueQuiet("Airborne");
            style.focus.setValueQuiet("Full box");
            style.edit(style.controls.getFirst(),24d);
            var expected = style.profile();
            aura.matrixSettings().pitch.setValueQuiet(17d);
            aura.getRotationSetting().setValueQuiet("Custom");
            var saved = config.serialize(false);
            aura.resetToDefaults();
            config.deserialize(saved,false);
            assertTrue(aura.getRotationSetting().is("Custom"));
            assertEquals(17,aura.matrixSettings().pitch.getInt());
            assertEquals(NeuroProfile.Focus.WHOLE,style.region());
            assertEquals(expected,style.profile());

            var legacy = saved.getAsJsonObject("modules").getAsJsonObject("kill_aura").getAsJsonObject("settings");
            legacy.remove("Neuro profile");
            legacy.remove("Neuro focus");
            for (var c : style.controls) legacy.remove(c.setting().getName());
            for (var setting : aura.matrixSettings().controls) legacy.remove(setting.getName());
            legacy.addProperty("Rotation","Neuro");
            legacy.addProperty("Neuro reaction",200);
            config.deserialize(saved,false);
            assertEquals(200,aura.neuroSettings().reaction.getInt());
            assertEquals(NeuroProfile.Focus.TORSO,style.region());
            assertEquals(NeuroProfile.BALANCED,style.profile());
            assertEquals(5,aura.matrixSettings().pitch.getInt());
            style.style.setValueQuiet("Manual");
            assertEquals(NeuroProfile.BALANCED,style.profile());
        } finally {
            config.deserialize(original,false);
        }
    }

    @Test void everyPresetCanBeCopiedWithoutRoundingAnyOtherSetting() {
        var settings = new NeuroSettings();
        for (String name : settings.style.getModes()) {
            if ("Manual".equals(name)) continue;
            settings.style.setValueQuiet(name);
            var base = settings.profile();
            var first = settings.controls.getFirst();
            settings.edit(first,first.read().applyAsInt(base));
            assertEquals(base,settings.profile());
        }
    }

    @Test void stabilizationRejectsNoiseButKeepsFastMovementAndWrapsYaw() {
        var filter = new AdaptiveAngleFilter();
        var initial = new Rotation(179, 0);
        assertSame(initial, filter.apply(initial,100));
        var next = filter.apply(new Rotation(-179,1),100);
        assertTrue(next.yaw() > 179 && next.yaw() < 181);
        assertTrue(next.pitch() > 0 && next.pitch() < .5f);
        var quick = filter.apply(new Rotation(-99,40),100);
        assertTrue(quick.yaw() > 245 && quick.pitch() > 30);
        filter.reset();
        assertSame(initial,filter.apply(initial,100));
        assertSame(next,filter.apply(next,0));
    }

    @Test void allProfilesRespectIndependentLimitsAndTheSensitivityGrid() {
        var random = new Random(17);
        var motion = new NeuroAim.Motion(random);
        for (var profile : new NeuroProfile[]{ NeuroProfile.BALANCED, NeuroProfile.SHARP, NeuroProfile.STEADY,
                NeuroProfile.AIRBORNE, new NeuroProfile(8,2,0,0,100,40,175,175,175,150) }) {
            motion.configure(profile, NeuroProfile.Focus.TORSO);
            var current = new Rotation(179,0);
            float grid = .39f;
            for (int i=0;i<500;i++) {
                if (i%15==0) motion.onSwing();
                Rotation target = new Rotation(random.nextFloat(-180,180),random.nextFloat(-55,55));
                var next = motion.follow(current,target,grid,1);
                float dx = next.yaw()-current.yaw(), dy = next.pitch()-current.pitch();
                assertTrue(Math.abs(dx) <= profile.yaw()+.001f);
                assertTrue(Math.abs(dy) <= profile.pitch()+.001f);
                assertEquals(Math.round(dx/grid), dx/grid, .001f);
                assertEquals(Math.round(dy/grid), dy/grid, .001f);
                current = next;
            }
        }
    }

    @Test void zeroOvershootHasACompleteStrokeAndNoResidualImpulse() {
        var motion = new NeuroAim.Motion(new Random(3));
        motion.configure(new NeuroProfile(20,6,0,0,0,100,0,0,0,0),NeuroProfile.Focus.CENTER);
        var current = new Rotation(0,0);
        var target = new Rotation(80,0);
        for (int i=0;i<20;i++) {
            motion.onSwing();
            current = motion.step(current,target,.1f);
            assertTrue(current.yaw() <= 80.001f);
            assertEquals(0,current.pitch());
        }
        assertTrue(target.closeTo(current,.1f));
    }

    @Test void centerDoesNotWanderAndUpperBodyAimsHigher() {
        var motion = new NeuroAim.Motion(new Random(23));
        Vec3 eye = new Vec3(0,1.62,0);
        var box = new AABB(-.3,0,2,.3,1.8,2.6);
        motion.configure(NeuroProfile.BALANCED,NeuroProfile.Focus.CENTER);
        var center = Rotation.between(eye,box.getCenter());
        for (int i=0;i<60;i++) assertEquals(center,motion.observe(eye,box));
        motion.configure(NeuroProfile.BALANCED,NeuroProfile.Focus.CHEST);
        assertTrue(motion.observe(eye,box).pitch() < center.pitch()-5);
    }
}
