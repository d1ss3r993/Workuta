package dev.workutadlc.gui;

import com.mojang.blaze3d.platform.InputConstants;
import dev.workutadlc.config.PulseConfig;
import dev.workutadlc.media.MenuMusicPlayer;
import dev.workutadlc.module.ModuleManager;
import dev.workutadlc.module.PanicManager;
import dev.workutadlc.module.impl.ClientSoundModule;
import dev.workutadlc.render.ColorUtil;
import dev.workutadlc.render.GlowBatchRenderState;
import dev.workutadlc.render.PulseDrawContext;
import dev.workutadlc.render.PulseIcon;
import dev.workutadlc.render.ThemeEmblemRenderer;
import dev.workutadlc.render.anim.RippleEffect;
import dev.workutadlc.render.anim.SpringAnimation;
import dev.workutadlc.theme.M3ColorScheme;
import dev.workutadlc.theme.M3ThemeManager;
import dev.workutadlc.theme.SeasonalTheme;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.gui.screens.options.AccessibilityOptionsScreen;
import net.minecraft.client.gui.screens.options.LanguageSelectScreen;
import net.minecraft.client.gui.screens.options.OptionsScreen;
import net.minecraft.client.gui.screens.worldselection.SelectWorldScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * Custom Material You Expressive main menu GUI with live seasonal particle ambiance,
 * theme/language quick controls, spring hover physics and clipped ripples.
 */
public final class WorkutaDLCMainMenuScreen extends Screen {

    // Launcher colours are independent of the in-game HUD palette.
    private static final float WIDTH = 646, HEIGHT = 352, RAIL = 202;
    private static final float LOGO_Y = 94, LOGO_SIZE = 86;
    private static final M3ColorScheme GRAPHITE = new M3ColorScheme(
            0xfff5f5f5,0xff090909,0xff292929,0xffffffff,
            0xffbcbcbc,0xff101010,0xff222222,0xffededed,
            0xffeeeeee,0xff090909,0xff282828,0xffffffff,
            0xff141414,0xff090909,0xff252525,0xff090909,0xff101010,
            0xff171717,0xff242424,0xff323232,0xfff5f5f5,0xffa0a0a0,
            0xff686868,0xff3d3d3d,0xff000000,0xff000000,
            0xffe6e6e6,0xff111111,0xff222222,0xfffafafa);

    private record HitRect(float x, float y, float w, float h, Runnable onClick) {
        boolean contains(float mx, float my) {
            return mx >= x && mx <= x + w && my >= y && my <= y + h;
        }
    }

    private final SpringAnimation openAnim = new SpringAnimation(.64f, new SpringAnimation.SpringSpec(390, .96f));
    private final SpringAnimation contentEnter = new SpringAnimation(0, new SpringAnimation.SpringSpec(230, 1));
    private final SpringAnimation musicToggle = new SpringAnimation(0, SpringAnimation.EFFECTS_DEFAULT);
    private final Map<String, SpringAnimation> hoverAnims = new HashMap<>();
    private final List<HitRect> hitRects = new ArrayList<>(16);
    private final List<RippleEffect> ripples = new ArrayList<>(8);

    private MenuFrame.Transform transform = MenuFrame.Transform.centered(0, 0, 1, 0);
    private long lastFrameNanos;
    private float ambientTime;
    private final NightBackdrop sky = new NightBackdrop();
    private float loadingProgress = -1;

    public void loadingReveal(float progress) {
        loadingProgress = progress;
        openAnim.snapTo(1);
    }

    public void drawLoadingEmblem(GuiGraphicsExtractor g, float progress) {
        M3ThemeManager theme = M3ThemeManager.getInstance();
        PulseDrawContext ctx = new PulseDrawContext(g, theme.getEffectiveDpiScale());
        float w = ctx.getLogicalWidth(), h = ctx.getLogicalHeight();
        float t = MenuLoading.ease((progress - .1f) / .86f);
        // Use the same anchor throughout the handoff from the loading overlay.
        float x = w / 2 - (WIDTH - RAIL) / 2 * transform.scale() * t;
        float y = Mth.lerp(t, h / 2 - Math.min(w,h)*.025f,
                h / 2 + transform.slideY() + (LOGO_Y - HEIGHT/2) * transform.scale());
        float size = Mth.lerp(t, Math.min(w,h)*.21f, LOGO_SIZE * transform.scale());
        ThemeEmblemRenderer.drawW(ctx,GRAPHITE,x,y,size,1);
    }

