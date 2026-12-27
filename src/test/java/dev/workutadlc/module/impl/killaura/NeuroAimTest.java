package dev.workutadlc.module.impl.killaura;

import java.util.Random;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class NeuroAimTest {
    @Test void takesShortestPathAndClearsPreviousMomentum() {
        var motion = new NeuroAim.Motion(new Random(5));
        motion.step(new Rotation(0,0), new Rotation(-150,0),.1f);
        motion.reset();
        var next = motion.step(new Rotation(179,0),new Rotation(-177,0),.1f);
        assertTrue(next.yaw()>179 && next.yaw()<183);
        assertEquals("neuro",KillAuraRotationEngine.resolveModeKey(" Нейро "));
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
