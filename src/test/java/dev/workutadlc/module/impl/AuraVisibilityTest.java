package dev.workutadlc.module.impl;

import dev.workutadlc.module.impl.killaura.Rotation;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class AuraVisibilityTest {
    @Test void smallDistanceChangesPreserveFocusOnlyInReach() {
        assertTrue(KillAuraModule.focusScore(2.6,true,3) < KillAuraModule.focusScore(2.5,false,3));
        assertTrue(KillAuraModule.focusScore(2.9,true,3) > KillAuraModule.focusScore(2.5,false,3));
        assertTrue(KillAuraModule.focusScore(3.1,true,3) > KillAuraModule.focusScore(3,false,3));
    }

    @Test void neuroRequiresContactAtActualAngleAndRange() {
        var eye = new Vec3(0,1.62,0);
        var box = new AABB(-.3,0,2.4,.3,1.8,3);
        assertNull(KillAuraModule.contact(eye,new Rotation(8,0),box,3));
        assertNull(KillAuraModule.contact(eye,new Rotation(0,0),box,2.3));
        assertEquals(2.4,KillAuraModule.contact(eye,new Rotation(0,0),box,3).z,.0001);
        assertEquals(eye,KillAuraModule.contact(eye,new Rotation(0,0),box.move(0,0,-2.7),3));
    }

    @Test void findsFeetThroughSlabGapButRejectsSolidWall() {
        var eye = new Vec3(0,1.62,0);
        var box = new AABB(-.3,0,2.4,.3,1.8,3);
        var top = new AABB(-1,1,1.6,1,3,2.2);
        var bottom = new AABB(-1,0,1.6,1,.5,2.2);
        assertTrue(top.clip(eye,box.getCenter()).isPresent());
        var hit = KillAuraModule.exposedPoint(eye,box,p ->
                top.clip(eye,p).isEmpty() && bottom.clip(eye,p).isEmpty());
        assertNotNull(hit);
        assertTrue(hit.y < .6);
        var wall = new AABB(-1,0,1.6,1,3,2.2);
        assertNull(KillAuraModule.exposedPoint(eye,box,p -> wall.clip(eye,p).isEmpty()));
    }
}
