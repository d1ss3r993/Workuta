package dev.workutadlc.gui;

import dev.workutadlc.render.ColorUtil;
import dev.workutadlc.render.PulseDrawContext;
import dev.workutadlc.theme.M3ThemeManager;

/** Snow rests on the top edge, leaving labels, icons and hit boxes untouched. */
public final class Frost {
    private Frost() {}
    public static void edge(PulseDrawContext ctx,float x,float y,float w,float radius,float alpha) {
        int amount=M3ThemeManager.getInstance().snow();
        if(amount<=0 || alpha<=.01f || w<24) return;
        float start=x+radius, span=w-2*radius;
        if(span<8) return;
        float t=(System.nanoTime()%62831853072L)*1e-9f;
        int n=Math.clamp((int)(span*amount/1400f),2,52);
        int white=ColorUtil.scaleAlpha(0xffeff6ff,alpha*.85f);
        int cool=ColorUtil.scaleAlpha(0xffacbfe2,alpha*.65f);
        ctx.fillPill(start,y-.45f,span,.85f,cool);
        for(int i=0;i<n;i++) {
            float u=(i+.5f)/n, px=start+span*u;
            float seed=((i*73+37)%101)/101f;
            float width=Math.min(span/n,4+10*seed);
            float h=.8f+1.5f*seed;
            ctx.fillRoundedRect(px-width*.5f,y-h*.72f,width,h,h*.5f,white);
            if(i%3==1) ctx.fillPill(px,y,.95f,1.45f+2.7f*seed,cool);
            if(i%2==0) {
                float f=(t*.5f+seed*3)%1;
                float sx=px+2*(float)Math.sin(2*t+i);
                ctx.fillCircle(sx,y-9*(1-f),.52f+.53f*seed,ColorUtil.scaleAlpha(white,4*f*(1-f)));
            }
        }
    }

    public static void garland(PulseDrawContext ctx,float x,float y,float w,float a) {
        if(M3ThemeManager.getInstance().snow()<=0) return;
        float t=(System.nanoTime()%62831853072L)*1e-9f;
        float last=y;
        for(int i=1;i<=60;i++) {
            float v=(float)Math.sin(Math.PI*(i%10)/10);
            float px=x+w*i/60f, py=y+v*3.4f;
            ctx.drawLine(px-w/60f,last,px,py,.55f,ColorUtil.scaleAlpha(0xffe6ecff,.52f*a));
            if(i%3==1) {
                float glow=.72f+.27f*(float)Math.cos(t*2+i);
                ctx.fillPill(px-.5f,py,1,1.9f,ColorUtil.scaleAlpha(0xffc7d7ff,a*.8f));
                ctx.fillCircle(px,py+2.5f,2.7f,ColorUtil.scaleAlpha(0xffb7cfff,.16f*a*glow));
                ctx.fillCircle(px,py+2.5f,1.05f,ColorUtil.scaleAlpha(0xffffffff,a*glow));
            }
            last=py;
        }
    }
}
