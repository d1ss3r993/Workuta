package dev.workutadlc.module.impl.killaura;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class RotationPreviewTest {
    private final MatrixSettings matrix = new MatrixSettings();
    private final NeuroSettings neuro = new NeuroSettings();

    @Test void playbackTimeIsIndependentOfFrameRate() {
        for (int fps : new int[]{12,20,30,60,144,300}) {
            var preview = new RotationPreview();
            int ticks = 0;
            for (int frame=0; frame<=fps*3; frame++)
                ticks+=preview.steps(1+frame*1_000_000_000L/fps);
            assertEquals(60,ticks);
            preview.play(false);
            assertEquals(0,preview.steps(9_000_000_001L));
            preview.singleStep();
            assertEquals(1,preview.steps(9_000_000_002L));
            assertEquals(0,preview.steps(9_100_000_002L));
            preview.play(true);
            preview.toggleSlow();
            assertEquals(0,preview.steps(9_700_000_002L));
            assertEquals(1,preview.steps(9_800_000_002L));
        }
    }

    @Test void everySceneReplaysTheSameTraceWithoutTouchingTheGlobalController() {
        var controller = AimRotation.controller();
        for (boolean adaptive : new boolean[]{true,false}) {
            var preview = new RotationPreview();
            for (var scene : RotationPreview.Scene.values()) {
                preview.scene(scene);
                if (scene == RotationPreview.Scene.FREE) preview.drag(1.1,.4);
                preview.restart();
                for (int i=0;i<200;i++) preview.advance(neuro,matrix,adaptive,.15f,3);
                assertEquals(64,preview.count());
                var trace = new Rotation[64];
                for (int i=0;i<64;i++) trace[i]=preview.angle(i);
                preview.restart();
                assertEquals(0,preview.count());
                for (int i=0;i<200;i++) {
                    preview.advance(neuro,matrix,adaptive,.15f,3);
                    assertTrue(Float.isFinite(preview.current().yaw()));
                    assertTrue(Math.abs(preview.current().pitch())<=90);
                }
                for (int i=0;i<64;i++) assertEquals(trace[i],preview.angle(i));
                assertSame(controller,AimRotation.controller());
            }
        }
    }

    @Test void simulatedMissesAreReproducibleAndNeverConsecutive() {
        var preview = new RotationPreview();
        preview.scene(RotationPreview.Scene.FREE);
        neuro.missChance.setValueQuiet(0d);
        preview.toggleReference(neuro,matrix,true);
        neuro.missChance.setValueQuiet(25d);
        int misses=0;
        boolean previous=false;
        for (int i=0;i<2400;i++) {
            preview.advance(neuro,matrix,true,.15f,3);
            assertTrue(preview.baseline().swing(0)>=0);
            int swing = preview.swing(0);
            if (swing==0) continue;
            if (swing<0) {
                assertFalse(previous);
                misses++;
            }
            previous=swing<0;
        }
        assertTrue(misses>0);
    }

    @Test void referenceUsesTheSameTargetsButKeepsItsOwnSettingsAndHistory() {
        var preview = new RotationPreview();
        assertEquals(-1,preview.coverage());
        preview.toggleReference(neuro,matrix,true);
        for (int i=0;i<100;i++) {
            preview.advance(neuro,matrix,true,.15f,3);
            assertEquals(preview.current(),preview.baseline().current());
            assertEquals(preview.coverage(),preview.baseline().coverage());
        }
        assertTrue(preview.coverage()>=0 && preview.coverage()<=100);
        neuro.style.setValueQuiet("Steady");
        preview.scene(RotationPreview.Scene.JUMP);
        boolean different = false;
        for (int i=0;i<128;i++) {
            preview.advance(neuro,matrix,true,.15f,3);
            assertSame(preview.box(),preview.baseline().box());
            different |= !preview.current().equals(preview.baseline().current());
        }
        assertTrue(different);
        assertEquals("Balanced",preview.baselineName());
        preview.toggleReference(neuro,matrix,true);
        assertNull(preview.baseline());
        preview.toggleReference(neuro,matrix,false);
        matrix.pitch.setValueQuiet(34d);
        preview.scene(RotationPreview.Scene.FREE);
        preview.drag(0,1.6);
        preview.advance(neuro,matrix,false,.15f,3);
        assertNotEquals(preview.current(),preview.baseline().current());
        preview.drag(3.4,1.6);
        for (int i=0;i<64;i++) preview.advance(neuro,matrix,false,.15f,3);
        assertEquals(-1,preview.coverage());
    }

    @Test void synchronizedComparisonUsesSharedFramesAndKeepsReferencesAndSettings() {
        var custom=CustomRotationProfile.get();
        var saved=custom.toJson();
        var preview=new RotationPreview();
        try {
            custom.resetAll();
            custom.setPointPath("Glide");
            preview.toggleReference(neuro,matrix,false);
            var group=preview.comparison();
            var standalone=new RotationPreview();
            double sensitivity=.6;
            float grid=RotationSmoother.sensitivityStep(sensitivity);
            for (var scene : RotationPreview.Scene.values()) {
                preview.scene(scene);
                standalone.scene(scene);
                if (scene==RotationPreview.Scene.FREE) {
                    preview.drag(1.2,.3);
                    standalone.drag(1.2,.3);
                }
                for (int t=0; t<170; t++) {
                    var last=group.trace(2).current();
                    group.advance(neuro,matrix,custom,sensitivity,3);
                    standalone.advance(neuro,matrix,true,grid,3);
                    assertSame(group,preview.comparison());
                    assertEquals(standalone.current(),group.trace(0).current());
                    var desired=custom.aimPoint(preview.box(),t);
                    var look=Rotation.between(RotationPreview.EYE,desired);
                    var expected=custom.step(last.yaw(),last.pitch(),look.yaw(),look.pitch(),
                            (float)Math.min(1,RotationPreview.EYE.distanceTo(desired)/3),sensitivity,t);
                    assertEquals(expected.rotation(),group.trace(2).current());
                    for (int i=0;i<3;i++) {
                        var run=group.trace(i);
                        assertSame(preview.box(),run.box());
                        assertEquals(t+1,run.tick());
                        assertTrue(run.stats().yawPerTick()>=0);
                        assertTrue(run.stats().pitchPerTick()>=0);
                        assertSame(run.stats(),run.stats());
                        assertTrue(run.stats().hits()+run.stats().misses()<=6);
                        if (i!=0) assertEquals(0,run.stats().misses());
                    }
                }
                for (int i=0;i<3;i++) {
                    var run=group.trace(i);
                    int inRange=0,onTarget=0,hits=0,misses=0;
                    for (int ago=0;ago<run.count();ago++) {
                        if (run.contactAt(ago)>=0) inRange++;
                        if (run.contactAt(ago)>0) onTarget++;
                        if (run.swing(ago)>0) hits++;
                        if (run.swing(ago)<0) misses++;
                    }
                    assertEquals(inRange==0?-1:Math.round(onTarget*100f/inRange),run.coverage());
                    assertEquals(hits,run.stats().hits());
                    assertEquals(misses,run.stats().misses());
                }
            }
            preview.restart();
            for (int i=0;i<3;i++) {
                assertEquals(0,group.trace(i).tick());
                assertEquals(-1,group.trace(i).coverage());
                assertEquals(0,group.trace(i).stats().hits());
                assertEquals(0f,group.trace(i).stats().yawPerTick());
            }
            preview.advance(neuro,matrix,false,grid,3);
            assertEquals(preview.current(),preview.baseline().current());
        } finally {
            custom.fromJson(saved);
        }
    }

    @Test void movingOutOfReachClearsStatsForAllThreeModes() {
        var preview=new RotationPreview();
        var group=preview.comparison();
        preview.scene(RotationPreview.Scene.FREE);
        for (int i=0;i<100;i++) group.advance(neuro,matrix,CustomRotationProfile.get(),.5,3);
        for (int i=0;i<3;i++) assertTrue(group.trace(i).stats().hits()>0);
        preview.drag(3.4,1);
        for (int i=0;i<64;i++) group.advance(neuro,matrix,CustomRotationProfile.get(),.5,3);
        for (int i=0;i<3;i++) {
            assertEquals(-1,group.trace(i).coverage());
            assertEquals(0,group.trace(i).stats().hits());
            assertEquals(0,group.trace(i).stats().misses());
        }
    }

    @Test void directTurnsTakeTheShortArcAndRespectBothLimits() {
        var rng=new RotationRandom(42);
        matrix.yaw.setValueQuiet(8d);
        matrix.pitch.setValueQuiet(2d);
        matrix.sway.setValueQuiet(150d);
        var from=new Rotation(178,0);
        var target=new Rotation(-151,35);
        for (int i=0;i<60;i++) {
            var next=matrix.step(from,target,i>5,i,rng,.39f);
            if (i==0) assertTrue(next.yaw()>from.yaw());
            assertTrue(Math.abs(from.yaw()-next.yaw())<=8.001f);
            assertTrue(Math.abs(from.pitch()-next.pitch())<=2.001f);
            from=next;
        }
        assertTrue(from.closeTo(target,.4f));
        matrix.brake.setValueQuiet(100d);
        var near = matrix.step(new Rotation(0,0),new Rotation(5,1),true,0,rng,.1f);
        assertTrue(near.yaw()>0 && near.yaw()<2);
        var box = new AABB(-.3,0,2,.3,1.8,2.6);
        for (var option : matrix.focus.getModes()) {
            matrix.focus.setValueQuiet(option);
            var desired=matrix.desired(RotationPreview.EYE,box,new Rotation(150,-75));
            assertTrue(box.clip(RotationPreview.EYE,RotationPreview.EYE.add(desired.directionVector().scale(4))).isPresent());
        }
    }

    @Test void customPathsVisitUniquePointsAndInvalidateWhenShapeChanges() {
        var profile=CustomRotationProfile.get();
        var saved=profile.toJson();
        try {
            profile.resetAll();
            profile.setPointHold(5);
            profile.setPointPath("Shuffle");
            profile.setWholeHitbox(true);
            Set<Integer> seen = new HashSet<>();
            for (int i=0;i<36;i++) {
                assertTrue(seen.add(profile.pointIndex(i*5)));
                assertEquals(profile.pointIndex(i*5),profile.pointIndex(i*5+4));
            }
            profile.setWholeHitbox(false);
            profile.setAimZones(Set.of("Torso"));
            profile.setPointPath("Bounce");
            assertEquals(List.of(0,1,2,1,0),java.util.stream.IntStream.rangeClosed(0,4)
                    .mapToObj(i->profile.pointIndex(i*5)).toList());
            profile.setPointPath("Glide");
            var box=new AABB(-.3,0,2,.3,1.8,2.6);
            var before=profile.aimPoint(box,0);
            var middle=profile.aimPoint(box,2);
            var after=profile.aimPoint(box,5);
            assertTrue(before.x>middle.x && middle.x>after.x);
            for (int i=0;i<150;i++) {
                AABB shifted=box.move(i*.2,1,4);
                assertTrue(shifted.contains(profile.aimPoint(shifted,i)));
            }
            profile.toggleAimZone("Torso");
            assertEquals(box.getCenter(),profile.aimPoint(box,33));
            profile.fromJson(profile.toJson());
            assertEquals("Glide",profile.pointPath());
            var legacy=profile.toJson();
            legacy.remove("pointPath");
            legacy.addProperty("minSpeed","NaN");
            legacy.getAsJsonArray("curves").get(0).getAsJsonArray().set(1,new com.google.gson.JsonPrimitive("NaN"));
            profile.fromJson(legacy);
            assertEquals("Cycle",profile.pointPath());
            assertTrue(Float.isFinite(profile.minSpeed()));
            assertTrue(Float.isFinite(profile.point(0,1)));
        } finally {
            profile.fromJson(saved);
        }
    }

    @Test void customStepsCannotJumpPastTheSelectedSpeedAfterOvershoot() {
        var profile = CustomRotationProfile.get();
        var saved = profile.toJson();
        try {
            profile.resetAll();
            profile.setMaxSpeed(20);
            profile.setOvershoot(true);
            profile.setOvershootAmount(1);
            profile.setNoStop(true);
            for (int i=0;i<100;i++) {
                var step=profile.step(-130,-65,25,77,.90f,.7,i);
                assertTrue(Math.abs(step.yawStep())<=20.001f);
                assertTrue(Math.abs(step.pitchStep())<=14.401f);
            }
        } finally {
            profile.fromJson(saved);
        }
    }
}
