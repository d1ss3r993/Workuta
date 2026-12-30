package dev.workutadlc.gui;

import dev.workutadlc.render.ColorUtil;
import dev.workutadlc.render.PulseDrawContext;
import dev.workutadlc.theme.M3ThemeManager;

/** Snow rests on the top edge, leaving labels, icons and hit boxes untouched. */
public final class Frost {
    private Frost() {}
    public static void edge(PulseDrawContext ctx,float x,float y,float w,float radius,float alpha) {
        edge(ctx, x, y, w, radius, alpha, Math.round(radius * 17));
    }

    private static float random(int key) {
        key = (key ^ (key >>> 16)) * 0x7feb352d;
        key = (key ^ (key >>> 15)) * 0x846ca68b;
        return (key >>> 8) * 0x1.0p-24f;
    }

    private static float noise(float t, int seed) {
        int i = (int)t;
        float f = t - i;
        float left = random(seed + i);
        return left + (random(seed + i + 1) - left) * f * f * (3 - 2 * f);
    }

    // Sample in local units, so dragging a widget or changing its text never reshuffles the snow.
    static float depth(float u, float span, float density, int seed) {
        if (density <= 0 || u <= 0 || u >= span) return 0;
        float taper = Math.min(1, Math.min(u, span - u) / 4f);
        float bank = noise(u / 16, seed) * .55f + noise(u / 6, seed + 307) * .34f
                + noise(u / 2.4f, seed + 1277) * .11f;
        float coverage = Math.max(0, bank - .69f + .6f * density);
        return (float)Math.sqrt(coverage) * (.55f + 6.25f * bank) * density * taper * (2 - taper);
    }

