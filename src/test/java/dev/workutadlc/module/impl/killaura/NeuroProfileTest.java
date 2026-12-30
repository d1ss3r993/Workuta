package dev.workutadlc.module.impl.killaura;

import dev.workutadlc.module.impl.KillAuraModule;
import java.util.Random;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class NeuroProfileTest {
    @Test void neuroNeedsNoTuningAndStartsWithoutRecordings() {
        var aura=new KillAuraModule();
        aura.getRotationSetting().setValueQuiet("Neuro");
        assertSame(NeuroProfile.AUTO,aura.neuroSettings().profile());
        assertNull(aura.neuroSettings().training.active(false));
        assertNull(aura.neuroSettings().training.active(true));
        assertTrue(aura.getSettings().stream().noneMatch(s->s.getName().startsWith("Neuro")
                || s.getName().equals("Yaw limit") || s.getName().equals("Pitch limit")));
    }

    @Test void oldConfigsCannotTuneNeuroOrOverridePersonalModels() {
        var modules=dev.workutadlc.module.ModuleManager.getInstance();
        modules.init();
        var aura=modules.getKillAura();
        var config=dev.workutadlc.config.PulseConfig.getInstance();
        var original=config.serialize(false);
        try {
            aura.resetToDefaults();
            aura.matrixSettings().pitch.setValueQuiet(17d);
            var saved=config.serialize(false);
            var settings=saved.getAsJsonObject("modules").getAsJsonObject("kill_aura").getAsJsonObject("settings");
            settings.addProperty("Rotation","Neuro");
            settings.addProperty("Neuro profile","Manual");
            settings.addProperty("Neuro focus","Full box");
            settings.addProperty("Neuro reaction",250);
            settings.addProperty("Neuro miss chance",25);
            settings.addProperty("Yaw limit",8);
            config.deserialize(saved,false);
            assertTrue(aura.getRotationSetting().is("Neuro"));
            assertEquals(17,aura.matrixSettings().pitch.getInt());
            assertSame(NeuroProfile.AUTO,aura.neuroSettings().profile());
            assertEquals(NeuroProfile.Focus.TORSO,aura.neuroSettings().region());
            assertEquals(2,aura.neuroSettings().reactionTicks());
            var clean=config.serialize(false).getAsJsonObject("modules").getAsJsonObject("kill_aura").getAsJsonObject("settings");
            assertFalse(clean.has("Neuro profile"));
            assertFalse(clean.has("Neuro miss chance"));
            assertFalse(clean.has("Yaw limit"));
            aura.neuroSettings().training.start();
            aura.setEnabledQuiet(true);
            assertFalse(config.serialize(true).getAsJsonObject("modules").getAsJsonObject("kill_aura").get("enabled").getAsBoolean());
        } finally {
            aura.neuroSettings().training.finish();
            config.deserialize(original,false);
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
