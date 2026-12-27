package dev.workutadlc.cosmetic;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.workutadlc.render.Draw3D;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import com.mojang.renderpearl.api.pipeline.*;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import org.joml.Quaternionf;
import java.time.LocalTime;
import java.util.List;

import dev.workutadlc.render.ColorUtil;
import dev.workutadlc.render.PulseDrawContext;
import net.minecraft.client.model.geom.ModelPart;

/** Shared animated geometry for the wardrobe, avatar, hand pass and close-up. */
public final class WristWatch {
    public static final int FIRST=200;
    public static final List<String> NAMES=List.of("Сталь","Янтарь","Оникс","Розовое золото","Полярная ночь","Графит");
    private WristWatch() {}

    private static int strap(int style) {
        return switch(style) {
            case 0->0xffbcc8d6; case 1->0xffff8c35; case 3->0xffb37968;
            case 4->0xff334672; default->0xff20232d;
        };
    }

    private static int faceColor(int style) {
        return switch(style) {
            case 1->0xff542713; case 2->0xff132c2c; case 3->0xff542939;
            case 4->0xff112357; case 5->0xff15151b; default->0xff273143;
        };
    }

    public static void icon(PulseDrawContext ctx,int id,float x,float y,float size,float alpha) {
        int style=id-FIRST;
        int band=ColorUtil.scaleAlpha(strap(style),alpha);
        int white=ColorUtil.scaleAlpha(style==3?0xffffc49c:0xffedf5ff,alpha);
        float r=size*.283f;
        ctx.fillRoundedRect(x-r*.56f,y-size*.47f,r*1.12f,size*.94f,r*.22f,band);
        for(int i=-4;i<=4;i++) ctx.fillRect(x-r*.54f,y+i*size*.10f,r*1.08f,.75f,ColorUtil.scaleAlpha(0xff020211,.36f*alpha));
        float corner=style==1||style==5?r*.29f:r;
        ctx.fillRoundedRect(x-r,y-r,2*r,2*r,corner,white);
        ctx.fillRoundedRect(x-r*.88f,y-r*.88f,1.76f*r,1.76f*r,corner*.88f,ColorUtil.scaleAlpha(faceColor(style),alpha));
        for(int i=0;i<12;i++){
            float a=angle(i,12);
            ctx.fillCircle(x+r*.71f*(float)Math.sin(a),y+r*.71f*(float)Math.cos(a),r*(i%3==0?.07f:.036f),white);
        }
        ctx.drawLine(x,y,x-r*.4f,y-r*.22f,1.35f,white);
        ctx.drawLine(x,y,x+r*.49f,y-r*.36f,1.12f,white);
        ctx.drawLine(x,y,x+r*.20f,y+r*.59f,.69f,ColorUtil.scaleAlpha(0xffff8266,alpha));
        ctx.fillCircle(x,y,r*.087f,white);
    }

    // The vanilla arm contains one cube. Read its extents so the band fits slim skins too.
    private static final ThreadLocal<net.minecraft.util.RandomSource> RANDOM =
            ThreadLocal.withInitial(() -> net.minecraft.util.RandomSource.create(0));
    public static void attach(PoseStack stack, SubmitNodeCollector collector, ModelPart arm, int id) {
        if (!arm.visible || arm.isEmpty()) return;
        var cube=arm.getRandomCube(RANDOM.get());
        float wide=(cube.maxX-cube.minX+.8f)/16;
        LocalTime time=LocalTime.now();
        stack.pushPose();
        try {
            arm.translateAndRotate(stack);
            stack.translate((cube.minX+cube.maxX)/32,(cube.maxY-3.3f)/16,0);
            stack.rotate(new Quaternionf().rotateY((float)Math.PI).rotateZ(-(float)Math.PI/2));
            stack.scale(1.33f,wide/.207f,1.44f);
            collector.submitCustomGeometry(stack,Material.SOLID,(p,v)->wrist(p,v,id-FIRST,0,time,false));
        } finally { stack.popPose(); }
    }

    public static void inspect(PoseStack pose,SubmitNodeCollector collector,int id,int fabric) {
        LocalTime time=LocalTime.now();
        collector.submitCustomGeometry(pose,Material.SOLID,(p,v)->wrist(p,v,id-FIRST,fabric,time,true));
    }

