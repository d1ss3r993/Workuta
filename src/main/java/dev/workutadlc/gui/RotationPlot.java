package dev.workutadlc.gui;

import dev.workutadlc.module.impl.killaura.Rotation;
import dev.workutadlc.module.impl.killaura.RotationPreview;
import dev.workutadlc.render.ColorUtil;
import dev.workutadlc.render.PulseDrawContext;
import dev.workutadlc.theme.M3ColorScheme;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import static dev.workutadlc.gui.PulseLocalization.ui;
import static dev.workutadlc.render.ColorUtil.scaleAlpha;

/** Angular projection for the editor. Coordinates are local to the plot, independent of GUI scale. */
final class RotationPlot {
    private static final float WIDTH = 120, HEIGHT = 88, PITCH = 12;
    private RotationPlot() {}

    static void drag(RotationPreview preview, float u, float v) {
        double x = 2.85*Math.tan(Math.toRadians((Math.clamp(u,0,1)-.5)*WIDTH));
        double elevation = Math.toRadians((Math.clamp(v,0,1)-.5)*HEIGHT+PITCH);
        double y = RotationPreview.EYE.y - .9 - Math.hypot(x,2.85)*Math.tan(elevation);
        preview.drag(x,y);
    }

    private static int seriesColor(M3ColorScheme s, int index) {
        int color = switch (index) {
            case 0 -> 0xffa678ff;
            case 1 -> 0xff22cfce;
            default -> 0xffffae46;
        };
        return ColorUtil.lerp(color,s.onSurface(),.20f);
    }

    static void card(PulseDrawContext ctx, M3ColorScheme s, RotationPreview run, int index,
                     String name, String detail, boolean selected, float hover,
                     float x, float y, float w, float h, float a) {
        int tone = seriesColor(s,index);
        int ink = scaleAlpha(s.onSurface(),a), muted = scaleAlpha(s.onSurfaceVariant(),a);
        int series = scaleAlpha(tone,a);
        ctx.fillRoundedRect(x,y,w,h,8,scaleAlpha(tone,a*((selected?.135f:.04f)+.065f*hover)));
        ctx.strokeRoundedRect(x,y,w,h,8,.85f,scaleAlpha(tone,a*(selected?.84f:.24f+.2f*hover)));
        ctx.fillCircle(x+14,y+17,3.6f,series);
        MenuFrame.label(ctx,name,x+24,y+17,10.5f,ink);
        MenuFrame.label(ctx,detail,x+83,y+17,8.7f,muted);
        String rate=run.coverage()<0 ? "—" : run.coverage()+"%";
        MenuFrame.label(ctx,rate,x+w-12-ctx.measureText(rate,12),y+17,12,series);
        var stats=run.stats();
        MenuFrame.label(ctx,"Yaw "+tenths(stats.yawPerTick())+"°",x+12,y+40,8.4f,muted);
        MenuFrame.label(ctx,"Pitch "+tenths(stats.pitchPerTick())+"°",x+88,y+40,8.4f,muted);
        MenuFrame.label(ctx,ui("Попадания ","Hits ")+stats.hits(),x+171,y+40,8.4f,ink);
        MenuFrame.label(ctx,ui("Промахи ","Misses ")+stats.misses(),x+267,y+40,8.4f,muted);
        float dx=(w-24)/RotationPreview.HISTORY;
        float base=y+h-13;
        ctx.beginMeshBatch();
        for (int i=0; i<RotationPreview.HISTORY; i++) {
            float px=x+w-12-dx*(i+.5f);
            int state=i<run.count() ? run.contactAt(i) : -1;
            int event=i<run.count() ? run.swing(i) : 0;
            float bar=state>0 ? 13 : state==0 ? 7 : 2;
            int color=state>0 ? series : scaleAlpha(muted,state==0?.56f:.28f);
            ctx.drawLine(px,base,px,base-bar,dx*.65f,color);
            if (event!=0) ctx.drawLine(px,base-17,px,base-21,dx*.68f,
                    scaleAlpha(event<0 ? 0xffff808c : 0xff55dcb0,a));
        }
        ctx.endMeshBatch();
    }

    private static void ghost(PulseDrawContext ctx, RotationPreview trace, int color,
                              float cx, float cy, float sx, float sy) {
        float gx=cx-sx*trace.current().yaw(), gy=cy+sy*(trace.current().pitch()-PITCH);
        ctx.beginMeshBatch();
        for (int i=Math.min(16,trace.count()-1);i>0;i-=2) {
            var p=trace.angle(i);
            var q=trace.angle(i-1);
            ctx.drawLine(cx-sx*p.yaw(),cy+sy*(p.pitch()-PITCH),cx-sx*q.yaw(),cy+sy*(q.pitch()-PITCH),
                    1.15f,scaleAlpha(color,.82f-i*.04f));
        }
        ctx.drawLine(gx-5,gy,gx+5,gy,1.1f,color);
        ctx.drawLine(gx,gy-5,gx,gy+5,1.1f,color);
        ctx.endMeshBatch();
    }

