package dev.workutadlc.module.impl;

import com.mojang.blaze3d.platform.InputConstants;
import dev.workutadlc.gui.PulseLocalization;
import dev.workutadlc.media.MediaPlayerService;
import dev.workutadlc.render.ColorUtil;
import dev.workutadlc.render.ModuleIcons;
import dev.workutadlc.render.PulseDrawContext;
import dev.workutadlc.render.PulseIcon;
import dev.workutadlc.render.anim.SpringAnimation;
import dev.workutadlc.render.anim.HoverAnimations;
import dev.workutadlc.render.anim.Motion;
import dev.workutadlc.theme.M3ColorScheme;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;

/** Chat-only expansion of the fixed island. No separate draggable HUD entry. */
final class IslandJournal {
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss");
    private static final float ROW = 26;
    private final SpringAnimation reveal = new SpringAnimation(0, SpringAnimation.EFFECTS_DEFAULT);
    private final SpringAnimation scroll = new SpringAnimation(0, SpringAnimation.EFFECTS_DEFAULT);
    private final HoverAnimations hover = new HoverAnimations();
    private List<IslandEvents.Event> entries = List.of();
    private List<String> times = List.of();
    private boolean open, controls;
    private final SpringAnimation player = new SpringAnimation(0, SpringAnimation.EFFECTS_DEFAULT);

    static int buttonAt(float right, float top, float mx, float my) {
        if (my < top + 26 || my >= top + 50 || mx < right-80 || mx >= right-8) return -1;
        return (int)((mx-right+80)/24);
    }
    private float islandX, islandY, islandW, islandH, rowHeight;
    private float x, y, width, height;
    private int rows, offset;

    void anchor(float left, float top, float w, float h, float rowHeight) {
        this.rowHeight = rowHeight;
        islandX = left;
        islandY = top;
        islandW = w;
        islandH = h;
    }

    void reset() {
        open = false;
        controls = false;
        player.snapTo(0);
        scroll.snapTo(0);
        hover.beginFrame();
        width = height = 0;
        islandW = 0;
        reveal.snapTo(0);
        entries = List.of();
        times = List.of();
    }

    private boolean contains(float mx, float my) {
        return open && mx >= x && mx < x + width && my >= y && my < y + height;
    }

    boolean onIsland(float mx, float my) {
        return islandW > 0 && mx >= islandX && mx <= islandX + islandW && my >= islandY && my <= islandY + islandH;
    }

    boolean click(float mx, float my, int button, IslandEvents events) {
        if (islandW <= 0) return false;
        if (onIsland(mx, my)) {
            if (button == InputConstants.MOUSE_BUTTON_LEFT) {
                open = !open;
                if (open) {
                    // Keep rows steady under the cursor while new events arrive.
                    entries = events.history();
                    times = entries.stream().map(e -> TIME.format(Instant.ofEpochMilli(e.created())
                            .atZone(ZoneId.systemDefault()))).toList();
                    scroll.snapTo(0);
                    offset = 0;
                }
            } else if (button == InputConstants.MOUSE_BUTTON_RIGHT) {
                events.dismiss(events.second() != null && my >= islandY + rowHeight, System.currentTimeMillis());
            }
            return true;
        }
        if (contains(mx, my)) {
            int index = buttonAt(x+width,y,mx,my);
            if (controls && index >= 0 && button == InputConstants.MOUSE_BUTTON_LEFT)
                MediaPlayerService.getInstance().control(MediaPlayerService.Playback.values()[index]);
            if (button == InputConstants.MOUSE_BUTTON_LEFT && my < y + 24 && mx > x + width - 26) open = false;
            return true;
        }
        if (open) { open = false; return true; }
        return false;
    }

    boolean scroll(float mx, float my, double delta) {
        if (!contains(mx, my)) return false;
        offset = Math.clamp(offset - (int)Math.signum(delta), 0, Math.max(0, entries.size() - rows));
        return true;
    }