    // The hand pass needs a depth-writing material; sorted translucent quads can put the wrist over the dial.
    private static class Material {
        static final RenderType SOLID=RenderType.create("workuta_accessory",
                RenderSetup.builder(RenderPipeline.builder(RenderPipelines.LIGHTNING_SNIPPET)
                        .withLocation(Identifier.fromNamespaceAndPath("workutadlc","pipeline/accessory"))
                        .withColorTargetState(ColorTargetState.DEFAULT)
                        .withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL,true))
                        .withCull(false).build()).createRenderSetup());
    }
    private static void box(PoseStack.Pose p,VertexConsumer v,float x,float y,float z,float w,float h,float d,int color) {
        Draw3D.emitBoxFilled(p,v,x-w/2,y-h/2,z-d/2,x+w/2,y+h/2,z+d/2,
                Draw3D.shadeColor(color,.74f),color);
    }
    // A single, continuous profile from the back of the case to the crystal.
    // Square models use the same profile with rounded corners, so no support
    // geometry can poke through the bezel when seen from an angle.
    private static final int SEGMENTS = 48;
    private static final float[][] CONTOURS = new float[2][SEGMENTS * 2];
    static {
        for (int i = 0; i < SEGMENTS; i++) {
            double a = 2 * Math.PI * i / SEGMENTS;
            float x = (float)Math.cos(a), y = (float)Math.sin(a);
            float k = (float)Math.pow(Math.pow(x, 6) + Math.pow(y, 6), -1.0 / 6);
            CONTOURS[0][i*2] = x;
            CONTOURS[0][i*2+1] = y;
            CONTOURS[1][i*2] = x*k;
            CONTOURS[1][i*2+1] = y*k;
        }
    }

    private static void profile(PoseStack.Pose pose, VertexConsumer out, float[] shape,
                                float outer, float back, int a, float inner, float front, int b) {
        for (int i = 0; i < shape.length; i += 2) {
            int j = (i + 2) % shape.length;
            float x = shape[i], y = shape[i+1], u = shape[j], v = shape[j+1];
            // Material.SOLID already draws both sides.
            out.addVertex(pose, x*outer, y*outer, back).setColor(a);
            out.addVertex(pose, u*outer, v*outer, back).setColor(a);
            out.addVertex(pose, u*inner, v*inner, front).setColor(b);
            out.addVertex(pose, x*inner, y*inner, front).setColor(b);
        }
    }

    private static void caseAndDial(PoseStack.Pose p, VertexConsumer v, int style, int rim) {
        boolean square = style == 1 || style == 5;
        float[] shape = CONTOURS[square ? 1 : 0];
        float r = square ? .077f : .086f;
        int side = Draw3D.shadeColor(rim, .58f);
        int bevel = Draw3D.shadeColor(rim, .82f);
        int dial = faceColor(style);
        profile(p,v,shape,0,.097f,side,r*.94f,.097f,side);
        profile(p,v,shape,r*.94f,.097f,side,r,.103f,bevel);
        profile(p,v,shape,r,.103f,bevel,r,.116f,side);
        profile(p,v,shape,r,.116f,side,r*.964f,.120f,rim);
        profile(p,v,shape,r*.964f,.120f,rim,r*.90f,.120f,bevel);
        profile(p,v,shape,r*.90f,.120f,0xff121824,r*.86f,.121f,0xff303949);
        profile(p,v,shape,r*.86f,.121f,dial,0,.121f,Draw3D.shadeColor(dial,1.22f));
        var crown = p.copy();
        crown.pose().translate(r-.002f,0,.110f).rotateY((float)Math.PI/2);
        profile(crown,v,CONTOURS[0],.009f,0,side,.009f,.011f,rim);
        profile(crown,v,CONTOURS[0],.009f,.011f,rim,.007f,.013f,bevel);
        profile(crown,v,CONTOURS[0],.007f,.013f,bevel,0,.013f,rim);
    }
    public static float angle(float units,float period) {return (float)(-Math.PI*2*units/period);}
    private static void wrist(PoseStack.Pose p,VertexConsumer v,int style,int fabric,LocalTime now,boolean inspect) {
        int band=strap(style);
        int trim=style==4?0xff7be5ff:style==2?0xff97ffc9:0xffff8762;
        int rim=style==3?0xffffc49c:style==5?0xff737683:0xffe6ecf4;
        if(inspect) {
            box(p,v,-.093f,0,0,.32f,.187f,.183f,0xffcf946c);
            box(p,v,.456f,0,0,.777f,.202f,.203f,fabric);
            box(p,v,.09f,0,0,.051f,.211f,.211f,Draw3D.shadeColor(fabric,1.3f));
        }
        box(p,v,0,0,0,.112f,.207f,.21f,band);
        // Keep the bracelet below the dial and taper its links at the case.
        for(int i=-4;i<=4;i++) {
            float y=i*.022f;
            int metal=Draw3D.shadeColor(band,i%2==0?1.13f:.97f);
            box(p,v,0,y,.106f,.110f,.020f,.008f,metal);
        }
        var face=p.copy();
        caseAndDial(face,v,style,rim);
        var hand=p.copy();
        if(inspect) for(int i=1;i<60;i++) {
            if(i%5==0) continue;
            hand.set(face);
            hand.pose().rotateZ(angle(i,60));
            box(hand,v,0,.062f,.123f,.001f,.003f,.001f,0xffa9b5c8);
        }
        float seconds=now.getSecond()+now.getNano()*1e-9f;
        for(int i=0;i<15;i++) {
            hand.set(face);
            float a=switch(i) {
                case 12->angle(now.getHour()+now.getMinute()/60f,12);
                case 13->angle(now.getMinute()+seconds/60,60);
                case 14->angle(seconds,60);
                default->angle(i,12);
            };
            hand.pose().rotateZ(a);
            if(i<12) box(hand,v,0,.057f,.123f,.003f,i%3==0?.012f:.006f,.002f,rim);
            else {
                float len=i==12?.034f:.054f;
                box(hand,v,0,len*.43f,.125f+(i-12)*.002f,i==14?.002f:.005f,len,.001f,
                        i==14?trim:0xfffaffff);
            }
        }
        profile(face,v,CONTOURS[0],.005f,.129f,rim,.0038f,.131f,rim);
        profile(face,v,CONTOURS[0],.0038f,.131f,rim,0,.131f,trim);
    }

}