    static void draw(PulseDrawContext ctx, M3ColorScheme s, RotationPreview preview,
                     RotationPreview.Comparison group, int selected, boolean overlay,
                     float x, float y, float w, float h, float a) {
        int ink = scaleAlpha(s.onSurface(),a);
        int muted = scaleAlpha(s.onSurfaceVariant(),a);
        int accent = scaleAlpha(group==null ? s.primary() : seriesColor(s,selected),a);
        int highlight = scaleAlpha(s.tertiary(),a);
        int grid = scaleAlpha(s.outlineVariant(),a*.42f);
        int contact = preview.contact() ? ColorUtil.lerp(s.primary(),0xff45e8b5,.72f) : s.onSurfaceVariant();
        float cx=x+w*.5f, cy=y+h*.5f, sx=w/WIDTH, sy=h/HEIGHT;
        ctx.fillRoundedRectGradientV(x,y,w,h,9,scaleAlpha(s.primaryContainer(),.26f*a),
                scaleAlpha(s.surfaceContainerLowest(),.77f*a));
        ctx.strokeRoundedRect(x,y,w,h,9,.7f,grid);
        ctx.pushScissor(x+2,y+2,w-4,h-4);
        ctx.beginMeshBatch();
        for (int i=1;i<8;i++) {
            float gx=x+w*i/8f;
            ctx.drawLine(gx,y+6,gx,y+h-6,i==4?.8f:.45f,grid);
        }
        for (int i=1;i<6;i++) {
            float gy=y+h*i/6f;
            ctx.drawLine(x+6,gy,x+w-6,gy,i==3?.8f:.45f,grid);
        }
        ctx.endMeshBatch();

        var box = preview.box();
        Vec3 center = box.getCenter();
        float bx = cx-Rotation.between(RotationPreview.EYE,center).yaw()*sx;
        double distance = Math.hypot(center.x,center.z);
        float bw = 2*sx*(float)Math.toDegrees(Math.atan2(.3,distance));
        float top = cy + sy*((float)Math.toDegrees(Math.atan2(RotationPreview.EYE.y-box.maxY,distance))-PITCH);
        float base = cy + sy*((float)Math.toDegrees(Math.atan2(RotationPreview.EYE.y-box.minY,distance))-PITCH);
        float height = base-top;
        ctx.fillRoundedRect(bx-bw*.5f,top,bw,height,4,scaleAlpha(contact,.10f*a));
        ctx.strokeRoundedRect(bx-bw*.5f,top,bw,height,4,.9f,scaleAlpha(contact,.6f*a));
        int figure = scaleAlpha(contact,.28f*a);
        float head = Math.min(bw*.5f,height*.21f);
        ctx.fillRoundedRect(bx-head*.5f,top+height*.04f,head,head,2,figure);
        ctx.fillRoundedRect(bx-bw*.35f,top+.29f*height,bw*.70f,.32f*height,2,figure);
        for (int sign=-1; sign<=1; sign+=2) {
            ctx.fillRoundedRect(bx+bw*sign*.17f-bw*.13f,top+.65f*height,bw*.26f,.30f*height,1.5f,figure);
        }

        if (group!=null) {
            if (overlay) for (int i=0;i<3;i++) {
                if (i!=selected) ghost(ctx,group.trace(i),scaleAlpha(seriesColor(s,i),a),cx,cy,sx,sy);
            }
        } else if (preview.baseline()!=null) {
            int ghost = scaleAlpha(ColorUtil.lerp(s.onSurface(),0xffecab44,.83f),a);
            ghost(ctx,preview.baseline(),ghost,cx,cy,sx,sy);
            String name = PulseLocalization.optionLabel(preview.baselineName());
            MenuFrame.label(ctx,ui("Эталон · ","Reference · ")+name,x+10,y+h-11,8.5f,ghost);
        }
        float tx=cx-sx*preview.desired().yaw(), ty=cy+sy*(preview.desired().pitch()-PITCH);
        float ax=cx-sx*preview.current().yaw(), ay=cy+sy*(preview.current().pitch()-PITCH);
        int count = Math.min(17,preview.count());
        ctx.beginMeshBatch();
        for (int i=count-1;i>0;i--) {
            var prev=preview.angle(i);
            var next=preview.angle(i-1);
            float fade = 1-i/(float)count;
            ctx.drawLine(cx-sx*prev.yaw(),cy+sy*(prev.pitch()-PITCH),
                    cx-sx*next.yaw(),cy+sy*(next.pitch()-PITCH),.75f+fade,scaleAlpha(accent,.66f*fade));
        }
        ctx.drawLine(tx,ty,ax,ay,.85f,scaleAlpha(highlight,.60f));
        ctx.endMeshBatch();
        ctx.fillCircle(tx,ty,2.6f,highlight);
        ctx.strokeCircle(tx,ty,5,.8f,scaleAlpha(highlight,.72f));
        if (preview.pulse()) ctx.strokeCircle(ax,ay,11,1,scaleAlpha(preview.lastMiss()?0xffff808c:contact,.85f*a));
        ctx.strokeCircle(ax,ay,6,1.3f,accent);
        ctx.fillCircle(ax,ay,1.5f,ink);
        ctx.fillCircle(x+12,y+12,2.4f,scaleAlpha(contact,a));
        MenuFrame.label(ctx,preview.contact()?ui("В цели","Contact"):ui("Вне цели","Off target"),x+19,y+12,8.5f,muted);
        String distanceText = Math.round(distance*10)/10f+" m";
        MenuFrame.label(ctx,distanceText,x+w-9-ctx.measureText(distanceText,8.5f),y+12,8.5f,muted);
        ctx.popScissor();
    }

