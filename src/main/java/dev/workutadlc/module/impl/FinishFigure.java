package dev.workutadlc.module.impl;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.workutadlc.render.ColorUtil;
import net.minecraft.client.renderer.texture.OverlayTexture;

/** Snapshot of the defeated avatar. Animated independently of the live entity and its death pose. */
final class FinishFigure {
    private FinishFigure() {}
    static float spread(String mode,float t) {
        return switch(mode) {
            case "Ice Statue" -> .72f*FinishMeshes.ease(t/.27f);
            case "Ascension" -> .52f*FinishMeshes.ease((t-.18f)/.32f);
            default -> .84f*FinishMeshes.ease(t/.42f);
        };
    }
    static void render(PoseStack.Pose pose,VertexConsumer v,float x,float y,float z,float t,String mode,boolean slim) {
        if(t<0 || t>=1) return;
        boolean ice="Ice Statue".equals(mode),seal="Infernal Seal".equals(mode);
        float disappear=ice?.68f:seal?.71f:.84f;
        float fade=1-FinishMeshes.ease((t-disappear)/.14f);
        if(fade<=0)return;
        var root=pose.copy();
        root.pose().translate(x,y,z).rotateY((float)Math.atan2(-x,-z));
        int color=ColorUtil.scaleAlpha(ice?ColorUtil.lerp(0xffffffff,0xff85cffa,FinishMeshes.ease(t/.3f)):0xffffffff,fade);
        var p=root.copy();
        p.pose().translate(0,1.5f,0).rotateX(-.14f*FinishMeshes.ease(t/.4f)).translate(0,.25f,0);
        part(p,v,8,8,8,0,0,32,0,color);
        p.set(root); p.pose().translate(0,1.125f,0);
        part(p,v,8,12,4,16,16,16,32,color);
        for(int side=-1;side<=1;side+=2) {
            boolean right=side<0;
            int width=slim?3:4;
            p.set(root);
            p.pose().translate(side*(.25f+width/32f),1.39f,0)
                    .rotateZ(side*spread(mode,t)).rotateX(ice?side*.36f:0).translate(0,-.265f,0);
            part(p,v,width,12,4,right?40:32,right?16:48,right?40:48,right?32:48,color);
            p.set(root);
            p.pose().translate(side*.125f,.75f,0).rotateX(side*.092f).translate(0,-.375f,0);
            part(p,v,4,12,4,right?0:16,right?16:48,0,right?32:48,color);
        }
    }

    // UVs in skin pixels. Both layers share joint pivots and support 3/4-pixel arms.
    private static void part(PoseStack.Pose p,VertexConsumer v,int w,int h,int d,int u,int t,int u2,int t2,int color) {
        for(int layer=0;layer<=1;layer++) {
            if(layer==1){ u=u2; t=t2; }
            float extra=layer*(w==8 && h==8?.029f:.014f);
            float x=w/32f+extra, y=h/32f+extra,z=d/32f+extra;
            quad(p,v,color,u+d,t+d,w,h,-x,y,z,2*x,0,0,0,-2*y,0);
            quad(p,v,color,u+2*d+w,t+d,w,h,x,y,-z,-2*x,0,0,0,-2*y,0);
            quad(p,v,color,u,t+d,d,h,-x,y,-z,0,0,2*z,0,-2*y,0);
            quad(p,v,color,u+d+w,t+d,d,h,x,y,z,0,0,-2*z,0,-2*y,0);
            quad(p,v,color,u+d,t,w,d,-x,y,-z,2*x,0,0,0,0,2*z);
            quad(p,v,color,u+d+w,t,w,d,-x,-y,z,2*x,0,0,0,0,-2*z);
        }
    }

    private static void quad(PoseStack.Pose p,VertexConsumer v,int color,int u,int t,int w,int h,
            float x,float y,float z,float ax,float ay,float az,float bx,float by,float bz) {
        float nx=Math.signum(by*az-bz*ay),ny=Math.signum(bz*ax-bx*az),nz=Math.signum(bx*ay-by*ax);
        for(int i=0;i<4;i++) {
            int a=i>=2?1:0,b=i==1||i==2?1:0;
            v.addVertex(p,x+a*ax+b*bx,y+a*ay+b*by,z+a*az+b*bz).setColor(color)
                    .setUv((u+w*a)/64f,(t+h*b)/64f).setOverlay(OverlayTexture.NO_OVERLAY)
                    .setLight(0xf000f0).setNormal(p,nx,ny,nz);
        }
    }
}
