package dev.workutadlc.neuro;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.*;
import java.io.IOException;
import java.util.*;
import static dev.workutadlc.neuro.NeuroModel.*;
import static org.junit.jupiter.api.Assertions.*;

class NeuroModelTest {
    @TempDir Path root;

    @Test void oneHitPerPosition() {
        Practice p=new Practice();
        Set<Double> heights=new HashSet<>();
        Set<Scene> seen=EnumSet.noneOf(Scene.class);
        for (int round=0;round<20;round++) {
            Scene scene=p.scene();
            seen.add(scene);
            assertTrue(Math.hypot(p.radius(),p.height())>4.5);
            assertTrue(Math.hypot(p.radius(),p.height()+1.24)<Practice.RANGE);
            heights.add(p.height());
            if (scene!=Scene.MOVING) assertEquals(p.angle(0,0),p.angle(0,500));
            assertTrue(p.strike());
            for (int i=1;i<Practice.DELAY;i++) {
                assertFalse(p.strike());
                assertFalse(p.advance());
            }
            assertTrue(p.advance());
            assertFalse(p.waiting());
        }
        assertTrue(heights.size()>=3);
        assertEquals(EnumSet.allOf(Scene.class),seen);
        assertEquals(2000,Practice.RECOMMENDED);
    }

    @Test void spawnRespectsCameraAndZoom() {
        var view=new org.joml.Matrix4f().perspective((float)Math.toRadians(70),16f/9,.05f,100);
        assertFalse(Practice.visible(view,0,-1.62,-2.65,true));
        assertTrue(Practice.visible(view,0,-1.62,-2.8,true));
        assertFalse(Practice.visible(view,0,-1.62,2.65,false));
        assertFalse(Practice.visible(view,4,-1.62,-2.4,false));
        assertFalse(Practice.visible(view,0,2,-2.4,false));
        assertFalse(Practice.visible(view,0,-1.62,-1.8,true));
        assertTrue(Practice.visible(view,0,-1.62,-1.8,false));
        var zoom=new org.joml.Matrix4f().perspective((float)Math.toRadians(30),1,.05f,100);
        assertFalse(Practice.visible(zoom,1,-1.62,-2.65,false));
        view.rotateY((float)Math.PI);
        assertTrue(Practice.visible(view,0,-1.62,2.8,true));
        assertFalse(Practice.visible(view,0,-1.62,-2.65,false));
    }

    @Test void allTargetsVisibleFromLevelDetachedCamera() {
        Practice p=new Practice();
        var view=new org.joml.Matrix4f().perspective((float)Math.toRadians(70),16f/9,.05f,100);
        assertEquals(48,Practice.CAMERA_LIFT);
        for (int i=0;i<20;i++) {
            assertTrue(p.height()>=-2 && p.height()+1.8<=2);
            assertTrue(Practice.visible(view,0,p.height(),-p.radius(),true));
            p.strike();
            for (int j=0;j<Practice.DELAY;j++) p.advance();
        }
    }

    @Test void distantTargetRequiresAnAccurateClick() {
        var eye=new net.minecraft.world.phys.Vec3(0,49.62,0);
        var target=new net.minecraft.world.phys.AABB(-.3,48.72,-6.3,.3,50.52,-5.7);
        var aim=net.minecraft.world.phys.Vec3.directionFromRotation(0f,180f);
        var ground=eye.add(0,-Practice.CAMERA_LIFT,0);
        assertTrue(target.clip(ground,ground.add(aim.scale(Practice.RANGE))).isEmpty());
        assertTrue(target.clip(eye,eye.add(aim.scale(3))).isEmpty());
        assertTrue(target.clip(eye,eye.add(aim.scale(Practice.RANGE))).isPresent());
        assertTrue(target.clip(eye,eye.add(0,Practice.RANGE,0)).isEmpty());
    }

    @Test void movementIsBounded() {
        Practice p=new Practice();
        while (p.scene()!=Scene.MOVING) {
            p.strike();
            for (int i=0;i<Practice.DELAY;i++) p.advance();
        }
        for (int i=1;i<=20000;i++) {
            assertTrue(p.height()+p.jump(i)+1.8<=2 && p.height()+p.jump(i)>=-2);
            assertTrue(Math.hypot(p.radius(),p.height()+p.jump(i))<Practice.RANGE);
            assertTrue(Math.abs(p.angle(0,i)-p.angle(0,i-1))<.1);
        }
    }

    @Test void namesAndLegacyFrames() throws IOException {
        assertTrue(validName("Тест #1 + (день)"));
        assertFalse(validName("../test"));
        assertFalse(validName("CON.txt"));
        Files.writeString(root.resolve("Мой тест.fcfg"),"{}");
        IOException ex=assertThrows(IOException.class,()->NeuroModel.train(root,"нет"));
        assertTrue(ex.getMessage().contains("Мой тест"));
        Frame old=JSON.fromJson("{\"player\":[0,2,0],\"target\":[0,1,0]}",Frame.class);
        assertEquals(-1.,old.relativeHeight());
    }

    @Test void missingAndBrokenFiles() throws IOException {
        assertThrows(IOException.class,()->NeuroModel.load(root));
        assertThrows(IOException.class,()->NeuroModel.train(root));
        Files.writeString(root.resolve("bad.fcfg"),"{");
        assertThrows(IOException.class,()->NeuroModel.train(root));
        assertEquals(2,wrap(-358));
    }

    @Test void trainAndReloadBothModes() throws IOException {
        List<Frame> frames=new ArrayList<>();
        double[] zero=new double[3];
        for (Scene scene:Scene.values()) for (int i=0;i<160;i++) {
            frames.add(new Frame(i,zero,new double[]{0,0,2},new double[]{0,0,1},2,
                    2*Math.sin(i*.16),.3*Math.cos(i*.16),zero,false,scene,i==159,null));
        }
        Tape tape=new Tape("test","today",Scene.values(),"test",frames);
        saveTape(root.resolve("test.fcfg"),tape);
        assertThrows(FileAlreadyExistsException.class,()->saveTape(root.resolve("test.fcfg"),tape));
        Files.move(root.resolve("test.fcfg"),root.resolve("Мой тест + 1.fcfg"));
        Files.writeString(root.resolve("unrelated.fcfg"),"bad");
        Files.createFile(root.resolve("test2.fcfg"));
        var error=assertThrows(IOException.class,()->NeuroModel.train(root,"test2"));
        assertTrue(error.getMessage().contains("нет кадров"));
        List<String> skipped=new ArrayList<>();
        var batch=NeuroModel.train(root,null,skipped);
        assertEquals(2,skipped.size());
        NeuroModel trained=NeuroModel.train(root,"Мой тест + 1");
        assertEquals(trained.frames(),batch.frames());
        assertEquals(Scene.values().length,trained.samples().stream().filter(Sample::strike).count());
        assertTrue(trained.microSteps()>1 && trained.speedChanges()>1);
        Files.writeString(root.resolve("models/9999999999999.json"),"{}");
        NeuroModel loaded=NeuroModel.load(root);
        double[] x=frames.get(10).features();
        assertArrayEquals(trained.predict(x,false),loaded.predict(x,false));
        assertFalse(Arrays.equals(loaded.predict(x,true),loaded.predict(x,false)));
        assertTrue(loaded.exactError()<.2);
    }
}