package dev.workutadlc.module.impl.killaura;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static dev.workutadlc.module.impl.killaura.DuelTrainingTest.waitFor;
import static org.junit.jupiter.api.Assertions.*;

class NeuroLibraryTest {
    @TempDir Path dir;

    private static void fight(DuelTraining data,boolean mace,int count,float speed) {
        data.start();
        assertTrue(data.teaching());
        for (int i=0;i<=count;i++) {
            if (i%10==0) data.attacked(22);
            float yaw=(float)Math.sin(i*.27)*speed;
            var camera=new Rotation(yaw,yaw*.14f);
            var aim=new Rotation(yaw*.65f,0);
            data.observe(22,mace,i%10==0,new DuelTraining.Observation(camera,aim,2.7f,0,1));
        }
        data.finish();
    }

    private DuelTraining reopen(DuelTraining original) throws Exception {
        original.close();
        var loaded=new DuelTraining(dir);
        loaded.open();
        waitFor(loaded);
        assertFalse(loaded.teaching());
        return loaded;
    }

    @Test void shortSessionsAccumulateAndFinishAutomaticallyFitsAndActivates() throws Exception {
        var data=new DuelTraining(dir);
        fight(data,false,80,18);
        assertNull(data.active(false));
        var next=reopen(data);
        assertEquals(80,next.track(false).size());
        fight(next,false,40,25);
        var restored=reopen(next); // even immediate shutdown completes the pending fit
        assertEquals(120,restored.active(false).size());
        assertNull(restored.active(true));
        restored.library.select(NeuroLibrary.AUTO);
        var auto=reopen(restored);
        assertNull(auto.active(false));
        assertNotNull(auto.track(false).model());
        auto.useCurrent();
        var personal=reopen(auto);
        assertEquals(120,personal.active(false).size());
        fight(personal,false,180,0);
        waitFor(personal);
        assertEquals(120,personal.active(false).size(),"idle recording cannot replace a working model");
        personal.close();
    }

    @Test void namedGenerationsAreIndependentOfNewTrainingAndClear() throws Exception {
        var data=new DuelTraining(dir);
        fight(data,false,138,6);
        waitFor(data);
        var first=data.active(false);
        data.saveSlot(0);
        waitFor(data);
        data.library.rename(0,"  Дуэль + 1  ");
        waitFor(data);
        fight(data,true,160,16);
        waitFor(data);
        data.saveSlot(1);
        waitFor(data);
        fight(data,false,185,32);
        waitFor(data);
        assertEquals(323,data.active(false).size());
        assertEquals(138,data.library.size(0,false));
        data.library.select(1);
        waitFor(data);
        assertEquals(138,data.active(false).size());
        assertEquals(160,data.active(true).size());
        data.track(false).clear();
        data.track(true).clear();
        var copy=reopen(data);
        assertEquals(1,copy.library.selected());
        assertEquals("Дуэль + 1",copy.library.name(0));
        assertEquals(first.error(),copy.active(false).error());
        assertEquals(160,copy.active(true).size());
        assertEquals(0,copy.track(false).size());
        copy.library.select(0);
        waitFor(copy);
        assertNull(copy.active(true));
        assertEquals(first.predicted(2),copy.active(false).predicted(2));
        copy.library.clear(0);
        var after=reopen(copy);
        assertFalse(after.library.filled(0));
        assertTrue(after.library.filled(1));
        assertNull(after.active(false));
        assertEquals(NeuroLibrary.AUTO,after.library.selected());
        after.close();
    }

    @Test void motionlessDataDoesNotReplaceAutoOrASavedSelection() throws Exception {
        var data=new DuelTraining(dir);
        data.library.save(2,null,null);
        waitFor(data);
        data.library.select(2);
        waitFor(data);
        fight(data,true,200,0);
        waitFor(data);
        assertEquals(200,data.track(true).rests());
        assertFalse(data.track(true).canFit());
        assertNull(data.active(true));
        assertEquals(2,data.library.selected());
        data.close();
    }