    public static void edge(PulseDrawContext ctx, float x, float y, float w, float radius, float alpha, int pattern) {
        float density = M3ThemeManager.getInstance().snow() * .01f;
        // Follow the shoulders of the rounded card rather than stopping at the straight section.
        float shoulder = Math.min(7, radius * .62f);
        float span = w - 2 * (radius - shoulder);
        if (density <= 0 || alpha <= .01f || w < 16 || span < 8) return;
        // Leave room for the adjacent key or HUD row in compact layouts.
        float depthScale = w <= 60 && radius <= 5 ? .52f : radius <= 4.5f ? .65f : 1f;
        int seed = pattern * 239 + 37;
        float start = x + radius - shoulder;
        float a = alpha * Math.min(1, density * 3);
        int white = ColorUtil.scaleAlpha(0xfffcfeff, a);
        int ice = ColorUtil.scaleAlpha(0xffbad5f5, .95f * a);
        int shade = ColorUtil.scaleAlpha(0xff446692, .58f * a);
        int clear = 0x00e1efff;
        float previous = 0, bottom = y, left = start, top = y;
        int steps = Math.min(600, (int)Math.ceil(span));
        ctx.beginMeshBatch();
        for (int i = 0; i <= steps; i++) {
            float u = span * i / steps;
            float right = start + u;
            float h = depth(u, span, density, seed) * depthScale;
            float dx = Math.max(0, shoulder - Math.min(u,span-u));
            float edge = y + radius - (float)Math.sqrt(Math.max(0, radius*radius-dx*dx));
            float lip = edge + Math.min(h, 1) * (.36f + 1.24f * noise(u / 4, seed + 701));
            float summit = edge - h;
            if (i > 0 && (previous > 0 || h > 0)) {
                ctx.fillQuad(left, top-.64f, clear, right, summit-.64f, clear,
                        right, summit, white, left, top, white);
                ctx.fillQuad(left, top, white, right, summit, white, right, lip, ice, left, bottom, ice);
                ctx.fillQuad(left, bottom, shade, right, lip, shade, right, lip+Math.min(h,1), clear,
                        left, bottom+Math.min(previous,1), clear);
            }
            previous = h;
            left = right;
            bottom = lip;
            top = summit;
        }
        // Short, translucent tips under heavy patches. Keep the centre of each widget clean.
        for (int i=0; i<Math.min(24,(int)(span/19)); i++) {
            float u = 9 + 19*i + (random(seed+i+85)-.5f)*8;
            float h = depth(u, span, density, seed) * depthScale;
            if (h < 1.9f || u < shoulder || span-u < shoulder) continue;
            float px = start + u, tip = y + Math.min(4.4f, h * (1 + random(seed+i)*.5f));
            ctx.fillTriangle(px-1.6f,y,ice,px+1.6f,y,white,px,tip,ColorUtil.scaleAlpha(ice,.77f));
        }
        double t = System.nanoTime() * 1e-9;
        // A few larger flakes settle into the bank, fading before they reach the text.
        if (span > 48 && density > .2f) {
            int crystals = Math.min(5, 1 + (int)(span / 160));
            for (int i = 0; i < crystals; i++) {
                float phase = random(seed + 481 + i);
                double timer = t * (.21 + phase * .09) + phase;
                float f = (float)(timer - Math.floor(timer));
                float u = span * (i + .18f + phase * .64f) / crystals;
                float sx = start + u + (float)Math.sin(t*1.6 + phase*12) * 7 * (1-f);
                float sy = y - depth(u, span, density, seed) - 1.5f - (1-f) * 24;
                float fade = Math.min(1, Math.min(f * 3, (1-f) * 6));
                crystal(ctx, sx, sy, 3.7f + phase * 1.7f, t * .58 + phase * 10,
                        ColorUtil.scaleAlpha(white, fade * (density - .2f)));
            }
        }
        int count = Math.clamp(Math.round(span * density / 10), 1, 38);
        for (int i = 0; i < count; i++) {
            float p = random(seed + i + 1153), layer = random(seed + i + 2281);
            double cycle = t * (.21 + .26 * layer) + p;
            float f = (float)(cycle - Math.floor(cycle));
            float u = (i + .18f + .64f * p) * span / count;
            float wind = (float)Math.sin(t * (1.1 + layer) + 32 * p) * Math.min(7, span * .1f);
            float sx = start + u + wind * (1 - f);
            float sy = y - depth(u, span, density, seed) - (1-f) * (14 + 17 * layer);
            float fade = Math.min(1, Math.min(f * 4, (1-f) * 6));
            int color = ColorUtil.scaleAlpha(white, fade * (.43f + .5f * layer));
            float r = .55f + .86f * layer;
            ctx.fillQuad(sx,sy,color,sx-r,sy,clear,sx,sy-r,clear,sx+r,sy,clear);
            ctx.fillQuad(sx,sy,color,sx+r,sy,clear,sx,sy+r,clear,sx-r,sy,clear);
        }
        ctx.endMeshBatch();
    }

    // Draw the six branches in the caller's mesh batch.
    static void crystal(PulseDrawContext ctx, float x, float y, float r, double angle, int color) {
        float dx = (float)Math.cos(angle) * r, dy = (float)Math.sin(angle) * r;
        for (int i = 0; i < 6; i++) {
            // Taper each spoke instead of blunt, overlapping square line ends.
            float nx = -.105f*dy, ny = .105f*dx;
            ctx.fillTriangle(x+nx,y+ny,color,x-nx,y-ny,color,x+dx,y+dy,color);
            float bx = x + .53f * dx, by = y + .53f * dy;
            ctx.fillTriangle(bx-.12f*dx,by-.12f*dy,color,bx+.08f*dx,by+.08f*dy,color,
                    bx+.19f*dx+.26f*dy,by+.19f*dy-.26f*dx,color);
            ctx.fillTriangle(bx-.12f*dx,by-.12f*dy,color,bx+.08f*dx,by+.08f*dy,color,
                    bx+.19f*dx-.26f*dy,by+.19f*dy+.26f*dx,color);
            float next = .5f*dx - .8660254f*dy;
            dy = .8660254f*dx + .5f*dy;
            dx = next;
        }
    }

