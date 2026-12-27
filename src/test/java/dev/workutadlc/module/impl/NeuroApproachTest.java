package dev.workutadlc.module.impl;

import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class NeuroApproachTest {
    private static Vec2 approach(Vec2 input, double gap, double speed, boolean ground) {
        return KillAuraModule.limitApproach(input, 0, new AABB(0,0,0,.6,1.8,.6),
                new AABB(0,0,.6+gap,.6,1.8,1.2+gap),new Vec3(0,0,speed),ground);
    }

    @Test void consumptionPausesOnlyNeuro() {
        assertTrue(KillAuraModule.pausesForFood("Neuro",ItemUseAnimation.EAT));
        assertTrue(KillAuraModule.pausesForFood("Neuro",ItemUseAnimation.DRINK));
        assertFalse(KillAuraModule.pausesForFood("Neuro",ItemUseAnimation.BLOCK));
        assertFalse(KillAuraModule.pausesForFood("Matrix",ItemUseAnimation.EAT));
    }

    @Test void missChanceCanBeDisabledAndNeverRepeats() {
        for (int roll=0;roll<100;roll++) {
            assertFalse(KillAuraModule.missSwing(0,false,roll));
            assertFalse(KillAuraModule.missSwing(6,true,roll));
            assertEquals(roll<6,KillAuraModule.missSwing(6,false,roll));
        }
    }

    @Test void focusedYawBrakesWithoutSidewaysDrift() {
        var body = new AABB(0,0,0,.6,1.8,.6);
        var target = new AABB(0,0,1.6,.6,1.8,2.2);
        var forward = new Vec2(0,1);
        assertEquals(Vec2.ZERO, KillAuraModule.limitApproach(forward,18,body,target,Vec3.ZERO,true));
        assertSame(forward, KillAuraModule.limitApproach(forward,90,body,target,Vec3.ZERO,true));
        assertEquals(Vec2.ZERO, KillAuraModule.limitApproach(new Vec2(1,0),90,body,target,Vec3.ZERO,true));
        assertEquals(Vec2.ZERO, KillAuraModule.limitApproach(forward,0,body,target,Vec3.ZERO,true));
    }

    @Test void stopOverridesAllDirectionsAndIdleUntilTargetMovesAway() {
        var body = new AABB(0,0,0,.6,1.8,.6);
        for (int x=-1;x<=1;x++) for (int z=-1;z<=1;z++) {
            var input = new Vec2(x,z);
            var held = KillAuraModule.smartMove(input,35,body,new AABB(0,0,1.6,.6,1.8,2.2),Vec3.ZERO,true);
            assertTrue(held.stopped());
            assertEquals(Vec2.ZERO,held.vector());
            assertFalse(KillAuraModule.smartMove(input,35,body,new AABB(0,0,2,.6,1.8,2.6),Vec3.ZERO,true).stopped());
        }
    }

    @Test void approachProjectionPreservesRetreatAndStrafingBeforeStopOverride() {
        var back = new Vec2(0,-1);
        assertSame(back,approach(back,.5,.1,true));
        var diagonal = approach(new Vec2(.6f,.8f),1,0,true);
        assertEquals(.6f,diagonal.x,.001);
        assertEquals(0,diagonal.y,.001);
        assertEquals(Vec2.ZERO,KillAuraModule.limitApproach(new Vec2(0,1),90,
                new AABB(0,0,0,.6,1.8,.6),new AABB(-1.6,0,0,-1,1.8,.6),Vec3.ZERO,true));
    }

    @Test void accountsForMomentumAndAirTime() {
        var forward = new Vec2(0,1);
        assertSame(forward,approach(forward,1.5,0,true));
        float slowed = approach(forward,1.5,.15,true).y;
        assertTrue(slowed > 0 && slowed < 1);
        assertEquals(Vec2.ZERO,approach(forward,1.5,.15,false));
    }

    @Test void heldForwardSettlesAtOneBlockOnOrdinaryGround() {
        double gap = 2.4, velocity = .15;
        for (int i=0;i<30;i++) {
            velocity += .127 * approach(new Vec2(0,1),gap,velocity,true).y;
            gap -= velocity;
            velocity *= .546;
        }
        assertEquals(1,gap,.025);
    }
}