    void draw(PulseDrawContext ctx, M3ColorScheme scheme, float mx, float my, float dt, float alpha, boolean mediaEnabled) {
        hover.beginFrame();
        reveal.setTarget(open ? 1 : 0);
        float t = reveal.update(dt);
        if (islandW <= 0 || t < .01f || ctx.getLogicalWidth() < 72) return;
        alpha *= t;
        width = Math.min(230, ctx.getLogicalWidth() - 12);
        x = (ctx.getLogicalWidth() - width) / 2;
        y = islandY + islandH + 5 - 6 * (1 - t);
        var service = MediaPlayerService.getInstance();
        var snap = service.getSnapshot();
        boolean active = mediaEnabled && snap.active() && !snap.title().isBlank() && width >= 165;
        player.setTarget(active ? 1 : 0);
        float music = player.update(dt);
        controls = active && service.supportsPlayback() && music > .8f;
        float inset = 34 * music;
        rows = Math.clamp((int)((ctx.getLogicalHeight() - y - inset - 60) / ROW), 1, 5);
        rows = Math.min(rows, Math.max(1, entries.size()));
        height = 28 + inset + rows * ROW;
        int max = Math.max(0, entries.size() - rows);
        offset = Math.min(offset, max);
        scroll.setTarget(offset);
        float pos = Math.clamp(scroll.update(dt), 0f, (float)max);
        int accent = ColorUtil.lerp(scheme.primary(), 0xffffffff, .35f);
        int ink = ColorUtil.scaleAlpha(0xfff4f7ff,alpha);
        int muted = ColorUtil.scaleAlpha(0xffa8b3c3,alpha);
        ctx.drawElevationShadow(x,y,width,height,12,3,ColorUtil.scaleAlpha(0xff000000,.6f*alpha));
        ctx.fillRoundedRect(x,y,width,height,12,ColorUtil.scaleAlpha(0xff0c0e13,.96f*alpha));
        ctx.strokeRoundedRect(x,y,width,height,12,.7f,ColorUtil.scaleAlpha(accent,.3f*alpha));
        ctx.drawBoldText(PulseLocalization.ui("События", "Events") + "  ·  " + entries.size(),x+11,y+6,9,ink);
        float close = hover.sample("close",contains(mx,my) && mx>x+width-26 && my<y+24,dt);
        if (close>.01f) ctx.fillCircle(x+width-14,y+12,8*close,ColorUtil.scaleAlpha(accent,.2f*alpha*close));
        ctx.drawIcon(PulseIcon.CLOSE,x+width-14,y+12,9+close,ColorUtil.lerp(muted,ink,close));
        ctx.fillRect(x+8,y+23,width-16,.6f,ColorUtil.scaleAlpha(0xffffffff,.14f*alpha));
        if (active && music > .05f) {
            float fade = alpha * music;
            float available = width - (service.supportsPlayback() ? 96 : 22);
            ctx.pushScissor(x,y+24,width,inset);
            ctx.drawBoldText(ctx.truncateText(snap.title(),available,9,true),x+11,y+26,9,ColorUtil.scaleAlpha(ink,music));
            ctx.drawText(ctx.truncateText(snap.artist(),available,8,false),x+11,y+38,8,ColorUtil.scaleAlpha(muted,music));
            if (service.supportsPlayback()) {
                int button = buttonAt(x+width,y,mx,my);
                for (int i=0;i<3;i++) {
                    float focus = hover.sample(i,controls && open && button==i,dt);
                    float cx = x+width-68+24*i, cy = y+38-focus;
                    ctx.fillCircle(cx,cy,9+focus,ColorUtil.scaleAlpha(accent,fade*(.15f+.25f*focus)));
                    int color = ColorUtil.scaleAlpha(0xffffffff,fade);
                    if (i==1 && snap.playing()) {
                        ctx.fillPill(cx-3,cy-4,2,8,color);
                        ctx.fillPill(cx+1,cy-4,2,8,color);
                    } else {
                        int dir = i==0 ? -1 : 1;
                        ctx.fillTriangle(cx-3*dir,cy-4*dir,color,cx+3*dir,cy,color,cx-3*dir,cy+4*dir,color);
                        if (i!=1) ctx.fillPill(cx+4*dir-1,cy-4,1.5f,8,color);
                    }
                }
            }
            float posMs = snap.interpolatedPosMs(System.currentTimeMillis());
            ctx.fillPill(x+11,y+52,width-22,1.5f,ColorUtil.scaleAlpha(accent,.2f*fade));
            if (snap.durMs()>0 && posMs>0) ctx.fillPill(x+11,y+52,(width-22)*Math.min(1,posMs/snap.durMs()),1.5f,
                    ColorUtil.scaleAlpha(accent,fade));
            ctx.popScissor();
        }
        float top=y+24+inset;
        ctx.pushScissor(x,top,width,rows*ROW);
        if (entries.isEmpty()) {
            ctx.drawCenteredText(PulseLocalization.ui("Здесь пока пусто", "No events yet"), x+width/2,top+ROW/2,9,muted,false);
        }
        for (int i = (int)pos; i < Math.min(entries.size(), (int)pos + rows + 1); i++) {
            var e = entries.get(i);
            float show = Motion.stagger(t,.34f*(i-(int)pos)/rows);
            float cy = top + (i-pos+.5f)*ROW + 4*(1-show);
            float focus = hover.sample(i+3,contains(mx,my) && my>=top && my<top+rows*ROW && Math.abs(my-cy)<ROW/2,dt);
            int color = ColorUtil.scaleAlpha(e.positive() ? accent : 0xffff9199,alpha*show);
            if (focus>.01f) ctx.fillRoundedRect(x+5,cy-12,width-10,24,6,ColorUtil.scaleAlpha(color,.095f*focus));
            ModuleIcons.draw(ctx,e.icon(),x+15,cy,11+show+focus,color);
            float available = Math.max(1,width-80);
            float left = x+28+focus;
            ctx.drawBoldText(ctx.truncateText(e.title(),available,9,true),left,cy-11,9,ColorUtil.scaleAlpha(ink,show));
            ctx.drawText(ctx.truncateText(e.detail(),available,8,false),left,cy+1,8,color);
            ctx.drawCenteredText(times.get(i),x+width-28,cy,7.5f,ColorUtil.scaleAlpha(muted,show),false);
        }
        ctx.popScissor();
        if (max > 0) {
            float thumb = rows*ROW*rows/entries.size();
            ctx.fillPill(x+width-5,top+pos/max*(rows*ROW-thumb),2,thumb,ColorUtil.scaleAlpha(accent,.7f*alpha));
        }
    }
}
