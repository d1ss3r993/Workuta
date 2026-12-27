package dev.workutadlc.module.impl.killaura;

import java.util.Random;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class NeuroAimTest {
    @Test void verticalTrackingFollowsHeightInsteadOfRandomSamples() {
        var still = new NeuroAim.Motion(new Random(85));
        var jumping = new NeuroAim.Motion(new Random(85));
        var origin = new Rotation(0,0);
        for (var m : new NeuroAim.Motion[]{still,jumping}) {
            var quiet = m.trackHeight(64,new Rotation(20,60),0);
            assertEquals(20,quiet.yaw());
            assertTrue(quiet.pitch()>0 && quiet.pitch()<=1.25f);
        }
        var up = new Rotation(0,-18);
        float slow = still.step(origin,still.trackHeight(64,up,-18),.05f).pitch();
        float fast = jumping.step(origin,jumping.trackHeight(64.35,up,-18),.05f).pitch();
        assertTrue(fast < 2*slow && slow < 0);
        for (int i=0;i<24;i++) jumping.trackHeight(64.35,up,-18);
        assertEquals(slow,jumping.step(origin,up,.05f).pitch() - fast*.45f,.55f);
        jumping.reset();
        assertEquals(slow,jumping.step(origin,jumping.trackHeight(25,up,-18),.05f).pitch(),.55f);
    }

    @Test void trackingShakesInShortBurstsWithoutDrifting() {
        var motion = new NeuroAim.Motion(new Random(94));
        var target = new Rotation(30,10);
        var pos = target;
        float last = 0;
        int reversals = 0, pauses = 0;
        for (int i=0;i<200;i++) {
            var desired = motion.tremor(target);
            if (desired.equals(target)) pauses++;
            var next = motion.step(pos,desired,.15f);
            float delta = next.yaw()-pos.yaw();
            if (last*delta < 0 && Math.abs(delta) > .5f) reversals++;
            assertTrue(Math.abs(next.yaw()-target.yaw()) < 4);
            assertTrue(Math.abs(next.pitch()-target.pitch()) < 1);
            last = delta;
            pos = next;
        }
        assertTrue(reversals > 65 && pauses > 20);
    }

    @Test void torsoIsPreferredButNotExclusive() {
        var motion = new NeuroAim.Motion(new Random(318));
        var box = new net.minecraft.world.phys.AABB(0,0,0,1,1,1);
        int torso = 0;
        for (int i=0;i<5000;i++) {
            double y = motion.samplePoint(box).y;
            if (y >= .42 && y <= .78) torso++;
        }
        assertTrue(torso > 3000 && torso < 4800);
    }

    @Test void flicksAndCombosDoNotLeakAcrossTargets() {
        var motion = new NeuroAim.Motion(new Random(42));
        var origin = new Rotation(0,0);
        motion.trackDistance(true);
        assertTrue(Math.abs(motion.step(origin,origin,.1f).yaw()) >= 1.9f);
        for (int i=0;i<100 && !motion.inCombo();i++) motion.onSwing();
        assertTrue(motion.inCombo());
        assertTrue(Math.abs(motion.step(origin,origin,.1f).yaw()) > .5f);
        for (int i=0;i<24;i++) motion.trackDistance(false);
        assertFalse(motion.inCombo());
        motion.onSwing();
        motion.reset();
        assertEquals(origin,motion.step(origin,origin,.1f));
    }

    @Test void samplesStayInsideMovingAndSmallBoxes() {
        var motion = new NeuroAim.Motion(new Random(124));
        for (double size : new double[]{.04, .6, 1.8}) {
            motion.reset();
            for (int i=0;i<60;i++) {
                var box = new net.minecraft.world.phys.AABB(i,0,0,i+.6,size,.6);
                assertTrue(box.contains(motion.samplePoint(box)));
            }
        }
    }

    @Test void visitsAllOctantsAndExtremesWithoutJumping() {
        var motion = new NeuroAim.Motion(new Random(301));
        var box = new net.minecraft.world.phys.AABB(0,0,0,1,1,1);
        var prev = motion.samplePoint(box);
        int octants = 0, edges = 0;
        for (int i=0;i<2400;i++) {
            var v = motion.samplePoint(box);
            octants |= 1 << ((v.x>.5?1:0) | (v.y>.5?2:0) | (v.z>.5?4:0));
            edges |= (v.x<.1?1:0) | (v.x>.9?2:0) | (v.y<.1?4:0) | (v.y>.9?8:0)
                    | (v.z<.1?16:0) | (v.z>.9?32:0);
            assertTrue(Math.abs(v.y-prev.y)<.30);
            prev = v;
        }
        assertEquals(255,octants);
        assertEquals(63,edges);
    }

    @Test void shortStrokesVaryAndBrakeOnReversal() {
        float slowest = 32, fastest = 0, total = 0;
        var seeds = new Random(582);
        for (int i=0; i<200; i++) {
            var motion = new NeuroAim.Motion(new Random(seeds.nextLong()));
            var first = motion.step(new Rotation(0,0), new Rotation(40,0), .1f);
            slowest = Math.min(slowest,first.yaw());
            fastest = Math.max(fastest,first.yaw());
            total += first.yaw();
            var reverse = motion.step(first,new Rotation(-40,0),.1f);
            assertTrue(reverse.yaw()<first.yaw());
            assertEquals(0f, reverse.pitch());
        }
        assertTrue(fastest-slowest>7);
        assertTrue(total/200>15);
    }

    @Test void pitchIsSlowerThanYawForEqualAngles() {
        for (int i=0;i<100;i++) {
            var motion = new NeuroAim.Motion(new Random(i));
            var pos = motion.step(new Rotation(0,0),new Rotation(80,80),.15f);
            assertTrue(pos.pitch()>0 && pos.pitch()<pos.yaw()*.35);
        }
    }

    @Test void takesShortestPathAndClearsPreviousMomentum() {
        var motion = new NeuroAim.Motion(new Random(5));
        motion.step(new Rotation(0,0), new Rotation(-150,0),.1f);
        motion.reset();
        var next = motion.step(new Rotation(179,0),new Rotation(-177,0),.1f);
        assertTrue(next.yaw()>179 && next.yaw()<183);
        assertEquals("neuro",KillAuraRotationEngine.resolveModeKey(" Нейро "));
    }

    @Test void longTurnsAccelerateThenCorrectWithDecreasingSteps() {
        for (int sign : new int[]{-1,1}) {
            var motion = new NeuroAim.Motion(new Random(65));
            var target = new Rotation(sign*95,0);
            var first = motion.step(new Rotation(0,0),target,.05f);
            var pos = motion.step(first,target,.05f);
            assertTrue(Math.abs(pos.yaw()-first.yaw()) > Math.abs(first.yaw()));
            for (int i=0;i<6 && sign*pos.yaw()<=95;i++) pos=motion.step(pos,target,.05f);
            assertTrue(sign*pos.yaw()>95 && sign*pos.yaw()<100);
            float last = 5;
            for (int i=0;i<4;i++) {
                var next = motion.step(pos,target,.05f);
                float step = sign*(pos.yaw()-next.yaw());
                assertTrue(step>0 && step<=last);
                last = step;
                pos = next;
            }
        }
    }

    @Test void variableOvershootSettlesWithoutDrift() {
        int crossed = 0;
        for (int seed=0;seed<100;seed++) {
            var motion = new NeuroAim.Motion(new Random(seed));
            var pos = new Rotation(0,-70);
            var target = new Rotation(120,72);
            boolean passed = false;
            for (int tick=0;tick<50;tick++) {
                var next = motion.step(pos,target,.15f);
                assertTrue(Math.abs(next.yaw()-pos.yaw())<32.1);
                assertTrue(Math.abs(next.pitch())<=90);
                assertTrue(Math.abs(next.pitch()-pos.pitch())<11.61f);
                passed |= next.yaw()>120.2;
                pos = next;
            }
            if (passed) crossed++;
            assertTrue(pos.closeTo(target,.16f));
            assertEquals(pos,motion.step(pos,target,.15f));
        }
        assertTrue(crossed>0);
    }
}
