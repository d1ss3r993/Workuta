package dev.workutadlc.gui;

import com.mojang.blaze3d.platform.InputConstants;
import dev.workutadlc.config.PulseConfig;
import dev.workutadlc.media.MenuMusicPlayer;
import dev.workutadlc.module.ModuleManager;
import dev.workutadlc.module.PanicManager;
import dev.workutadlc.module.impl.ClientSoundModule;
import dev.workutadlc.render.ColorUtil;
import dev.workutadlc.render.PulseDrawContext;
import dev.workutadlc.render.PulseIcon;
import dev.workutadlc.render.ThemeEmblemRenderer;
import dev.workutadlc.render.anim.RippleEffect;
import dev.workutadlc.render.anim.SpringAnimation;
import dev.workutadlc.theme.M3ColorScheme;
import dev.workutadlc.theme.M3ThemeManager;
import dev.workutadlc.theme.MenuBackdrop;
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
import java.util.concurrent.ThreadLocalRandom;

/**
 * Custom Material You Expressive main menu GUI with live seasonal particle ambiance,
 * theme/language quick controls, spring hover physics and clipped ripples.
 */
public final class WorkutaDLCMainMenuScreen extends Screen {

    private record HitRect(float x, float y, float w, float h, Runnable onClick) {
        boolean contains(float mx, float my) {
            return mx >= x && mx <= x + w && my >= y && my <= y + h;
        }
    }

    private static final class SeasonalParticle {
        float xNorm;
        float yNorm;
        float vx;
        float vy;
        float size;
        float phase;
        float alpha;
        boolean secondaryTint;

        void initRandom(ThreadLocalRandom rng, boolean spreadY) {
            xNorm = rng.nextFloat();
            yNorm = spreadY ? rng.nextFloat() : -0.04f;
            vx = (rng.nextFloat() - 0.5f) * 0.045f;
            vy = 0.025f + rng.nextFloat() * 0.045f;
            size = 1.6f + rng.nextFloat() * 2.8f;
            phase = rng.nextFloat() * 6.283185f;
            alpha = 0.24f + rng.nextFloat() * 0.42f;
            secondaryTint = rng.nextBoolean();
        }
    }

    private static final int PARTICLE_COUNT = 48;

    private final SpringAnimation openAnim = new SpringAnimation(0.86f, SpringAnimation.SPATIAL_DEFAULT);
    private final Map<String, SpringAnimation> hoverAnims = new HashMap<>();
    private final List<HitRect> hitRects = new ArrayList<>(16);
    private final List<RippleEffect> ripples = new ArrayList<>(8);
    private final SeasonalParticle[] particles = new SeasonalParticle[PARTICLE_COUNT];

