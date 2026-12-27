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
        if(hasFigure(mode)) {
            var oriented=pose.copy();
            oriented.pose().translate(x,y,z).rotateY((float)Math.atan2(-x,-z));
            monument(oriented,vc,t,mode,fade,q);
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

    static boolean hasFigure(String mode) {
        return "Ice Statue".equals(mode) || "Ascension".equals(mode) || "Infernal Seal".equals(mode);
    }

    static float ease(float t) {
        t=Math.clamp(t,0f,1f);
        return t*t*(3-2*t);
    }

    static float lift(String mode,float t) {
        if("Ice Statue".equals(mode)) return 0;
        if("Ascension".equals(mode)) {
            float rise=Math.max(0,(t-.55f)/.45f);
            return .22f*ease(t/.58f)+6.4f*rise*rise;
        }
        return .84f*ease(t/.58f)-1.12f*ease((t-.65f)/.17f);
    }

    private static void monument(PoseStack.Pose pose,VertexConsumer v,float t,
                                  String mode,float fade,Quaternionf q) {
        boolean ice=mode.equals("Ice Statue"), angel=mode.equals("Ascension");
        float lift=lift(mode,t);
        int hot=ColorUtil.scaleAlpha(ice?0xffdcffff:angel?0xfffffbe2:0xffffbe42,fade);
        if(angel) wings(pose,v,lift,t,fade,q);
        else if(ice) freeze(pose,v,t,fade,q);
        else seal(pose,v,lift,t,fade,q);
        for(int i=0;i<32;i++) {
            float a=i*2.4f+t*2,d=.7f+(i%5)*.16f;
            float px=d*(float)Math.sin(a),pz=d*(float)Math.cos(a);
            float py=angel?(3.7f+i*.67f-t*2)%3:(t*3+i*.63f)%3;
            float size=.028f+.024f*(float)Math.sin(36*t+i);
            Draw3D.emitOctahedronCrystal(pose,v,px,py,pz,q.rotationY(a),.009f,size,hot);
            Draw3D.emitOctahedronCrystal(pose,v,px,py,pz,q.rotationZ(1.57f),.006f,size*.82f,hot);
        }
    }

    private static void wings(PoseStack.Pose p,VertexConsumer v,float y,float t,float fade,Quaternionf q) {
        float open=ease((t-.22f)/.19f), flap=(float)Math.sin(15*t);
        int gold=ColorUtil.scaleAlpha(0xffffcc5e,fade);
        int white=ColorUtil.scaleAlpha(0xfffffae9,fade);
        float halo=y+2.18f+.036f*flap;
        float r=.32f*ease(t/.18f);
        Draw3D.emitGroundRing(p,v,0,halo,0,r,r+.026f,gold,white,64);
        Draw3D.emitGroundRing(p,v,0,halo-.04f,0,r*.78f,r*.81f,white,gold,48);
        for(int i=0;i<24;i++) {
            float a=i*.2617994f+t*3;
            Draw3D.emitOctahedronCrystal(p,v,r*(float)Math.sin(a),halo,r*(float)Math.cos(a),
                    q.rotationY(a),.014f,i%6==0?.096f:.032f,white);
        }
        if(open<=0)return;
        var wing=p.copy();
        for(int side=-1;side<=1;side+=2) {
            wing.set(p);
            wing.pose().translate(side*.17f,y+1.19f,-.21f)
                    .rotateY(side*(.21f+.24f*flap)).rotateZ(side*(.27f*flap-.83f*(1-open)))
                    .scale(side*open,open,open);
            // Overlapping rows of pointed primary and covert feathers.
            for(int row=0;row<3;row++) for(int i=0;i<19;i++) {
                float u=i/18f;
                float sx=.02f+.93f*u, sy=.35f*u+.28f*u*u+.035f*row;
                float tx=sx+(.30f+.52f*u)*(.98f-.25f*row);
                float ty=sy+(-.78f+1.14f*u)*(.96f-.21f*row)+.12f*row;
                float mx=sx*.32f+tx*.68f,my=sy*.32f+ty*.68f;
                float z=row*.044f+.07f*u;
                float dx=(sy-ty)*.16f,dy=(tx-sx)*.16f;
                int base=ColorUtil.scaleAlpha(row==0?0xffffd990:0xffffebba,fade);
                Draw3D.emitDoubleSidedQuad(wing,v,sx,sy,z,base,mx+dx,my+dy,z+.027f,white,
                        tx,ty,z-.04f,white,mx-dx,my-dy,z+.027f,white);
            }
            for(int n=0;n<11;n++) {
                float age=(t*1.35f+n*.167f)%1;
                float x=side*(.35f+age*1.55f+.12f*(float)Math.sin(t*21+n));
                float fy=y+1.34f-age*1.87f;
                Draw3D.emitOctahedronCrystal(p,v,x,fy,(float)Math.cos(n*4.8+t),
                        q.rotationZ(n+age*6).rotateX(age*4),.024f,.112f,ColorUtil.scaleAlpha(white,(1-age)*open));
            }
        }
    }

    private static void freeze(PoseStack.Pose p,VertexConsumer v,float t,float fade,Quaternionf q) {
        float grow=ease(t/.31f);
        float burst=ease((t-.64f)/.32f);
        int blue=ColorUtil.scaleAlpha(0xd047bcff,fade);
        int shine=ColorUtil.scaleAlpha(0xffc2fcff,fade);
        var part=p.copy();
        for(int i=0;i<6;i++) {
            float side=i%2==0?-1:1;
            float cover=ease((t-.035f*i)/.13f)*(1-ease((t-.67f)/.12f));
            part.set(p);
            if(i<2)part.pose().translate(side*.125f,.75f,0).rotateX(side*.092f).translate(0,-.375f,0);
            else if(i==2)part.pose().translate(0,1.125f,0);
            else if(i<5)part.pose().translate(side*.375f,1.39f,0)
                    .rotateZ(side*FinishFigure.spread("Ice Statue",t)).rotateX(side*.36f).translate(0,-.265f,0);
            else part.pose().translate(0,1.75f,0).rotateX(-.14f);
            float w=i==2?.27f:i==5?.288f:.15f,h=i==5?.283f:.39f,d=i==5?.283f:.153f;
            Draw3D.emitBoxFilled(part,v,-w,-h,-d,w,h,d,
                    ColorUtil.scaleAlpha(0xc139b3ff,cover),ColorUtil.scaleAlpha(0xb484eaff,cover));
            // Branching fracture lines across the front of each frozen limb.
            for(int j=0;j<7;j++) {
                float u=j/7f, l=-h+2*h*u;
                float x1=.55f*w*(float)Math.sin(i+j*4.73),x2=.55f*w*(float)Math.sin(i+(j+1)*4.73);
                int bright=ColorUtil.scaleAlpha(shine,cover*.88f);
                line(part,v,x1,l,x2,l+2*h/7,d+.005f,.005f,bright);
                line(part,v,x1,l,((j&1)==0?1:-1)*w,l+.076f,d+.005f,.003f,bright);
            }
        }
        for(int i=0;i<74;i++) {
            float a=i*2.39996f;
            boolean head=i>=40 && i<49, loose=i>=49;
            float d=(head?.22f:loose?.47f:.24f+.068f*(i%5))+burst*(.8f+i%4*.53f);
            float h=head?.115f+i%3*.091f:loose?.073f:.15f+.09f*(i%4);
            float py=head?2.08f:loose?.17f+(i%9)*.21f:h*.37f;
            float size=loose?burst:head?ease((t-.18f)/.14f):grow;
            Draw3D.emitOctahedronCrystal(p,v,d*(float)Math.sin(a),py+burst*(i%7)*.53f-1.42f*burst*burst,
                    d*(float)Math.cos(a),q.rotationY(a).rotateX(.59f+burst*7),size*(head?.07f:.119f),
                    h*size,i%4==0?shine:blue);
        }
        for(int i=0;i<14;i++) {
            part.set(p);
            part.pose().translate(0,.019f,0).rotateY(i*2.39996f).rotateX(1.5708f);
            float r=grow*(.51f+.38f*(i%3));
            line(part,v,0,0,.069f,r*.73f,0,.006f,shine);
            line(part,v,.069f,r*.73f,-.062f,r,0,.004f,blue);
        }
    }

    private static void line(PoseStack.Pose p,VertexConsumer v,float x,float y,float ex,float ey,float z,float w,int c) {
        float inv=w/Math.max(.0001f,(float)Math.hypot(ex-x,ey-y));
        float dx=(ey-y)*inv,dy=(x-ex)*inv;
        Draw3D.emitDoubleSidedQuad(p,v,x-dx,y-dy,z,c,x+dx,y+dy,z,c,ex+dx,ey+dy,z,c,ex-dx,ey-dy,z,c);
    }

    private static void seal(PoseStack.Pose p,VertexConsumer v,float lift,float t,float fade,Quaternionf q) {
        int gold=ColorUtil.scaleAlpha(0xffffc042,fade),fire=ColorUtil.scaleAlpha(0xffff5616,fade);
        int dark=ColorUtil.scaleAlpha(0xff4b1920,fade);
        float grow=ease(t/.25f);
        var base=p.copy();
        base.pose().translate(0,.026f,0).rotateY(t*.86f).scale(grow,1,grow);
        for(int i=0;i<5;i++) {
            float r=switch(i){case 0->.49f;case 1->1.05f;case 2->1.12f;case 3->1.46f;default->1.52f;};
            Draw3D.emitGroundRing(base,v,0,0,0,r,r+.022f,fire,gold,72);
        }
        var part=p.copy();
        for(int i=0;i<36;i++) {
            float a=i*.174533f;
            part.set(base);
            part.pose().rotateY(a).rotateX(1.5708f);
            line(part,v,-.04f,1.17f,0,1.39f,0,.011f,gold);
            line(part,v,.069f,1.22f,-.052f,1.31f,0,.01f,fire);
            if((i&1)==0)line(part,v,0,1.4f,.078f,1.32f,0,.013f,gold);
            if(i%6==0)line(part,v,-.91f,.525f,.91f,.525f,0,.016f,gold);
        }
        float pull=ease((t-.14f)/.23f)*(1-ease((t-.72f)/.1f));
        for(int i=0;i<4;i++) {
            float a=i*1.5708f+.48f;
            float height=Math.max(.12f,1.14f+lift);
            float dist=1.04f;
            float len=(float)Math.hypot(height,dist);
            for(int j=0;j<18*pull;j++) {
                float u=j/17f;
                part.set(p);
                part.pose().rotateY(a).translate(0,.05f+height*u,1.44f-dist*u)
                        .rotateX(-(float)Math.atan2(dist,height)).rotateY(j%2*1.57f+.38f);
                float h=len/25;
                for(int s=-1;s<=1;s+=2) {
                    Draw3D.emitBoxFilled(part,v,s*.039f-.012f,-h,-.012f,s*.039f+.012f,h,.012f,dark,fire);
                    Draw3D.emitBoxFilled(part,v,-.044f,s*h-.013f,-.012f,.044f,s*h+.013f,.012f,dark,gold);
                }
            }
        }
        // Two moving curtains of fire. Each tongue bends, narrows and fades at the tip.
        for(int i=0;i<92;i++) {
            float a=i*2.39996f+t*.3f;
            float k=.5f+.5f*(float)Math.sin(i*19.23);
            float age=(i*.397f+t*3)%1;
            float radius=(1.34f+.18f*k)*grow;
            float h=(.13f+.21f*k+.49f*ease((t-.57f)/.24f))*(.78f+.27f*(float)Math.sin(t*29+i));
            part.set(p);
            part.pose().rotateY(a).translate(0,.035f,radius);
            float bottom=0,w=.098f*grow;
            for(int j=0;j<5;j++) {
                float u=(j+1)*.2f;
                float next=.12f*u*(float)Math.sin(a*7+t*36+u*5)+.07f*u;
                float width=.095f*(1-u)*grow;
                int a1=ColorUtil.scaleAlpha(ColorUtil.lerp(gold,fire,u-.20f),(1.2f-u)*.85f);
                int a2=ColorUtil.scaleAlpha(ColorUtil.lerp(gold,fire,u),(1-u)*.85f);
                Draw3D.emitDoubleSidedQuad(part,v,bottom-w,h*(u-.2f),0,a1,bottom+w,h*(u-.2f),0,a1,
                        next+width,h*u,.034f*u,a2,next-width,h*u,.034f*u,a2);
                bottom=next;w=width;
            }
            if(i%2==1) Draw3D.emitOctahedronCrystal(part,v,bottom,h+age*.47f,.024f,
                    q.rotationZ(a),.008f,.032f,ColorUtil.scaleAlpha(gold,1-age));
        }
    }
}