    static void chart(PulseDrawContext ctx, M3ColorScheme s, RotationPreview preview,
                      float x, float y, float w, float h, float a) {
        int yaw = scaleAlpha(s.primary(),a);
        int pitch = scaleAlpha(s.tertiary(),a);
        int ink = scaleAlpha(s.onSurface(),a);
        int muted = scaleAlpha(s.onSurfaceVariant(),a);
        float dx = Mth.wrapDegrees(preview.desired().yaw()-preview.current().yaw());
        float dy = preview.desired().pitch()-preview.current().pitch();
        MenuFrame.label(ctx,ui("Отклонение","Angle error"),x,y+9,9.5f,ink);
        ctx.fillCircle(x+w-142,y+9,2.4f,yaw);
        MenuFrame.label(ctx,"Yaw "+tenths(dx)+"°",x+w-135,y+9,8.5f,muted);
        ctx.fillCircle(x+w-71,y+9,2.4f,pitch);
        MenuFrame.label(ctx,"Pitch "+tenths(dy)+"°",x+w-64,y+9,8.5f,muted);
        float top=y+22, plotH=h-38, cy=top+plotH/2, step=w/(RotationPreview.HISTORY-1);
        ctx.fillRoundedRect(x,top,w,plotH,7,scaleAlpha(s.surfaceContainerLowest(),a*.52f));
        ctx.pushScissor(x+1,top+1,w-2,plotH-2);
        ctx.beginMeshBatch();
        for (int j=1; j<4; j++) {
            float gy = top+j*plotH*.25f;
            ctx.drawLine(x+4,gy,x+w-4,gy,.7f,scaleAlpha(muted,j==2?.35f:.10f));
        }
        float lastX=0, lastYaw=0, lastPitch=0;
        for (int i=preview.count()-1;i>=0;i--) {
            float px=x+w-step*i;
            int swing=preview.swing(i);
            if (swing!=0) ctx.drawLine(px-1,top+3,px-1,top+9,1.7f,
                    scaleAlpha(swing<0?0xffff808c:0xff55dcb0,a));
            var target = preview.target(i);
            var actual = preview.angle(i);
            float yy=cy-Mth.clamp(Mth.wrapDegrees(target.yaw()-actual.yaw()),-45,45)*plotH/94;
            float py=cy-Mth.clamp(target.pitch()-actual.pitch(),-45,45)*plotH/94;
            if (i+1 < preview.count()) {
                ctx.drawLine(lastX,lastYaw,px,yy,1.15f,yaw);
                ctx.drawLine(lastX,lastPitch,px,py,1.1f,pitch);
            }
            lastX=px;
            lastYaw=yy;
            lastPitch=py;
        }
        ctx.endMeshBatch();
        ctx.popScissor();
        String duration = ui("Окно 3,2 с","3.2 s window");
        MenuFrame.label(ctx,duration,x,y+h-5,8f,muted);
        ctx.fillCircle(x+92,y+h-5,2.1f,scaleAlpha(0xff55dcb0,a));
        MenuFrame.label(ctx,ui("Удар","Swing"),x+98,y+h-5,8f,muted);
        ctx.fillCircle(x+144,y+h-5,2.1f,scaleAlpha(0xffff808c,a));
        MenuFrame.label(ctx,ui("Промах","Miss"),x+150,y+h-5,8f,muted);
        String stamp = ui("Тик ","Tick ")+preview.tick();
        MenuFrame.label(ctx,stamp,x+w-ctx.measureText(stamp,8),y+h-5,8f,muted);
    }

    private static float tenths(float value) {
        return Math.round(value*10)/10f;
    }
}
