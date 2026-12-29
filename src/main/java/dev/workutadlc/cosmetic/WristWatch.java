package dev.workutadlc.cosmetic;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.workutadlc.render.Draw3D;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.Minecraft;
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
    public static final List<String> NAMES=List.of("Сталь","Янтарь","Оникс","Розовое золото","Полярная ночь","Графит",
            "Apple Watch", "Rolex Datejust", "Rolex Submariner");
    static final int APPLE = 6, DATEJUST = 7, SUB = 8;
    private static final int GOLD = 0xfff6cf84;
    private static final int[] RINGS = {0xffff315f,0xffb5fb26,0xff28e2fa};
    private WristWatch() {}

    private static int strap(int style) {
        return switch(style) {
            case 0->0xffbcc8d6; case 1->0xffff8c35; case 3->0xffb37968;
            case APPLE->0xff29344b; case DATEJUST->0xffce9e51; case SUB->0xff92a2b3;
            case 4->0xff334672; default->0xff20232d;
        };
    }

    private static int faceColor(int style) {
        return switch(style) {
            case 1->0xff542713; case 2->0xff132c2c; case 3->0xff542939;
            case APPLE->0xff03050b; case DATEJUST->0xff084939; case SUB->0xff081323;
            case 4->0xff112357; case 5->0xff15151b; default->0xff273143;
        };
    }

    private static int metal(int style) {
        return switch (style) {
            case 3 -> 0xffffc49c;
            case 5 -> 0xff737683;
            case APPLE -> 0xff8894a8;
            case DATEJUST -> GOLD;
            default -> 0xffe6ecf4;
        };
    }

    private static String strapChoice() {
        var inspect = dev.workutadlc.module.ModuleManager.getInstance().getInspect();
        return inspect == null ? "По модели" : inspect.strap();
    }

    private static int bandColor(int style, String material) {
        return switch (material) {
            case "Титан" -> 0xff8191a6;
            case "Кожа" -> 0xff66382b;
            case "Каучук" -> 0xff252833;
            case "Розовое золото" -> 0xffd69a7f;
            default -> strap(style);
        };
    }

    public static void icon(PulseDrawContext ctx,int id,float x,float y,float size,float alpha) {
        int style=id-FIRST;
        int band=ColorUtil.scaleAlpha(bandColor(style,strapChoice()),alpha);
        int white=ColorUtil.scaleAlpha(metal(style),alpha);
        float r=size*.283f;
        ctx.fillRoundedRect(x-r*.56f,y-size*.47f,r*1.12f,size*.94f,r*.22f,band);
        for(int i=-4;i<=4;i++) ctx.fillRect(x-r*.54f,y+i*size*.10f,r*1.08f,.75f,ColorUtil.scaleAlpha(0xff020211,.36f*alpha));
        if (style == APPLE) {
            ctx.fillRoundedRect(x-r*.96f,y-r*1.1f,1.92f*r,2.2f*r,.55f*r,white);
            ctx.fillRoundedRect(x-r*.86f,y-r,1.72f*r,2*r,.48f*r,ColorUtil.scaleAlpha(0xff03050b,alpha));
            ctx.fillPill(x+r*.96f,y-r*.59f,r*.14f,r*.38f,white);
            for (int j=0;j<3;j++)
                ctx.strokeCircle(x,y,r*(.66f-j*.2f),r*.15f,ColorUtil.scaleAlpha(RINGS[j],alpha));
            return;
        }
        float corner=style==1||style==5?r*.29f:r;
        ctx.fillRoundedRect(x-r,y-r,2*r,2*r,corner,white);
        ctx.fillRoundedRect(x-r*.88f,y-r*.88f,1.76f*r,1.76f*r,corner*.88f,ColorUtil.scaleAlpha(faceColor(style),alpha));
        if (style == SUB) ctx.strokeCircle(x,y,.88f*r,.15f*r,ColorUtil.scaleAlpha(0xff21609b,alpha));
        if (style == DATEJUST) {
            ctx.fillRect(x+.41f*r,y-.11f*r,.27f*r,.22f*r,white);
            ctx.strokeCircle(x,y,.93f*r,.06f*r,ColorUtil.scaleAlpha(0xff91541b,alpha));
        }
        for(int i=0;i<12;i++){
            float a=angle(i,12);
            ctx.fillCircle(x+r*.71f*(float)Math.sin(a),y+r*.71f*(float)Math.cos(a),r*(i%3==0?.07f:.036f),white);
        }
        var now = LocalTime.now();
        float seconds = now.getSecond() + now.getNano()*1e-9f;
        for (int i=0; i<3; i++) {
            float a = switch(i) {
                case 0 -> angle(now.getHour()+now.getMinute()/60f,12);
                case 1 -> angle(now.getMinute()+seconds/60,60);
                default -> angle(seconds,60);
            };
            float len = r*(i==0?.42f:.65f);
            ctx.drawLine(x,y,x-len*(float)Math.sin(a),y-len*(float)Math.cos(a),
                    i==2?.72f:1.26f,i==2 && style<APPLE?ColorUtil.scaleAlpha(0xffff8266,alpha):white);
        }
        ctx.fillCircle(x,y,r*.087f,white);
    }

    // The vanilla arm contains one cube. Read its extents so the band fits slim skins too.
    private static final ThreadLocal<net.minecraft.util.RandomSource> RANDOM =
            ThreadLocal.withInitial(() -> net.minecraft.util.RandomSource.create(0));
    public static void attach(PoseStack stack, SubmitNodeCollector collector, ModelPart arm, int id) {
        attach(stack, collector, arm, id, false);
    }

    private static final float WRIST_INSET = 3.3f;

    public static void attach(PoseStack stack, SubmitNodeCollector collector, ModelPart arm, int id, boolean detail) {
        if (!arm.visible || arm.isEmpty()) return;
        var cube=arm.getRandomCube(RANDOM.get());
        float wide=(cube.maxX-cube.minX+.8f)/16;
        var time = java.time.LocalDateTime.now();
        stack.pushPose();
        try {
            arm.translateAndRotate(stack);
            stack.translate((cube.minX+cube.maxX)/32,(cube.maxY-WRIST_INSET)/16,0);
            stack.rotate(new Quaternionf().rotateY((float)Math.PI).rotateZ(-(float)Math.PI/2));
            stack.scale(1.34f,1.34f,1.44f);
            collector.submitCustomGeometry(stack,Material.SOLID,(p,v)->wrist(p,v,id-FIRST,time.toLocalTime(),time.getDayOfMonth(),detail,wide/1.34f));
        } finally { stack.popPose(); }
    }

    public static boolean inspect(PoseStack pose, SubmitNodeCollector collector, AvatarRenderState avatar) {
        var renderer = Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(avatar);
        var arm = renderer.getModel().rightArm;
        if (arm.isEmpty()) return false;
        var cube = arm.getRandomCube(RANDOM.get());
        var pivot = arm.getInitialPose();
        // Invert the wrist mount and the vanilla hand pose around the actual skin's wrist.
        // renderRightHand submits the sleeve and also triggers our single watch attachment.
        pose.rotate(new Quaternionf().rotateZ((float)Math.PI / 2).rotateY((float)Math.PI));
        pose.translate(-(cube.minX + cube.maxX) / 32, (WRIST_INSET - cube.maxY) / 16, 0);
        pose.rotate(new Quaternionf().rotateZ(-.1f));
        pose.translate(-pivot.x() / 16, -pivot.y() / 16, -pivot.z() / 16);
        renderer.renderRightHand(pose, collector, avatar.lightCoords, avatar.skin.body().texturePath(),
                avatar.showRightSleeve);
        return true;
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
        boolean square = style == 1 || style == 5 || style == APPLE;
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
        profile(p,v,shape,r*.86f,.121f,side,r*.84f,.121f,bevel);
        profile(p,v,shape,r*.84f,.121f,dial,0,.121f,Draw3D.shadeColor(dial,1.55f));
        var crown = p.copy();
        crown.pose().translate(r-.002f,style==APPLE?.034f:0,.110f).rotateY((float)Math.PI/2);
        profile(crown,v,CONTOURS[0],.009f,0,side,.009f,.011f,rim);
        profile(crown,v,CONTOURS[0],.009f,.011f,rim,.007f,.013f,bevel);
        profile(crown,v,CONTOURS[0],.007f,.013f,bevel,0,.013f,style==APPLE ? 0xffff713b : rim);
        if (style == APPLE) box(p,v,r,-.024f,.11f,.006f,.034f,.009f,bevel);
    }
    public static float angle(float units,float period) {return (float)(-Math.PI*2*units/period);}
    private static void bracelet(PoseStack.Pose p, VertexConsumer v, int band, float width, String material) {
        boolean leather = material.equals("Кожа");
        boolean rubber = material.equals("Каучук");
        box(p,v,0,0,0,.108f,width,.212f,Draw3D.shadeColor(band,.69f));
        for (int side : new int[]{-1,1}) {
            float y = side * width * .5f;
            if (leather || rubber) {
                box(p,v,0,y,0,.108f,.008f,.212f,band);
                for (int i=-4; i<=4; i++) {
                    if (leather) {
                        for (int edge : new int[]{-1,1})
                            box(p,v,edge*.045f,y+side*.004f,i*.022f,.002f,.002f,.012f,0xffddb18c);
                    } else {
                        box(p,v,0,y+side*.004f,i*.022f,.093f,.004f,.007f,0xff161821);
                    }
                }
            } else {
                for (int i=-4;i<=4;i++) {
                    float z = i*.023f;
                    int steel = Draw3D.shadeColor(band,1f+.14f*(float)Math.cos(i*.8));
                    box(p,v,0,y,z,.110f,.010f,.0215f,steel);
                    box(p,v,0,y+.004f*side,z,.048f,.009f,.020f,Draw3D.shadeColor(steel,1.24f));
                }
            }
            for (int i=-1;i<=1;i+=2)
                box(p,v,.045f*i,y*.74f,.108f,.017f,width*.25f,.014f,band);
        }
    }

    private static final int[] DIGITS = {63,6,91,79,102,109,125,7,127,111};
    private static void digit(PoseStack.Pose p,VertexConsumer v,int digit,float x,int color) {
        for(int i=0;i<7;i++) {
            if ((DIGITS[digit] & (1<<i)) == 0) continue;
            boolean horizontal = i==0 || i==3 || i==6;
            float dx = horizontal ? 0 : (i<=2 ? .003f : -.003f);
            float dy = switch(i) {case 0 -> .006f; case 1,5 -> .003f; case 2,4 -> -.003f; case 3 -> -.006f; default -> 0;};
            box(p,v,x+dx,dy-.028f,.122f,horizontal?.0057f:.0012f,horizontal?.0012f:.0057f,.0006f,color);
        }
    }

    // Flat dial markings share the opaque hand pass, with no transparent square textures.
    private static void disc(PoseStack.Pose p, VertexConsumer v, float x, float y, float z, float r, int color) {
        float[] circle = CONTOURS[0];
        for (int i=0; i<SEGMENTS; i+=4) {
            int j = (i+4)%SEGMENTS;
            v.addVertex(p,x,y,z).setColor(color);
            v.addVertex(p,x+r*circle[2*i],y+r*circle[2*i+1],z).setColor(color);
            v.addVertex(p,x+r*circle[2*j],y+r*circle[2*j+1],z).setColor(color);
            v.addVertex(p,x,y,z).setColor(color);
        }
    }

    private static void arc(PoseStack.Pose p, VertexConsumer v, float y, float radius, float stroke,
                            float progress, int color, boolean detail) {
        float[] circle = CONTOURS[0];
        int step = detail ? 1 : 2;
        float inner = radius-stroke, mid = radius-stroke*.5f;
        int track = Draw3D.shadeColor(color,.23f);
        for (int i=0; i<SEGMENTS; i+=step) {
            int j = (i+step)%SEGMENTS;
            float ax=circle[i*2+1], ay=circle[i*2], bx=circle[j*2+1], by=circle[j*2];
            int ink = i+step*.5f <= progress*SEGMENTS ? color : track;
            v.addVertex(p,radius*ax,y+radius*ay,.122f).setColor(ink);
            v.addVertex(p,radius*bx,y+radius*by,.122f).setColor(ink);
            v.addVertex(p,inner*bx,y+inner*by,.122f).setColor(ink);
            v.addVertex(p,inner*ax,y+inner*ay,.122f).setColor(ink);
        }
        double end = progress * Math.PI * 2;
        disc(p,v,0,y+mid,.1223f,stroke*.5f,color);
        disc(p,v,mid*(float)Math.sin(end),y+mid*(float)Math.cos(end),.1224f,stroke*.5f,
                ColorUtil.lerp(color,0xffffffff,.28f));
    }

    private static void digital(PoseStack.Pose p, VertexConsumer v, LocalTime now, boolean detail) {
        float second = now.getSecond() + now.getNano()*1e-9f;
        float minute = now.getMinute() + second/60;
        // The three rings follow seconds, minutes and hours on a twelve-hour cycle.
        arc(p,v,.026f,.031f,.0076f,second/60,RINGS[0],detail);
        arc(p,v,.026f,.0215f,.0072f,minute/60,RINGS[1],detail);
        arc(p,v,.026f,.0123f,.0068f,(now.getHour()%12 + minute/60)/12,RINGS[2],detail);
        var display = p.copy();
        display.pose().translate(0,.026f,0).scale(2.55f,1.95f,1);
        digit(display,v,now.getHour()/10,-.016f,0xfffcfdff);
        digit(display,v,now.getHour()%10,-.0065f,0xfffcfdff);
        digit(display,v,now.getMinute()/10,.0065f,0xfffcfdff);
        digit(display,v,now.getMinute()%10,.016f,0xfffcfdff);
        int colon = ColorUtil.lerp(0xff61768d,0xffe6f4ff,.5f+.5f*(float)Math.cos(second*Math.PI*2));
        disc(p,v,0,-.024f,.122f,.0026f,colon);
        disc(p,v,0,-.034f,.122f,.0026f,colon);
        box(p,v,0,-.054f,.122f,.037f,.0022f,.0004f,0xff738096);
    }

    private static void bezel(PoseStack.Pose p, VertexConsumer v, int style, int day, boolean detail) {
        boolean gold = style==DATEJUST;
        int metal = metal(style);
        float[] circle = CONTOURS[0];
        // Radial facets on the gold case, a graduated ceramic insert on the diver.
        for (int i=0;i<SEGMENTS;i++) {
            int j=(i+1)%SEGMENTS;
            float ax=circle[2*i], ay=circle[2*i+1], bx=circle[2*j], by=circle[2*j+1];
            int bright = gold ? 0xffffeabe : 0xff225387;
            int dark = gold ? 0xffad6b23 : 0xff102440;
            int a = gold && i%2==0 ? bright : dark;
            int b = gold && i%2==0 ? dark : bright;
            if (!gold) a = b = ColorUtil.lerp(dark,bright,.5f+.5f*ay);
            v.addVertex(p,ax*.083f,ay*.083f,.1205f).setColor(a);
            v.addVertex(p,bx*.083f,by*.083f,.1205f).setColor(b);
            v.addVertex(p,bx*.072f,by*.072f,.1217f).setColor(b);
            v.addVertex(p,ax*.072f,ay*.072f,.1217f).setColor(a);
        }
        var mark = p.copy();
        if (!gold) {
            for (int i=0; i<60; i++) {
                if (i%5!=0 && (!detail || i>15)) continue;
                mark.set(p);
                mark.pose().rotateZ(angle(i,60));
                box(mark,v,0,.077f,.122f,.0018f,i%5==0?.0064f:.003f,.0006f,metal);
            }
            disc(p,v,0,.077f,.123f,.0036f,0xffa4fff3);
        } else {
            // Five applied gold points on the dial, with a curved base.
            for (int i=-2; i<=2; i++) {
                mark.set(p);
                mark.pose().translate(i*.0036f,.027f,.122f).rotateZ(-i*.19f);
                box(mark,v,0,.005f,0,.002f,.011f,.0005f,metal);
                disc(mark,v,0,.011f,.0005f,.0016f,metal);
            }
            box(p,v,0,.027f,.122f,.016f,.0022f,.0005f,metal);
        }
        box(p,v,.048f,0,.122f,.023f,.019f,.0006f,metal);
        box(p,v,.048f,0,.1226f,.020f,.016f,.0005f,0xfffffbeb);
        mark.set(p);
        mark.pose().translate(.048f,.028f,.0013f);
        digit(mark,v,day/10,-.0046f,0xff101721);
        digit(mark,v,day%10,.0046f,0xff101721);
    }

    private static void wrist(PoseStack.Pose p,VertexConsumer v,int style,LocalTime now,int day,boolean inspect,float width) {
        String material = strapChoice();
        int band = bandColor(style,material);
        if (style==APPLE && material.equals("По модели")) material="Каучук";
        int trim=style==DATEJUST ? GOLD : style==SUB ? 0xff5ce4ff : style==4?0xff7be5ff:style==2?0xff97ffc9:0xffff8762;
        int rim=metal(style);
        bracelet(p,v,band,width,material);
        var face = p.copy();
        var options = dev.workutadlc.module.ModuleManager.getInstance().getInspect();
        float size = options == null ? 1f : options.caseScale();
        face.pose().scale(size,style==APPLE ? size*1.12f : size,1);
        caseAndDial(face,v,style,rim);
        if (style == APPLE) {
            digital(face,v,now,inspect);
            return;
        }
        boolean classic = style==DATEJUST || style==SUB;
        if (classic) {
            bezel(face,v,style,day,inspect);
        } else if (inspect) {
            box(face,v,0,-.028f,.1214f,.048f,.018f,.0005f,0xff0a101d);
            digit(face,v,now.getHour()/10,-.016f,trim);
            digit(face,v,now.getHour()%10,-.0065f,trim);
            digit(face,v,now.getMinute()/10,.0065f,trim);
            digit(face,v,now.getMinute()%10,.016f,trim);
            for (int side=-1;side<=1;side+=2)
                box(face,v,0,-.028f+.0026f*side,.122f,.0016f,.0016f,.0006f,rim);
            // Applied chevron emblem below twelve o'clock.
            for (int i=0;i<4;i++) {
                var stroke = face.copy();
                stroke.pose().translate((i-1.5f)*.005f,.031f,.122f).rotateZ(i%2==0?.59f:-.59f);
                box(stroke,v,0,0,0,.0019f,.010f,.0009f,rim);
            }
        }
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
            if (i<12) {
                if (classic && i==3) continue; // date aperture
                if (style==SUB && i%3!=0) {
                    disc(hand,v,0,.054f,.123f,.0061f,rim);
                    disc(hand,v,0,.054f,.1236f,.0047f,0xffa6f9ed);
                    continue;
                }
                float len=i%3==0?.012f:.007f;
                box(hand,v,0,.057f,.123f,.004f,len,.002f,rim);
                if (inspect) box(hand,v,0,.057f,.1242f,.0023f,len*.73f,.0006f,0xffcefff1);
            }
            else {
                float len=i==12?.035f:i==13?.052f:.061f;
                box(hand,v,0,len*.43f,.125f+(i-12)*.002f,i==14?.002f:.005f,len,.001f,
                        i==14?trim:style==DATEJUST ? GOLD : 0xfffaffff);
                if (style==SUB && i==12) {
                    disc(hand,v,0,.025f,.126f,.007f,rim);
                    disc(hand,v,0,.025f,.1261f,.005f,0xff76dbd4);
                }
                if (i==14) box(hand,v,0,-.009f,.129f,.002f,.014f,.001f,trim);
                else box(hand,v,0,len*.51f,.1258f+(i-12)*.002f,.002f,len*.62f,.0005f,0xff92d8d1);
            }
        }
        profile(face,v,CONTOURS[0],.005f,.129f,rim,.0038f,.131f,rim);
        profile(face,v,CONTOURS[0],.0038f,.131f,rim,0,.131f,trim);
    }

}