    @Test void brokenArchiveCannotOverwriteGoodWorkingRecordingsOrBeSilentlyReplaced() throws Exception {
        var data=new DuelTraining(dir);
        fight(data,true,123,20);
        data.close();
        var path=dir.resolve("rotations.bin.gz");
        byte[] malformed={1,2,3};
        Files.write(path,malformed);
        var loaded=new DuelTraining(dir);
        loaded.open();
        waitFor(loaded);
        assertTrue(loaded.library.failed());
        assertEquals(123,loaded.active(true).size());
        loaded.library.save(0,null,loaded.active(true));
        loaded.close();
        assertArrayEquals(malformed,Files.readAllBytes(path));
    }

    @Test void previewsUseTheSelectedModelWithoutChangingTheOtherWeapon() throws Exception {
        var data=new DuelTraining(dir);
        fight(data,false,180,9);
        waitFor(data);
        var neuro=new NeuroSettings(data);
        var matrix=new MatrixSettings();
        var hand=new RotationPreview();
        var mace=new RotationPreview();
        mace.previewMace(true);
        var auto=new RotationPreview();
        var defaults=new NeuroSettings();
        var comparison=new RotationPreview().comparison();
        boolean different=false;
        for (int i=0;i<100;i++) {
            float grid=RotationSmoother.sensitivityStep(.5);
            hand.advance(neuro,matrix,true,grid,3);
            mace.advance(neuro,matrix,true,grid,3);
            auto.advance(defaults,matrix,true,grid,3);
            comparison.advance(neuro,matrix,CustomRotationProfile.get(),.5,3);
            different|=!hand.current().equals(auto.current());
            assertEquals(auto.current(),mace.current());
            assertEquals(hand.current(),comparison.trace(0).current());
        }
        assertTrue(different);
        data.close();
    }
    @Test void paceIsRobustToOutliersAndPilotStaysOnTheMouseGrid() {
        var frames=new DuelModel.Frame[200];
        for (int i=0;i<frames.length;i++) {
            float yaw=i==10 ? 170 : 9;
            frames[i]=new DuelModel.Frame(40,20,0,0,0,0,2,0,1,60,yaw,4,i%10==0);
        }
        var model=new DuelModel(frames);
        assertEquals(12.6f,model.yawLimit,.01);
        assertEquals(5.6f,model.pitchLimit,.01);
        var pilot=new DuelPilot();
        var current=new Rotation(170,-62);
        var aim=new Rotation(-103,70);
        float grid=.15f;
        for(int i=0;i<100;i++) {
            var next=pilot.step(model,new DuelTraining.Observation(current,aim,2,0,1),grid);
            float dx=next.yaw()-current.yaw(),dy=next.pitch()-current.pitch();
            assertEquals(Math.round(dx/grid),dx/grid,.001);
            assertEquals(Math.round(dy/grid),dy/grid,.001);
            assertTrue(Math.abs(dx)<=model.yawLimit+.001 && Math.abs(dy)<=model.pitchLimit+.001);
            assertTrue(next.pitch()<=90 && next.pitch()>=-90);
            current=next;
        }
        assertTrue(current.closeTo(aim,grid));
        assertTrue(pilot.ready());
    }

    @Test void repeatedPausesCannotFreezeThePilotOnAnUnfamiliarTarget() {
        var frames=new DuelModel.Frame[120];
        java.util.Arrays.fill(frames,new DuelModel.Frame(20,0,0,0,0,0,2,0,1,60,0,0,false));
        var pilot=new DuelPilot();
        var model=new DuelModel(frames);
        var view=new Rotation(0,0);
        var aim=new Rotation(20,0);
        for (int i=0;i<40;i++) {
            view=pilot.step(model,new DuelTraining.Observation(view,aim,2,0,1),.15f);
            assertTrue(view.yaw()<=20.1f);
        }
        assertTrue(view.closeTo(aim,1f));
        pilot.reset();
        assertFalse(pilot.ready());
    }
}