    private MenuFrame.Transform transform = MenuFrame.Transform.centered(0, 0, 1, 0);
    private long lastFrameNanos;
    private float ambientTime;
    private static final MenuBackdrop[] SCENES = MenuBackdrop.values();
    private MenuBackdrop previousScene;
    private float sceneMix = 1;
    private float driftX, driftY;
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
        // The hero emblem sits 222 dp left and 89 dp above the panel center.
        float x = w / 2 - 222 * transform.scale() * t;
        float y = Mth.lerp(t, h / 2 - Math.min(w,h)*.025f, h / 2 + transform.slideY() - 89 * transform.scale());
        float size = Mth.lerp(t, Math.min(w,h)*.21f, 84 * transform.scale());
        ThemeEmblemRenderer.drawW(ctx,theme.getScheme(),x,y,size,1);
    }

    public WorkutaDLCMainMenuScreen() {
        super(Component.literal("WorkutaDLC Main Menu"));
        this.openAnim.setTarget(1.0f);
        ThreadLocalRandom rng = ThreadLocalRandom.current();
        for (int i = 0; i < PARTICLE_COUNT; i++) {
            SeasonalParticle p = new SeasonalParticle();
            p.initRandom(rng, true);
            particles[i] = p;
        }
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
        super.removed();
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor extractor, int mouseX, int mouseY, float delta) {
        // The title paints its own full-screen wallpaper with the rest of the menu below.
    }

    private void drawScene(PulseDrawContext ctx, MenuBackdrop scene, float width, float height,
                           float mouseX, float mouseY, float dt) {
        float follow = 1 - (float)Math.exp(-4.2f * dt);
        driftX += (Mth.clamp(.5f - mouseX / width, -.5f, .5f) - driftX) * follow;
        driftY += (Mth.clamp(.5f - mouseY / height, -.5f, .5f) - driftY) * follow;
        float scale = MenuBackdrop.coverScale(width, height);
        float w = MenuBackdrop.WIDTH * scale, h = MenuBackdrop.HEIGHT * scale;
        float x = (width-w)*.5f + width*.018f*driftX;
        float y = (height-h)*.5f + height*.018f*driftY;
        sceneMix = Math.min(1, sceneMix + dt / .42f);
        if (sceneMix < 1 && previousScene != null) {
            ctx.drawTexture(previousScene.texture,x,y,w,h);
        } else previousScene = null;
        ctx.drawTexture(scene.texture,x,y,w,h,sceneMix*sceneMix*(3-2*sceneMix));
        ctx.fillRoundedRect(0,0,width,height,0,0,0,0,
                0x17040b15,0x72040b15,0x72040b15,0x17040b15);
    }

    private void drawScenePicker(PulseDrawContext ctx, M3ThemeManager theme, float x, float y,
                                 float mx, float my, float alpha, float dt, boolean english) {
        MenuBackdrop current = theme.getMenuBackdrop();
        float left = x;
        ctx.fillRoundedRect(x,y,162,30,10,ColorUtil.scaleAlpha(0xff08101e,.68f*alpha));
        ctx.strokeRoundedRect(x,y,162,30,10,.65f,ColorUtil.scaleAlpha(current.accent,.23f*alpha));
        for (MenuBackdrop scene : SCENES) {
            boolean chosen = scene == current;
            float w = chosen ? 92 : 29;
            float bx = left+4;
            boolean over = mx>=bx && mx<bx+w && my>=y+3 && my<y+27;
            float hover = updateHover(scene.name(),over,dt);
            int tint = ColorUtil.scaleAlpha(scene.accent,alpha);
            ctx.fillRoundedRect(bx,y+3,w,24,7,ColorUtil.scaleAlpha(tint,(chosen?.15f:0)+hover*.09f));
            ctx.drawIcon(scene.icon,bx+14.5f,y+15,14+hover,tint);
            if (chosen) MenuFrame.label(ctx,english?scene.en:scene.ru,bx+28,y+15,10.5f,tint);
            hitRects.add(new HitRect(bx,y+3,w,24,()->{
                if (theme.getMenuBackdrop() == scene) return;
                previousScene = theme.getMenuBackdrop();
                sceneMix = 0;
                theme.setMenuBackdrop(scene);
                PulseConfig.getInstance().markDirty();
                playUiClick();
            }));
            left += w+2;
        }
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor extractor, int mouseX, int mouseY, float delta) {
        long now = System.nanoTime();
        float dt = lastFrameNanos == 0L ? 0.016f : Math.min(0.05f, (now - lastFrameNanos) / 1_000_000_000.0f);
        lastFrameNanos = now;
        ambientTime += dt;

        M3ThemeManager theme = M3ThemeManager.getInstance();
        theme.update(dt);
        M3ColorScheme scheme = theme.getScheme();

        float open = Mth.clamp(openAnim.update(dt), 0.0f, 1.06f);
        boolean revealing = loadingProgress >= 0;
        if (revealing) open = MenuLoading.ease((loadingProgress - .19f) / .79f);
        loadingProgress = -1;
        float alpha = Mth.clamp(open, 0.0f, 1.0f);

        float dpiScale = theme.getEffectiveDpiScale();
        PulseDrawContext ctx = new PulseDrawContext(extractor, dpiScale);
        float lw = ctx.getLogicalWidth();
        float lh = ctx.getLogicalHeight();

        hitRects.clear();

        MenuBackdrop scene = theme.getMenuBackdrop();
        drawScene(ctx, scene, lw, lh, mouseX, mouseY, dt);

        // Dynamic Seasonal Atmosphere (particles + winter BGM, independent of client theme)
        SeasonalTheme.Season activeSeason = theme.getActiveSeason();
        boolean playBgm = MenuMusicPlayer.shouldPlayWinterMenuMusic(
                true, activeSeason, theme.isMenuMusicEnabled(), PanicManager.isPanicked()
        );
        MenuMusicPlayer.getInstance().syncWinterMenuMusic(this.minecraft, playBgm, 0.45f);

        if (activeSeason != null) {
            renderSeasonalParticles(ctx, activeSeason, lw, lh, dt, alpha);
        }

        float cardW = 646, cardH = 352;
        float fit = Math.min(.88f, Math.min((lw - 16) / cardW, (lh - 16) / cardH));
        float cx = (lw - cardW) * 0.5f;
        float cy = (lh - cardH) * 0.5f;
        float heroW = 202;

        transform = new MenuFrame.Transform(lw/2, lh/2, fit * (.96f + .04f * Math.min(open, 1)), (1-open)*10);
        float mx = transform.localX(mouseX);
        float my = transform.localY(mouseY);
        transform.push(ctx);

        boolean en = PulseLocalization.isEnglish();
        int text = ColorUtil.scaleAlpha(scheme.onSurface(), alpha);
        int muted = ColorUtil.scaleAlpha(scheme.onSurfaceVariant(), alpha);
        float brandCx = cx + heroW / 2;
        ctx.drawElevationShadow(cx, cy, cardW, cardH, 22, 4, ColorUtil.scaleAlpha(scheme.shadow(), .82f * alpha));
        int glass = ColorUtil.lerp(scheme.surface(), scene.accent, theme.isDarkMode() ? .038f : .012f);
        ctx.drawPanel(cx, cy, cardW, cardH, 22, glass, theme.getEffectiveMenuSurfaceAlpha() * alpha);
        ctx.fillRoundedRect(cx, cy, heroW, cardH, 22, 0, 0, 22,
                ColorUtil.scaleAlpha(ColorUtil.lerp(scheme.surfaceContainerLowest(), scheme.primary(), .095f), .68f * alpha));
        ctx.strokePanel(cx, cy, cardW, cardH, 22, .85f, ColorUtil.scaleAlpha(theme.isDarkMode() ? scene.accent : scheme.onSurface(), .22f * alpha));
        ctx.drawGlassSheen(cx,cy,cardW,cardH,22,alpha);
        float sweep=.5f+.5f*(float)Math.sin(ambientTime*.48f);
        float sx=cx+88+(cardW-176)*sweep;
        ctx.beginGlowBatch();
        ctx.drawGlowSprite(sx,cy+2,83,9,ColorUtil.scaleAlpha(0xfffafaff,.33f*alpha),
                dev.workutadlc.render.GlowBatchRenderState.MODE_ORB,2.4f);
        ctx.drawGlowSprite(cx+cardW-56,cy+cardH-2,45,7,ColorUtil.scaleAlpha(scheme.primary(),.36f*alpha),
                dev.workutadlc.render.GlowBatchRenderState.MODE_ORB,2.2f);
        ctx.endGlowBatch();
        int accent = theme.isDarkMode() ? scene.accent : scheme.primary();
        ctx.fillRect(cx+heroW,cy+18,1,cardH-36,ColorUtil.scaleAlpha(scheme.outlineVariant(),.44f*alpha));
        ctx.drawShadow(brandCx-35,cy+53,70,70,35,48,0,ColorUtil.scaleAlpha(accent,.23f*alpha));
        if (!revealing) ThemeEmblemRenderer.drawW(ctx,scheme,brandCx,cy+87,84,alpha);
        ctx.drawCenteredText("WorkutaDLC",brandCx,cy+155,21,text,true);
        ctx.drawCenteredText("Fabric   /   26.3",brandCx,cy+177,10,muted,false);
        float chipX=cx+15,chipW=heroW-30,chipH=29;
        float langY=cy+cardH-47,themeY=langY-34;
        float bgmY=theme.isLiquidGlass()?themeY:themeY-34;

        if (activeSeason == SeasonalTheme.Season.WINTER) {
            boolean musOn = theme.isMenuMusicEnabled();
            String musLabel = musOn ? (en ? "Music: On" : "Музыка: Вкл") : (en ? "Music: Off" : "Музыка: Выкл");
            renderChip(ctx, scheme, "chip:bgm", musLabel, PulseIcon.MUSIC, chipX, bgmY, chipW, chipH,
                    musOn, mx, my, alpha, dt, () -> {
                        theme.setMenuMusicEnabled(!musOn);
                        PulseConfig.getInstance().markDirty();
                        playUiClick();
                    });
        }
        if (!theme.isLiquidGlass()) {
            String darkLabel = theme.isDarkMode() ? (en ? "Dark theme" : "Тёмная тема") : (en ? "Light theme" : "Светлая тема");
            renderChip(ctx, scheme, "chip:dark", darkLabel, theme.isDarkMode() ? PulseIcon.MOON : PulseIcon.SUN,
                    chipX, themeY, chipW, chipH, false, mx, my, alpha, dt, () -> {
                        theme.toggleDarkMode();
                        PulseConfig.getInstance().markDirty();
                        playUiClick();
                        addRipple(mx, my, chipX, themeY, chipW, chipH, chipH * 0.5f, scheme.secondary());
                    });
        }
        String langLabel = en ? "English" : "Русский";
        renderChip(ctx, scheme, "chip:lang", langLabel, PulseIcon.LANGUAGE, chipX, langY, chipW, chipH,
                false, mx, my, alpha, dt, () -> {
                    PulseLocalization.toggleLanguage();
                    playUiClick();
                    addRipple(mx, my, chipX, langY, chipW, chipH, chipH * 0.5f, scheme.secondary());
                });

        // Right Action Panel
        float rx = cx + heroW + 24.0f;
        float rw = cardW - heroW - 48.0f;
        MenuFrame.label(ctx, en ? "Play" : "Играть", rx, cy + 36.0f, 19.0f, text);
        MenuFrame.label(ctx, en ? "Choose a world or a server" : "Выберите мир или сервер", rx, cy + 58.0f, 10.5f, muted);

        drawScenePicker(ctx,theme,rx+rw-162,cy+29,mx,my,alpha,dt,en);

        // Two primary hero cards: Singleplayer & Multiplayer
        float heroBtnY = cy + 80.0f;
        float heroBtnH = 58.0f;
        float gap = 9.0f;
        float halfW = (rw - gap) * 0.5f;

        drawHeroActionCard(ctx, scheme, "btn:single",
                en ? "Singleplayer" : "Одиночная игра",
                en ? "Local worlds & survival" : "Локальные миры и выживание",
                PulseIcon.WORLD, rx, heroBtnY, rw, heroBtnH, false, mx, my, alpha, dt, () -> {
                    playUiClick();
                    if (this.minecraft != null && this.minecraft.gui != null) {
                        this.minecraft.gui.setScreen(new SelectWorldScreen(this));
                    }
                });

        drawHeroActionCard(ctx, scheme, "btn:multi",
                en ? "Multiplayer" : "Сетевая игра",
                en ? "Join servers & PvP arenas" : "Серверы и PvP-арены",
                PulseIcon.ONLINE, rx, heroBtnY+heroBtnH+gap, rw, heroBtnH, true, mx, my, alpha, dt, () -> {
                    playUiClick();
                    if (this.minecraft != null && this.minecraft.gui != null) {
                        this.minecraft.gui.setScreen(new JoinMultiplayerScreen(this));
                    }
                });

        // Secondary Preference Row Cards
        float listY = heroBtnY + 2*heroBtnH + gap + 33;
        float rowH = 41.0f;
        float rowGap = 8.0f;
        MenuFrame.label(ctx, en ? "Settings & System" : "Настройки и система", rx + 4.0f, listY - 10.0f, 10.0f, muted);

        renderMenuButton(ctx, scheme, "btn:opts",
                en ? "Options" : "Настройки игры",
                PulseIcon.MISC, rx, listY, halfW, rowH, 10.0f, 0, mx, my, alpha, dt, () -> {
                    playUiClick();
                    if (this.minecraft != null && this.minecraft.gui != null) {
                        this.minecraft.gui.setScreen(new OptionsScreen(this, this.minecraft.options));
                    }
                });
        renderMenuButton(ctx, scheme, "btn:language",
                en ? "Language" : "Язык клиента",
                PulseIcon.LANGUAGE, rx + halfW + gap, listY, halfW, rowH, 10.0f, 0, mx, my, alpha, dt, () -> {
                    playUiClick();
                    if (this.minecraft != null && this.minecraft.gui != null) {
                        this.minecraft.gui.setScreen(new LanguageSelectScreen(this, this.minecraft.options, this.minecraft.getLanguageManager()));
                    }
                });
        renderMenuButton(ctx, scheme, "btn:access",
                en ? "Accessibility" : "Спец. возможности",
                PulseIcon.ACCESSIBILITY, rx, listY + rowH + rowGap, halfW, rowH, 10.0f, 0, mx, my, alpha, dt, () -> {
                    playUiClick();
                    if (this.minecraft != null && this.minecraft.gui != null) {
                        this.minecraft.gui.setScreen(new AccessibilityOptionsScreen(this, this.minecraft.options));
                    }
                });
        renderMenuButton(ctx, scheme, "btn:quit",
                en ? "Quit Game" : "Выйти из игры",
                PulseIcon.EXIT, rx + halfW + gap, listY + rowH + rowGap, halfW, rowH, 10.0f, 3, mx, my, alpha, dt, () -> {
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

    private void drawHeroActionCard(
            PulseDrawContext ctx, M3ColorScheme scheme, String key,
            String title, String subtitle, PulseIcon icon,
            float x, float y, float w, float h, boolean primaryStyle,
            float mx, float my, float alpha, float dt, Runnable onClick
    ) {
        boolean hovered = mx >= x && mx <= x + w && my >= y && my <= y + h;
        SpringAnimation anim = hoverAnims.computeIfAbsent(key, k -> new SpringAnimation(0.0f, SpringAnimation.SPATIAL_FAST));
        anim.setTarget(hovered ? 1.0f : 0.0f);
        float hv = Mth.clamp(anim.update(dt), 0.0f, 1.0f);

        int accent = primaryStyle ? scheme.primary() : scheme.tertiary();
        if (M3ThemeManager.getInstance().isDarkMode() && !primaryStyle) accent = M3ThemeManager.getInstance().getMenuBackdrop().accent;
        int bg = ColorUtil.lerp(scheme.surfaceContainerLow(), accent, .055f+.09f*hv);
        ctx.fillRoundedRect(x,y,w,h,11,ColorUtil.scaleAlpha(bg,.82f*alpha));
        ctx.drawGlassSheen(x,y,w,h,11,(.55f+hv)*alpha);
        if(hv>.01f) ctx.drawShadow(x+9,y+9,40,40,17,14,0,ColorUtil.scaleAlpha(accent,.24f*alpha*hv));
        ctx.strokeRoundedRect(x,y,w,h,11,.75f,ColorUtil.scaleAlpha(accent,(.12f+.42f*hv)*alpha));
        ctx.fillRoundedRect(x+11,y+11,36,36,10,ColorUtil.scaleAlpha(accent,.16f*alpha));
        ctx.drawIcon(icon,x+29,y+29,20+hv,ColorUtil.scaleAlpha(accent,alpha));
        ctx.drawBoldText(title,x+60,y+12,13,ColorUtil.scaleAlpha(scheme.onSurface(),alpha));
        ctx.drawText(subtitle,x+60,y+32,10,ColorUtil.scaleAlpha(scheme.onSurfaceVariant(),alpha));
        float ax=x+w-25+3*hv,ay=y+h/2;
        int ink=ColorUtil.scaleAlpha(accent,alpha);
        ctx.drawLine(ax-8,ay,ax,ay,1.3f,ink);
        ctx.drawLine(ax-4,ay-4,ax,ay,1.3f,ink);
        ctx.drawLine(ax-4,ay+4,ax,ay,1.3f,ink);

        hitRects.add(new HitRect(x, y, w, h, () -> {
            addRipple(mx, my, x, y, w, h, 14.0f, primaryStyle ? scheme.onPrimary() : scheme.primary());
            onClick.run();
        }));
    }

    private void renderSeasonalParticles(
            PulseDrawContext ctx, SeasonalTheme.Season season,
            float lw, float lh, float dt, float alpha
    ) {
        int col1 = season == SeasonalTheme.Season.WINTER ? 0xFFE0F2FE : season.getParticlePrimaryArgb();
        int col2 = season == SeasonalTheme.Season.WINTER ? 0xFFBAE6FD : season.getParticleSecondaryArgb();
        ThreadLocalRandom rng = ThreadLocalRandom.current();

        ctx.beginSdfBatch();
        for (int i = 0; i < PARTICLE_COUNT; i++) {
            SeasonalParticle p = particles[i];
            switch (season) {
                case SUMMER -> {
                    p.yNorm -= p.vy * 0.45f * dt;
                    p.xNorm += ((float) Math.sin(ambientTime * 1.4f + p.phase) * 0.015f + p.vx * 0.4f) * dt;
                    if (p.yNorm < -0.05f) {
                        p.initRandom(rng, false);
                        p.yNorm = 1.04f;
                    }
                }
                case SPRING -> {
                    p.yNorm += p.vy * 0.72f * dt;
                    p.xNorm += (0.025f + (float) Math.sin(ambientTime * 1.8f + p.phase) * 0.018f) * dt;
                    if (p.yNorm > 1.05f || p.xNorm > 1.05f) {
                        p.initRandom(rng, false);
                        if (rng.nextFloat() < 0.35f) {
                            p.xNorm = -0.03f;
                            p.yNorm = rng.nextFloat() * 0.8f;
                        }
                    }
                }
                case AUTUMN -> {
                    p.yNorm += p.vy * 0.85f * dt;
                    p.xNorm += (p.vx + (float) Math.sin(ambientTime * 2.1f + p.phase) * 0.028f) * dt;
                    if (p.yNorm > 1.05f) {
                        p.initRandom(rng, false);
                    }
                }
                case WINTER -> {
                    p.yNorm += p.vy * dt;
                    p.xNorm += (p.vx * 0.6f + (float) Math.sin(ambientTime * 1.5f + p.phase) * 0.014f) * dt;
                    if (p.yNorm > 1.05f) {
                        p.initRandom(rng, false);
                    }
                }
            }
            if (p.xNorm < -0.05f) p.xNorm += 1.1f;
            if (p.xNorm > 1.05f) p.xNorm -= 1.1f;

            float pulse = season == SeasonalTheme.Season.SUMMER
                    ? (0.55f + 0.45f * (float) Math.sin(ambientTime * 3.0f + p.phase))
                    : 1.0f;
            int baseCol = p.secondaryTint ? col2 : col1;
            int drawCol = ColorUtil.scaleAlpha(baseCol, p.alpha * pulse * alpha);
            float sx = p.xNorm * lw;
            float sy = p.yNorm * lh;

            if (season == SeasonalTheme.Season.SPRING || season == SeasonalTheme.Season.AUTUMN) {
                float pw = p.size * 2.1f;
                float ph = p.size * 1.15f;
                ctx.fillRoundedRect(sx - pw * 0.5f, sy - ph * 0.5f, pw, ph, ph * 0.45f, drawCol);
            } else {
                ctx.fillCircle(sx, sy, p.size, drawCol);
            }
        }
        ctx.endSdfBatch();
    }

    private void renderChip(
            PulseDrawContext ctx, M3ColorScheme scheme, String key,
            String text, PulseIcon icon,
            float x, float y, float w, float h, boolean emphasized,
            float mx, float my, float alpha, float dt, Runnable onClick
    ) {
        boolean hov = mx >= x && mx <= x + w && my >= y && my <= y + h;
        float hovT = updateHover(key, hov, dt);
        if (emphasized || hovT > .01f) ctx.fillRoundedRect(x, y, w, h, 6,
                ColorUtil.scaleAlpha(scheme.surfaceContainerHigh(), alpha * (emphasized ? 1 : hovT)));
        ctx.drawIcon(icon, x + 15, y + h / 2, 13, ColorUtil.scaleAlpha(emphasized ? scheme.primary() : scheme.onSurfaceVariant(), alpha));
        MenuFrame.label(ctx, ctx.truncateText(text, w - 34, 11, false), x + 30, y + h / 2, 11,
                ColorUtil.scaleAlpha(emphasized || hov ? scheme.onSurface() : scheme.onSurfaceVariant(), alpha));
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
        int fg = ColorUtil.scaleAlpha(toneKind == 3 ? scheme.error() : scheme.onSurface(), alpha);
        ctx.fillRoundedRect(x, y, w, h, radius, ColorUtil.scaleAlpha(scheme.surfaceContainerHigh(), alpha * (.45f+.55f*hovT)));
        int accent = ColorUtil.scaleAlpha(toneKind == 3 || hov || toneKind == 1 ? ripCol : scheme.onSurfaceVariant(), alpha);
        ctx.drawIcon(icon, x + 17, y + h / 2, 13, accent);
        float textSize = w < 150 ? 9 : 11.5f;
        MenuFrame.label(ctx, ctx.truncateText(label, w - 53, textSize, false), x + 30, y + h / 2, textSize, fg);
        ctx.drawLine(x + w - 17, y + h/2 - 3, x + w - 14, y + h/2, 1.2f, accent);
        ctx.drawLine(x + w - 14, y + h/2, x + w - 17, y + h/2 + 3, 1.2f, accent);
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