    public WorkutaDLCMainMenuScreen() {
        super(Component.literal("WorkutaDLC Main Menu"));
        this.openAnim.setTarget(1.0f);
        contentEnter.setTarget(1);
        musicToggle.snapTo(M3ThemeManager.getInstance().isMenuMusicEnabled() ? 1 : 0);
    }

    public static boolean shouldInterceptTitleScreen(
            boolean isTitleOrNullNoLevel, boolean panicked, boolean customEnabled
    ) {
        return isTitleOrNullNoLevel && !panicked && customEnabled;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public boolean shouldCloseOnEsc() {
        return false;
    }

    @Override
    public void removed() {
        MenuMusicPlayer.getInstance().stop();
        // A child screen can retain and reuse this title screen instance.
        ripples.clear();
        hitRects.clear();
        hoverAnims.clear();
        lastFrameNanos = 0;
        contentEnter.snapTo(.18f);
        contentEnter.setTarget(1);
        super.removed();
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor extractor, int mouseX, int mouseY, float delta) {
        // The title paints its own full-screen wallpaper with the rest of the menu below.
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor extractor, int mouseX, int mouseY, float delta) {
        long now = System.nanoTime();
        float dt = lastFrameNanos == 0L ? 0.016f : Math.min(0.05f, (now - lastFrameNanos) / 1_000_000_000.0f);
        lastFrameNanos = now;
        dt=M3ThemeManager.getInstance().animationDelta(dt);
        ambientTime += dt;

        M3ThemeManager theme = M3ThemeManager.getInstance();
        theme.update(dt);
        M3ColorScheme scheme = GRAPHITE;

        float open = Mth.clamp(openAnim.update(dt), 0.0f, 1.06f);
        boolean revealing = loadingProgress >= 0;
        if (revealing) {
            open = MenuLoading.ease((loadingProgress - .19f) / .79f);
            contentEnter.snapTo(open);
            contentEnter.setTarget(1);
        }
        float enter = contentEnter.update(dt);
        loadingProgress = -1;
        float alpha = Mth.clamp(open, 0.0f, 1.0f);

        float dpiScale = theme.getEffectiveDpiScale();
        PulseDrawContext ctx = new PulseDrawContext(extractor, dpiScale);
        float lw = ctx.getLogicalWidth();
        float lh = ctx.getLogicalHeight();

        hitRects.clear();

        sky.draw(ctx, mouseX, mouseY, dt, 1, false);

        // Seasonal menu audio follows the existing preference.
        SeasonalTheme.Season activeSeason = theme.getActiveSeason();
        boolean playBgm = MenuMusicPlayer.shouldPlayWinterMenuMusic(
                true, activeSeason, theme.isMenuMusicEnabled(), PanicManager.isPanicked()
        );
        MenuMusicPlayer.getInstance().syncWinterMenuMusic(this.minecraft, playBgm, 0.45f);



        float cardW = WIDTH, cardH = HEIGHT;
        float fit = Math.min(.88f, Math.min((lw - 16) / cardW, (lh - 16) / cardH));
        float cx = (lw - cardW) * 0.5f;
        float cy = (lh - cardH) * 0.5f;
        float heroW = RAIL;

        transform = new MenuFrame.Transform(lw/2, lh/2, fit * (.96f + .04f * Math.min(open, 1)), (1-open)*10);
        float mx = transform.localX(mouseX);
        float my = transform.localY(mouseY);
        transform.push(ctx);

        boolean en = PulseLocalization.isEnglish();
        int text = ColorUtil.scaleAlpha(scheme.onSurface(), alpha);
        int muted = ColorUtil.scaleAlpha(scheme.onSurfaceVariant(), alpha);
        float brandCx = cx + heroW / 2;
        ctx.drawElevationShadow(cx, cy, cardW, cardH, 22, 4, ColorUtil.scaleAlpha(scheme.shadow(), .82f * alpha));
        ctx.fillRoundedRectGradientV(cx,cy,cardW,cardH,22,ColorUtil.scaleAlpha(0xff1a1c21,alpha),ColorUtil.scaleAlpha(0xff090a0d,alpha));
        ctx.fillRoundedRect(cx,cy,heroW,cardH,22,0,0,22,ColorUtil.scaleAlpha(0xff08090c,.9f*alpha));
        ctx.strokeRoundedRect(cx,cy,cardW,cardH,22,.95f,ColorUtil.scaleAlpha(0xff464951,alpha));
        ctx.fillPill(cx+34,cy+.6f,cardW-68,.7f,ColorUtil.scaleAlpha(0xffffffff,.12f*alpha));
        Frost.edge(ctx,cx,cy,cardW,22,.80f*alpha);
        float sweep=.5f+.5f*(float)Math.sin(ambientTime*.48f);
        float sx=cx+88+(cardW-176)*sweep;
        ctx.beginGlowBatch();
        ctx.drawGlowSprite(sx,cy+2,83,9,ColorUtil.scaleAlpha(0xfffafaff,.33f*alpha),
                dev.workutadlc.render.GlowBatchRenderState.MODE_ORB,2.4f);
        ctx.drawGlowSprite(cx+cardW-56,cy+cardH-2,45,7,ColorUtil.scaleAlpha(scheme.primary(),.36f*alpha),
                dev.workutadlc.render.GlowBatchRenderState.MODE_ORB,2.2f);
        ctx.endGlowBatch();
        ctx.fillRect(cx+heroW,cy+18,.8f,cardH-36,ColorUtil.scaleAlpha(0xffb4c7e4,.16f*alpha));
        float brand = MenuLoading.ease(enter/.86f);
        float focus = updateHover("logo", Math.abs(mx-brandCx)<63 && Math.abs(my-cy-LOGO_Y)<63, dt);
        float logoY = cy + LOGO_Y;
        drawOrbit(ctx,brandCx,logoY,focus,alpha*brand);
        if (!revealing) {
            float floatY = (float)Math.sin(ambientTime*1.35f)*1.6f - focus*2;
            ThemeEmblemRenderer.drawW(ctx,scheme,brandCx,logoY+floatY,LOGO_SIZE+4*focus,alpha);
        }
        ctx.drawCenteredText("WorkutaDLC",brandCx,cy+184+(1-brand)*5,21,ColorUtil.scaleAlpha(text,brand),true);
        ctx.drawCenteredText("F A B R I C    /    2 6 . 3",brandCx,cy+212,9,ColorUtil.scaleAlpha(0xffa3afbf,alpha*brand),false);
        float chipX=cx+15,chipW=heroW-30,chipH=29;
        float langY=cy+cardH-47;
        float bgmY=langY-34;
        float foot = MenuLoading.ease((enter-.24f)/.76f);

        if (activeSeason == SeasonalTheme.Season.WINTER) {
            boolean musOn = theme.isMenuMusicEnabled();
            String musLabel = en ? "Menu music" : "Музыка меню";
            renderChip(ctx, scheme, "chip:bgm", musLabel, PulseIcon.MUSIC, chipX, bgmY, chipW, chipH,
                    musOn, mx, my, alpha*foot, dt, () -> {
                        theme.setMenuMusicEnabled(!musOn);
                        PulseConfig.getInstance().markDirty();
                        playUiClick();
                    });
        }
        String langLabel = en ? "English" : "Русский";
        renderChip(ctx, scheme, "chip:lang", langLabel, PulseIcon.LANGUAGE, chipX, langY, chipW, chipH,
                false, mx, my, alpha*foot, dt, () -> {
                    PulseLocalization.toggleLanguage();
                    playUiClick();
                    addRipple(mx, my, chipX, langY, chipW, chipH, chipH * 0.5f, scheme.secondary());
                });

        // Right Action Panel
        float rx = cx + heroW + 24.0f;
        float rw = cardW - heroW - 48.0f;
        ctx.drawBoldText(en ? "Play" : "Играть",rx,cy+23,21,text);
        String profile = this.minecraft.getUser().getName();
        float nameW = Math.min(115,ctx.measureText(profile,10));
        ctx.drawIcon(PulseIcon.PLAYER,rx+rw-nameW-14,cy+37,13,muted);
        MenuFrame.label(ctx,ctx.truncateText(profile,115,10,false),rx+rw-nameW,cy+37,10.0f,muted);

        float heroBtnY = cy + 66;
        float heroBtnH = 136;
        float gap = 10;
        float halfW = (rw - gap) * .5f;

        float first = MenuLoading.ease(enter/.86f);
        float second = MenuLoading.ease((enter-.11f)/.82f);
        float upper = MenuLoading.ease((enter-.19f)/.78f);
        float lower = MenuLoading.ease((enter-.28f)/.72f);

        drawHeroActionCard(ctx, "btn:single",
                en ? "Singleplayer" : "Одиночная игра",
                en ? "Your local worlds" : "Локальные миры",
                PulseIcon.WORLD, rx, heroBtnY+9*(1-first), halfW, heroBtnH, false, mx, my, alpha*first, dt, () -> {
                    playUiClick();
                    if (this.minecraft != null && this.minecraft.gui != null) {
                        this.minecraft.gui.setScreen(new SelectWorldScreen(this));
                    }
                });

        drawHeroActionCard(ctx, "btn:multi",
                en ? "Multiplayer" : "Сетевая игра",
                en ? "Server list" : "Список серверов",
                PulseIcon.ONLINE, rx+halfW+gap, heroBtnY+9*(1-second), halfW, heroBtnH, true, mx, my, alpha*second, dt, () -> {
                    playUiClick();
                    if (this.minecraft != null && this.minecraft.gui != null) {
                        this.minecraft.gui.setScreen(new JoinMultiplayerScreen(this));
                    }
                });

        // Secondary Preference Row Cards
        float listY = heroBtnY + heroBtnH + 36;
        float rowH = 41.0f;
        float rowGap = 8.0f;
        MenuFrame.label(ctx, en ? "System" : "Система", rx + 1, listY - 16 + 6*(1-upper), 10.0f, ColorUtil.scaleAlpha(muted,upper));

        renderMenuButton(ctx, scheme, "btn:opts",
                en ? "Options" : "Настройки игры",
                PulseIcon.MISC, rx, listY + 8*(1-upper), halfW, rowH, 10.0f, 0, mx, my, alpha*upper, dt, () -> {
                    playUiClick();
                    if (this.minecraft != null && this.minecraft.gui != null) {
                        this.minecraft.gui.setScreen(new OptionsScreen(this, this.minecraft.options));
                    }
                });
        renderMenuButton(ctx, scheme, "btn:language",
                en ? "Game language" : "Язык игры",
                PulseIcon.LANGUAGE, rx + halfW + gap, listY + 8*(1-upper), halfW, rowH, 10.0f, 0, mx, my, alpha*upper, dt, () -> {
                    playUiClick();
                    if (this.minecraft != null && this.minecraft.gui != null) {
                        this.minecraft.gui.setScreen(new LanguageSelectScreen(this, this.minecraft.options, this.minecraft.getLanguageManager()));
                    }
                });
        renderMenuButton(ctx, scheme, "btn:access",
                en ? "Accessibility" : "Спец. возможности",
                PulseIcon.ACCESSIBILITY, rx, listY + rowH + rowGap + 8*(1-lower), halfW, rowH, 10.0f, 0, mx, my, alpha*lower, dt, () -> {
                    playUiClick();
                    if (this.minecraft != null && this.minecraft.gui != null) {
                        this.minecraft.gui.setScreen(new AccessibilityOptionsScreen(this, this.minecraft.options));
                    }
                });
        renderMenuButton(ctx, scheme, "btn:quit",
                en ? "Quit Game" : "Выйти из игры",
                PulseIcon.EXIT, rx + halfW + gap, listY + rowH + rowGap + 8*(1-lower), halfW, rowH, 10.0f, 3, mx, my, alpha*lower, dt, () -> {
                    playUiClick();
                    if (this.minecraft != null) {
                        this.minecraft.stop();
                    }
                });

        // Ripples rendered inside card space
        Iterator<RippleEffect> it = ripples.iterator();
        while (it.hasNext()) {
            RippleEffect r = it.next();
            if (r.update(dt)) {
                it.remove();
            } else {
                r.render(ctx);
            }
        }
        ctx.popTransform();

    }

    private void drawOrbit(PulseDrawContext ctx, float x, float y, float focus, float opacity) {
        float t = ambientTime * .32f;
        ctx.beginGlowBatch();
        ctx.drawGlowSprite(x,y,98,98,ColorUtil.scaleAlpha(0xffabc8f1,(.22f+.12f*focus)*opacity),
                GlowBatchRenderState.MODE_ORB,2.4f);
        ctx.endGlowBatch();
        for (int i=0; i<3; i++) {
            float r = 55 + i * 11 + focus * (i+1);
            float a = (i == 1 ? -t : t) * (1+i*.23f) + i*2.7f-.62f;
            ctx.strokeCircle(x,y,r,.7f,ColorUtil.scaleAlpha(0xffafc9f1,(.21f-.052f*i)*opacity));
            float px = x+r*(float)Math.cos(a), py = y+r*(float)Math.sin(a);
            ctx.fillCircle(px,py,1.8f-.28f*i,ColorUtil.scaleAlpha(0xffebf4ff,opacity));
            ctx.drawShadow(px-1,py-1,2,2,1,7,0,ColorUtil.scaleAlpha(0xffc7deff,.72f*opacity));
        }
    }

    // Layered mountain silhouettes. The two silhouettes share the same
    // horizon and move a few pixels in depth when a card receives focus.
    private static final int[][] RIDGES = {
        {27,33,26,38,25,32,49,39,47,37,42,29,39},
        {23,18,30,26,39,24,29,18,32,42,34,41,27},
        {12,19,11,19,15,23,14,22,13,24,14,19,12}
    };

    private void landscape(PulseDrawContext ctx, float x, float y, float width, int ink,
                           float hv, float alpha, boolean night) {
        for(int i=0;i<13;i++) {
            float px=x+9+(i*53)%(int)(width-18);
            float py=y+10+(i*29)%40;
            float light=.30f+.16f*(float)Math.sin(ambientTime*1.4f+i*5);
            ctx.fillCircle(px,py,i%4==0?1.05f:.64f,ColorUtil.scaleAlpha(ink,light*alpha));
        }
        int haze = ColorUtil.scaleAlpha(ink,0);
        ctx.beginMeshBatch();
        for (int k=0;k<RIDGES.length;k++) {
            int[] heights=RIDGES[k];
            float base=y+73-k*hv*1.35f;
            float step=width/(heights.length-1);
            int color=ColorUtil.scaleAlpha(ink,alpha*(.13f+k*.042f+hv*.09f));
            for (int j=0;j<heights.length-1;j++) {
                int i=night?j:heights.length-1-j, next=i+(night?1:-1);
                float left=x+j*step;
                ctx.fillQuad(left,base-heights[i],color, left+step,base-heights[next],color,
                        left+step,y+78,haze, left,y+78,haze);
            }
        }
        ctx.endMeshBatch();
    }

    private void drawHeroActionCard(
            PulseDrawContext ctx, String key,
            String title, String subtitle, PulseIcon icon,
            float x, float y, float w, float h, boolean primaryStyle,
            float mx, float my, float alpha, float dt, Runnable onClick
    ) {
        boolean hovered = mx >= x && mx <= x + w && my >= y && my <= y + h;
        SpringAnimation anim = hoverAnims.computeIfAbsent(key, k -> new SpringAnimation(0.0f, SpringAnimation.SPATIAL_FAST));
        anim.setTarget(hovered ? 1.0f : 0.0f);
        float hv = Mth.clamp(anim.update(dt), 0.0f, 1.0f);

        int accent=primaryStyle?0xff101521:0xfff5f8ff;
        int top=primaryStyle?0xfffafcff:ColorUtil.lerp(0xff292f3a,0xff3d485c,hv);
        int base=primaryStyle?ColorUtil.lerp(0xffc5d0e0,0xffeff5ff,hv):0xff13161c;
        float yy=y-hv*2;
        ctx.fillRoundedRectGradientV(x,yy,w,h,14,ColorUtil.scaleAlpha(top,alpha),ColorUtil.scaleAlpha(base,alpha));
        ctx.strokeRoundedRect(x,yy,w,h,14,.9f,ColorUtil.scaleAlpha(0xffe6f4ff,(.20f+.42f*hv)*alpha));
        landscape(ctx,x,yy,w,accent,hv,alpha,!primaryStyle);
        ctx.fillRoundedRect(x+14,yy+14,36,36,11,ColorUtil.scaleAlpha(primaryStyle?0xfffdfefe:0xff1a1e26,.93f*alpha));
        ctx.drawIcon(icon,x+32,yy+32,21+2*hv,ColorUtil.scaleAlpha(accent,alpha));
        ctx.drawBoldText(title,x+15,yy+79,14,ColorUtil.scaleAlpha(accent,alpha));
        ctx.drawText(subtitle,x+15,yy+104,10.5f,ColorUtil.scaleAlpha(primaryStyle?0xff465166:0xffb3becf,alpha));
        float ax=x+w-18+2*hv,ay=yy+24-2*hv;
        int ink=ColorUtil.scaleAlpha(accent,alpha*(.77f+.23f*hv));
        ctx.drawLine(ax-8,ay,ax,ay,1.3f,ink);
        ctx.drawLine(ax-4,ay-4,ax,ay,1.3f,ink);
        ctx.drawLine(ax-4,ay+4,ax,ay,1.3f,ink);

        if (alpha < .24f) return;
        hitRects.add(new HitRect(x, yy, w, h, () -> {
            addRipple(mx, my, x, yy, w, h, 14.0f, accent);
            onClick.run();
        }));
    }

    private void renderChip(
            PulseDrawContext ctx, M3ColorScheme scheme, String key,
            String text, PulseIcon icon,
            float x, float y, float w, float h, boolean emphasized,
            float mx, float my, float alpha, float dt, Runnable onClick
    ) {
        boolean hov = mx >= x && mx <= x + w && my >= y && my <= y + h;
        float hovT = updateHover(key, hov, dt);
        float on = 0;
        if (icon == PulseIcon.MUSIC) {
            musicToggle.setTarget(emphasized ? 1 : 0);
            on = musicToggle.update(dt);
        }
        float focus = Math.max(on, hovT);
        ctx.fillRoundedRect(x,y,w,h,8,ColorUtil.scaleAlpha(0xffcadcff,alpha*(.048f+.055f*focus)));
        if (icon == PulseIcon.MUSIC) {
            ctx.fillPill(x+w-30,y+h/2-5,20,10,ColorUtil.scaleAlpha(ColorUtil.lerp(0xff414756,0xffdeeeff,on),alpha));
            ctx.fillCircle(x+w-25+10*on,y+h/2,3.55f,ColorUtil.scaleAlpha(ColorUtil.lerp(0xffdadfe7,0xff10151d,on),alpha));
        } else {
            MenuFrame.label(ctx,PulseLocalization.isEnglish()?"EN":"RU",x+w-26,y+h/2,9,ColorUtil.scaleAlpha(0xffafc1d9,alpha));
        }
        ctx.drawIcon(icon, x + 15, y + h/2, 13 + hovT,
                ColorUtil.scaleAlpha(ColorUtil.lerp(scheme.onSurfaceVariant(), scheme.primary(),focus),alpha));
        MenuFrame.label(ctx, ctx.truncateText(text, w - 66, 11, false), x + 30 + hovT*1.5f, y + h/2, 11,
                ColorUtil.scaleAlpha(ColorUtil.lerp(0xffc2c9d4,scheme.onSurface(),focus),alpha));
        if (alpha < .24f) return;
        hitRects.add(new HitRect(x, y, w, h, onClick));
    }

    /**
     * toneKind: 0 = tonal neutral, 1 = primary hero, 2 = secondary container, 3 = error container
     */
    private void renderMenuButton(
            PulseDrawContext ctx, M3ColorScheme scheme, String key,
            String label, PulseIcon icon,
            float x, float y, float w, float h, float radius, int toneKind,
            float mx, float my, float alpha, float dt, Runnable onClick
    ) {
        boolean hov = mx >= x && mx <= x + w && my >= y && my <= y + h;
        float hovT = updateHover(key, hov, dt);

        int ripCol = toneKind == 3 ? scheme.error() : scheme.primary();
        int fg = ColorUtil.scaleAlpha(toneKind == 3 ? ColorUtil.lerp(scheme.onSurface(),0xffffafae,hovT) : scheme.onSurface(), alpha);
        ctx.fillRoundedRect(x, y, w, h, radius, ColorUtil.scaleAlpha(0xffc2d7f4, alpha * (.066f+.075f*hovT)));
        ctx.strokeRoundedRect(x,y,w,h,radius,.65f, ColorUtil.scaleAlpha(0xffd5e6ff, alpha*(.08f+.16f*hovT)));
        int accent = ColorUtil.scaleAlpha(toneKind == 3 ? ripCol
                : ColorUtil.lerp(scheme.onSurfaceVariant(),ripCol,hovT),alpha);
        ctx.drawIcon(icon, x + 17, y + h / 2, 13 + hovT, accent);
        float textSize = w < 150 ? 9 : 11.5f;
        MenuFrame.label(ctx, ctx.truncateText(label,w-53,textSize,false),x + 30 + 1.5f*hovT,y+h/2,textSize,fg);
        float ax = x + w - 14 + 2.5f*hovT;
        ctx.drawLine(ax-3,y+h/2-3,ax,y+h/2,1.2f,accent);
        ctx.drawLine(ax,y+h/2,ax-3,y+h/2+3,1.2f,accent);
        if (alpha < .24f) return;
        hitRects.add(new HitRect(x, y, w, h, () -> {
            addRipple(mx, my, x, y, w, h, radius, ripCol);
            onClick.run();
        }));
    }

    private float updateHover(String key, boolean hovered, float dt) {
        SpringAnimation anim = hoverAnims.get(key);
        if (anim == null) {
            anim = new SpringAnimation(hovered ? 1.0f : 0.0f, SpringAnimation.EFFECTS_FAST);
            hoverAnims.put(key, anim);
        }
        anim.setTarget(hovered ? 1.0f : 0.0f);
        return Mth.clamp(anim.update(dt), 0.0f, 1.0f);
    }

    private void addRipple(float cx, float cy, float bx, float by, float bw, float bh, float radius, int color) {
        ripples.add(new RippleEffect(cx, cy, bx, by, bw, bh, radius, radius, color, true));
        if (ripples.size() > 8) {
            ripples.removeFirst();
        }
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
        float mx = transform.localX(event.x());
        float my = transform.localY(event.y());
        if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
            for (int i = hitRects.size() - 1; i >= 0; i--) {
                HitRect hr = hitRects.get(i);
                if (hr.contains(mx, my)) {
                    hr.onClick.run();
                    return true;
                }
            }
        }
        return super.mouseClicked(event, doubled);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        return super.keyPressed(event);
    }

    private void playUiClick() {
        ClientSoundModule cs = ModuleManager.getInstance().getClientSound();
        if (cs != null) {
            cs.playUiClick();
        }
    }
}