    private static final int[] BULBS = {
            0xffffb433, 0xff27ef93, 0xff38baff, 0xffff4fa5, 0xffff483b, 0xffffce4d,
            0xff41e6bc, 0xff6ba0ff, 0xffff76be, 0xffff6042
    };

    public static void garland(PulseDrawContext ctx,float x,float y,float w,float alpha) {
        garland(ctx,x,y,w,alpha,0,0);
    }

    private static float sag(float t) {
        return 4*t*(1-t);
    }

    static void garland(PulseDrawContext ctx,float x,float y,float w,float alpha,int strand,float handleGap) {
        float a=alpha*Math.min(1,M3ThemeManager.getInstance().snow()*.03f);
        if (w<48 || a<=.01f) return;
        // A short scallop per column. Long strands leave room for the drag handle.
        int spans=w<200 ? 1 : w<400 ? 2 : 6;
        float unit=w<200 ? .79f : 1;
        float span=(w-handleGap)/spans, drop=4.2f*unit;
        int wire=ColorUtil.scaleAlpha(0xff172332,.88f*a);
        int rim=ColorUtil.scaleAlpha(0xffa3c8cc,.59f*a);
        ctx.beginMeshBatch();
        for (int i=0;i<spans;i++) {
            float left=x+i*span+(i<spans/2?0:handleGap);
            for (int j=0;j<8;j++) {
                float u=left+span*j/8,v=left+span*(j+1)/8;
                float top=y+drop*sag(j/8f),bottom=y+drop*sag((j+1)/8f);
                ctx.fillQuad(u,top-.5f,rim,v,bottom-.5f,rim,v,bottom+.55f,wire,u,top+.55f,wire);
            }
        }
        ctx.endMeshBatch();

        // Separate batches keep the glow behind the glass and avoid a draw call per lamp.
        double time=System.nanoTime()*1e-9;
        ctx.beginGlowBatch();
        for (int i=0;i<spans*4;i++) {
            int id=i+strand*7;
            float px=x+(i+.5f)*span/4+(i<spans*2?0:handleGap);
            float py=y+drop*sag(((i%4)+.5f)/4)+3.6f*unit;
            float glow=.42f+.15f*(float)Math.sin(time*2.15-id*1.7)
                    +.08f*(float)Math.cos(time*3.1+id*.53);
            int color=BULBS[id%BULBS.length];
            ctx.drawGlowOrb(px,py,10.5f*unit,ColorUtil.scaleAlpha(color,a*glow),2.8f);
        }
        ctx.endGlowBatch();
        ctx.beginMeshBatch();
        int cap=ColorUtil.scaleAlpha(0xff536376,a);
        int white=ColorUtil.scaleAlpha(0xfffffff7,a);
        for (int i=0;i<spans*4;i++) {
            float px=x+(i+.5f)*span/4+(i<spans*2?0:handleGap);
            float py=y+drop*sag(((i%4)+.5f)/4);
            int color=ColorUtil.scaleAlpha(BULBS[(i+strand*7)%BULBS.length],a);
            float r=2.45f*unit, neck=py+1.35f*unit, mid=py+3.4f*unit, tip=py+6.85f*unit;
            float tilt=unit*(random(i+strand*7+21)-.5f)*2.1f;
            ctx.fillQuad(px-unit,py,wire,px+unit,py,wire,px+unit,neck,cap,px-unit,neck,cap);
            ctx.fillQuad(px-unit,neck,color,px+unit,neck,color,px+r,mid,color,px-r,mid,color);
            ctx.fillTriangle(px-r,mid,color,px+r,mid,color,px+tilt,tip,color);
            ctx.fillTriangle(px-1.3f*unit,mid,white,px+.15f,neck+.15f,white,px+tilt,tip-.5f,color);
        }
        ctx.endMeshBatch();
    }
}
