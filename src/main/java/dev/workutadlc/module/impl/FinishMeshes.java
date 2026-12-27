package dev.workutadlc.module.impl;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.workutadlc.render.ColorUtil;
import dev.workutadlc.render.Draw3D;
import org.joml.Quaternionf;
import java.util.List;

/** Procedural meshes, sampled from the age of the effect, independent of frame rate. */
final class FinishMeshes {
    static final List<String> MODES = List.of("Cosmic Singularity", "Divine Wrath",
            "Blood Nova", "Disintegration", "Feather Burst",
            "Ice Statue", "Ascension", "Infernal Seal");

    static void draw(PoseStack.Pose pose, VertexConsumer vc, float x, float y, float z,
                     float t, String mode, int tint) {
        if (t < 0 || t >= 1) return;
        float fade = Math.min(1, (1-t)*3);
        float out = 1-(1-t)*(1-t)*(1-t);
        Quaternionf q = new Quaternionf();
        if(mode.equals("Ice Statue") || mode.equals("Ascension") || mode.equals("Infernal Seal")) {
            var oriented=pose.copy();
            oriented.pose().translate(x,y,z).rotateY((float)Math.atan2(-x,-z));
            monument(oriented,vc,0,0,0,t,mode,fade,out,q);
            return;
        }
        int base = switch (mode) {
            case "Cosmic Singularity" -> 0xff956bff;
            case "Divine Wrath" -> 0xffffce64;
            case "Blood Nova" -> 0xffef1840;
            case "Disintegration" -> 0xff77ebff;
            default -> 0xffedf5ff;
        };
        if (tint != 0) base = ColorUtil.lerp(base, tint, .27f);
        int color = ColorUtil.scaleAlpha(base,fade);
        int light = ColorUtil.scaleAlpha(ColorUtil.lerp(base,0xffffffff,.76f),fade);
        if (mode.equals("Cosmic Singularity")) {
            float core = (.16f+.28f*(float)Math.sin(t*3.14))*fade;
            Draw3D.emitOctahedronCrystal(pose,vc,x,y+1,z,q.rotationY(t*6),core,core*1.17f,
                    ColorUtil.scaleAlpha(0xff100722,fade));
        }
        int count = switch (mode) {
            case "Disintegration" -> 80;
            case "Divine Wrath" -> 9;
            case "Feather Burst" -> 24;
            default -> 52;
        };
        for (int i=0;i<count;i++) {
            float seed = ((i*73+17)%101)/101f;
            float a = i*2.399963f;
            switch (mode) {
                case "Cosmic Singularity" -> {
                    a += (4+seed)*t*t+3*t;
                    float r=(.62f+seed*1.5f)*(1-t);
                    float dx=r*(float)Math.sin(a), dz=r*(float)Math.cos(a);
                    Draw3D.emitOctahedronCrystal(pose,vc,x+dx,y+1+dx*.32f+.08f*(i%3),z+dz,
                            q.rotationY(a).rotateZ(1.57f),.034f*fade,.14f*fade,i%4==0?light:color);
                }
                case "Divine Wrath" -> {
                    float d=i==0?0:1.04f*out;
                    float px=x+d*(float)Math.sin(a), pz=z+d*(float)Math.cos(a);
                    float h=Math.max(0,8-42*t+seed*2);
                    float w=(i==0?.21f:.055f)*fade;
                    Draw3D.emitBoxFilled(pose,vc,px-w,y+h,pz-w,px+w,y+h+9*(1-t),pz+w,
                            light,ColorUtil.scaleAlpha(base,.1f*fade));
                    Draw3D.emitOctahedronCrystal(pose,vc,px,y+h+.22f,pz,q.rotationY(a+t),w*2,.4f*fade,color);
                }
                case "Blood Nova" -> {
                    float d=out*(.5f+seed*1.9f);
                    float py=y+.7f+t*(1+i%6)-6.7f*t*t;
                    if(py>y) Draw3D.emitOctahedronCrystal(pose,vc,x+d*(float)Math.sin(a),py,z+d*(float)Math.cos(a),
                            q.rotationY(a).rotateX(1.1f+t*2),.052f,.17f,i%7==0?light:color);
                }
                case "Disintegration" -> {
                    float u=Math.max(0,t*1.6f-(9-i/8)*.055f);
                    float px=x+(i%4-1.5f)*.16f+u*seed*(float)Math.cos(a);
                    float py=y+.1f+i/8*.18f+u*u*1.7f;
                    float pz=z+((i/4)%2-.5f)*.22f+u*seed*(float)Math.sin(a);
                    float w=.081f*Math.max(0,1-u);
                    if(w>0) Draw3D.emitBoxFilled(pose,vc,px-w,py-w,pz-w,px+w,py+w,pz+w,color,light);
                }
                case "Feather Burst" -> {
                    float d=(.5f+seed*1.74f)*out;
                    float px=x+d*(float)Math.sin(a)+.21f*(float)Math.sin(a+12*t);
                    float py=y+.64f+(3+seed*3)*t-4*t*t;
                    float pz=z+d*(float)Math.cos(a);
                    if (py<y) continue;
                    float tilt=.9f*(float)Math.sin(a+t*7);
                    q.rotationY(a+4*t).rotateZ(tilt);
                    // Spine and overlapping tapered barbs follow the same local axis.
                    Draw3D.emitOctahedronCrystal(pose,vc,px,py,pz,q,.012f,.28f,light);
                    for(int j=0;j<5;j++) {
                        float offset=.066f*(j-1);
                        float lateral=-offset*(float)Math.sin(tilt);
                        Draw3D.emitOctahedronCrystal(pose,vc,px+lateral*(float)Math.cos(a+4*t),
                                py+offset*(float)Math.cos(tilt),pz-lateral*(float)Math.sin(a+4*t),
                                q,.069f-j*.009f,.088f,j%2==0?color:light);
                    }
                }
            }
        }
    }

