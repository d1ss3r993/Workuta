package dev.workutadlc.module.impl;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.workutadlc.render.TargetMesh;
import org.junit.jupiter.api.Test;
import java.lang.reflect.Proxy;
import static org.junit.jupiter.api.Assertions.*;

class FinishMeshesTest {
    @Test void drawFiniteQuadsAndExpire() {
        int[] count = {0};
        VertexConsumer consumer = (VertexConsumer) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[]{VertexConsumer.class}, (proxy,method,args) -> {
                    if (method.getName().equals("addVertex")) {
                        count[0]++;
                        for(Object a:args) if(a instanceof Float v) assertTrue(Float.isFinite(v));
                    }
                    return proxy;
                });
        var pose = new PoseStack().last();
        for(String mode : FinishMeshes.MODES) {
            for(float t : new float[]{0,.25f,.6f}) {
                count[0]=0;
                FinishMeshes.draw(pose,consumer,1,2,-1,t,mode,0xffeeeeff);
                assertTrue(count[0]>0,mode);
                assertEquals(0,count[0]%4);
            }
            count[0]=0;
            FinishMeshes.draw(pose,consumer,0,0,0,1,mode,0);
            assertEquals(0,count[0]);
        }
        new TargetMesh(pose,consumer,0,0,0,1.8f,1,0).draw("Halo",.5f,.5f,-1,-1,1,true,36);
        assertEquals(2*36*3*4,count[0]);
    }

    @Test void skinLayersAnimateAndExpireForBothArmWidths() {
        int[] vertices={0};
        VertexConsumer sink=(VertexConsumer)Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[]{VertexConsumer.class},(proxy,method,args)->{
            if(method.getName().equals("addVertex"))vertices[0]++;
            if(method.getName().equals("setUv"))for(Object value:args)
                assertTrue((float)value>=0 && (float)value<=1);
            return proxy;
        });
        var pose=new PoseStack().last();
        for(String mode: FinishMeshes.MODES) if(FinishMeshes.hasFigure(mode)) {
            for(boolean slim:new boolean[]{true,false}){
                vertices[0]=0;
                FinishFigure.render(pose,sink,0,0,-3,.4f,mode,slim);
                assertEquals(6*2*6*4,vertices[0]);
                FinishFigure.render(pose,sink,0,0,-3,1,mode,slim);
                assertEquals(6*2*6*4,vertices[0]);
            }
        }
        assertEquals(0,FinishMeshes.lift("Ice Statue",.55f));
        assertTrue(FinishMeshes.lift("Ascension",.94f)>4);
        assertTrue(FinishMeshes.lift("Infernal Seal",.9f)<0);
    }

    @Test void precipitationAndClockRemainBounded() {
        for(int i=-10000;i<10000;i++) {
            float seed=RainCoreModule.unit(i);
            assertTrue(seed>=0 && seed<1);
            float gloss=RainCoreModule.wetness(i%13,i%7,-1,i,i+4,10);
            assertTrue(gloss>=0 && gloss<=1);
        }
        assertEquals(-Math.PI/2,InspectModule.angle(3,12),1e-5);
        assertEquals(-Math.PI,InspectModule.angle(30,60),1e-5);
    }
    @Test void atmospherePresetsDoNotOverwriteManualTime() {
        var module=new AmbienceModule();
        var setting=(dev.workutadlc.module.setting.ModeSetting)module.getSettings().getFirst();
        long manual=module.getTimeTicks();
        var colors=new java.util.HashSet<Integer>();
        var programs=new java.util.HashSet<Float>();
        module.setEnabledQuiet(true);
        for(String choice:setting.getModes().subList(1,9)) {
            setting.setValueQuiet(choice);
            assertTrue(module.getTimeTicks()>=0 && module.getTimeTicks()<24000);
            colors.add(module.reflectionTint());
            var program=new org.joml.Vector3f();
            module.populateSkyUniforms(new org.joml.Vector4f(),program,new org.joml.Matrix4f());
            assertTrue(program.y>=6 && program.y<=13);
            programs.add(program.y);
        }
        assertEquals(8,colors.size());
        assertEquals(8,programs.size());
        setting.setValueQuiet("Вручную");
        assertEquals(manual,module.getTimeTicks());
        module.setEnabledQuiet(false);
    }
}
