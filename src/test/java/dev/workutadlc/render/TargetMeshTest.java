package dev.workutadlc.render;

import com.mojang.blaze3d.vertex.VertexConsumer;
import java.lang.reflect.Proxy;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class TargetMeshTest {
    private static java.util.List<Float> positions(String mode, float time) {
        var result = new java.util.ArrayList<Float>();
        var sink = (VertexConsumer) Proxy.newProxyInstance(VertexConsumer.class.getClassLoader(),
                new Class<?>[]{VertexConsumer.class}, (proxy,method,args) -> {
                    if (method.getName().equals("addVertex"))
                        for (int i=1;i<=3;i++) result.add((Float) args[i]);
                    return proxy;
                });
        new TargetMesh(null,sink,0,0,0,1,1,0).draw(mode,time,.445f,0xff55aaff,0xffaabbcc,1,false,72);
        return result;
    }

    @Test
    void artworkSharesEachCardsPlane() {
        var vertices = positions("Cards", .31f);
        var planes = new java.util.HashSet<Float>();
        for (int i=2;i<vertices.size();i+=3) planes.add(vertices.get(i));
        assertEquals(18, planes.size());
    }

    @Test
    void birdsTurnWithoutFlippingAtOrbitExtrema() {
        var a = positions("Birds", -.0001f);
        var b = positions("Birds", .0001f);
        assertEquals(a.size(), b.size());
        for (int i=0;i<a.size();i++) assertEquals(a.get(i), b.get(i), .002f);
    }

    @Test
    void allModesAnimateWithFiniteBoundedQuads() {
        for (String mode : new String[]{"Argent","Birds","Scan","Cards","Glass Trails","Dust","Souls","Crystals"}) {
            for (int detail : new int[]{36,72}) {
                int[] vertices = {0};
                long[] hash = {0};
                VertexConsumer sink = (VertexConsumer) Proxy.newProxyInstance(
                        VertexConsumer.class.getClassLoader(), new Class<?>[]{VertexConsumer.class},
                        (proxy,method,args) -> {
                            if (method.getName().equals("addVertex")) {
                                vertices[0]++;
                                for(int i=1;i<=3;i++) {
                                    float v=(float)args[i];
                                    assertTrue(Float.isFinite(v) && Math.abs(v)<2,mode);
                                    hash[0]=31*hash[0]+Float.floatToIntBits(v);
                                }
                            }
                            return proxy;
                        });
                TargetMesh mesh=new TargetMesh(null,sink,0,0,0,1,1,0);
                long before=0;
                for (int frame=0; frame<2; frame++) {
                    hash[0]=0;
                    vertices[0]=0;
                    mesh.draw(mode,frame*.475f,.445f,0xff55aaff,0xffaabbcc,1,detail==72,detail);
                    assertTrue(vertices[0]>0 && vertices[0]<8000,mode);
                    assertEquals(0,vertices[0]%4,mode);
                    assertNotEquals(before,hash[0],mode);
                    before=hash[0];
                }
            }
        }
    }
}

