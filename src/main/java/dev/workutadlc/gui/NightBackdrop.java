package dev.workutadlc.gui;

import dev.workutadlc.render.ColorUtil;
import dev.workutadlc.render.PulseDrawContext;

import java.util.Random;

/** Shared night sky. Positions stay normalized through resize and GUI scale changes. */
final class NightBackdrop {
    private record Point(float u, float v, float depth, float phase) {}
    private static final Point[] FIELD = new Point[320];
    static {
        Random random = new Random(728513);
        for (int i=0; i<FIELD.length; i++) {
            FIELD[i] = new Point(random.nextFloat(), random.nextFloat(), random.nextFloat(),
                    random.nextFloat()*6.283185f);
        }
    }

    private double time;
    private float driftX, driftY;

    void drawMenu(PulseDrawContext ctx, float mx, float my, float dt) {
        draw(ctx,mx,my,dt,1,false,true);
    }

    void draw(PulseDrawContext ctx, float mx, float my, float dt, float alpha, boolean overlay) {
        draw(ctx,mx,my,dt,alpha,overlay,false);
    }

    private void draw(PulseDrawContext ctx, float mx, float my, float dt, float alpha, boolean overlay, boolean title) {
        float w=ctx.getLogicalWidth(), h=ctx.getLogicalHeight();
        if (w<=0 || h<=0) return;
        time += Math.clamp(dt, 0f, .08f);
        float follow = 1 - (float)Math.exp(-3.6 * dt);
        if (mx>=0 && my>=0 && mx<=w && my<=h) {
            driftX += ((.5f-mx/w)*22-driftX)*follow;
            driftY += ((.5f-my/h)*16-driftY)*follow;
        }
        if (title) MenuPanorama.sky(ctx,w,h,time,driftX,driftY);
        else {
            ctx.fillRoundedRectGradientV(0,0,w,h,0,
                    ColorUtil.scaleAlpha(0xff0d0e11,alpha*(overlay?.69f:1)),
                    ColorUtil.scaleAlpha(0xff020203,alpha*(overlay?.84f:1)));
        }

        ctx.beginMeshBatch();
        if (!title) {
            ribbon(ctx,w,h,0,alpha);
            ribbon(ctx,w,h,1,alpha);
        }
        // A short streak with a transparent tail, once per cycle.
        float t=(float)(time%9)-3;
        if(t>=0 && t<1) {
            float x=w*(.87f-.28f*t), y=h*(.04f+.28f*t);
            int c=ColorUtil.scaleAlpha(0xbbeef6ff,alpha*(float)Math.sin(t*Math.PI));
            ctx.fillQuad(x,y,c,x+.6f,y+.9f,c,x+w*.09f,y-h*.09f+1,0x00ffffff,x+w*.09f,y-h*.09f,0x00ffffff);
        }
        ctx.endMeshBatch();

        int count=Math.clamp((int)(w*h/2700),96,FIELD.length);
        ctx.beginGlowBatch();
        ctx.drawGlowOrb(w*.52f+driftX,h*.31f+driftY,w*.55f,ColorUtil.scaleAlpha(0x18c8d3e2,alpha),2.7f);
        for(int i=0;i<count/2;i++) {
            Point p=FIELD[i];
            float x=p.u*w+driftX*p.depth, y=p.v*h+driftY*p.depth;
            float blink=.6f+.4f*(float)Math.sin(time*(.8+p.depth)+p.phase);
            int color=ColorUtil.scaleAlpha(0xfff1f6ff,alpha*blink*(.4f+.55f*p.depth));
            if(i%14==0) {
                ctx.drawGlowStar(x,y,3+5*blink,color,1.3f);
                ctx.drawGlowOrb(x,y,10,ColorUtil.scaleAlpha(color,.13f),2);
            } else ctx.drawGlowOrb(x,y,.9f+1.35f*p.depth,color,1.4f);
        }
        ctx.endGlowBatch();

        if (title) MenuPanorama.valley(ctx,w,h,driftX,driftY);
        int snow = dev.workutadlc.theme.M3ThemeManager.getInstance().snow();
        if (snow <= 0) return;
        int flakes = Math.min(FIELD.length, Math.max(1, count * snow / 94));
        float opacity = alpha * Math.min(1, snow / 30f) * (overlay ? .81f : 1f);
        // The soft focus layer sits behind the foreground crystals.
        ctx.beginGlowBatch();
        for (int i = 3; i < flakes; i += 7) {
            Point p = FIELD[i];
            float d = .66f + .34f*p.depth;
            ctx.drawGlowOrb(snowX(p,w,d),snowY(p,h,d),2 + 5*p.depth,
                    ColorUtil.scaleAlpha(0xffdeeeff,opacity*(.17f+.25f*p.depth)),1.9f);
        }
        ctx.endGlowBatch();
        ctx.beginSdfBatch();
        for (int i = 0; i < flakes; i++) {
            if (i % 7 == 3 || i % 6 == 0) continue;
            Point p = FIELD[i];
            float d = p.depth*p.depth;
            float x = snowX(p, w, d);
            float y = snowY(p, h, d);
            ctx.fillCircle(x, y, .55f + d*1.20f, ColorUtil.scaleAlpha(0xfff6f9ff, opacity*(.25f+.54f*d)));
        }
        ctx.endSdfBatch();
        ctx.beginMeshBatch();
        for (int i = 0; i < flakes; i += 6) {
            Point p = FIELD[i];
            float d = .36f + .64f*p.depth;
            Frost.crystal(ctx, snowX(p,w,d), snowY(p,h,d), 3.8f + 4.2f*p.depth,
                    time * (.23 + .28*p.depth) + p.phase, ColorUtil.scaleAlpha(0xffe6f3ff,opacity*(.34f+.53f*d)));
        }
        ctx.endMeshBatch();
    }

    private float snowX(Point p, float w, float d) {
        return p.u * (w+48) - 24 + driftX*d + (float)Math.sin(time*(.32+d*.31)+p.phase)*(7+d*18)
                + (float)Math.sin(time*.49+p.v*3)*d*10 + (float)Math.sin(time*.27)*d*16;
    }

    private float snowY(Point p, float h, float d) {
        return (float)((p.v*(h+48)+time*(13+34*d))%(h+48))-24+driftY*d;
    }

    private void ribbon(PulseDrawContext ctx,float w,float h,int layer,float alpha) {
        float prevX=0, prevY=0;
        int previous=0;
        float spread=h*(layer==0?.24f:.17f);
        for(int i=0;i<=64;i++) {
            float u=i/64f, x=u*w;
            float y=h*((layer==0?.26f:.73f)+.14f*(float)Math.cos(u*4.4+time*.12+layer*2.5)
                    +.04f*(float)Math.sin(u*6-time*.24))+driftY;
            float shimmer=.58f+.4f*(float)Math.cos(u*7-time*.25+layer);
            int c=ColorUtil.scaleAlpha(0x29ced6df,shimmer*alpha);
            int clear=0x00ced6df;
            if(i>0) {
                ctx.fillQuad(prevX,prevY-spread,clear,x,y-spread,clear,x,y,c,prevX,prevY,previous);
                ctx.fillQuad(prevX,prevY,previous,x,y,c,x,y+spread*.12f,clear,prevX,prevY+spread*.12f,clear);
            }
            prevX=x;
            prevY=y;
            previous=c;
        }
    }
}

