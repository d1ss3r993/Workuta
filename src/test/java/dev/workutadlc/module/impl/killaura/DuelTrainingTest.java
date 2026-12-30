package dev.workutadlc.module.impl.killaura;

import java.nio.file.Path;
import java.util.Random;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class DuelTrainingTest {
    @TempDir Path dir;
    static DuelTraining.Observation view(float angle) {
        return new DuelTraining.Observation(new Rotation(angle,0),new Rotation(0,0),2.8f,0,1);
    }
    static void waitFor(DuelTraining data) throws InterruptedException {
        for (int i=0;i<1000 && data.busy();i++) {
            data.poll();
            Thread.sleep(5);
        }
        assertFalse(data.library.busy());
        assertFalse(data.track(false).busy());
        assertFalse(data.track(true).busy());
    }
    @Test void requiresARealFightAndDropsInterruptedOrUnconfirmedFrames() {
        var data=new DuelTraining(dir);
        data.attacked(1);
        data.observe(1,false,true,view(9));
        data.start();
        for(int i=0;i<100;i++) data.observe(1,false,true,view(i));
        data.attacked(1);
        for(int i=0;i<20;i++) data.observe(1,false,false,view(i));
        data.observe(1,false,true,view(2));
        assertEquals(0,data.track(false).size());
        data.interrupt(DuelTraining.Status.FOOD);
        data.attacked(1);
        data.observe(1,true,true,view(179));
        data.observe(1,true,false,view(-179));
        assertEquals(1,data.track(true).size());
        assertEquals(0,data.track(true).flicks());
        data.interrupt(DuelTraining.Status.FOOD);
        data.observe(1,true,true,view(3));
        data.observe(1,true,true,view(40));
        data.attacked(1);
        data.observe(2,true,true,view(3));
        assertEquals(1,data.track(true).size());
        data.pause(true);
        data.attacked(2);
        data.observe(2,false,true,view(9));
        data.observe(2,false,true,view(6));
        assertEquals(0,data.track(false).size());
        data.close();
    }

    @Test void mixedWeaponsNeverShareAFrameOrAnActivatedModel() throws Exception {
        var data=new DuelTraining(dir);
        data.start();
        for (int i=0;i<12;i++) data.observe(4,false,false,view(10));
        for (int i=0;i<18;i++) data.observe(4,true,false,view(100));
        data.attacked(4);
        data.observe(4,true,true,view(100));
        assertEquals(11,data.track(false).size());
        assertEquals(18,data.track(true).size());
        assertEquals(0,data.track(true).flicks());
        for (int i=0;i<240;i++) {
            if (i%16==0) data.attacked(4);
            data.observe(4,true,i%16==0,view(i%14==0 ? 30 : 0));
        }
        var mace=data.track(true);
        mace.train();
        waitFor(data);
        assertNotNull(mace.model());
        assertNull(mace.active());
        mace.enable(true);
        assertNull(data.track(false).active());
        float error=mace.model().error();
        assertTrue(Float.isFinite(error));
        assertTrue(mace.flicks()>10 && mace.rests()>100);
        data.finish();
        data.close();
        var loaded=new DuelTraining(dir);
        loaded.open();
        waitFor(loaded);
        assertFalse(loaded.teaching());
        assertEquals(error,loaded.track(true).active().error());
        assertEquals(mace.size(),loaded.track(true).size());
        loaded.track(true).clear();
        loaded.close();
        assertFalse(java.nio.file.Files.exists(dir.resolve("mace.bin.gz")));
        assertTrue(java.nio.file.Files.exists(dir.resolve("standard.bin.gz")));
    }

    @Test void twentyMinuteTraceLearnsDirectionalTurnsWithoutUsingHeldOutAnswers() {
        var rng=new Random(87);
        var frames=new DuelModel.Frame[24000];
        for(int i=0;i<frames.length;i++) {
            float x=rng.nextFloat(-45,45),y=rng.nextFloat(-23,23);
            frames[i]=new DuelModel.Frame(x,y,0,0,0,0,2.8f,0,1,12,x*.6f,y*.32f,i%40==0);
        }
        var model=new DuelModel(frames);
        assertTrue(model.error()<2,"holdout error "+model.error());
        var cursor=new DuelModel.Cursor();
        var test=new DuelModel.Frame(30,-12,0,0,0,0,2.8f,0,1,12,-90,70,true);
        var turn=cursor.predict(model,test);
        assertEquals(18,turn.yaw(),2);
        assertEquals(-3.84f,turn.pitch(),1);
    }

    @Test void personalPreviewIsAnIndependentRepeatableReference() {
        var frames=new DuelModel.Frame[180];
        for(int i=0;i<frames.length;i++) {
            frames[i]=new DuelModel.Frame(20,0,0,0,0,0,2,0,1,10,i%8==5?38:0,0,i%8==0);
        }
        var model=new DuelModel(frames);
        var preview=new RotationPreview();
        var normal=new RotationPreview();
        var settings=new NeuroSettings();
        var matrix=new MatrixSettings();
        preview.comparePersonal(model,"Recorded");
        assertEquals("Recorded",preview.baselineName());
        var history=new Rotation[90];
        for(int pass=0;pass<2;pass++) {
            preview.restart();
            normal.restart();
            for(int i=0;i<history.length;i++) {
                preview.advance(settings,matrix,true,.15f,3);
                normal.advance(settings,matrix,true,.15f,3);
                assertEquals(normal.current(),preview.current());
                assertSame(preview.box(),preview.baseline().box());
                if (pass==0) history[i]=preview.baseline().current();
                else assertEquals(history[i],preview.baseline().current());
            }
        }
        assertNull(settings.training.track(false).active());
        preview.forgetPersonal(model);
        assertNull(preview.baseline());
    }

    @Test void matchingSequenceReplaysAStationaryIntervalAndAFlick() {
        var frames=new DuelModel.Frame[180];
        for(int i=0;i<frames.length;i++) {
            float turn=i%8==5 ? 38 : 0;
            frames[i]=new DuelModel.Frame(20,0,0,0,0,0,2,0,1,10,turn,0,i%8==0);
        }
        var model=new DuelModel(frames);
        var cursor=new DuelModel.Cursor();
        for(int i=0;i<8;i++) assertEquals(frames[i].yaw(),cursor.predict(model,frames[i]).yaw());
    }
}
