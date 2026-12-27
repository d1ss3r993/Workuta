package dev.workutadlc.module.impl;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.workutadlc.bind.Bind;
import dev.workutadlc.bind.BindMode;
import dev.workutadlc.module.Category;
import dev.workutadlc.module.Module;
import dev.workutadlc.module.setting.*;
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

/** First-person cosmetics only. No interaction with the held item, inventory or world. */
public final class InspectModule extends Module {
    private final ModeSetting item=addSetting(new ModeSetting("Предмет","Что показать при осмотре",
            List.of("Часы","Бабочка","Керамбит"),"Часы"));
    private final ModeSetting design=addSetting(new ModeSetting("Часы","Циферблат и браслет",
            List.of("Сталь","Янтарь","Оникс","Розовое золото","Полярная ночь","Графит"),"Сталь"),()->item.is("Часы"));
    private final ColorSetting sleeve=addSetting(new ColorSetting("Рукав","Цвет рукава",0xff29344d));
    private final ColorSetting metal=addSetting(new ColorSetting("Клинок","Оттенок металла",0xffb0ceff),()->!item.is("Часы"));
    private final NumberSetting speed=addSetting(new NumberSetting("Темп","Скорость осмотра",.5,2,.1,1,"x"));
    private long start;
    public InspectModule() {
        super("inspect","Inspect","Hold to inspect a cosmetic accessory",Category.RENDER,
                Bind.ofKey(InputConstants.KEY_H,BindMode.HOLD),false);
    }
    @Override protected void onEnable() {start=System.nanoTime();}