    private static void monument(PoseStack.Pose pose,VertexConsumer v,float x,float y,float z,float t,
                                  String mode,float fade,float out,Quaternionf q) {
        boolean ice=mode.equals("Ice Statue"), angel=mode.equals("Ascension");
        int main=ColorUtil.scaleAlpha(ice?0xcc64cfff:angel?0xfffee29d:0xffff6d24,fade);
        int hot=ColorUtil.scaleAlpha(ice?0xeee3ffff:angel?0xfffffff4:0xffffd260,fade);
        float lift=ice?0:angel?3.5f*t*t:.44f*(float)Math.sin(t*Math.PI);
        float center=y+lift;
        float breakUp=ice?Math.max(0,t-.65f)*2.85f:0;
        int body=ice?main:ColorUtil.scaleAlpha(angel?0xb5fff0ce:0xbf481f2b,fade);
        int top=ice?hot:main;
        Draw3D.emitBoxFilled(pose,v,x-.25f,center+1.50f+breakUp,z-.25f,x+.25f,center+2+breakUp,z+.25f,body,top);
        Draw3D.emitBoxFilled(pose,v,x-.25f,center+.75f,z-.125f,x+.25f,center+1.5f,z+.125f,body,top);
        for(int side=-1;side<=1;side+=2) {
            float arm=x+side*(.38f+breakUp);
            Draw3D.emitBoxFilled(pose,v,arm-.125f,center+.75f,z-.125f,arm+.125f,center+1.5f,z+.125f,body,top);
            float leg=x+side*(.13f+breakUp*.46f);
            Draw3D.emitBoxFilled(pose,v,leg-.125f,center,z-.125f,leg+.125f,center+.75f,z+.125f,body,top);
        }
        // Faceted hood, visor and breastplate break up the silhouette.
        int dark=ColorUtil.scaleAlpha(ice?0xcc2879c1:angel?0xffba8642:0xff2e0c19,fade);
        float head=center+1.5f+breakUp;
        for(int side=-1;side<=1;side+=2) {
            float eye=x+side*.117f;
            Draw3D.emitBoxFilled(pose,v,eye-.051f,head+.18f,z+.251f,eye+.051f,head+.227f,z+.259f,dark,hot);
            Draw3D.emitOctahedronCrystal(pose,v,x+.33f*side,center+1.47f,z,q.rotationZ(-.35f*side),.16f,.21f,main);
            for(int i=0;i<4;i++) {
                Draw3D.emitOctahedronCrystal(pose,v,x+side*(.064f+i*.049f),head+.5f,z+.025f,
                        q.rotationZ(-side*.2f),.055f,.1f+(i%2)*.14f,ice?main:hot);
            }
        }
        Draw3D.emitBoxFilled(pose,v,x-.247f,center+.78f,z+.126f,x+.247f,center+.87f,z+.14f,dark,main);
        Draw3D.emitOctahedronCrystal(pose,v,x,center+1.23f,z+.14f,q.identity(),.106f,.18f,hot);
        if(angel) {
            Draw3D.emitGroundRing(pose,v,x,center+2.18f,z,.29f,.33f,hot,main,40);
            for(int side=-1;side<=1;side+=2) for(int row=0;row<3;row++) for(int i=0;i<12;i++) {
                float u=i/11f;
                float reach=(.22f+1.38f*u)*(1-.19f*row)*out;
                float height=center+1.16f+.96f*u*u-.22f*row;
                float flap=.32f*(float)Math.sin(t*9)*u;
                Draw3D.emitOctahedronCrystal(pose,v,x+side*reach,height,z-.32f-.38f*u+flap,
                        q.rotationZ(-side*(.83f-u*.35f)),.112f,(.42f-.085f*row)*out,i%3==0?main:hot);
            }
        } else if(ice) {
            for(int i=0;i<34;i++) {
                float a=i*2.39996f, d=.26f+.3f*(i%5)/5+breakUp*(1+i%3);
                float h=.18f+.13f*(i%4);
                Draw3D.emitOctahedronCrystal(pose,v,x+d*(float)Math.sin(a),
                        y+h*.35f+breakUp*(i%6)*.6f,z+d*(float)Math.cos(a),
                        q.rotationY(a).rotateX(.48f+breakUp*5),.125f,h*(.12f+.88f*out),i%4==0?hot:main);
            }
        } else {
            for(int i=0;i<3;i++) {
                float radius=(.84f+i*.21f)*(.1f+.9f*out);
                Draw3D.emitGroundRing(pose,v,x,y+.04f,z,radius,radius+.036f,main,hot,64);
            }
            var part=pose.copy();
            for(int i=0;i<36;i++) {
                float a=i*.174533f+t;
                part.set(pose);
                part.pose().translate(x,y+.046f,z).rotateY(a);
                Draw3D.emitBoxFilled(part,v,-.014f,0,1.08f,.014f,.012f,1.22f,main,hot);
                if(i%9!=0) continue;
                for(int j=0;j<14;j++) {
                    float u=j/14f;
                    part.set(pose);
                    part.pose().translate(x,y+.06f,z).rotateY(a).translate(0,(1.06f+lift)*u,1.25f-u)
                            .rotateX(-.76f).rotateY(j%2*1.57f);
                    for(int side=-1;side<=1;side+=2) {
                        Draw3D.emitBoxFilled(part,v,side*.037f-.01f,-.076f,-.012f,side*.037f+.01f,.076f,.012f,main,hot);
                        Draw3D.emitBoxFilled(part,v,-.04f,side*.067f-.01f,-.012f,.04f,side*.067f+.01f,.012f,main,hot);
                    }
                }
            }
        }
        for(int i=0;i<23;i++) {
            float a=i*2.4f+t*2,d=.7f+(i%5)*.12f;
            Draw3D.emitOctahedronCrystal(pose,v,x+d*(float)Math.sin(a),y+(t*3+i*.63f)%3,
                    z+d*(float)Math.cos(a),q.rotationY(a),.018f,.06f,hot);
        }
    }
}
