package dev.workutadlc.gui;

import dev.workutadlc.render.ColorUtil;
import dev.workutadlc.render.GlowBatchRenderState;
import dev.workutadlc.render.PulseDrawContext;

import java.util.Random;

/** Title-screen scenery. Ridges and trees are seeded once and move together under the snow. */
final class MenuPanorama {
    private static final int STEPS = 256;
    private static final float[][] RIDGES = {
            ridge(19, .48f,.56f,.44f,.60f,.53f,.68f,.63f,.73f,.70f,.66f,.61f,.64f,.52f,.57f,.40f,.54f,.48f),
            ridge(63, .57f,.63f,.60f,.72f,.67f,.75f,.81f,.82f,.83f,.80f,.76f,.70f,.75f,.64f,.68f,.59f,.54f),
            ridge(97, .68f,.74f,.79f,.76f,.82f,.86f,.87f,.91f,.92f,.89f,.88f,.84f,.85f,.79f,.73f,.74f,.65f)
    };
    private static final int[] TOP = {0xff24304a,0xff121b30,0xff080e19};
    private static final int[] BASE = {0xff52678a,0xff283a54,0xff030509};
    private static final float[] TREES = new float[STEPS];
    private static final int[] SNOW_LIGHT = new int[STEPS+1];
    static {
        var random = new Random(559);
        for (int i=0;i<STEPS;i++) TREES[i]=.018f+.088f*random.nextFloat()*random.nextFloat();
        // Adjacent strips share their edge colours. Smooth the light over four samples.
        for(int i=0;i<=STEPS;i++) {
            float slope=RIDGES[0][Math.max(0,i-2)]-RIDGES[0][Math.min(STEPS,i+2)];
            SNOW_LIGHT[i]=ColorUtil.scaleAlpha(0xff83a5d9,Math.clamp(.19f+4f*slope,.045f,.46f));
        }
    }

    private static float[] ridge(int seed,float... anchors) {
        float[] points=new float[STEPS+1];
        var random=new Random(seed);
        int stride=STEPS/(anchors.length-1);
        for(int i=0;i<anchors.length;i++) points[i*stride]=anchors[i];
        for(int gap=stride; gap>1; gap/=2) {
            for(int i=0;i<STEPS;i+=gap) {
                points[i+gap/2]=(points[i]+points[i+gap])*.5f+(random.nextFloat()-.5f)*gap*.0047f;
            }
        }
        return points;
    }

    static void sky(PulseDrawContext c,float w,float h,double time,float dx,float dy) {
        c.fillRoundedRectGradientV(0,0,w,h,0,0xff03050d,0xff152847);
        c.beginGlowBatch();
        c.drawGlowSprite(w*.13f+dx,h*.49f+dy,w*.55f,h*.58f,0x854485ac,GlowBatchRenderState.MODE_ORB,2.1f);
        c.drawGlowSprite(w*.84f+dx,h*.41f+dy,w*.59f,h*.57f,0x866154a6,GlowBatchRenderState.MODE_ORB,2.2f);
        c.endGlowBatch();
        c.beginMeshBatch();
        for (int layer=0;layer<2;layer++) {
            float px=0, py=0, ceiling=0;
            int prev=0;
            for(int i=0;i<=160;i++) {
                float u=i/160f, x=u*w;
                double phase=u*7.5+time*.09+layer*2.7;
                float arc=(float)Math.cos(phase)*.105f+(float)Math.sin(u*14-time*.15)*.042f;
                float y=h*(.257f+.102f*layer+arc)+dy*.42f;
                float pulse=.5f+.5f*(float)Math.sin(phase*2+time*.31);
                float top=y-h*(.16f+.15f*pulse+.035f*(float)Math.cos(i*1.72+time*.48));
                int tint=ColorUtil.lerp(0xff4cead9,0xff9f84ff,u*.83f+.17f*pulse);
                float strength=(.12f+.19f*pulse)*(1-layer*.48f)*(.86f+.14f*(float)Math.sin(i*2.35+time*.38));
                int col=ColorUtil.scaleAlpha(tint,strength);
                if (i>0) {
                    c.fillQuad(px,ceiling,prev&0xffffff,x,top,tint&0xffffff,x,y,col,px,py,prev);
                    c.fillQuad(px,py,prev,x,y,col,x,y+h*.06f,tint&0xffffff,px,py+h*.06f,prev&0xffffff);
                }
                px=x; py=y; ceiling=top; prev=col;
            }
        }
        c.endMeshBatch();
    }

    static void valley(PulseDrawContext c,float w,float h,float dx,float dy) {
        c.beginMeshBatch();
        float step=(w+28)/STEPS;
        for(int layer=0;layer<RIDGES.length;layer++) {
            float depth=.2f+layer*.38f;
            float left=-14+depth*dx;
            float[] points=RIDGES[layer];
            int top=TOP[layer],base=BASE[layer];
            for(int i=0;i<STEPS;i++) {
                float x=left+i*step, y=points[i]*h+depth*dy, next=points[i+1]*h+depth*dy;
                c.fillQuad(x,y,top,x+step,next,top,x+step,h,base,x,h,base);
                if(layer==0) {
                    c.fillQuad(x,y,SNOW_LIGHT[i],x+step,next,SNOW_LIGHT[i+1],
                            x+step,next+h*.055f,0x0083a5d9,x,y+h*.055f,0x0083a5d9);
                } else if(layer==2 || i%2==0) {
                    float height=TREES[i]*Math.min(h,w*.7f)*depth;
                    float root=y+2;
                    for(int j=0;j<3;j++) {
                        float r=height*(.093f+.04f*j), peak=root-height+j*.24f*height;
                        c.fillTriangle(x,peak,top,x+r,peak+.55f*height,top,x-r,peak+.55f*height,top);
                    }
                }
            }
        }
        c.endMeshBatch();
    }
}