    // The hand pass needs a depth-writing material; sorted translucent quads can put the wrist over the dial.
    private static class Material {
        static final RenderType SOLID=RenderType.create("workuta_accessory",
                RenderSetup.builder(RenderPipeline.builder(RenderPipelines.LIGHTNING_SNIPPET)
                        .withLocation(Identifier.fromNamespaceAndPath("workutadlc","pipeline/accessory"))
                        .withColorTargetState(ColorTargetState.DEFAULT)
                        .withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL,true))
                        .withCull(false).build()).createRenderSetup());
    }
    public void submit(PoseStack stack, SubmitNodeCollector collector) {
        float t=(System.nanoTime()-start)*1e-9f*speed.getFloat();
        float rise=Math.min(1,t/.42f);
        rise=rise*rise*(3-2*rise);
        float bob=.008f*(float)Math.sin(t*2.7);
        boolean watch=item.is("Часы"), curved=item.is("Керамбит");
        int style=design.getModes().indexOf(design.get()), fabric=sleeve.get(), edge=metal.get();
        LocalTime now=LocalTime.now();
        stack.pushPose();
        stack.translate(.04f+.32f*(1-rise),-.128f+bob-.58f*(1-rise),-.64f);
        stack.rotate(new Quaternionf().rotateZ(-.23f-.74f*(1-rise)+.035f*(float)Math.sin(t*2))
                .rotateY(.12f+.09f*(float)Math.sin(t*1.6)).rotateX(.1f));
        collector.submitCustomGeometry(stack,Material.SOLID,(p,v)->{
            if(watch) wrist(p,v,style,fabric,now);
            else blade(p,v,curved,t,edge,fabric);
        });
        stack.popPose();
    }

    private static void box(PoseStack.Pose p,VertexConsumer v,float x,float y,float z,float w,float h,float d,int color) {
        Draw3D.emitBoxFilled(p,v,x-w/2,y-h/2,z-d/2,x+w/2,y+h/2,z+d/2,
                Draw3D.shadeColor(color,.74f),color);
    }
    private static void dial(PoseStack.Pose p,VertexConsumer v,float radius,float z,int color,int sides) {
        for(int i=0;i<sides;i++) {
            double a=6.2831853*(i+.5)/sides,b=a+6.2831853/sides;
            float ax=radius*(float)Math.cos(a),ay=radius*(float)Math.sin(a);
            float bx=radius*(float)Math.cos(b),by=radius*(float)Math.sin(b);
            Draw3D.emitDoubleSidedQuad(p,v,0,0,z,color,ax,ay,z,color,bx,by,z,color,0,0,z,color);
        }
    }
    static float angle(float units,float period) {return (float)(-Math.PI*2*units/period);}
    private static void wrist(PoseStack.Pose p,VertexConsumer v,int style,int fabric,LocalTime now) {
        int band=switch(style) {
            case 0->0xffbcc8d6; case 1->0xffff8c35; case 3->0xffb37968;
            case 4->0xff334672; default->0xff20232d;
        };
        int rim=style==3?0xffffc49c:style==5?0xff737683:0xffe6ecf4;
        box(p,v,-.093f,0,0,.32f,.187f,.183f,0xffcf946c);
        box(p,v,.456f,0,0,.777f,.202f,.203f,fabric);
        box(p,v,.09f,0,0,.051f,.211f,.211f,Draw3D.shadeColor(fabric,1.3f));
        box(p,v,0,0,0,.126f,.207f,.21f,band);
        for(int i=-4;i<=4;i++) box(p,v,0,i*.022f,.106f,.123f,.019f,.009f,Draw3D.shadeColor(band,i%2==0?1.18f:.92f));
        var face=p.copy();
        face.pose().rotateZ(.06f);
        int sides=(style==1 || style==5)?4:36;
        float r=sides==4?.104f:.084f;
        dial(face,v,r,.117f,rim,sides);
        dial(face,v,r*.91f,.119f,0xff141922,sides);
        dial(face,v,r*.85f,.121f,style==2?0xff4a6179:0xff273143,sides);
        box(face,v,.085f,0,.113f,.018f,.021f,.02f,rim);
        var hand=p.copy();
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
                        i==14?0xffff7350:0xfffaffff);
            }
        }
        dial(face,v,.005f,.131f,rim,10);
    }

    private static void blade(PoseStack.Pose p,VertexConsumer v,boolean curved,float t,int edge,int fabric) {
        var arm=p.copy();
        arm.pose().rotateZ(-.73f);
        box(arm,v,.43f,-.062f,0,.68f,.18f,.18f,fabric);
        box(arm,v,.035f,-.055f,0,.194f,.164f,.17f,0xff372f31);
        float phase=(t%3.2f)/3.2f;
        float turn=Math.clamp(phase*2f,0,1);
        turn=turn*turn*(3-2*turn);
        var pivot=p.copy();
        pivot.pose().translate(-.043f,.025f,.1f).rotateZ(.33f+turn*6.2831853f);
        box(pivot,v,0,-.077f,0,.038f,.201f,.028f,0xff222739);
        if(!curved) {
            var handle=pivot.copy();
            handle.pose().rotateZ(-.27f-6.2831853f*turn);
            box(handle,v,.018f,-.082f,.012f,.026f,.196f,.021f,0xff7c8698);
            for(int i=0;i<5;i++) box(handle,v,.018f,-.033f-i*.03f,.025f,.012f,.017f,.003f,0xff222739);
        }
        dial(pivot,v,.013f,.029f,edge,12);
        if(curved) {
            var ring=pivot.copy();
            for(int i=0;i<24;i++) {
                ring.set(pivot);
                ring.pose().translate(0,-.209f,0).rotateZ(i*.2617994f);
                box(ring,v,0,.038f,0,.012f,.009f,.018f,i%6==0?edge:0xff414756);
            }
        }
        for(int i=0;i<16;i++) {
            float a=i/16f,b=(i+1)/16f;
            float xa=curved?-.149f*a*a:0,xb=curved?-.149f*b*b:0;
            float ya=.25f*a-(curved?.102f*a*a:0),yb=.25f*b-(curved?.102f*b*b:0);
            float wa=.024f*(1-a*a),wb=.024f*(1-b*b);
            int dark=Draw3D.shadeColor(edge,.48f);
            Draw3D.emitDoubleSidedQuad(pivot,v,xa-wa,ya,0,dark,xa+wa,ya,0,edge,xb+wb,yb,0,edge,xb-wb,yb,0,dark);
            Draw3D.emitDoubleSidedQuad(pivot,v,xa-wa,ya,0,edge,xa,ya,.007f,0xffffffff,xb,yb,.007f,0xffffffff,xb-wb,yb,0,edge);
        }
    }
}

