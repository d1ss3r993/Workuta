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
        if (density <= 0 || alpha <= .01f || w < 24 || span < 8) return;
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
            float h = depth(u, span, density, seed);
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
            float h = depth(u, span, density, seed);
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
