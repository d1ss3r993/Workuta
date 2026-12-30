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
import dev.workutadlc.render.anim.Motion;
import dev.workutadlc.render.anim.RippleEffect;
import dev.workutadlc.render.anim.SpringAnimation;
import dev.workutadlc.theme.M3ColorScheme;
import dev.workutadlc.theme.M3ThemeManager;
import dev.workutadlc.theme.SeasonalTheme;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.input.CharacterEvent;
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
    private static final float LOGO_Y = 101, LOGO_SIZE = 94;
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
    private final PulseDrawContext.Buffers drawBuffers = new PulseDrawContext.Buffers();
    private float ambientTime;
    private final SpringAnimation lookX = new SpringAnimation(0, SpringAnimation.SPATIAL_SLOW);
    private final SpringAnimation lookY = new SpringAnimation(0, SpringAnimation.SPATIAL_SLOW);
    private final SpringAnimation languageReveal = new SpringAnimation(1, SpringAnimation.EFFECTS_DEFAULT);
    private final NightBackdrop sky = new NightBackdrop();
    private float loadingProgress = -1;

    public void loadingReveal(float progress) {
        loadingProgress = progress;
        openAnim.snapTo(1);
    }

    public void drawLoadingEmblem(GuiGraphicsExtractor g, float progress) {
        M3ThemeManager theme = M3ThemeManager.getInstance();
        PulseDrawContext ctx = new PulseDrawContext(g, theme.getEffectiveDpiScale(), drawBuffers);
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
        if (nicknameOpen) closeNick();
        nicknameEnter.snapTo(0);
        displayedProxy = "";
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
        PulseDrawContext ctx = new PulseDrawContext(extractor, dpiScale, drawBuffers);
        float lw = ctx.getLogicalWidth();
        float lh = ctx.getLogicalHeight();

        hitRects.clear();

        sky.drawMenu(ctx, mouseX, mouseY, dt);

        // Seasonal menu audio follows the existing preference.
        SeasonalTheme.Season activeSeason = theme.getActiveSeason();
        boolean playBgm = MenuMusicPlayer.shouldPlayWinterMenuMusic(
                true, activeSeason, theme.isMenuMusicEnabled(), PanicManager.isPanicked()
        );
        MenuMusicPlayer.getInstance().syncWinterMenuMusic(this.minecraft, playBgm, 0.45f);



        float cardW = WIDTH, cardH = HEIGHT;
        float fit = Math.max(.01f, Math.min(Math.clamp(lw / 1100f, .88f, 1.02f), Math.min((lw - 16) / cardW, (lh - 16) / cardH)));
        float cx = (lw - cardW) * 0.5f;
        float cy = (lh - cardH) * 0.5f;
        float heroW = RAIL;

        transform = new MenuFrame.Transform(lw/2, lh/2, fit * (.96f + .04f * Math.min(open, 1)), (1-open)*10);
        float pointerX = transform.localX(mouseX), pointerY = transform.localY(mouseY);
        float dialog = nicknameEnter.update(dt);
        boolean blocked = nicknameOpen || dialog > .02f;
        float mx = blocked ? -10000 : pointerX;
        float my = blocked ? -10000 : pointerY;
        boolean inside = mx >= cx && mx <= cx + cardW && my >= cy && my <= cy + cardH;
        lookX.setTarget(inside ? 2 * (mx - cx) / cardW - 1 : 0);
        lookY.setTarget(inside ? 2 * (my - cy) / cardH - 1 : 0);
        float dx = lookX.update(dt), dy = lookY.update(dt);
        float translation = languageReveal.update(dt);
        float copyAlpha = alpha * (.58f + .42f * translation);
        transform.push(ctx);

        boolean en = PulseLocalization.isEnglish();
        int text = ColorUtil.scaleAlpha(scheme.onSurface(), alpha);
        float brandCx = cx + heroW / 2;
        ctx.drawElevationShadow(cx,cy,cardW,cardH,22,5,ColorUtil.scaleAlpha(scheme.shadow(),.95f*alpha));
        ctx.fillRoundedRect(cx,cy,cardW,cardH,22,22,22,22,
                ColorUtil.scaleAlpha(0xff191f2c,alpha), ColorUtil.scaleAlpha(0xff090d16,alpha),
                ColorUtil.scaleAlpha(0xff0c0d16,alpha), ColorUtil.scaleAlpha(0xff1d1d2c,alpha));
        ctx.fillRoundedRect(cx,cy,heroW,cardH,22,0,0,22,
                ColorUtil.scaleAlpha(0xff102134,alpha),ColorUtil.scaleAlpha(0xff070b12,alpha),
                ColorUtil.scaleAlpha(0xff0b0c18,alpha),ColorUtil.scaleAlpha(0xff14182a,alpha));
        ctx.strokeRoundedRect(cx,cy,cardW,cardH,22,.95f,ColorUtil.scaleAlpha(0xff63748f,.64f*alpha));
        ctx.fillPill(cx+34,cy+.6f,cardW-68,.7f,ColorUtil.scaleAlpha(0xffffffff,.16f*alpha));
        Frost.edge(ctx,cx,cy,cardW,22,.80f*alpha);
        float sweep=.5f+.5f*(float)Math.sin(ambientTime*.48f);
        float sx=cx+88+(cardW-176)*sweep;
        ctx.beginGlowBatch();
        ctx.drawGlowSprite(sx,cy+2,83,9,ColorUtil.scaleAlpha(0xfffafaff,.33f*alpha),
                dev.workutadlc.render.GlowBatchRenderState.MODE_ORB,2.4f);
        ctx.drawGlowSprite(cx+cardW-56,cy+cardH-2,45,7,ColorUtil.scaleAlpha(scheme.primary(),.36f*alpha),
                dev.workutadlc.render.GlowBatchRenderState.MODE_ORB,2.2f);
        ctx.endGlowBatch();
        Frost.garland(ctx,cx+22,cy+1,cardW-44,alpha);
        ctx.fillRoundedRectGradientV(cx+heroW,cy+10,.8f,cardH-20,0,
                ColorUtil.scaleAlpha(0xffb4dbff,.34f*alpha),ColorUtil.scaleAlpha(0xff96a9dc,.05f*alpha));
        float brand = MenuLoading.ease(enter/.86f);
        float focus = updateHover("logo", Math.abs(mx-brandCx)<63 && Math.abs(my-cy-LOGO_Y)<63, dt);
        float logoY = cy + LOGO_Y;
        drawOrbit(ctx,brandCx+dx*1.7f,logoY+dy*1.3f,focus,alpha*brand);
        if (!revealing) {
            float floatY = (float)Math.sin(ambientTime*1.35f)*1.6f - focus*2;
            ThemeEmblemRenderer.drawW(ctx,scheme,brandCx+dx*4,logoY+floatY+dy*3,LOGO_SIZE+4*focus,alpha);
        }
        ctx.drawCenteredText("WorkutaDLC",brandCx,cy+191+(1-brand)*5,22,ColorUtil.scaleAlpha(text,brand),true);
        float rule = (17 + 6 * focus) * brand;
        int silver = ColorUtil.scaleAlpha(0xffaacaff,alpha*brand*(.6f+.35f*focus));
        ctx.fillRoundedRectGradientH(brandCx-rule-43,cy+215,rule,.8f,0,0x00aacaff,silver);
        ctx.fillRoundedRectGradientH(brandCx+43,cy+215,rule,.8f,0,silver,0x00aacaff);
        ctx.drawCenteredText("FABRIC   /   26.3",brandCx,cy+215,9.3f,
                ColorUtil.scaleAlpha(0xffb5cbe6,alpha*brand),true);
        float chipX=cx+15,chipW=heroW-30,chipH=34;
        float langY=cy+cardH-54;
        float bgmY=langY-37;
        float foot = MenuLoading.ease((enter-.24f)/.76f);
        boolean winter=activeSeason==SeasonalTheme.Season.WINTER;
        float dockY=winter ? bgmY : langY, dockH=langY+chipH-dockY;
        ctx.fillRoundedRectGradientV(chipX,dockY,chipW,dockH,12,
                ColorUtil.scaleAlpha(0xffaccdff,.088f*foot*alpha),ColorUtil.scaleAlpha(0xffc1cbff,.04f*foot*alpha));
        ctx.strokeRoundedRect(chipX,dockY,chipW,dockH,12,.7f,ColorUtil.scaleAlpha(0xffc5d7fe,.14f*foot*alpha));
        if (winter) ctx.fillRect(chipX+11,langY-2,chipW-22,.65f,ColorUtil.scaleAlpha(0xffc3d6ff,.12f*foot*alpha));

        if (winter) {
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
                    languageReveal.snapTo(0);
                    languageReveal.setTarget(1);
                    playUiClick();
                    addRipple(mx, my, chipX, langY, chipW, chipH, chipH * 0.5f, scheme.secondary());
                });

        // Right Action Panel
        float rx = cx + heroW + 24.0f;
        float rw = cardW - heroW - 48.0f;
        ctx.drawBoldText(en ? "Play" : "Играть",rx+4*(1-translation),cy+23,21,
                ColorUtil.scaleAlpha(scheme.onSurface(),copyAlpha));
        String profile = this.minecraft.getUser().getName();
        float nameW = Math.min(115,ctx.measureText(profile,10.5f));
        float px = rx+rw-nameW-46;
        ctx.fillRoundedRect(px,cy+23,nameW+46,28,14,ColorUtil.scaleAlpha(0xff090d18,.76f*alpha));
        ctx.strokeRoundedRect(px,cy+23,nameW+46,28,14,.7f,ColorUtil.scaleAlpha(0xffb8cbff,.19f*alpha));
        ctx.fillCircle(px+14,cy+37,10.5f,ColorUtil.scaleAlpha(0xff314465,alpha));
        ctx.drawIcon(PulseIcon.PLAYER,px+14,cy+37,12,ColorUtil.scaleAlpha(0xffd5ecff,alpha));
        MenuFrame.label(ctx,ctx.truncateText(profile,115,10.5f,false),px+31,cy+37,10.5f,text);
        if (!GameProxy.input().isEmpty()) {
            float left = px-61;
            ctx.fillRoundedRect(left,cy+27,55,20,7,ColorUtil.scaleAlpha(0xff203b38,alpha));
            ctx.drawCenteredText("SOCKS5",left+27.5f,cy+37,8.5f,ColorUtil.scaleAlpha(0xff8fe7ce,alpha),true);
        }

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
        float dockAlpha=upper*alpha;
        float dockTop=listY+8*(1-upper)-2;
        String system=en ? "System" : "Система";
        float lineX=rx+ctx.measureText(system,10)+11;
        float lineY=listY-16+6*(1-upper);
        MenuFrame.label(ctx,system,rx+1,lineY,10,ColorUtil.scaleAlpha(0xffacbcd6,dockAlpha));
        float hint=updateHover("alt:hint",mx>=rx && mx<=rx+halfW && my>=listY+rowH+rowGap && my<=listY+90,dt);
        String shortcut=en ? "Right-click to change nickname" : "ПКМ для смены ника";
        float hintWidth=ctx.measureText(shortcut,9);
        if (hint>.01f) MenuFrame.label(ctx,shortcut,rx+rw-hintWidth,lineY,9,ColorUtil.scaleAlpha(0xffa4efda,hint*dockAlpha));
        ctx.fillRoundedRectGradientH(lineX,lineY,rx+rw-lineX-hint*(hintWidth+10),.65f,0,
                ColorUtil.scaleAlpha(0xffa9bfe6,dockAlpha*.24f),ColorUtil.scaleAlpha(0xffa9bfe6,dockAlpha*.045f));
        ctx.fillRoundedRectGradientV(rx,dockTop,rw,94,14,
                ColorUtil.scaleAlpha(0xffb9c9f8,.081f*dockAlpha),ColorUtil.scaleAlpha(0xffa9bbfa,.039f*dockAlpha));
        int divider=ColorUtil.scaleAlpha(0xffcae2ff,.115f*dockAlpha);
        ctx.strokeRoundedRect(rx,dockTop,rw,94,14,.7f,divider);
        ctx.fillRect(rx+rw/2,dockTop+11,.65f,72,divider);
        ctx.fillRect(rx+12,dockTop+47,rw-24,.65f,divider);

        renderMenuButton(ctx, "btn:opts",
                en ? "Options" : "Настройки игры",
                PulseIcon.MISC, rx, listY + 8*(1-upper), halfW, rowH, 10.0f, mx, my, alpha*upper, dt, () -> {
                    playUiClick();
                    if (this.minecraft != null && this.minecraft.gui != null) {
                        this.minecraft.gui.setScreen(new OptionsScreen(this, this.minecraft.options));
                    }
                });
        renderMenuButton(ctx, "btn:language",
                en ? "Game language" : "Язык игры",
                PulseIcon.LANGUAGE, rx + halfW + gap, listY + 8*(1-upper), halfW, rowH, 10.0f, mx, my, alpha*upper, dt, () -> {
                    playUiClick();
                    if (this.minecraft != null && this.minecraft.gui != null) {
                        this.minecraft.gui.setScreen(new LanguageSelectScreen(this, this.minecraft.options, this.minecraft.getLanguageManager()));
                    }
                });
        renderMenuButton(ctx, "btn:alts",
                "Alt Manager",
                PulseIcon.PLAYER, rx, listY + rowH + rowGap + 8*(1-lower), halfW, rowH, 10.0f, mx, my, alpha*lower, dt, () -> {
                    playUiClick();
                    if (minecraft != null && minecraft.level == null) {
                        minecraft.gui.setScreen(new ru.vidtu.ias.screen.AccountScreen(this));
                    }
                });
        offlineSettingsButton = new HitRect(rx, listY + rowH + rowGap + 8*(1-lower), halfW, rowH,
                this::openOfflineSettings);
        renderMenuButton(ctx, "btn:quit",
                en ? "Quit Game" : "Выйти из игры",
                PulseIcon.EXIT, rx + halfW + gap, listY + rowH + rowGap + 8*(1-lower), halfW, rowH, 10.0f, mx, my, alpha*lower, dt, () -> {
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
        if (blocked) {
            hitRects.clear();
            renderNickname(ctx,lw/2,lh/2,pointerX,pointerY,dt,en,dialog);
            if (!nicknameOpen || dialog < .24f) hitRects.clear();
        } else displayedProxy = "";
        ctx.popTransform();

    }

    private void drawOrbit(PulseDrawContext ctx, float x, float y, float focus, float opacity) {
        float t=ambientTime*.23f;
        float radius=61+3*focus;
        int ice=ColorUtil.scaleAlpha(0xffbfeaff,opacity);
        ctx.beginGlowBatch();
        ctx.drawGlowOrb(x-17,y-5,85,ColorUtil.scaleAlpha(0xff589bfa,(.34f+.12f*focus)*opacity),2.1f);
        ctx.drawGlowOrb(x+29,y+13,68,ColorUtil.scaleAlpha(0xff9175ff,.23f*opacity),2.2f);
        ctx.drawGlowSprite(x,y+47,62,9,ColorUtil.scaleAlpha(0xff8fc6ff,(.26f+.3f*focus)*opacity),GlowBatchRenderState.MODE_ORB,2.4f);
        ctx.endGlowBatch();
        ctx.beginSdfBatch();
        ctx.fillCircle(x,y,radius-8,ColorUtil.scaleAlpha(0xff0a1221,.57f*opacity));
        ctx.strokeCircle(x,y,radius-8,.78f,ColorUtil.scaleAlpha(ice,.35f));
        ctx.strokeCircle(x,y,radius,.65f,ColorUtil.scaleAlpha(ice,.23f));
        ctx.strokeCircle(x,y,radius+12,.6f,ColorUtil.scaleAlpha(ice,.115f));
        for (int i=0;i<36;i++) {
            double angle=i*2.39996;
            float r=29+(i*19)%58;
            float twinkle=.5f+.34f*(float)Math.sin(t*5+i*4.3);
            ctx.fillCircle(x+r*(float)Math.cos(angle),y+r*(float)Math.sin(angle),
                    i%4==0 ? .9f : .52f,ColorUtil.scaleAlpha(ice,twinkle));
        }
        ctx.endSdfBatch();
        ctx.beginMeshBatch();
        for (int i=0;i<60;i++) {
            double angle=i*Math.PI/30+t*.18f;
            float dx=(float)Math.cos(angle),dy=(float)Math.sin(angle);
            float len=i%5==0 ? 4.1f : 1.7f;
            float start=radius+4;
            int color=ColorUtil.scaleAlpha(ice,i%5==0 ? .6f : .24f);
            ctx.drawLine(x+dx*start,y+dy*start,x+dx*(start+len),y+dy*(start+len),.76f,color);
        }
        ctx.endMeshBatch();
        ctx.beginGlowBatch();
        for(int i=0;i<3;i++) {
            float angle=i*2.24f+(i==1 ? -t : t)-.46f;
            float r=radius+(i-1)*11;
            float px=x+r*(float)Math.cos(angle),py=y+r*(float)Math.sin(angle);
            ctx.drawGlowOrb(px,py,12,ColorUtil.scaleAlpha(ice,.52f),2.4f);
            ctx.drawGlowStar(px,py,7+2*focus,ice,1.3f);
        }
        ctx.endGlowBatch();
    }

    // A shared horizon joins the night and sunrise cards. Keep the edges pinned during parallax.
    private static final int[][] RIDGES = {
        {45,39,42,35,39,33,23,29,25,34,40,37,42,36,31,38,34},
        {51,48,44,47,51,43,38,44,39,45,50,45,40,48,43,49,53},
        {50,56,55,61,59,63,61,58,56,59,55,51,54,49,53,48,46}
    };
    private static final int[] NIGHT = {0xff627fb2,0xff344b76,0xff10192e};
    private static final int[] DAWN = {0xffb3a5be,0xff898eaf,0xff5d7297};

    private void landscape(PulseDrawContext ctx, float x, float y, float width, int base,
                           float hv, float alpha, boolean night) {
        float dx=lookX.getValue(), dy=lookY.getValue();
        float sunX=x+width*(night ? .654f : .522f)-3*dx;
        float sunY=y+(night ? 20 : 30)-3*hv+6*(1-Motion.smooth(alpha))-dy;
        int light=night ? 0xffd7efff : 0xfffffbec;
        int[] colors=night ? NIGHT : DAWN;

        ctx.beginGlowBatch();
        ctx.drawGlowSprite(x+width*.52f,y+44,width*.49f,42,
                ColorUtil.scaleAlpha(night ? 0xff7196fb : 0xffffae7b,(night ? .74f : .52f)*alpha),GlowBatchRenderState.MODE_ORB,1.7f);
        ctx.drawGlowOrb(sunX,sunY,26,ColorUtil.scaleAlpha(light,(night ? .32f : .52f)*alpha),2.15f);
        ctx.endGlowBatch();
        if (night) {
            // A slowly drifting ribbon, fading out before the rounded corners.
            ctx.beginMeshBatch();
            float prevY=0;
            int prev=0;
            for (int i=0;i<=28;i++) {
                float t=i/28f, px=x+6+(width-12)*t;
                float wave=(float)Math.sin(t*8+ambientTime*.42f);
                float py=y+29+wave*6+5*(float)Math.sin(t*14-ambientTime*.3f)-3*hv;
                int tint=ColorUtil.lerp(0xff609fff,0xff64ffdd,.5f+wave*.5f);
                int col=ColorUtil.scaleAlpha(tint,alpha*(.42f+.18f*hv)*(float)Math.sin(t*Math.PI));
                if (i>0) {
                    float left=px-(width-12)/28;
                    ctx.fillQuad(left,prevY-16,prev&0xffffff,px,py-16,col&0xffffff,px,py,col,left,prevY,prev);
                    ctx.fillQuad(left,prevY,prev,px,py,col,px,py+5,col&0xffffff,left,prevY+5,prev&0xffffff);
                }
                prev=col;
                prevY=py;
            }
            ctx.endMeshBatch();
        }
        ctx.beginSdfBatch();
        ctx.fillCircle(sunX,sunY,night ? 7 : 10,ColorUtil.scaleAlpha(light,alpha));
        if (night) {
            ctx.strokeCircle(sunX,sunY,9.2f,.7f,ColorUtil.scaleAlpha(light,.34f*alpha));
            for (int i=0;i<24;i++) {
                float px=x+9+(i*53)%(int)(width-18)-dx*(i%3);
                float py=y+5+(i*29)%34-dy*(i%3);
                if (Math.abs(px-sunX)<10 && Math.abs(py-sunY)<10) continue;
                float twinkle=.56f+.26f*(float)Math.sin(ambientTime*1.4f+i*5);
                ctx.fillCircle(px,py,i%5==0 ? 1f : .64f,ColorUtil.scaleAlpha(light,twinkle*alpha));
            }
        } else {
            ctx.strokeCircle(sunX,sunY,13+2*hv,.75f,ColorUtil.scaleAlpha(light,.85f*alpha));
        }
        ctx.endSdfBatch();

        ctx.beginMeshBatch();
        for (int k=0;k<RIDGES.length;k++) {
            int[] heights=RIDGES[k];
            float offset=y-k*hv*1.45f+dy*(k+1)*.65f;
            float parallax=dx*(k+1)*1.65f;
            float step=width/(heights.length-1);
            int color=ColorUtil.scaleAlpha(colors[k],alpha);
            int mist=ColorUtil.scaleAlpha(base,alpha);
            for (int j=0;j<heights.length-1;j++) {
                int i=night ? j : heights.length-1-j, next=i+(night ? 1 : -1);
                float left=x+j*step+(j==0 ? 0 : parallax);
                float right=x+(j+1)*step+(j==heights.length-2 ? 0 : parallax);
                float a=offset+heights[i], b=offset+heights[next];
                ctx.fillQuad(left,a,color,right,b,color,right,y+78,mist,left,y+78,mist);
                if (k==2) {
                    // Anchor the trees to the moving foreground slope.
                    for (int tree=0;tree<2;tree++) {
                        float t=tree==0 ? .31f : .71f;
                        float px=Mth.lerp(t,left,right);
                        float ground=Mth.lerp(t,a,b)+1.2f;
                        float edge=Math.abs(2*(px-x)/width-1);
                        float height=(5+(j*7+tree*5)%9)*(.47f+edge);
                        float half=Math.min(height*.18f,Math.min(px-x,x+width-px));
                        for(int n=0;n<3;n++) {
                            float r=half*(.65f+.175f*n), top=ground-height+n*height*.25f;
                            ctx.fillTriangle(px,top,color,px+r,top+height*.52f,color,px-r,top+height*.52f,color);
                        }
                    }
                }
                if (k==0 && Math.min(heights[i],heights[next])<=29) {
                    int snow=ColorUtil.scaleAlpha(light,alpha*(a>b ? .88f : .42f));
                    ctx.fillTriangle(left,a,snow,right,b,snow,left+step*.48f,(a+b)*.5f+4.6f,snow);
                }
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
        int top=primaryStyle?0xffd6d5f1:0xff162441;
        int base=primaryStyle?ColorUtil.lerp(0xffe4ebf8,0xfff7faff,hv):ColorUtil.lerp(0xff10192e,0xff1a2c46,hv);
        float yy=y-hv*2;
        ctx.fillRoundedRectGradientV(x,yy,w,h,14,ColorUtil.scaleAlpha(top,alpha),ColorUtil.scaleAlpha(base,alpha));
        ctx.fillRoundedRect(x,yy+70,w,h-70,0,0,14,14,ColorUtil.scaleAlpha(base,alpha));
        landscape(ctx,x,yy,w,base,hv,alpha,!primaryStyle);
        ctx.strokeRoundedRect(x,yy,w,h,14,.9f,ColorUtil.scaleAlpha(0xffe6f4ff,(.26f+.54f*hv)*alpha));
        ctx.fillRoundedRect(x+14,yy+14,36,36,11,ColorUtil.scaleAlpha(primaryStyle?0xfffdfefe:0xff1a1e26,.93f*alpha));
        ctx.drawIcon(icon,x+32,yy+32,21+2*hv,ColorUtil.scaleAlpha(accent,alpha));
        float copy = languageReveal.getValue();
        float copyX = x + 15 + 2*hv + 4*(1-copy);
        float fade = alpha * (.54f + .46f * copy);
        ctx.drawBoldText(title,copyX,yy+79,14,ColorUtil.scaleAlpha(accent,fade));
        ctx.drawText(subtitle,copyX,yy+104,10.5f,ColorUtil.scaleAlpha(primaryStyle?0xff465166:0xffb3becf,fade));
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
        ctx.fillRoundedRect(x+3,y+2,w-6,h-4,9,ColorUtil.scaleAlpha(0xffcadcff,alpha*.08f*hovT));
        if (icon == PulseIcon.MUSIC) {
            ctx.fillPill(x+w-34,y+h/2-6,23,12,ColorUtil.scaleAlpha(ColorUtil.lerp(0xff3d4a62,0xff89dffd,on),alpha));
            ctx.fillCircle(x+w-28+11*on,y+h/2,4.2f,ColorUtil.scaleAlpha(ColorUtil.lerp(0xffdadfe7,0xff10151d,on),alpha));
            if (on>.01f) for(int i=0;i<4;i++) {
                float bar=6+3.6f*(float)Math.sin(ambientTime*6+i*1.7f);
                ctx.fillPill(x+w-54+3*i,y+h/2-bar*.5f,1.7f,bar,ColorUtil.scaleAlpha(0xff8ddbff,on*alpha));
            }
        } else {
            ctx.fillRoundedRect(x+w-36,y+h/2-8,27,16,5,ColorUtil.scaleAlpha(0xffbedfff,.115f*alpha));
            ctx.drawCenteredText(PulseLocalization.isEnglish()?"EN":"RU",x+w-22.5f,y+h/2,9,ColorUtil.scaleAlpha(0xffc3d8f8,alpha),true);
        }
        ctx.drawIcon(icon, x + 17, y + h/2, 14 + hovT,
                ColorUtil.scaleAlpha(ColorUtil.lerp(0xffa8c3ee, scheme.primary(),focus),alpha));
        MenuFrame.label(ctx, ctx.truncateText(text, w - 66, 11, false), x + 33 + hovT*1.5f, y + h/2, 11,
                ColorUtil.scaleAlpha(ColorUtil.lerp(0xffc2c9d4,scheme.onSurface(),focus),alpha));
        if (alpha < .24f) return;
        hitRects.add(new HitRect(x, y, w, h, onClick));
    }

    private void renderMenuButton(
            PulseDrawContext ctx, String key,
            String label, PulseIcon icon,
            float x, float y, float w, float h, float radius,
            float mx, float my, float alpha, float dt, Runnable onClick
    ) {
        boolean hov = mx >= x && mx <= x + w && my >= y && my <= y + h;
        float hovT = updateHover(key, hov, dt);

        int ripCol = switch(icon) {
            case PLAYER -> 0xff89e4c9;
            case LANGUAGE -> 0xffc6afff;
            case EXIT -> 0xffffa4ae;
            default -> 0xff91caff;
        };
        int fg=ColorUtil.scaleAlpha(ColorUtil.lerp(0xffe6edf9,ripCol,hovT*.8f),alpha);
        int accent=ColorUtil.scaleAlpha(ripCol,alpha);
        ctx.fillRoundedRectGradientH(x+3,y+1,w-6,h-2,radius,ColorUtil.scaleAlpha(accent,.14f*hovT),
                ColorUtil.scaleAlpha(accent,.03f*hovT));
        ctx.fillRoundedRect(x+9,y+h/2-12,24,24,8,ColorUtil.scaleAlpha(accent,.115f+.105f*hovT));
        ctx.strokeRoundedRect(x+9,y+h/2-12,24,24,8,.65f,ColorUtil.scaleAlpha(accent,.16f+.28f*hovT));
        ctx.drawIcon(icon,x+21,y+h/2,14+hovT,accent);
        float textSize = w < 150 ? 9 : 11.5f;
        MenuFrame.label(ctx, ctx.truncateText(label,w-63,textSize,false),x+39+1.5f*hovT+3*(1-languageReveal.getValue()),
                y+h/2,textSize,ColorUtil.scaleAlpha(fg,.58f+.42f*languageReveal.getValue()));
        float ax = x + w - 14 + 2.5f*hovT;
        accent=ColorUtil.scaleAlpha(accent,.5f+.5f*hovT);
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
        if (event.button() == InputConstants.MOUSE_BUTTON_RIGHT && !nicknameOpen && nicknameEnter.getValue() <= .02f
                && offlineSettingsButton != null && offlineSettingsButton.contains(mx,my)) {
            offlineSettingsButton.onClick.run();
            return true;
        }
        if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
            for (int i = hitRects.size() - 1; i >= 0; i--) {
                HitRect hr = hitRects.get(i);
                if (hr.contains(mx, my)) {
                    hr.onClick.run();
                    return true;
                }
            }
        }
        return nicknameOpen || nicknameEnter.getValue() > .02f || super.mouseClicked(event, doubled);
    }

    private HitRect offlineSettingsButton;

    private void openOfflineSettings() {
        if (this.minecraft != null && this.minecraft.gui != null) {
            nick = minecraft.getUser().getName();
            namePage = 0;
            namesError = false;
            savedNames = new SavedNames(net.fabricmc.loader.api.FabricLoader.getInstance()
                    .getConfigDir().resolve("workutadlc-names.txt"));
            try { savedNames.load(); }
            catch (java.io.IOException error) { namesError = true; }
            visibleNames = savedNames.list();
            proxyText = GameProxy.input();
            proxyFocus = false;
            proxyError = false;
            selectedNick = true;
            nicknameOpen = true;
            refreshProxyLabel();
            altFocus.snapTo(0);
            nicknameEnter.setTarget(1);
            minecraft.onTextInputFocusChange(this,true);
            hitRects.clear();
        }
    }

    private final SpringAnimation nicknameEnter = new SpringAnimation(0,SpringAnimation.EFFECTS_DEFAULT);
    private final SpringAnimation altFocus = new SpringAnimation(0,SpringAnimation.EFFECTS_FAST);
    private final SpringAnimation nickReveal = new SpringAnimation(1,SpringAnimation.EFFECTS_FAST);
    private final SpringAnimation altError = new SpringAnimation(0,SpringAnimation.EFFECTS_DEFAULT);
    private SavedNames savedNames;
    private List<String> visibleNames = List.of();
    private int namePage;
    private boolean namesError;
    private String nick = "", proxyText = "", displayedProxy = "";
    private boolean nicknameOpen, selectedNick, proxyFocus, proxyError;
    private java.util.concurrent.CompletableFuture<GameProxy> resolving;

    private void refreshProxyLabel() {
        String masked = GameProxy.masked(proxyText);
        displayedProxy = masked.substring(Math.max(0, masked.length()-64));
    }

    private void closeNick() {
        nicknameOpen = false;
        nicknameEnter.setTarget(0);
        resolving = null;
        proxyText = "";
        hitRects.clear();
        minecraft.onTextInputFocusChange(this,false);
    }

    private void submitNick() {
        if (resolving != null || !SessionNickname.valid(nick) || minecraft.level != null) return;
        String raw = proxyText;
        if (raw.equals(GameProxy.input()) || raw.isBlank()) {
            if (raw.isBlank()) GameProxy.apply(null);
            SessionNickname.apply(minecraft.getUser(),nick);
            closeNick();
            return;
        }
        proxyError = false;
        resolving = java.util.concurrent.CompletableFuture.supplyAsync(() -> {
            try { return GameProxy.parse(raw); }
            catch (Exception invalid) { throw new java.util.concurrent.CompletionException(invalid); }
        }).orTimeout(6,java.util.concurrent.TimeUnit.SECONDS);
        var request = resolving;
        request.whenComplete((proxy,error) -> minecraft.execute(() -> {
            if (request != resolving || !nicknameOpen) return;
            resolving = null;
            if (error != null) {
                proxyError = proxyFocus = selectedNick = true;
                return;
            }
            GameProxy.apply(proxy);
            SessionNickname.apply(minecraft.getUser(),nick);
            closeNick();
        }));
    }

    private void appendNick(String value) {
        if (value.isEmpty() || resolving != null) return;
        String next = (selectedNick ? "" : proxyFocus ? proxyText : nick)+value;
        if (proxyFocus) {
            if (next.length()>768 || !next.matches("[ -~]+")) return;
            proxyText = next;
            refreshProxyLabel();
            proxyError = false;
        } else {
            if (!next.matches("[A-Za-z0-9_]{1,16}")) return;
            nick = next;
        }
        selectedNick = false;
    }

    @Override public boolean charTyped(CharacterEvent e) {
        if (!nicknameOpen) return super.charTyped(e);
        appendNick(e.codepointAsString());
        return true;
    }

    private void altButton(PulseDrawContext c, String key, String label, float x, float y, float w,
                           float mx, float my, float dt, float a, boolean primary, Runnable action) {
        boolean needsName = primary || key.equals("names:add");
        boolean enabled = resolving == null && (!needsName || SessionNickname.valid(nick));
        float focus = updateHover(key,enabled && mx>=x && mx<x+w && my>=y && my<y+28,dt);
        int background = primary ? ColorUtil.lerp(0xffdae5fd,0xfff5f8ff,focus)
                : ColorUtil.lerp(0xff292d36,0xff404753,focus);
        int ink = primary ? 0xff11131a : 0xfff4f6ff;
        if (!enabled && resolving == null) a *= .42f;
        c.fillRoundedRect(x,y-focus,w,28,8,ColorUtil.scaleAlpha(background,a));
        if (primary && resolving != null) {
            c.fillRingSector(x+w/2,y+14,5,6.5f,(ambientTime*290)%360,118,1,ColorUtil.scaleAlpha(ink,a));
        } else {
            c.drawCenteredText(label,x+w/2,y+14-focus,10,ColorUtil.scaleAlpha(ink,a),true);
        }
        if (enabled) hitRects.add(new HitRect(x,y,w,28,()->{
            if (resolving == null) { playUiClick(); action.run(); }
        }));
    }

    private void altField(PulseDrawContext c, float x, float y, float w, boolean proxy, float focus, float a) {
        boolean active = proxyFocus == proxy;
        String value = proxy ? displayedProxy : nick;
        boolean empty = value.isEmpty();
        if (empty) value = proxy ? "host:port  /  host:port:user:password" : "3–16  ·  A–Z  a–z  0–9  _";
        c.fillRoundedRect(x,y,w,28,8,ColorUtil.scaleAlpha(0xff101218,a));
        int edge = ColorUtil.lerp(0xff343844,0xffa5c5fc,focus);
        if (proxy == proxyError) edge = ColorUtil.lerp(edge,0xffff9292,altError.getValue());
        c.strokeRoundedRect(x,y,w,28,8,1,ColorUtil.scaleAlpha(edge,a));
        if (focus>.01f) c.fillPill(x+w/2-(w-20)*focus/2,y+27,(w-20)*focus,1,ColorUtil.scaleAlpha(edge,focus*a));
        float length = empty ? 0 : c.measureText(value,10);
        float visible = Math.min(w-24,length);
        float offset = proxy ? 0 : 3*(1-nickReveal.getValue());
        if (active && selectedNick && visible>0)
            c.fillRoundedRect(x+8,y+6,visible+4,16,3,ColorUtil.scaleAlpha(0xff354b69,focus*a));
        // Scroll to the caret without repeatedly slicing and measuring long addresses.
        if (length > visible) c.pushScissor(x+10,y,w-22,28);
        MenuFrame.label(c,value,x+10+visible-length,y+14+offset,10,
                ColorUtil.scaleAlpha(empty?0xff81889b:0xfff4f6ff,a*(1-offset*.15f)));
        if (length > visible) c.popScissor();
        if (active && (!selectedNick || empty) && resolving==null) {
            float blink = Motion.smooth(.5f+.8f*(float)Math.sin(ambientTime*6.2f));
            c.fillRect(x+11+visible,y+7,1,14,ColorUtil.scaleAlpha(0xffe6edff,blink*a));
        }
        if (resolving == null) hitRects.add(new HitRect(x,y,w,28,()->{proxyFocus=proxy; selectedNick=true;}));
    }

    private void changeNick(String name) {
        nick = name;
        proxyFocus = false;
        selectedNick = true;
        nickReveal.snapTo(0);
        nickReveal.setTarget(1);
    }

    private void updateNames(String name, boolean save) {
        try {
            savedNames.update(name,save);
            visibleNames = savedNames.list();
            namePage = save ? 0 : Math.min(namePage, Math.max(0,(visibleNames.size()-1)/4));
        } catch (java.io.IOException error) {
            namesError = true;
        }
    }

    private void renderSavedNames(PulseDrawContext c, float x, float y, float mx, float my, float dt, boolean en, float a) {
        int muted = ColorUtil.scaleAlpha(0xffadb4c6,a);
        c.fillRect(x-17,y+15,1,220,ColorUtil.scaleAlpha(0xff393e48,a));
        c.drawBoldText(en?"Saved names":"Мои ники",x,y+15,12,ColorUtil.scaleAlpha(0xfff5f7ff,a));
        if (namesError) {
            MenuFrame.label(c,en?"File unavailable":"Файл недоступен",x,y+56,10,ColorUtil.scaleAlpha(0xffff9292,a));
        } else {
            altButton(c,"names:add",en?"+ Save":"+ В список",x,y+39,109,mx,my,dt,a, false,
                    () -> updateNames(nick,true));
            int start = namePage*4;
            for (int i=0; i<4 && start+i<visibleNames.size(); i++) {
                String value = visibleNames.get(start+i);
                float top = y+73+i*32;
                altButton(c,"names:pick"+i,c.truncateText(value,112,10,true),x,top,126,mx,my,dt,a,false,()->changeNick(value));
                if (value.equalsIgnoreCase(nick)) c.strokeRoundedRect(x,top,126,28,8,1,ColorUtil.scaleAlpha(0xffaecbff,a));
                altButton(c,"names:remove"+i,"×",x+130,top,26,mx,my,dt,a,false,()->updateNames(value,false));
            }
            if (visibleNames.isEmpty()) {
                MenuFrame.label(c,en?"Enter a name and":"Введи ник и нажми",x,y+106,10,muted);
                MenuFrame.label(c,en?"press + Save":"«+ В список»",x,y+121,10,muted);
            }
            if (namePage>0) altButton(c,"names:prev","<",x+112,y+39,20,mx,my,dt,a,false,()->namePage--);
            if (start+4<visibleNames.size()) altButton(c,"names:next",">",x+136,y+39,20,mx,my,dt,a,false,()->namePage++);
        }
        altButton(c,"alt:accounts",en?"Accounts":"Аккаунты",x,y+202,156,mx,my,dt,a,false,()->{
            if (minecraft.level == null) minecraft.gui.setScreen(new ru.vidtu.ias.screen.AccountScreen(this));
        });
    }

    private void renderNickname(PulseDrawContext c,float cx,float cy,float mx,float my,float dt,boolean en,float t) {
        if (t <= .01f) return;
        float x = cx-279, y = cy-125+13*(1-t);
        float a = Motion.smooth(t);
        c.fillRoundedRect(cx-WIDTH/2,cy-HEIGHT/2,WIDTH,HEIGHT,22,ColorUtil.scaleAlpha(0xff040508,.80f*t));
        c.drawElevationShadow(x,y,558,250,16,4,ColorUtil.scaleAlpha(0x99000000,a));
        c.fillRoundedRectGradientV(x,y,558,250,16,ColorUtil.scaleAlpha(0xff20232b,a),ColorUtil.scaleAlpha(0xff15171d,a));
        c.strokeRoundedRect(x,y,558,250,16,.8f,ColorUtil.scaleAlpha(0xff465164,a));
        c.drawIcon(PulseIcon.PLAYER,x+24,y+22,13+2*t,ColorUtil.scaleAlpha(0xffaecbff,a));
        c.drawBoldText("Alt Manager",x+39,y+12,15,ColorUtil.scaleAlpha(0xfff5f7ff,a));
        float close = updateHover("alt:close",Math.abs(mx-x-535)<15 && Math.abs(my-y-21)<15,dt);
        if (close>.01f) c.fillCircle(x+535,y+21,11*close,ColorUtil.scaleAlpha(0xffafcaff,a*.14f*close));
        c.drawIcon(PulseIcon.CLOSE,x+535,y+21,12+close,ColorUtil.scaleAlpha(0xffd5d9e3,a));
        hitRects.add(new HitRect(x+520,y+6,30,30,this::closeNick));
        renderSavedNames(c,x+384,y,mx,my,dt,en,a);
        boolean valid = SessionNickname.valid(nick);
        altFocus.setTarget(proxyFocus ? 1 : 0);
        altError.setTarget(proxyError || !valid ? 1 : 0);
        float error = altError.update(dt);
        float focus = altFocus.update(dt);
        nickReveal.update(dt);
        float first = Motion.stagger(t,.10f), second = Motion.stagger(t,.22f), last = Motion.stagger(t,.32f);
        float row = y + 4*(1-first);
        int muted=0xffadb4c6;
        MenuFrame.label(c,en?"Session nickname":"Ник на этот запуск",x+18,row+52,10,ColorUtil.scaleAlpha(muted,first));
        altField(c,x+18,row+64,212,false,1-focus,first);
        altButton(c,"alt:random",en?"Random":"Случайный",x+238,row+64,112,mx,my,dt,first,false,
                ()->changeNick(SessionNickname.generate(java.util.concurrent.ThreadLocalRandom.current(),nick)));
        row = y + 5*(1-second);
        MenuFrame.label(c,"SOCKS5  ·  "+(en?"optional":"необязательно"),x+18,row+111,10,ColorUtil.scaleAlpha(muted,second));
        altField(c,x+18,row+123,270,true,focus,second);
        altButton(c,"alt:clear",en?"Clear":"Убрать",x+296,row+123,54,mx,my,dt,second,false,()->{
            proxyText=""; refreshProxyLabel(); proxyError=false;
        });
        String hint=proxyError ? (en?"Check proxy address and port":"Проверь адрес и порт прокси")
                : !valid ? (en?"Use 3–16 letters, numbers or _":"Введи 3–16 латинских букв, цифр или _")
                : (en?"Offline name only. For Microsoft sign-in, open Accounts."
                      :"Ник для офлайн-игры. Вход через Microsoft — в «Аккаунтах».");
        row = y + 6*(1-last);
        MenuFrame.label(c,hint,x+18,row+174,9,ColorUtil.scaleAlpha(ColorUtil.lerp(muted,0xffff9292,error),last));
        altButton(c,"alt:original",en?"Original name":"Исходный ник",x+18,row+202,133,mx,my,dt,last,false,
                ()->changeNick(SessionNickname.original(minecraft.getUser())));
        altButton(c,"alt:apply",en?"Apply":"Применить",x+160,row+202,190,mx,my,dt,last,true,this::submitNick);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (nicknameOpen) {
            int key = event.key();
            if (resolving != null && key != InputConstants.KEY_ESCAPE) return true;
            if (key == InputConstants.KEY_ESCAPE) closeNick();
            else if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) submitNick();
            else if (event.hasControlDown() && key == InputConstants.KEY_A) selectedNick = true;
            else if (key == InputConstants.KEY_TAB) { proxyFocus = !proxyFocus; selectedNick = true; }
            else if (event.isPaste()) appendNick(minecraft.keyboardHandler.getClipboard().strip());
            else if (event.hasControlDown() && key == InputConstants.KEY_C && !proxyFocus) minecraft.keyboardHandler.setClipboard(nick);
            else if (key == InputConstants.KEY_BACKSPACE || (selectedNick && key == InputConstants.KEY_DELETE)) {
                if (proxyFocus) {
                    proxyText = MenuSearch.backspace(proxyText,selectedNick || event.hasControlDown());
                    refreshProxyLabel();
                    proxyError = false;
                } else nick = MenuSearch.backspace(nick,selectedNick || event.hasControlDown());
                selectedNick = false;
            }
            return true;
        }
        return super.keyPressed(event);
    }

    private void playUiClick() {
        ClientSoundModule cs = ModuleManager.getInstance().getClientSound();
        if (cs != null) {
            cs.playUiClick();
        }
    }
}
