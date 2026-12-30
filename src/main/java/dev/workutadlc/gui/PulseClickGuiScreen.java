package dev.workutadlc.gui;

import com.mojang.blaze3d.platform.InputConstants;
import dev.workutadlc.bind.Bind;
import dev.workutadlc.bind.BindManager;
import dev.workutadlc.config.ConfigManager;
import dev.workutadlc.config.PulseConfig;
import dev.workutadlc.module.Category;
import dev.workutadlc.module.Module;
import dev.workutadlc.module.ModuleManager;
import dev.workutadlc.module.impl.ClientSoundModule;
import dev.workutadlc.module.impl.KillAuraModule;
import dev.workutadlc.module.impl.killaura.CustomRotationProfile;
import dev.workutadlc.module.impl.killaura.Rotation;
import dev.workutadlc.module.impl.killaura.RotationPreview;
import dev.workutadlc.module.impl.killaura.NeuroLibrary;
import dev.workutadlc.module.impl.killaura.RotationPresets;
import dev.workutadlc.module.impl.killaura.RotationSmoother;
import dev.workutadlc.module.setting.BooleanSetting;
import dev.workutadlc.module.setting.ColorSetting;
import dev.workutadlc.module.setting.KeybindSetting;
import dev.workutadlc.module.setting.ModeSetting;
import dev.workutadlc.module.setting.MultiSelectSetting;
import dev.workutadlc.module.setting.NumberSetting;
import dev.workutadlc.module.setting.Setting;
import dev.workutadlc.render.ColorUtil;
import dev.workutadlc.render.PulseDrawContext;
import dev.workutadlc.render.PulseIcon;
import dev.workutadlc.render.ModuleIcons;
import dev.workutadlc.render.ThemeEmblemRenderer;
import dev.workutadlc.cosmetic.CosmeticCatalog;
import dev.workutadlc.cosmetic.CosmeticCatalog.Audience;
import dev.workutadlc.cosmetic.CosmeticDef;
import dev.workutadlc.render.anim.RippleEffect;
import dev.workutadlc.render.anim.SpringAnimation;
import dev.workutadlc.render.anim.Motion;
import dev.workutadlc.render.anim.HoverAnimations;
import dev.workutadlc.theme.AnimeMascot;
import dev.workutadlc.theme.M3ColorScheme;
import dev.workutadlc.theme.M3ThemeManager;
import dev.workutadlc.theme.M3ThemePreset;
import dev.workutadlc.theme.TonalPalette;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Redesigned Material You Expressive ClickGUI.
 * LMB toggles modules, RMB opens module settings, MMB binds quickly.
 */
public final class PulseClickGuiScreen extends Screen {

    enum NavTab {
        COMBAT(Category.COMBAT, PulseIcon.COMBAT),
        MOVEMENT(Category.MOVEMENT, PulseIcon.MOVEMENT),
        RENDER(Category.RENDER, PulseIcon.RENDER),
        PLAYER(Category.PLAYER, PulseIcon.PLAYER),
        MISC(Category.MISC, PulseIcon.MISC),
        COSMETICS(null, PulseIcon.WARDROBE);

        final Category category;
        final PulseIcon icon;

        NavTab(Category category, PulseIcon icon) {
            this.category = category;
            this.icon = icon;
        }

        String getTitle() {
            return this == COSMETICS ? PulseLocalization.ui("Косметика", "Cosmetics") : PulseLocalization.categoryName(category);
        }
    }

    private record HitRect(
            float x, float y, float w, float h,
            Runnable onLeftClick,
            Runnable onRightClick,
            Runnable onMiddleClick
    ) {
        HitRect(float x, float y, float w, float h, Runnable onLeftClick, Runnable onRightClick) {
            this(x, y, w, h, onLeftClick, onRightClick, null);
        }

        boolean contains(float mx, float my) {
            return mx >= x && mx <= x + w && my >= y && my <= y + h;
        }
    }

    private interface DragTarget {
        void onDrag(float logicalX, float logicalY);
    }

    static final List<NavTab> RAIL_TABS = List.of(NavTab.values());
    private static final PulseLocalization.Language[] LANGUAGES = PulseLocalization.Language.values();
    private static final int[] RAINBOW_LUT = new int[24];
    static {
        for (int i = 0; i < RAINBOW_LUT.length; i++) {
            RAINBOW_LUT[i] = TonalPalette.hueToPreviewArgb(((i + 0.5f) / RAINBOW_LUT.length) * 360.0f, 0.90f);
        }
    }

    static NavTab menuTab(Category category) {
        for (var tab : RAIL_TABS) if (category != null && tab.category == category) return tab;
        return NavTab.COMBAT;
    }

    private NavTab lastActiveTab = menuTab(M3ThemeManager.getInstance().menuCategory());
    private AtmosphereEditor atmosphereEditor;
    private static final Map<NavTab, Float> lastScrollByTab = new EnumMap<>(NavTab.class);

    private NavTab activeTab = lastActiveTab;
    private final SpringAnimation openAnim = new SpringAnimation(0.0f, new SpringAnimation.SpringSpec(380, .91f));
    private static final SpringAnimation.SpringSpec GLIDE = new SpringAnimation.SpringSpec(430f, 1f);
    private final SpringAnimation scrollAnim = new SpringAnimation(0, GLIDE);
    private final SpringAnimation inspectorMotion = new SpringAnimation(0, GLIDE);
    private final NightBackdrop sky = new NightBackdrop();
    private final PulseDrawContext.Buffers drawBuffers = new PulseDrawContext.Buffers();
    private static float lightness(M3ColorScheme scheme) {
        return Mth.clamp((ColorUtil.green(scheme.surface()) - 25f) / 218f, 0, 1);
    }
    private final SpringAnimation scrollbarHoverAnim = new SpringAnimation(0.0f, SpringAnimation.EFFECTS_FAST);
    private final SpringAnimation tabEnterAnim = new SpringAnimation(1.0f, GLIDE);
    private final SpringAnimation layoutEnter = new SpringAnimation(1, GLIDE);
    private final SpringAnimation profileMenuEnter = new SpringAnimation(0, GLIDE);
    private final SpringAnimation splitEnter = new SpringAnimation(0, GLIDE);
    private final SpringAnimation searchResultsEnter = new SpringAnimation(1, SpringAnimation.EFFECTS_DEFAULT);
    private final SpringAnimation railVisible = new SpringAnimation(1, SpringAnimation.EFFECTS_DEFAULT);
    private final SpringAnimation profileScroll = new SpringAnimation(0, SpringAnimation.EFFECTS_DEFAULT);
    private int layoutDirection = 1;
    private M3ThemeManager.ClickLayout renderedLayout;
    private int tabDirection = 1;

    // Delay by visible row, never by absolute list index after scrolling.
    static float stagger(float progress, float delay) {
        return Motion.stagger(progress, delay);
    }

    private final SpringAnimation searchFocusAnim = new SpringAnimation(0.0f, SpringAnimation.SPATIAL_FAST);

    private final Map<String, Boolean> expandedMultiSelects = new HashMap<>();
    private final Map<Setting<?>, SpringAnimation> dropdownAnims = new HashMap<>();
    private final Map<String, SpringAnimation> multiSelectCheckAnims = new HashMap<>();
    private final Map<String, SpringAnimation> multiSelectHoverAnims = new HashMap<>();
    private final Map<String, SpringAnimation> booleanAnims = new HashMap<>();
    private final HoverAnimations uiHoverAnims = new HoverAnimations();
    private final HoverAnimations switchHover = new HoverAnimations();
    private final Map<String, SpringAnimation> uiActiveAnims = new HashMap<>();
    private final Map<Object, SpringAnimation> sliderAnims = new IdentityHashMap<>();
    private final List<RippleEffect> ripples = new ArrayList<>();
    private final List<HitRect> hitRects = new ArrayList<>();
    private final List<Module> searchResultsScratch = new ArrayList<>(32);

    private float targetScroll = 0.0f;
    private float maxScroll = 0.0f;
    private boolean draggingScrollbar = false;
    private boolean closing;

    private enum ModuleFilter { ALL, ENABLED, BOUND }
    private static final ModuleFilter[] FILTERS = ModuleFilter.values();
    private ModuleFilter filter = ModuleFilter.ALL;
    private final List<Module> filteredModules = new ArrayList<>();
    private final SpringAnimation filterSlide = new SpringAnimation(0, SpringAnimation.SPATIAL_FAST);
    private final SpringAnimation railSlide = new SpringAnimation(0, SpringAnimation.SPATIAL_FAST);
    private boolean railReady;

    // Theme switch wave transition
    private float themeWaveProgress = 1.0f;
    private float themeWaveX;
    private float themeWaveY;
    private int themeWaveColor;

    // Search state
    private String searchQuery = "";
    private boolean searchFocused;
    private boolean selectSearchText;
    private boolean selectConfigText;
    private boolean groupedEnglish;

    // Configs input state
    private String configInput = "";
    private boolean configInputFocused;
    private final ConfirmAction configConfirm = new ConfirmAction();
    private final SpringAnimation configMessage = new SpringAnimation(0, GLIDE);
    private boolean submitDown;
    private String configFeedback = "";
    private long configFeedbackUntilMs = 0L;
    private boolean sdlTextInputActive;

    // Bind listening state
    private Module listeningModule;
    private KeybindSetting listeningKeybindSetting;
    private boolean listeningClickGuiKey;
    private int pendingModifierKey = -1;
    private int pendingModifierMask = 0;

    private void clearPendingBindModifiers() {
        pendingModifierKey = -1;
        pendingModifierMask = 0;
    }

    private String formatListeningLabel(String fallback) {
        return pendingModifierMask != 0 ? Bind.formatModifiersPrefix(pendingModifierMask) + "..." : fallback;
    }

    // Dragging slider state
    private DragTarget activeDrag;
    private Object draggingSliderKey;
    private float lastSliderPosition;
    private long lastSliderTickNanos;

    // Layout snapshot for input
    private float lastWinX, lastWinY, lastWinW, lastWinH;
    private static float menuOffsetX = 0.0f;
    private static float menuOffsetY = 0.0f;
    private Module hoveredModule;
    private Module hintModule;
    private float hintTime, hintWidth, hintLimit;
    private String hintText;
    private final List<String> hintLines = new ArrayList<>();

    private void renderDescription(PulseDrawContext ctx, M3ColorScheme scheme, float mx, float my,
                                   float alpha, float dt) {
        if (hoveredModule != hintModule) {
            hintModule = hoveredModule;
            hintTime = 0;
            hintText = null;
        }
        if (hintModule == null || profilesOpen || closing) return;
        // A floating hint must never cover the open inspector or the module grid.
        if (draggingWindow || activeDrag!=null || (!columnsVisible() && expandedModule!=null)) return;
        hintTime += dt;
        if (hintTime <= .52f) return;
        String description = PulseLocalization.moduleDescription(hintModule);
        if (description == null || description.isBlank()) return;
        float limit = Math.min(244, ctx.getLogicalWidth()-36);
        if (limit < 60) return;
        if (!description.equals(hintText) || limit != hintLimit) {
            hintText = description;
            hintLimit = limit;
            hintWidth = ctx.measureBoldText(hintModule.getName(), 10) + 22;
            hintLines.clear();
            hintLines.addAll(wrapDescription(description,limit,line->ctx.measureText(line,9.5f)));
            for (String value : hintLines) hintWidth = Math.max(hintWidth,ctx.measureText(value,9.5f));
        }
        float fade = alpha * Mth.clamp((hintTime-.52f)/.15f,0,1);
        float w = Math.min(limit,hintWidth)+20, h = 29 + 13*hintLines.size();
        float x = Mth.clamp(mx+10,6,ctx.getLogicalWidth()-w-6);
        float y = my+h+22 <= ctx.getLogicalHeight() ? my+16 : Math.max(6,my-h-14);
        int accent = ColorUtil.scaleAlpha(scheme.primary(),fade);
        ctx.drawElevationShadow(x,y,w,h,9,2,ColorUtil.scaleAlpha(scheme.shadow(),.55f*fade));
        ctx.fillRoundedRect(x,y,w,h,9,ColorUtil.scaleAlpha(scheme.surface(),.98f*fade));
        ctx.strokeRoundedRect(x,y,w,h,9,.7f,ColorUtil.scaleAlpha(accent,.34f));
        ModuleIcons.draw(ctx,hintModule.getId(),x+15,y+13,12,accent);
        ctx.drawBoldText(ctx.truncateText(hintModule.getName(),w-34,10,true),x+26,y+6,10,accent);
        int ink = ColorUtil.scaleAlpha(scheme.onSurface(),fade);
        for (int i=0;i<hintLines.size();i++)
            ctx.drawText(ctx.truncateText(hintLines.get(i),w-18,9.5f,false),x+10,y+22+i*13,9.5f,ink);
    }
    private static final String SCALE_SLIDER = "profile:clickGuiScale";
    private float panX, panY;
    private boolean draggingWindow;
    private double dragStartMouseX, dragStartMouseY;
    private float dragStartOffsetX, dragStartOffsetY;
    private MenuFrame.Transform transform = MenuFrame.Transform.centered(0, 0, 1, 0);
    private long lastFrameNanos;

    private enum Dialog { PROFILE, ROTATION_PREVIEW }

    private static final float ROTATION_PREVIEW_W = 780.0f;
    private static final float ROTATION_PREVIEW_H = 560.0f;

    private final Screen parent;
    private final Dialog dialog;

    static PulseClickGuiScreen profile(Screen parent) {
        return new PulseClickGuiScreen(parent, Dialog.PROFILE);
    }

    static PulseClickGuiScreen rotationPreview(Screen parent) {
        return new PulseClickGuiScreen(parent, Dialog.ROTATION_PREVIEW);
    }

    public PulseClickGuiScreen() {
        this(null, null);
    }

    private PulseClickGuiScreen(Screen parent, Dialog dialog) {
        super(Component.literal("WorkutaDLC ClickGUI"));
        this.parent = parent;
        this.dialog = dialog;
        if (dialog == Dialog.ROTATION_PREVIEW) {
            simulation = new RotationPreview();
            var aura = ModuleManager.getInstance().getKillAura();
            rotationHistory = new RotationEditHistory(aura);
            rotationWindowTab = aura.getRotationSetting().is("Neuro") ? 2 : 0;
            var training=aura.neuroSettings().training;
            if (rotationWindowTab==2 && training.teaching()) {
                maceData=training.mace();
                beforeTraining=2;
                rotationWindowTab=TRAINING_TAB;
            }
        } else {
            simulation = null;
            rotationHistory = null;
        }
        this.activeTab = lastActiveTab;
        float savedScroll = dialog == null ? lastScrollByTab.getOrDefault(this.activeTab, 0.0f) : 0;
        this.targetScroll = savedScroll;
        this.scrollAnim.snapTo(savedScroll);
        this.openAnim.snapTo(0.05f);
        this.openAnim.setTarget(1.0f);
        this.tabEnterAnim.snapTo(0.0f);
        this.tabEnterAnim.setTarget(1.0f);
        playMenuSound(true);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public boolean shouldCloseOnEsc() {
        return false;
    }

    public boolean isTypingOrBinding() {
        return searchFocused || configInputFocused || editingSlot>=0
                || listeningModule != null || listeningKeybindSetting != null || listeningClickGuiKey;
    }

    private boolean hasFocusedTextField() {
        return !closing
                && listeningModule == null && listeningKeybindSetting == null && !listeningClickGuiKey
                && (searchFocused || configInputFocused || editingSlot>=0);
    }

    private void syncTextInputFocus() {
        if (!searchFocused) selectSearchText = false;
        if (!configInputFocused) selectConfigText = false;
        boolean want = hasFocusedTextField();
        if (want == sdlTextInputActive) {
            return;
        }
        sdlTextInputActive = want;
        if (this.minecraft != null) {
            this.minecraft.onTextInputFocusChange(this, want);
        }
    }

    public void requestClose() {
        if (!closing) {
            if (dialog == null) {
                if (activeTab.category != null) M3ThemeManager.getInstance().setMenuCategory(activeTab.category);
                rememberCategoryScroll();
            }
            activeDrag = null;
            draggingSliderKey = null;
            finishPresetName(true);
            closing = true;
            listeningModule = null;
            listeningKeybindSetting = null;
            listeningClickGuiKey = false;
            clearPendingBindModifiers();
            searchFocused = false;
            configInputFocused = false;
            syncTextInputFocus();
            openAnim.setTarget(0.0f);
            playMenuSound(false);
            PulseConfig.getInstance().saveAsync();
        }
    }

    @Override
    public void removed() {
        finishPresetName(true);
        searchFocused = false;
        configInputFocused = false;
        syncTextInputFocus();
        super.removed();
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor extractor, int mouseX, int mouseY, float delta) {
        if (dev.workutadlc.render.VisualStealth.isClickGuiSuppressed()) {
            return;
        }
        if (parent instanceof WorkutaDLCMainMenuScreen) {
            parent.extractBackground(extractor, mouseX, mouseY, delta);
        } else if (atmosphereEditor == null && M3ThemeManager.getInstance().isBlurEnabled()) {
            this.extractBlurredBackground(extractor);
        }
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor extractor, int mouseX, int mouseY, float delta) {
        long now = System.nanoTime();
        float dt = lastFrameNanos == 0L ? 0.016f : Math.min(0.05f, (now - lastFrameNanos) / 1_000_000_000.0f);
        lastFrameNanos = now;
        dt=M3ThemeManager.getInstance().animationDelta(dt);

        uiHoverAnims.beginFrame();
        switchHover.beginFrame();
        float open = Mth.clamp(openAnim.update(dt), 0.0f, 1.08f);
        if (closing && open <= 0.06f) {
            if (this.minecraft != null && this.minecraft.gui != null) {
                this.minecraft.gui.setScreen(parent);
            }
            return;
        }

        if (dev.workutadlc.render.VisualStealth.isClickGuiSuppressed()) {
            return;
        }

        M3ThemeManager theme = M3ThemeManager.getInstance();
        if (parent instanceof WorkutaDLCMainMenuScreen || parent instanceof PulseClickGuiScreen) {
            parent.extractRenderState(extractor, -10000, -10000, delta);
        } else {
            theme.update(dt);
        }
        M3ColorScheme scheme = theme.getScheme();

        float dpiScale = theme.getEffectiveDpiScale();
        PulseDrawContext ctx = new PulseDrawContext(extractor, dpiScale, drawBuffers);

        float alpha = Mth.clamp(open, 0.0f, 1.0f);
        hitRects.clear();

        if (alpha > 0.02f) {
            if (atmosphereEditor != null) atmosphereEditor.advance(dt);
            float dock = atmosphereEditor == null ? 0 : atmosphereEditor.sideAmount();
            float backdrop = alpha * (1 - dock);
            if (backdrop > .001f) {
                ctx.fillRect(0.0f, 0.0f, ctx.getLogicalWidth(), ctx.getLogicalHeight(),
                        ColorUtil.scaleAlpha(scheme.scrim(), theme.getEffectiveMenuScrimAlpha() * backdrop));
                if (dialog == null) sky.draw(ctx, mouseX, mouseY, dt, backdrop, minecraft.level!=null);
            }
            float animation = dialog == null ? (.93f + .07f * open) * (1 - .04f * (1 - alpha)) : 1;
            float slide = dialog == null ? (1 - open) * 14 : 0;
            float lw = ctx.getLogicalWidth(), lh = ctx.getLogicalHeight();
            float maxOffX = Math.max(0.0f, lw * 0.5f);
            float maxOffY = Math.max(0.0f, lh * 0.5f);
            menuOffsetX = Mth.clamp(menuOffsetX, -maxOffX, maxOffX);
            menuOffsetY = Mth.clamp(menuOffsetY, -maxOffY, maxOffY);
            float offX = dialog == null ? menuOffsetX : 0.0f;
            float offY = dialog == null ? menuOffsetY : 0.0f;
            if (dialog == null) {
                if (renderedLayout != null && renderedLayout != theme.clickLayout()) {
                    layoutDirection = theme.clickLayout().ordinal() > renderedLayout.ordinal() ? 1 : -1;
                    layoutEnter.snapTo(0);
                    layoutEnter.setTarget(1);
                    tabEnterAnim.snapTo(0);
                    tabEnterAnim.setTarget(1);
                    panX = panY = 0;
                    pinned.clear();
                    selectModule(null);
                    expandedModule = null;
                    expansion.snapTo(0);
                    splitEnter.snapTo(0);
                }
                renderedLayout = theme.clickLayout();
                float reveal = layoutEnter.update(dt);
                animation *= .978f + .022f * reveal;
                slide += 5 * (1 - reveal);
                alpha *= .60f + .40f * reveal;
                updateExpansion(dt);
            }
            boolean panels=columnsVisible();
            if(dialog==null) {
                float span=panels ? panelSpan() : classicWidth();
                // Keep text and height at the original scale even on width-limited screens.
                float fit=baseFit(lw,lh,panels ? span : FRAME_WIDTH,panels);
                float scale=fit*theme.getClickGuiScale()/100f;
                float height=panels ? columnHeight(lh,fit)+54 : 452;
                if (atmosphereEditor != null) scale = Math.min(scale, Math.min((lw-12)/span, (lh-16)/height));
                // Continue to expose the outer columns when the user zooms past the viewport.
                boolean pan = activeDrag==null && !draggingWindow && minecraft.gui.screen()==this;
                boolean panelEditor = panels && atmosphereEditor != null;
                if (!panelEditor) {
                    panX=edgePan(panX,pan ? mouseX : -1,lw,span*scale,dt);
                    panY=edgePan(panY,pan ? mouseY : -1,lh,height*scale,dt);
                }
                if(!panels) {
                    float reachX=Math.max(0,(lw-span*scale)/2);
                    float reachY=Math.max(0,(lh-height*scale)/2);
                    offX=menuOffsetX=Mth.clamp(offX,-reachX,reachX);
                    offY=menuOffsetY=Mth.clamp(offY,-reachY,reachY);
                }
                offX += layoutDirection * 12 * (1-layoutEnter.getValue());
                var frame=windowTransform(panels,lw,lh,span,scale,animation,slide,offX,offY);
                transform=new MenuFrame.Transform(frame.cx(),frame.cy(),frame.scale(),frame.slideY(),
                        frame.offsetX()+(panelEditor ? 0 : panX),frame.offsetY()+(panelEditor ? 0 : panY));
                if (panelEditor && dock < 1) {
                    // Keep the surrounding columns still while only the editor moves to the right.
                    transform.push(ctx);
                    renderColumns(ctx,scheme,.54f*backdrop,-10000,-10000,dt);
                    ctx.popTransform();
                    hitRects.clear();
                }
                if (dock>0) {
                    var side=AtmosphereEditor.sideTransform(lw,lh,theme.getClickGuiScale());
                    transform=new MenuFrame.Transform(lw/2,lh/2,
                            Mth.lerp(dock,transform.scale(),side.scale()),transform.slideY()*(1-dock),
                            Mth.lerp(dock,transform.offsetX(),side.offsetX()),transform.offsetY()*(1-dock));
                }
                if (atmosphereEditor == null) renderAnimeMascotOverlay(ctx,scheme,theme,open,alpha);
            } else {
                // Keep the track fixed under the pointer until the user releases it.
                boolean rotationDialog = dialog == Dialog.ROTATION_PREVIEW;
                float scale=SCALE_SLIDER.equals(draggingSliderKey) ? transform.scale()
                        : dialogScaleFor(lw,lh,theme.getClickGuiScale(),
                                rotationDialog ? ROTATION_PREVIEW_W : 510f,
                                rotationDialog ? ROTATION_PREVIEW_H : 420f);
                if (rotationDialog) {
                    // Keep the full editor layout and scale it once. Shrinking the canvas as well
                    // would clip the bottom controls at low resolutions.
                    scale = Math.min(scale,Math.min((lw-16)/ROTATION_PREVIEW_W,(lh-20)/ROTATION_PREVIEW_H));
                }
                if (!SCALE_SLIDER.equals(draggingSliderKey)) {
                    float lift = (1 - open) * (closing ? -6 : 13);
                    transform = new MenuFrame.Transform(lw/2, lh/2, scale * (.96f + .04f * open), lift * scale);
                }
            }
            // Each timeline advances exactly once, including nested layout and wardrobe renders.
            tabEnterAnim.update(dt);
            profileMenuEnter.setTarget(profilesOpen ? 1 : 0);
            profileMenuEnter.update(dt);
            searchResultsEnter.update(dt);
            float mx = transform.localX(mouseX);
            float my = transform.localY(mouseY);
            hoveredModule = null;
            transform.push(ctx);
            if (dialog != null) {
                renderDialog(ctx, scheme, mx, my, alpha, dt);
            } else {
                if (panels && atmosphereEditor != null) renderPanelAtmosphere(ctx,scheme,alpha,mx,my,dock);
                else if (panels) renderColumns(ctx,scheme,alpha,mx,my,dt);
                else renderClassic(ctx, scheme, alpha, mx, my, dt);
            }
            if (themeWaveProgress < 1.0f) {
                themeWaveProgress = Math.min(1.0f, themeWaveProgress + dt * 2.2f);
                float eased = Motion.easeOut(themeWaveProgress);
                float maxR = (float) Math.hypot(ctx.getLogicalWidth(), ctx.getLogicalHeight());
                float r = eased * maxR;
                float waveAlpha = (1.0f - eased) * 0.42f * alpha;
                ctx.fillCircle(themeWaveX, themeWaveY, r, ColorUtil.scaleAlpha(themeWaveColor, waveAlpha));
                ctx.strokeCircle(themeWaveX, themeWaveY, r, 2.5f, ColorUtil.scaleAlpha(scheme.primary(), (1.0f - eased) * 0.65f * alpha));
            }
            ctx.popTransform();
            renderDescription(ctx, scheme, mouseX, mouseY, alpha, dt);
            if (minecraft.gui.screen() == this) {
                var hud = ModuleManager.getInstance().getInterfaceModule();
                float top = transform.cy() + (lastWinY-transform.cy()) * transform.scale()
                        + transform.offsetY() + transform.slideY();
                if (hud != null) hud.renderMenuIsland(ctx,minecraft,scheme,dt,top);
            }
        }
        syncTextInputFocus();
    }

    private void renderDialog(PulseDrawContext ctx, M3ColorScheme scheme, float mx, float my, float alpha, float dt) {
        boolean rotationDialog = dialog == Dialog.ROTATION_PREVIEW;
        float w = rotationDialog ? ROTATION_PREVIEW_W : Math.min(510f, ctx.getLogicalWidth() - 16);
        float h = rotationDialog ? ROTATION_PREVIEW_H : Math.min(420f, ctx.getLogicalHeight() - 20);
        float x = (ctx.getLogicalWidth() - w) / 2;
        float y = (ctx.getLogicalHeight() - h) / 2;
        lastWinX = x;
        lastWinY = y;
        lastWinW = w;
        lastWinH = h;
        ctx.fillRoundedRect(x - 6, y - 6, w + 12, h + 12, 18, ColorUtil.scaleAlpha(scheme.surface(), 0.25f * alpha));
        ctx.drawElevationShadow(x, y, w, h, 14, 5, ColorUtil.scaleAlpha(scheme.shadow(), Math.min(1.0f, alpha * 1.25f)));
        ctx.drawPanel(x, y, w, h, 14, scheme.surface(), alpha);
        ctx.strokePanel(x, y, w, h, 14, .8f, ColorUtil.scaleAlpha(scheme.outlineVariant(), alpha));
        PulseIcon icon = rotationDialog ? PulseIcon.AURORA : PulseIcon.PLAYER;
        ctx.drawIcon(icon, x + 21, y + 20, 14,
                ColorUtil.scaleAlpha(scheme.primary(), alpha));
        String title = rotationDialog ? PulseLocalization.ui("Редактор · ", "Editor · ") + ModuleManager.getInstance().getKillAura().getRotationSetting().get()
                : PulseLocalization.ui("Интерфейс", "Interface");
        MenuFrame.label(ctx, title, x + 36, y + 20, 12, ColorUtil.scaleAlpha(scheme.onSurface(), alpha));
        if (rotationDialog) {
            renderRotationPreviewAction(ctx,scheme,x+w-570,y+9,132,22,
                    PulseLocalization.ui("Наборы · Ctrl S","My presets · Ctrl S"),rotationWindowTab==PRESETS_TAB,
                    mx,my,alpha,dt,this::toggleRotationPresets);
            var aura=ModuleManager.getInstance().getKillAura();
            if (aura.getRotationSetting().is("Neuro")) {
                var training=aura.neuroSettings().training;
                String titleText=training.teaching() ? PulseLocalization.ui("Запись · ","Recording · ")+DuelPanel.time(training.track(false).size()+training.track(true).size())
                        : PulseLocalization.ui("Подстроить под руку","Learn my style");
                renderRotationPreviewAction(ctx,scheme,x+w-427,y+9,147,22,titleText,rotationWindowTab==TRAINING_TAB || training.teaching(),
                        mx,my,alpha,dt,()->switchRotationTab(rotationWindowTab==TRAINING_TAB ? beforeTraining : TRAINING_TAB));
            }
            if (!aura.getRotationSetting().is("Neuro")) {
                drawHistoryButton(ctx,scheme,x+w-272,y+9,mx,my,alpha,dt,false);
                drawHistoryButton(ctx,scheme,x+w-155,y+9,mx,my,alpha,dt,true);
            } else {
                var data=aura.neuroSettings().training;
                String status=data.busy() ? PulseLocalization.ui("Обработка…","Processing…")
                        : data.library.failed() ? PulseLocalization.ui("Ошибка файла","File error")
                        : rotationWindowTab==2 ? "" : DuelPanel.activeName(data);
                MenuFrame.label(ctx,ctx.truncateText(status,210,9,false),x+w-259,y+20,9,ColorUtil.scaleAlpha(scheme.primary(),alpha));
            }
        }
        ctx.fillRect(x + 12, y + 39, w - 24, .7f, ColorUtil.scaleAlpha(scheme.outlineVariant(), alpha));
        boolean hover = mx >= x + w - 36 && mx <= x + w - 6 && my >= y + 5 && my <= y + 35;
        float focus = updateUiHover("dialog:close", hover, dt);
        if (focus > .01f) ctx.fillCircle(x+w-21,y+20,11*focus,ColorUtil.scaleAlpha(scheme.primary(),.13f*focus*alpha));
        ctx.drawIcon(PulseIcon.CLOSE, x + w - 21, y + 20, 12 + focus,
                ColorUtil.scaleAlpha(ColorUtil.lerp(scheme.onSurfaceVariant(),scheme.primary(),focus),alpha));
        hitRects.add(new HitRect(x + w - 36, y + 5, 30, 30, this::requestClose, null));
        renderContent(ctx, scheme, x + 13, y + 45, w - 26, h - 56, mx, my, alpha, dt);
        ripples.removeIf(r -> {
            if (r.isClipToContent()) return false;
            r.render(ctx);
            return r.update(dt);
        });
    }

    private void populateSearchResults() {
        searchResultsScratch.clear();
        if (searchQuery.isBlank()) return;
        MenuSearch query = new MenuSearch(searchQuery);
        for (Module m : ModuleManager.getInstance().getModules()) {
            String content = String.join(" ", m.getName(),m.getId(),m.getDescription(),
                    PulseLocalization.moduleSummary(m),PulseLocalization.moduleDescription(m),
                    PulseLocalization.categoryName(m.getCategory()),m.getCategory().getDisplayName());
            if (query.matches(content)) searchResultsScratch.add(m);
        }
    }

    private static final NavTab[] COLUMNS = { NavTab.COMBAT, NavTab.MOVEMENT, NavTab.RENDER, NavTab.MISC };
    private static final M3ThemePreset[] PRESETS = M3ThemePreset.values();
    private static final float STEP = 178, COL = 168, SPAN = STEP*5-10;
    private static final float[] COLUMN_OFFSETS = new float[5];
    private final float[] limits = new float[5];
    private final float[] positions = COLUMN_OFFSETS.clone();
    private final List<List<Module>> groups = List.of(new ArrayList<>(),new ArrayList<>(),new ArrayList<>(),new ArrayList<>());
    private String groupedQuery;
    private boolean preview;
    private float previewYawEsp;
    private EspPreviewRenderer.View espView=EspPreviewRenderer.View.ITEMS;
    private static final float STAGE=208;

    // Custom rotation preview window state
    private final RotationPreview simulation;
    private final RotationEditHistory rotationHistory;
    private static final RotationPreview.Scene[] SCENES = RotationPreview.Scene.values();
    private static final CustomRotationProfile.Template[] TEMPLATES = CustomRotationProfile.Template.values();
    private int rotationPreviewLockedPoint = -1;
    private float rotationPreviewOrbit;
    private static final int COMPARISON_TAB = 4, PRESETS_TAB = 5, TRAINING_TAB = 6;
    private boolean maceData;
    private long confirmClear;
    private int beforeTraining;
    private int tabBeforePresets, pendingSlotAction = -1;
    private long slotConfirmUntil;
    private int editingSlot = -1;
    private String presetName = "";
    private boolean selectPresetName;
    private static final String[] ROTATION_TYPES = {"Neuro","Matrix","Custom"};
    private int rotationWindowTab, selectedTrace;
    private boolean showAllTraces=true;

    private float panelSpan() {
        if(activeTab==NavTab.COSMETICS) return SPAN;
        return panelWidth(selectedModule!=null,preview);
    }

    static float panelWidth(boolean settings,boolean esp) {
        return esp ? 4*STEP+STAGE : SPAN;
    }

    private boolean classicPreview() {
        return !favoritesOnly && searchQuery.isBlank() && activeTab!=NavTab.COSMETICS && preview;
    }

    static float baseFit(float w,float h,float span,boolean panels) {
        return Math.min(.95f,Math.min(w/(span+30),h/(panels?390:484)));
    }

    private float columnHeight(float h,float fit) {
        // Leave room for all five sections and the back button on short screens.
        return Math.clamp(h/fit-106,atmosphereEditor == null ? 284f : 366f,408f);
    }

    static float dialogScale(float w,float h,int percent) {
        return dialogScaleFor(w,h,percent,510f,420f);
    }

    static float dialogScaleFor(float w,float h,int percent,float baseW,float baseH) {
        float fit=Math.max(1,Math.min((w-16)/baseW,(h-20)/baseH));
        return Math.min(.75f*percent/100f,fit);
    }

    static float edgePan(float offset,float pointer,float viewport,float size,float dt) {
        if (size<=viewport) return 0;
        float limit=(size-viewport)/2+6;
        float edge=Math.min(28,viewport*.06f);
        if (pointer>=0 && pointer<=viewport && edge>0) {
            float speed=Math.max(0,1-pointer/edge)-Math.max(0,1-(viewport-pointer)/edge);
            offset+=speed*viewport*dt*1.25f;
        }
        return Math.clamp(offset,-limit,limit);
    }

    static MenuFrame.Transform windowTransform(boolean panels,float lw,float lh,float span,float fit,
                                                float animation,float slide,float offX,float offY) {
        float roomX=Math.max(0,(lw-span*fit)/2), roomY=Math.max(0,(lh-452*fit)/2);
        float dx=panels ? 0 : Mth.clamp(offX,-roomX,roomX);
        float dy=panels ? 0 : Mth.clamp(offY,-roomY,roomY);
        return new MenuFrame.Transform(lw/2,lh/2,fit*Math.min(animation,1),slide,dx,dy);
    }

    private static final float FRAME_WIDTH = 768f;

    private float classicWidth() {
        return frostLayout() ? FRAME_WIDTH : FRAME_WIDTH * .9f;
    }

    private static float inspectorDivider(float width) {
        return 172 + (width - 188) / 2 + 2;
    }

    private void renderPreview(PulseDrawContext ctx,M3ColorScheme scheme,float x,float y,float w,float h,
                               float a,float mx,boolean closable) {
        EspPreviewRenderer.render(ctx,scheme,x,y,w,h,a,espView,previewYawEsp,closable);
        if(closable) hitRects.add(new HitRect(x+w-34,y,34,34,()->preview=false,null));
        float bw=(w-12)/3;
        for(var tab:EspPreviewRenderer.View.values()) {
            hitRects.add(new HitRect(x+6+tab.ordinal()*bw,y+h-32,bw,28,()->{
                espView=tab;
                playUiClick();
            },null));
        }
        hitRects.add(new HitRect(x+6,y+36,w-12,h-72,()->{
            float initial=previewYawEsp;
            activeDrag=(lx,ly)->previewYawEsp=initial+(lx-mx)*240/w;
        },()->previewYawEsp=0));
        if(espView==EspPreviewRenderer.View.TARGET) {
            var target=ModuleManager.getInstance().getTargetEsp();
            float modelH=Math.min(h-164,(w-12)/(1.32f*Math.max(1,target.getSize())));
            hitRects.add(new HitRect(x+10,y+h/2+modelH/2+11,w-20,22,()->{
                target.getStyleSetting().cycle();
                PulseConfig.getInstance().markDirty();
                playUiClick();
            },()->selectModule(target)));
        }
    }

    private boolean prismGlass() {
        var hud=ModuleManager.getInstance().getInterfaceModule();
        return hud!=null && hud.prism();
    }

    private boolean frostLayout() {
        return dialog==null && M3ThemeManager.getInstance().clickLayout()==M3ThemeManager.ClickLayout.FROST;
    }

    private boolean columnsVisible() {
        return dialog == null && M3ThemeManager.getInstance().clickLayout()==M3ThemeManager.ClickLayout.PANELS;
    }

    private void filterColumns() {
        if (searchQuery.equals(groupedQuery) && groupedEnglish == PulseLocalization.isEnglish()) return;
        groupedEnglish = PulseLocalization.isEnglish();
        if (groupedQuery != null) {
            java.util.Arrays.fill(COLUMN_OFFSETS,0,4,0f);
            java.util.Arrays.fill(positions,0,4,0f);
        }
        groupedQuery = searchQuery;
        populateSearchResults();
        for (var group:groups) group.clear();
        for (Module m : searchQuery.isBlank() ? ModuleManager.getInstance().getModules() : searchResultsScratch) {
            int index = switch(m.getCategory()) {
                case COMBAT -> 0;
                case MOVEMENT -> 1;
                case RENDER -> 2;
                case PLAYER, MISC -> 3;
            };
            groups.get(index).add(m);
        }
        for (var group:groups) group.sort(java.util.Comparator.comparing(Module::getName,String.CASE_INSENSITIVE_ORDER));
    }

    private void renderColumns(PulseDrawContext ctx,M3ColorScheme s,float a,float mx,float my,float dt) {
        boolean wardrobe=activeTab==NavTab.COSMETICS;
        if(wardrobe) filterCosmetics(); else filterColumns();
        float span=panelSpan();
        float fit=baseFit(ctx.getLogicalWidth(),ctx.getLogicalHeight(),span,true);
        float h=columnHeight(ctx.getLogicalHeight(),fit);
        float x=(ctx.getLogicalWidth()-span)/2,y=(ctx.getLogicalHeight()-h-54)/2;
        lastWinX=x; lastWinY=y; lastWinW=span; lastWinH=h;
        int ink=ColorUtil.scaleAlpha(s.onSurface(),a),accent=ColorUtil.scaleAlpha(s.primary(),a);
        float hx=profilesOpen ? -9999 : mx,hy=profilesOpen ? -9999 : my;
        if(wardrobe) {
            ctx.drawPanel(x,y,span,h,14,s.surface(),.91f*a);
            Frost.edge(ctx,x,y,span,14,a);
            Frost.garland(ctx,x+14,y+1,span-28,a);
            ThemeEmblemRenderer.drawW(ctx,s,x+23,y+21,25,a);
            MenuFrame.label(ctx,NavTab.COSMETICS.getTitle(),x+44,y+21,13,ink);
            ctx.drawIcon(PulseIcon.CLOSE,x+span-21,y+21,12,ink);
            hitRects.add(new HitRect(x+span-42,y,42,42,()->switchTab(lastActiveTab),null));
            renderWardrobe(ctx,s,x+12,y+42,span-24,h-54,hx,hy,a,dt);
        }
        float panelProgress = wardrobe ? 1 : tabEnterAnim.getValue();
        float initialY = y, initialAlpha = a;
        for(int i=0;!wardrobe && i<5;i++) {
            if (atmosphereEditor != null && i >= 1 && i <= 3) continue;
            float reveal = stagger(panelProgress, (layoutDirection>0 ? i : 4-i) * .06f);
            y = initialY + (1 - reveal) * 14;
            a = initialAlpha * reveal;
            ink = ColorUtil.scaleAlpha(s.onSurface(),a);
            accent = ColorUtil.scaleAlpha(s.primary(),a);
            float left=x+i*STEP;
            if(i==4 && preview) {
                renderPreview(ctx,s,left,y,STAGE,h,a,hx,true);
                continue;
            }
            ctx.drawPanel(left,y,COL,h,14,s.surface(),M3ThemeManager.getInstance().getEffectiveMenuSurfaceAlpha()*a);
            ctx.drawGlassSheen(left,y,COL,h,14,.62f*a);
            ctx.strokePanel(left,y,COL,h,14,.7f,ColorUtil.scaleAlpha(s.onSurface(),.14f*a));
            Frost.edge(ctx,left,y,COL,14,a,i);
            Frost.garland(ctx,left+13,y+1,COL-26,a,i,0);
            boolean themes=i==4;
            String title=themes ? PulseLocalization.ui("Темы","Themes") : COLUMNS[i].getTitle();
            if(!themes && i==3) title=PulseLocalization.ui("Игрок и разное","Player & misc");
            int matches=themes?PRESETS.length:groups.get(i).size();
            ctx.fillRoundedRect(left+COL-30,y+12,23,17,5,ColorUtil.scaleAlpha(s.primary(),.11f*a));
            ctx.drawCenteredText(String.valueOf(matches),left+COL-18.5f,y+20.5f,8,accent,true);
            ctx.fillRect(left+8,y+36,COL-16,.65f,ColorUtil.scaleAlpha(s.onSurface(),.10f*a));
            float tx=left+21;
            ctx.drawIcon(themes ? PulseIcon.PALETTE : COLUMNS[i].icon, tx-6,y+21,13,accent);
            MenuFrame.label(ctx,title,tx+7,y+21,11.3f,ink);
            float top=y+42, bottom=y+h-9;
            if(themes) {
                for(int b=0;b<2;b++) {
                    float bx=left+7+b*79;
                    float hover = updateUiHover(b==0?"panel:color":"panel:preview",
                            hx>=bx && hx<bx+75 && hy>=top && hy<top+24,dt);
                    ctx.fillRoundedRect(bx,top-hover,75,24,6+2*hover,ColorUtil.scaleAlpha(s.primary(),((b==0?.18f:.09f)+.12f*hover)*a));
                    ctx.drawCenteredText(b==0?PulseLocalization.ui("Цвета","Colors"):"ESP",bx+37.5f,top+12-hover,10,
                            ColorUtil.lerp(ink,accent,hover),false);
                    hitRects.add(new HitRect(bx,top,75,24,b==0 ? ()->minecraft.gui.setScreen(profile(this)) : ()->preview=true,null));
                }
                top+=31;
            }
            int count=themes?PRESETS.length:groups.get(i).size();
            float visible=bottom-top;
            int expanded=themes || expandedModule==null ? -1 : groups.get(i).indexOf(expandedModule);
            float extra=expanded<0?0:expansionHeight;
            limits[i]=Math.max(0,count*30-5+extra-visible);
            if(expanded>=0 && focusExpanded) {
                COLUMN_OFFSETS[i]=Math.max(COLUMN_OFFSETS[i],expanded*30+Math.min(150,visible)-visible);
                focusExpanded=expansion.getValue()<.94f;
            }
            COLUMN_OFFSETS[i]=Mth.clamp(COLUMN_OFFSETS[i],0,limits[i]);
            positions[i]+= (COLUMN_OFFSETS[i]-positions[i])*(1-(float)Math.exp(-19*dt));
            positions[i]=Mth.clamp(positions[i],0,limits[i]);
            float scroll=positions[i];
            int start=hitRects.size();
            ctx.pushScissor(left,top,COL,visible);
            ctx.beginRowBatch();
            for(int j=0;j<count;j++) {
                float baseY=top+j*30-scroll+(expanded>=0 && j>expanded?extra:0);
                if(baseY+30+(j==expanded?extra:0)<=top) continue;
                if(baseY>=bottom) break;
                float rowReveal = themes ? 1 : stagger(searchResultsEnter.getValue(),
                        .27f*Math.clamp((baseY-top)/visible,0f,1f));
                float ry=baseY+4*(1-rowReveal);
                float rx=left+7+3*(1-rowReveal),rw=COL-14;
                if (a < .08f || ry >= bottom) continue;
                boolean hover=hx>=rx && hx<=rx+rw && hy>=Math.max(top,ry) && hy<=Math.min(bottom,ry+25);
                Module m=themes?null:groups.get(i).get(j);
                M3ThemeManager theme=M3ThemeManager.getInstance();
                boolean on=themes ? !theme.isCustomThemeActive() && theme.getPreset()==PRESETS[j] : m.isEnabled();
                String motionKey = themes ? PRESETS[j].name() : m.getId();
                float focus = updateUiHover(motionKey,hover,dt);
                float enabled = updateUiActive(motionKey,on,dt);
                int surface=ColorUtil.lerp(s.onSurface(),s.primary(),enabled);
                ctx.fillRoundedRect(rx,ry,rw,25,6,ColorUtil.scaleAlpha(surface,a*(.035f+.125f*enabled+.09f*focus)));
                ctx.strokeRoundedRect(rx,ry,rw,25,6,.7f,ColorUtil.scaleAlpha(surface,a*(.1f+.13f*enabled+.15f*focus)));
                if(themes) {
                    var p=PRESETS[j];
                    ctx.fillRoundedRect(rx+7-focus,ry+6-focus,13+2*focus,13+2*focus,4,ColorUtil.scaleAlpha(p.getSeedColor(),a));
                    if (enabled > .01f) ctx.drawIcon(PulseIcon.CHECK,rx+rw-12,ry+12,10,ColorUtil.scaleAlpha(accent,enabled));
                    MenuFrame.label(ctx,ctx.truncateText(p.getDisplayName(),rw-48,10.5f,false),rx+28+focus,ry+12.5f,10.5f,ink);
                    hitRects.add(new HitRect(rx,ry,rw,25,()->{
                        theme.setPreset(p);
                        themeWaveX = rx + 13.5f;
                        themeWaveY = ry + 12.5f;
                        themeWaveColor = ColorUtil.scaleAlpha(p.getSeedColor(), .25f);
                        themeWaveProgress = 0;
                        PulseConfig.getInstance().markDirty();
                        playUiClick();
                    },null));
                } else {
                    if(hover) hoveredModule=m;
                    if(enabled>.01f) ctx.fillPill(rx,ry+12.5f-6.5f*enabled,2,13*enabled,ColorUtil.scaleAlpha(accent,enabled));
                    ModuleIcons.draw(ctx,m.getId(),rx+13+focus,ry+12.5f,14+focus,
                            ColorUtil.scaleAlpha(ColorUtil.lerp(s.onSurfaceVariant(),s.primary(),Math.max(enabled,focus)),a));
                    String key=listeningModule==m ? formatListeningLabel("...") : m.getBind().isBound()?m.getBind().getCompactLabel():"";
                    key=ctx.truncateText(key,45,9,false);
                    float kw=key.isEmpty()?0:ctx.measureText(key,9)+7;
                    MenuFrame.label(ctx,ctx.truncateText(m.getName(),rw-46-kw,10.6f,false),rx+24+focus,ry+12.5f,10.6f,
                            ColorUtil.scaleAlpha(ink,(.77f+.23f*Math.max(focus,enabled))*(.58f+.42f*rowReveal)));
                    if(kw>0) MenuFrame.label(ctx,key,rx+rw-20-kw,ry+12.5f,9,accent);
                    float opened = disclosure(m);
                    if (opened>.01f) chevron(ctx,rx+rw-13,ry+12.5f,9,ColorUtil.scaleAlpha(accent,opened),opened);
                    if (opened<.99f) for (int dot=-1;dot<=1;dot++) {
                        float gap=(3+.7f*focus)*(1-opened);
                        ctx.fillCircle(rx+rw-13+dot*gap,ry+12.5f,.85f+.16f*focus,
                                ColorUtil.scaleAlpha(ink,(.55f+.35f*focus)*(1-opened)));
                    }
                    Runnable settings=()->{ selectModule(selectedModule==m?null:m); playUiClick(); };
                    hitRects.add(new HitRect(rx,ry,rw,25,m::toggle,settings,()->listenForBind(m)));
                    hitRects.add(new HitRect(rx+rw-22,ry,22,25,settings,settings));
                    if(j==expanded) {
                        ctx.endRowBatch();
                        renderInline(ctx,s,rx,ry+27,rw,top,bottom,hx,hy,a,dt);
                        ctx.beginRowBatch();
                    }
                }
            }
            ctx.endRowBatch();
            if(count==0) ctx.drawCenteredText(PulseLocalization.ui("Нет совпадений","No matches"),left+COL/2,top+18,10,ink,false);
            ctx.popScissor();
            clipHitRects(start,left,top,left+COL,bottom);
            if(limits[i]>0) {
                float thumb=Math.min(visible-1,Math.max(18,visible*visible/(visible+limits[i])));
                float barY=top+(visible-thumb)*scroll/limits[i];
                ctx.fillPill(left+COL-4,barY,1.9f,thumb,ColorUtil.scaleAlpha(accent,.62f));
                final int col=i;
                final float edge=top,grip=hy>=barY && hy<=barY+thumb?hy-barY:thumb/2;
                hitRects.add(new HitRect(left+COL-7,top,7,visible,()->{
                    activeDrag=(px,py)->positions[col]=COLUMN_OFFSETS[col]=Mth.clamp((py-edge-grip)/(visible-thumb),0,1)*limits[col];
                    activeDrag.onDrag(mx,my);
                },null));
            }
        }
        a = initialAlpha;
        y = initialY;
        accent = ColorUtil.scaleAlpha(s.primary(),a);
        float bar=y+h+9+(1-stagger(panelProgress,.12f))*7, barX=x+(span-608)/2;
        ctx.drawPanel(barX,bar,608,42,12,s.surface(),.9f*a);
        var theme=M3ThemeManager.getInstance();
        float daylight=updateUiActive("columns:day",!theme.isDarkMode(),dt);
        ctx.drawIcon(PulseIcon.MOON,barX+22,bar+21+4*daylight,16-7*daylight,ColorUtil.scaleAlpha(accent,1-daylight));
        ctx.drawIcon(PulseIcon.SUN,barX+22,bar+17+4*daylight,9+7*daylight,ColorUtil.scaleAlpha(accent,daylight));
        hitRects.add(new HitRect(barX,bar,40,42,()->{
            theme.toggleDarkMode();
            themeWaveX=barX+22;
            themeWaveY=bar+21;
            themeWaveColor=ColorUtil.scaleAlpha(s.surface(),.52f);
            themeWaveProgress=0;
            PulseConfig.getInstance().markDirty();
            playUiClick();
        },null));
        renderAppBar(ctx,s,barX+37,bar-6,364,54,hx,hy,a,dt);
        choiceButton(ctx,s,PulseIcon.WARDROBE,wardrobe?PulseLocalization.ui("Назад","Back"):NavTab.COSMETICS.getTitle(),
                wardrobe,barX+403,bar+7,101,28,hx,hy,a,dt,()->switchTab(wardrobe?lastActiveTab:NavTab.COSMETICS));
        choiceButton(ctx,s,PulseIcon.HUD,PulseLocalization.ui("Интерфейс","Interface"),false,barX+508,bar+7,93,28,
                hx,hy,a,dt,()->minecraft.gui.setScreen(profile(this)));
        ripples.removeIf(r -> {
            if (r.isClipToContent()) return false;
            r.render(ctx);
            return r.update(dt);
        });
        renderProfileMenu(ctx,s,barX+46,bar-6,h,mx,my,a,dt);
    }

    private void renderPanelAtmosphere(PulseDrawContext ctx,M3ColorScheme scheme,float alpha,
                                       float mx,float my,float dock) {
        float lw=ctx.getLogicalWidth(), lh=ctx.getLogicalHeight();
        float fit=baseFit(lw,lh,panelSpan(),true);
        float w=Mth.lerp(dock,2*STEP+COL,AtmosphereEditor.WIDTH);
        float h=Mth.lerp(dock,columnHeight(lh,fit),AtmosphereEditor.HEIGHT);
        float x=Mth.lerp(dock,(lw-panelSpan())/2+STEP,(lw-AtmosphereEditor.WIDTH)/2);
        float y=(lh-h-54*(1-dock))/2;
        lastWinX=x; lastWinY=y; lastWinW=w; lastWinH=h;
        ctx.drawElevationShadow(x,y,w,h,16,3,ColorUtil.scaleAlpha(scheme.shadow(),alpha));
        drawEditorGlass(ctx,scheme,x,y,w,h,scheme.surface(),alpha,dock);
        Frost.edge(ctx,x,y,w,16,alpha);
        Frost.garland(ctx,x+17,y,w-34,alpha);
        ctx.strokeRoundedRect(x,y,w,h,16,.85f,ColorUtil.scaleAlpha(scheme.onSurface(),.14f*alpha));
        float inset=12-2*dock;
        atmosphereEditor.draw(ctx,x+12,y+inset,w-24,h-2*inset,mx,my,alpha);
    }

    private static void drawEditorGlass(PulseDrawContext ctx,M3ColorScheme scheme,float x,float y,
                                        float w,float h,int bg,float alpha,float dock) {
        int glass=ColorUtil.lerp(scheme.surface(),scheme.primary(),.035f);
        ctx.drawAtmosphereGlass(x,y,w,h,16,ColorUtil.lerp(bg,glass,dock),alpha);
        ctx.fillRoundedRectGradientV(x,y,w,h,16,
                ColorUtil.scaleAlpha(scheme.surfaceContainerHigh(),.32f*alpha*dock),
                ColorUtil.scaleAlpha(scheme.surfaceContainerLowest(),.46f*alpha*dock));
    }

    private void renderClassic(
            PulseDrawContext ctx, M3ColorScheme scheme,
            float alpha, float mx, float my, float dt
    ) {
        boolean wardrobe=activeTab==NavTab.COSMETICS;
        if (atmosphereEditor==null) {
            if(wardrobe) filterCosmetics(); else filterColumns();
        }
        float dock=atmosphereEditor==null ? 0 : atmosphereEditor.sideAmount();
        float width=Mth.lerp(dock,classicWidth(),AtmosphereEditor.WIDTH);
        float height=Mth.lerp(dock,452,AtmosphereEditor.HEIGHT);
        float x=(ctx.getLogicalWidth()-width)/2, y=(ctx.getLogicalHeight()-height)/2;
        lastWinX=x; lastWinY=y; lastWinW=width; lastWinH=height;
        float hx=profilesOpen ? -10000 : mx, hy=profilesOpen ? -10000 : my;
        var theme=M3ThemeManager.getInstance();
        float day=lightness(scheme);
        int bg=ColorUtil.lerp(ColorUtil.lerp(frostLayout()?0xff141223:0xff191b21,0xffeeeeF3,day),scheme.primary(),.05f);
        int edge=ColorUtil.scaleAlpha(scheme.onSurface(),.14f*alpha);
        int muted=ColorUtil.scaleAlpha(scheme.onSurfaceVariant(),alpha);
        ctx.drawElevationShadow(x,y,width,height,16,3,ColorUtil.scaleAlpha(scheme.shadow(),alpha));
        if (atmosphereEditor != null) {
            drawEditorGlass(ctx,scheme,x,y,width,height,bg,alpha,dock);
        } else {
            ctx.drawPanel(x,y,width,height,16,bg,(.46f+.32f*theme.getEffectiveMenuSurfaceAlpha()+day*.17f)*alpha);
        }
        float rail=1-dock;
        if (rail>.001f) {
            int railColor=ColorUtil.lerp(0xff08090d,0xfffafafd,day);
            float corner=Math.min(16,156*rail);
            ctx.fillRoundedRect(x,y,156*rail,height,corner,0,0,corner,ColorUtil.scaleAlpha(railColor,.87f*alpha*rail));
            // Fade the whole rail before it becomes too narrow to read. Never crop labels in flight.
            if (dock==0) {
                renderSidebar(ctx,scheme,x,y,hx,hy,alpha,dt);
            } else if (rail>.58f) {
                float reveal=(rail-.58f)/.42f;
                ctx.pushTransform();
                ctx.scaleAround(x,y+height/2,rail,rail);
                renderSidebar(ctx,scheme,x,y+height/2-226,-10000,-10000,alpha*reveal*reveal*(3-2*reveal),dt);
                ctx.popTransform();
                hitRects.clear();
            }
            if(frostLayout()) ctx.strokeRoundedRect(x,y,width,height,16,.95f,ColorUtil.scaleAlpha(0xffe6deff,.62f*alpha*rail));
            float grip=updateUiHover("frame:grip",draggingWindow || (Math.abs(hx-x-width/2)<32 && hy>=y && hy<=y+12),dt);
            ctx.fillPill(x+width/2-22-grip*5,y+4,44+10*grip,2,ColorUtil.scaleAlpha(scheme.onSurface(),(.13f+.45f*grip)*alpha*rail));
        }
        // The grip disappears as the editor docks. Close the gap without respawning the lights.
        if (frostLayout() && prismGlass()) {
            ctx.drawGlassSheen(x,y,width,height,16,.82f*alpha);
            ctx.fillRoundedRectGradientH(x+16,y-.45f,width*.48f,1.1f,.5f,
                    ColorUtil.scaleAlpha(0xfffafaff,alpha),0x00c5cbff);
            ctx.fillRoundedRectGradientH(x+width*.52f-16,y+height-.65f,width*.48f,1.1f,.5f,
                    0x00c5cbff,ColorUtil.scaleAlpha(0xffe6e9ff,alpha));
        } else {
            Frost.edge(ctx,x,y,width,16,alpha);
            Frost.garland(ctx,x+17,y+rail,width-34,alpha,0,56*rail);
        }
        ctx.strokeRoundedRect(x,y,width,height,16,.85f,edge);
        if (atmosphereEditor != null) {
            float inset=12-2*dock;
            atmosphereEditor.draw(ctx,x+12+156*rail,y+inset,width-24-156*rail,height-2*inset,hx,hy,alpha);
            return;
        }
        float right=x+width;
        renderAppBar(ctx,scheme,x+157,y,width-157,54,hx,hy,alpha,dt);
        ctx.fillRect(x+166,y+52,width-176,.55f,edge);
        if(wardrobe) {
            renderWardrobe(ctx,scheme,x+168,y+55,width-180,386,hx,hy,alpha,dt);
        } else {
            String title = listTitle();
            float titleEnter = tabEnterAnim.getValue();
            float titleY = y+67+4*(1-titleEnter)*tabDirection;
            MenuFrame.label(ctx,title,x+174,titleY,10.5f,ColorUtil.scaleAlpha(muted,titleEnter));
            if(activeTab==NavTab.RENDER && searchQuery.isBlank() && !favoritesOnly) {
                float hover=updateUiHover("preview",hx>=right-123 && hx<right-12 && Math.abs(hy-y-67)<12,dt);
                int tone=ColorUtil.lerp(muted,ColorUtil.scaleAlpha(scheme.primary(),alpha),preview?1:hover);
                ctx.drawIcon(PulseIcon.RENDER,right-107,y+67,11+hover,tone);
                MenuFrame.label(ctx,PulseLocalization.ui("Предпросмотр","Preview"),right-95,y+67,9,tone);
                hitRects.add(new HitRect(right-123,y+55,111,24,()->{
                    selectModule(null);
                    preview=!preview;
                    playUiClick();
                },null));
            }
            boolean split=(!frostLayout() && expandedModule!=null) || classicPreview();
            int inset=ColorUtil.lerp(0xff080a0d,0xffffffff,day);
            ctx.fillRoundedRect(x+166,y+81,width-176,361,11,ColorUtil.scaleAlpha(inset,(frostLayout()?.32f:.73f)*alpha));
            splitEnter.setTarget(split && (selectedModule != null || classicPreview()) ? 1 : 0);
            float reveal = splitEnter.update(dt);
            float divider = x + inspectorDivider(width);
            renderContent(ctx,scheme,x+172,y+84,split ? divider-x-178 : width-188,355,hx,hy,alpha,dt);
            int enabled=0;
            for(Module m:visibleModules) if(m.isEnabled()) enabled++;
            String count=PulseLocalization.ui("Включено  ","Enabled  ")+enabled+" / "+visibleModules.size();
            MenuFrame.label(ctx,count,x+184+ctx.measureText(title,10.5f),titleY,8.5f,
                    ColorUtil.scaleAlpha(scheme.primary(),alpha*titleEnter));
            if(split) {
                float insetY = 169.5f * (1 - reveal);
                ctx.fillRect(divider,y+92+insetY,.6f,339*reveal,ColorUtil.scaleAlpha(edge,reveal));
                float shift = 9 * (1 - reveal);
                int firstHit = hitRects.size();
                if(expandedModule!=null) renderInspector(ctx,scheme,divider+12+shift,y+89,right-divider-34,345,hx,hy,alpha,dt);
                else renderPreview(ctx,scheme,divider+7+shift,y+86,right-divider-22,350,alpha*reveal,hx,true);
                if (reveal < .08f || (expandedModule != null && selectedModule == null))
                    hitRects.subList(firstHit, hitRects.size()).clear();
            }
        }
        Iterator<RippleEffect> it = ripples.iterator();
        while (it.hasNext()) {
            RippleEffect r = it.next();
            if (!r.isClipToContent()) {
                r.render(ctx);
                if (r.update(dt)) {
                    it.remove();
                }
            }
        }
        renderProfileMenu(ctx, scheme, x+168, y+47, 393, mx, my, alpha, dt);
    }

    private void renderProfileMenu(PulseDrawContext ctx, M3ColorScheme scheme, float x, float y,
                                   float available, float mx, float my, float alpha, float dt) {
        float t = profileMenuEnter.getValue();
        if (profilesOpen) hitRects.clear();
        if (t <= .01f) return;
        int before = hitRects.size();
        float offset = 7 * (1 - t);
        if (columnsVisible()) {
            int rows = ClickGuiStyle.visibleProfiles(available, ConfigManager.getInstance().getCachedConfigs().size());
            y -= ClickGuiStyle.profileHeight(rows) - offset;
        } else y -= offset;
        renderProfiles(ctx, scheme, x, y, 234, available,
                profilesOpen ? mx : -10000, profilesOpen ? my : -10000, alpha * t,dt);
        if (!profilesOpen || t < .18f) hitRects.subList(before, hitRects.size()).clear();
    }

    private void closeProfiles() {
        profilesOpen = configInputFocused = selectConfigText = submitDown = false;
        configConfirm.cancel();
        hitRects.clear();
    }

    private void handleConfigKey(KeyEvent event) {
        int key = event.key();
        if (event.hasControlDown() && key == InputConstants.KEY_A) {
            selectConfigText = !configInput.isEmpty();
        } else if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) {
            if (!submitDown) {
                submitDown = true;
                saveProfile(configInput, true);
                playUiClick();
            }
        } else if (key == InputConstants.KEY_BACKSPACE || (selectConfigText && key == InputConstants.KEY_DELETE)) {
            setConfigFeedback("");
            configInput = MenuSearch.backspace(configInput,selectConfigText || event.hasControlDown());
            selectConfigText = false;
        } else if (event.isPaste()) {
            setConfigFeedback("");
            configInput = appendClipboardText(selectConfigText ? "" : configInput, 24, true);
            selectConfigText = false;
        }
    }
    private boolean profilesOpen;
    private int profileOffset;

    private void profileAction(PulseDrawContext ctx,M3ColorScheme scheme,float cx,float cy,float mx,float my,
                               float alpha,float dt,String key,PulseIcon icon,boolean active,boolean danger,Runnable action) {
        boolean hover = Math.abs(mx-cx)<13 && Math.abs(my-cy)<13;
        float focus = updateUiHover("profiles:"+key,hover,dt);
        int bg = danger ? scheme.errorContainer() : scheme.primary();
        int fg = danger ? scheme.onErrorContainer() : scheme.onPrimary();
        if (active || focus>.01f) ctx.fillRoundedRect(cx-11,cy-11,22,22,6,
                ColorUtil.scaleAlpha(bg,alpha*(active ? 1 : (danger ? .85f : .15f)*focus)));
        int ink = active ? fg : ColorUtil.lerp(scheme.onSurfaceVariant(),danger ? fg : scheme.primary(),focus);
        ctx.drawIcon(icon,cx,cy,icon==PulseIcon.CLOSE ? 10 : 12,ColorUtil.scaleAlpha(ink,alpha));
        hitRects.add(new HitRect(cx-13,cy-13,26,26,()->{action.run(); playUiClick();},null));
    }

    private void renderConfigInput(PulseDrawContext ctx,M3ColorScheme scheme,float x,float y,float w,
                                   float mx,float my,float alpha,float dt) {
        float left=x+8, width=w-74, cy=y+20;
        int accent=ColorUtil.scaleAlpha(scheme.primary(),alpha);
        int muted=ColorUtil.scaleAlpha(scheme.onSurfaceVariant(),alpha);
        boolean empty=configInput.isEmpty();
        ctx.fillRoundedRect(left,y+8,width,24,6,ColorUtil.scaleAlpha(scheme.surfaceContainerHighest(),alpha));
        if (configInputFocused) ctx.strokeRoundedRect(left,y+8,width,24,6,1,accent);
        String text=empty ? PulseLocalization.ui("Имя конфига","Config name")
                : fieldText(ctx,configInput,width-18,configInputFocused);
        float length=ctx.measureText(text,9);
        if (selectConfigText && !empty)
            ctx.fillRoundedRect(left+6,cy-8,length+4,16,3,ColorUtil.scaleAlpha(accent,.32f));
        MenuFrame.label(ctx,text,left+8,cy,9,empty?muted:ColorUtil.scaleAlpha(scheme.onSurface(),alpha));
        if (configInputFocused && !selectConfigText && System.currentTimeMillis()%1000<500)
            ctx.fillPill(left+7+(empty?0:length+2),cy-6,1.1f,12,accent);
        hitRects.add(new HitRect(left,y+8,width,24,()->{
            configInputFocused=true;
            if (configConfirm.remaining()>0) setConfigFeedback("");
        },null));

        float folder=x+w-49, plus=x+w-20;
        float focus=updateUiHover("profiles:folder",Math.abs(mx-folder)<13 && Math.abs(my-cy)<13,dt);
        if (focus>.01f) ctx.fillRoundedRect(folder-11,cy-11,22,22,6,ColorUtil.scaleAlpha(accent,.15f*focus));
        ctx.strokeRoundedRect(folder-6,cy-4,12,9,1,1,muted);
        ctx.fillRoundedRect(folder-6,cy-6,6,3,1,muted);
        hitRects.add(new HitRect(folder-13,cy-13,26,26,()->{
            setConfigFeedback("");
            ConfigManager.getInstance().openConfigsFolder();
            playUiClick();
        },null));

        boolean replace=configConfirm.pending("save:"+ConfigManager.sanitizeConfigName(configInput));
        float hover=updateUiHover("profiles:new",Math.abs(mx-plus)<13 && Math.abs(my-cy)<13,dt);
        ctx.fillRoundedRect(plus-12,cy-12,24,24,7,ColorUtil.scaleAlpha(
                ColorUtil.stateLayer(scheme.primary(),scheme.onPrimary(),hover*.13f),alpha));
        int ink=ColorUtil.scaleAlpha(scheme.onPrimary(),alpha);
        if (replace) ctx.drawIcon(PulseIcon.CHECK,plus,cy,12,ink);
        else {
            ctx.fillPill(plus-5,cy-.7f,10,1.4f,ink);
            ctx.fillPill(plus-.7f,cy-5,1.4f,10,ink);
        }
        hitRects.add(new HitRect(plus-13,cy-13,26,26,()->{
            configInputFocused=true;
            if (!configInput.isBlank()) saveProfile(configInput,true);
            else setConfigFeedback(PulseLocalization.ui("Введите имя","Enter a name"));
            playUiClick();
        },null));
    }

    private void renderConfigFooter(PulseDrawContext ctx,M3ColorScheme scheme,float x,float y,float w,
                                    float mx,float my,float alpha,float dt) {
        var cm=ConfigManager.getInstance();
        ctx.fillRect(x+9,y,w-18,.7f,ColorUtil.scaleAlpha(scheme.outlineVariant(),alpha*.65f));
        boolean feedback = !configFeedback.isEmpty() && System.currentTimeMillis()<configFeedbackUntilMs;
        float remaining=configConfirm.remaining();
        if (remaining>0) ctx.fillPill(x+9,y,(w-18)*remaining,1,ColorUtil.scaleAlpha(scheme.primary(),alpha));
        if (feedback) {
            float appear=Mth.clamp(configMessage.update(dt),0,1);
            MenuFrame.label(ctx,ctx.truncateText(configFeedback,w-84,9,false),x+12,y+16,9,
                    ColorUtil.scaleAlpha(scheme.primary(),alpha*appear));
        } else {
            float hover=updateUiHover("profiles:refresh",mx>=x+6 && mx<x+79 && my>=y && my<y+30,dt);
            String label=PulseLocalization.ui("Обновить","Refresh");
            MenuFrame.label(ctx,label,x+13,y+16,9,ColorUtil.scaleAlpha(
                    ColorUtil.lerp(scheme.onSurfaceVariant(),scheme.primary(),hover),alpha));
            hitRects.add(new HitRect(x+6,y+2,73,27,()->{
                cm.refreshCache();
                profileOffset=-1;
                setConfigFeedback(PulseLocalization.ui("Обновлено","Refreshed"));
                playUiClick();
            },null));
        }
        boolean pending=configConfirm.pending("reset");
        float hover=updateUiHover("profiles:reset",mx>x+w-65 && mx<x+w-6 && my>=y && my<y+30,dt);
        ctx.fillRoundedRect(x+w-64,y+5,56,21,6,ColorUtil.scaleAlpha(scheme.errorContainer(),alpha*(pending?1:.48f+.4f*hover)));
        ctx.drawCenteredText(pending?PulseLocalization.ui("Точно?","Confirm?"):PulseLocalization.ui("Сброс","Reset"),
                x+w-36,y+15.5f,9,ColorUtil.scaleAlpha(scheme.onErrorContainer(),alpha),false);
        hitRects.add(new HitRect(x+w-65,y+2,59,27,()->{
            playUiClick();
            if (!confirmConfig("reset",PulseLocalization.ui("Сбросить настройки?", "Reset settings?"))) return;
            cm.queueResetToDefault(()->setConfigFeedback(PulseLocalization.ui("Настройки сброшены","Settings reset")));
        },null));
    }

    private void renderProfiles(PulseDrawContext ctx, M3ColorScheme scheme, float x, float y,
                                float w, float available, float mx, float my, float alpha, float dt) {
        ConfigManager cm = ConfigManager.getInstance();
        var entries = cm.getCachedConfigs();
        int rows = ClickGuiStyle.visibleProfiles(available, entries.size());
        String current = cm.getActiveConfigName();
        if (profileOffset < 0) {
            profileOffset = 0;
            for (int i = 0; i < entries.size(); i++) {
                if (entries.get(i).name().equalsIgnoreCase(current)) {
                    profileOffset = ClickGuiStyle.profileStart(i, rows, entries.size());
                    break;
                }
            }
            profileScroll.snapTo(profileOffset);
        }
        int limit = entries.size()-rows;
        profileOffset = Mth.clamp(profileOffset, 0, limit);
        profileScroll.setTarget(profileOffset);
        float offset = Math.clamp(profileScroll.update(dt), 0f, (float)limit);
        float h = ClickGuiStyle.profileHeight(rows);
        int muted = ColorUtil.scaleAlpha(scheme.onSurfaceVariant(), alpha);
        int accent = ColorUtil.scaleAlpha(scheme.primary(), alpha);
        ctx.drawShadow(x, y, w, h, 13, 22, 4, ColorUtil.scaleAlpha(scheme.shadow(), .68f * alpha));
        ctx.drawShadow(x, y, w, h, 13, 8, 1, ColorUtil.scaleAlpha(scheme.shadow(), .44f * alpha));
        // A solid surface keeps the module labels below the dropdown out of the text field.
        ctx.fillRoundedRect(x,y,w,h,13,ColorUtil.withAlpha(scheme.surfaceContainerLow(),Math.round(255*Mth.clamp(alpha,0,1))));
        ctx.strokeRoundedRect(x,y,w,h,13,.8f,ColorUtil.scaleAlpha(scheme.outlineVariant(),.65f*alpha));
        hitRects.add(new HitRect(x,y,w,h,null,null));
        renderConfigInput(ctx,scheme,x,y,w,mx,my,alpha,dt);
        renderConfigFooter(ctx,scheme,x,y+h-32,w,mx,my,alpha,dt);
        if (rows == 0) {
            ctx.drawCenteredText(PulseLocalization.ui("Введите имя и нажмите +", "Enter a name and press +"),
                    x+w/2,y+54,9,muted,false);
            return;
        }
        int start = hitRects.size();
        float topY = y+39, bottomY = topY + rows*30;
        ctx.pushScissor(x,topY,w,rows*32);
        for (int i=(int)offset; i<Math.min(entries.size(),(int)offset+rows+1); i++) {
            String name = entries.get(i).name();
            float top = topY+1+(i-offset)*30;
            float enter = stagger(profileMenuEnter.getValue(),.32f*(i-(int)offset)/rows);
            boolean selected = name.equalsIgnoreCase(current);
            boolean hover = mx>=x+5 && mx<x+w-5 && my>=Math.max(top,topY) && my<Math.min(top+30,bottomY);
            float focus = updateUiHover("profile:"+name,hover,dt);
            float a = alpha*enter;
            int ink = ColorUtil.scaleAlpha(ColorUtil.lerp(scheme.onSurfaceVariant(),scheme.onSurface(),selected?1:focus),a);
            if (selected || focus>.01f) {
                ctx.fillRoundedRect(x+6,top,w-12,28,6,ColorUtil.scaleAlpha(scheme.primary(),a*(selected?.15f:.08f*focus)));
            }
            if (selected) ctx.drawIcon(PulseIcon.CHECK,x+17,top+14,10,ColorUtil.scaleAlpha(scheme.primary(),a));
            float labelX=x+(selected ? 28 : 14)+focus;
            MenuFrame.label(ctx,ctx.truncateText(name,x+w-67-labelX,10.5f,false),labelX,top+14,10.5f,ink);
            if (a <= .12f) continue;
            hitRects.add(new HitRect(x+6,top,w-68,28,()->{
                closeProfiles();
                cm.queueLoadConfig(name, ok -> {
                    if (!ok) {
                        profilesOpen = true;
                        setConfigFeedback(PulseLocalization.ui("Ошибка загрузки", "Load failed"));
                    }
                });
                playUiClick();
            },null));
            boolean overwrite = configConfirm.pending("save:"+name);
            boolean deleting = configConfirm.pending("delete:"+name);
            profileAction(ctx,scheme,x+w-48,top+14,mx,my,a,dt,"write:"+name,
                    overwrite ? PulseIcon.CHECK : PulseIcon.SAVE,overwrite,false,()->saveProfile(name,false));
            profileAction(ctx,scheme,x+w-21,top+14,mx,my,a,dt,"delete:"+name,
                    deleting ? PulseIcon.CHECK : PulseIcon.CLOSE,deleting,true,()->{
                        if (!confirmConfig("delete:"+name,PulseLocalization.ui("Удалить ", "Delete ")+name+"?")) return;
                        boolean ok=cm.deleteConfig(name);
                        setConfigFeedback((ok ? PulseLocalization.ui("Удалён · ", "Deleted · ")
                                : PulseLocalization.ui("Ошибка удаления · ", "Delete failed · "))+name);
                    });
        }
        ctx.popScissor();
        clipHitRects(start,x,topY,x+w,bottomY);
        if (limit>0) {
            float thumb = (bottomY-topY)*rows/entries.size();
            ctx.fillPill(x+w-4,topY+offset/limit*(bottomY-topY-thumb),1.6f,thumb,ColorUtil.scaleAlpha(accent,.55f));
        }
    }

    record RailLayout(float top, float step, float profileTop) {
        static RailLayout fit(float y, float height) {
            float footer = height >= 280 ? 53 : 40;
            float available = height - footer - 65;
            return new RailLayout(y + 59, Math.min(32, available / (RAIL_TABS.size() + .7f)), y + height - footer);
        }

        float center(NavTab tab) {
            return top + (tab.ordinal() + 1.2f) * step;
        }
    }

    private List<Module> visibleModules=List.of();

    private String listTitle() {
        if (!searchQuery.isBlank()) return PulseLocalization.ui("Поиск","Search");
        return favoritesOnly ? PulseLocalization.ui("Избранное","Favorites") : activeTab.getTitle();
    }

    private boolean favoritesOnly;
    private float inspectorScroll, inspectorLimit;

    private void renderSidebar(PulseDrawContext ctx,M3ColorScheme s,float x,float y,
                               float mx,float my,float a,float dt) {
        var theme=M3ThemeManager.getInstance();
        int ink=ColorUtil.scaleAlpha(s.onSurface(),a);
        int muted=ColorUtil.scaleAlpha(s.onSurfaceVariant(),a);
        int accent=ColorUtil.scaleAlpha(s.primary(),a);
        ThemeEmblemRenderer.drawW(ctx,s,x+31,y+28,31,a);
        ctx.drawBoldText("WorkutaDLC",x+54,y+15,12.5f,ink);
        MenuFrame.label(ctx,"Fabric  /  26.3",x+54,y+37,8.6f,muted);
        MenuFrame.label(ctx,PulseLocalization.ui("Функции","Modules"),x+16,y+66,10,muted);

        boolean fav=favoritesOnly && activeTab!=NavTab.COSMETICS;
        float hover=updateUiHover("rail:theme",Math.abs(mx-x-107)<12 && Math.abs(my-y-66)<12,dt);
        float day=updateUiActive("rail:day",!theme.isDarkMode(),dt);
        int tone=ColorUtil.lerp(muted,accent,hover);
        if(day<1) ctx.drawIcon(PulseIcon.MOON,x+107,y+66-4*day,13+hover*2,ColorUtil.scaleAlpha(tone,1-day));
        if(day>0) ctx.drawIcon(PulseIcon.SUN,x+107,y+70-4*day,13+hover*2,ColorUtil.scaleAlpha(tone,day));
        hitRects.add(new HitRect(x+95,y+54,24,24,()->{
            theme.toggleDarkMode();
            themeWaveX=x+107;
            themeWaveY=y+66;
            themeWaveColor=theme.getScheme().surface();
            themeWaveProgress=0;
            PulseConfig.getInstance().markDirty();
            playUiClick();
        },null));
        float hot=updateUiHover("rail:fav",Math.abs(mx-x-134)<12 && Math.abs(my-y-66)<12,dt);
        float marked=updateUiActive("rail:marked",fav,dt);
        star(ctx,x+134,y+66-hot,ColorUtil.lerp(muted,accent,Math.max(marked,hot)),marked);
        hitRects.add(new HitRect(x+122,y+54,24,24,()->{
            switchTab(activeTab==NavTab.COSMETICS?lastActiveTab:activeTab);
            favoritesOnly=!fav;
            targetScroll=0;
            scrollAnim.snapTo(0);
        },null));

        if(!railReady) { railSlide.snapTo(activeTab.ordinal()); railReady=true; }
        railSlide.setTarget(activeTab.ordinal());
        float pos=y+98+32*railSlide.update(dt);
        railVisible.setTarget(!fav && searchQuery.isBlank() ? 1 : 0);
        float railAlpha = railVisible.update(dt);
        if (railAlpha>.01f) {
            float stretch = Math.min(5, Math.abs(railSlide.getTarget()-railSlide.getValue())*3);
            ctx.fillRoundedRect(x+9,pos-14,138,28,8,ColorUtil.scaleAlpha(s.primary(),.16f*a*railAlpha));
            float half = (7+stretch)*railAlpha;
            ctx.fillPill(x+9,pos-half,2.4f,2*half,ColorUtil.scaleAlpha(accent,railAlpha));
        }
        for(var tab:RAIL_TABS) {
            float cy=y+98+32*tab.ordinal();
            boolean over=mx>=x+9 && mx<x+147 && Math.abs(my-cy)<15;
            float t=updateUiHover(tab.name(),over,dt);
            float active=updateUiActive("rail:"+tab.name(),tab==activeTab && !fav && searchQuery.isBlank(),dt);
            ctx.fillRoundedRect(x+9,cy-14,138,28,8,ColorUtil.scaleAlpha(s.onSurface(),t*.055f*a));
            ctx.drawIcon(tab.icon,x+26+t,cy,13+t,ColorUtil.lerp(muted,accent,active));
            MenuFrame.label(ctx,tab.getTitle(),x+40+t*2,cy,11.7f,ColorUtil.lerp(muted,ink,Math.max(t,active)));
            hitRects.add(new HitRect(x+9,cy-15,138,30,()->switchTab(tab),null));
        }

        float profileHover=updateUiHover("rail:profile",mx>=x+9 && mx<x+147 && my>=y+399 && my<y+444,dt);
        ctx.fillRoundedRect(x+9,y+399,138,45,9,ColorUtil.scaleAlpha(s.onSurface(),(.05f+.06f*profileHover)*a));
        ThemeEmblemRenderer.drawClientAvatarBadge(ctx,s,x+14,y+410,23,11,a);
        String user=minecraft.player==null?"WorkutaDLC":minecraft.player.getName().getString();
        MenuFrame.label(ctx,ctx.truncateText(user,79,10.6f,false),x+44,y+416,10.6f,ink);
        MenuFrame.label(ctx,PulseLocalization.ui("Интерфейс","Interface"),x+44,y+430,8.4f,muted);
        ctx.drawIcon(PulseIcon.APPEARANCE,x+133,y+421,12+profileHover,muted);
        hitRects.add(new HitRect(x+9,y+399,138,45,()->minecraft.gui.setScreen(profile(this)),null));
    }

    private static final float[] STAR_X = new float[11], STAR_Y = new float[11];
    static {
        for (int i=0; i<=10; i++) {
            float radius = i%2 == 0 ? 6 : 3.1f;
            STAR_X[i] = radius * (float)Math.sin(i*Math.PI/5);
            STAR_Y[i] = -radius * (float)Math.cos(i*Math.PI/5);
        }
    }

    private static void star(PulseDrawContext ctx, float x, float y, int color, float value) {
        if (ColorUtil.alpha(color) == 0) return;
        float scale = 1 + .18f * 4*value*(1-value);
        int line = ColorUtil.scaleAlpha(color, 1-value);
        int fill = ColorUtil.scaleAlpha(color, value);
        ctx.beginMeshBatch();
        for (int i=1; i<=10; i++) {
            float px=x+STAR_X[i-1]*scale, py=y+STAR_Y[i-1]*scale;
            float nx=x+STAR_X[i]*scale, ny=y+STAR_Y[i]*scale;
            if (value>.01f) ctx.fillTriangle(x,y,fill,px,py,fill,nx,ny,fill);
            if (value<.99f) ctx.drawLine(px,py,nx,ny,1,line);
        }
        ctx.endMeshBatch();
    }

    private static void chevron(PulseDrawContext ctx, float x, float y, float size, int color, float progress) {
        if (progress <= .005f || progress >= .995f) {
            ctx.drawIcon(progress > .5f ? PulseIcon.CHEVRON_UP : PulseIcon.CHEVRON_DOWN, x,y,size,color);
            return;
        }
        ctx.pushTransform();
        ctx.rotateAround(x, y, (float)Math.PI * progress);
        ctx.drawIcon(PulseIcon.CHEVRON_DOWN, x, y, size, color);
        ctx.popTransform();
    }

    private float disclosure(Module module) {
        if (pinned.contains(module)) return 1;
        return expandedModule == module ? Math.clamp(expansion.getValue(),0f,1f) : 0;
    }

    static List<String> wrapDescription(String text, float width, java.util.function.ToDoubleFunction<String> measure) {
        List<String> lines = new ArrayList<>();
        String line = "";
        for (String word : text.strip().split("\\s+")) {
            String next = line.isEmpty() ? word : line + " " + word;
            if (measure.applyAsDouble(next) <= width) {
                line = next;
                continue;
            }
            if (!line.isEmpty()) lines.add(line);
            int start=0;
            for (int i=1;i<word.length();i++) {
                if (measure.applyAsDouble(word.substring(start,i+1))>width) {
                    lines.add(word.substring(start,i));
                    start=i;
                }
            }
            line=word.substring(start);
        }
        if (!line.isEmpty()) lines.add(line);
        return lines;
    }

    private String wrappedText;
    private List<String> wrappedLines=List.of();
    private float wrappedWidth, wrappedFont, wrappedDpi;

    private float drawDescription(PulseDrawContext ctx,Module module,float x,float y,float width,
                                  float size,float step,int color) {
        String text=PulseLocalization.moduleDescription(module);
        if (!text.equals(wrappedText) || width!=wrappedWidth || size!=wrappedFont || ctx.getDpiScale()!=wrappedDpi) {
            wrappedText=text;
            wrappedWidth=width;
            wrappedFont=size;
            wrappedDpi=ctx.getDpiScale();
            wrappedLines=wrapDescription(text,width,line->ctx.measureText(line,size));
        }
        for (String line:wrappedLines) {
            ctx.drawText(line,x,y,size,color);
            y+=step;
        }
        return y;
    }

    private static List<String> optionsOf(Setting<?> setting) {
        if (setting instanceof ModeSetting mode) return mode.getModes();
        if (setting instanceof MultiSelectSetting multiple) return multiple.getOptions();
        return List.of();
    }

    private static String optionLabel(Setting<?> setting, String option) {
        if (setting instanceof ModeSetting mode && "Rotation".equals(mode.getName()) && "Custom".equals(option)) {
            return PulseLocalization.ui("Кастомная", "Custom");
        }
        if (setting instanceof ModeSetting mode && "Return".equals(mode.getName())) {
            return switch (option) {
                case "Instant" -> PulseLocalization.ui("Мгновенно", "Instant");
                case "Camera" -> PulseLocalization.ui("Камеру", "Camera");
                case "Smooth" -> PulseLocalization.ui("Плавно", "Smooth");
                default -> PulseLocalization.optionLabel(option);
            };
        }
        return PulseLocalization.optionLabel(option);
    }

    private static int choiceColumns(PulseDrawContext ctx,List<String> options,float w) {
        float widest=0;
        for(String opt:options) widest=Math.max(widest,ctx.measureText(PulseLocalization.optionLabel(opt),8.6f));
        int maxColumns = options.equals(KillAuraModule.ROTATION_MODES) ? 2 : 3;
        return Math.max(1,Math.min(Math.min(options.size(),maxColumns),(int)(w/(widest+12))));
    }

    private static float inspectorRowHeight(PulseDrawContext ctx,Setting<?> setting,float w) {
        List<String> options=optionsOf(setting);
        if (!options.isEmpty()) return 26+22*Math.ceilDiv(options.size(),choiceColumns(ctx,options,w));
        if (setting instanceof BooleanSetting) return 29;
        return setting instanceof ColorSetting?39:36;
    }

    // In cell coordinates: scrolling, resizing or moving the dialog must not
    // leave an indicator chasing its parent in screen space.
    private final Map<ModeSetting, ChoiceMarker> markers = new java.util.IdentityHashMap<>();
    static final class ChoiceMarker {
        private final SpringAnimation column = new SpringAnimation(0, SpringAnimation.EFFECTS_DEFAULT);
        private final SpringAnimation row = new SpringAnimation(0, SpringAnimation.EFFECTS_DEFAULT);
        private int columns;

        void advance(int selected, int across, float dt) {
            int col = selected % across;
            int line = selected / across;
            if (columns != across) {
                columns = across;
                column.snapTo(col);
                row.snapTo(line);
            }
            column.setTarget(col);
            row.setTarget(line);
            column.update(dt);
            row.update(dt);
        }

        float x() { return column.getValue(); }
        float y() { return row.getValue(); }
    }

    private void renderChoices(PulseDrawContext ctx,M3ColorScheme s,Setting<?> setting,
                               float x,float y,float w,float mx,float my,float a,float dt) {
        List<String> choices=optionsOf(setting);
        int n=choiceColumns(ctx,choices,w);
        float pitch=(w+3)/n;
        boolean multi=setting instanceof MultiSelectSetting;
        ctx.drawIcon(multi?PulseIcon.CHECK:PulseIcon.MISC,x+5,y+10,10,ColorUtil.scaleAlpha(s.primary(),a));
        String title=PulseLocalization.settingLabel(setting.getName());
        MenuFrame.label(ctx,ctx.truncateText(title,w-17,9.5f,false),x+14,y+10,9.5f,ColorUtil.scaleAlpha(s.onSurfaceVariant(),a));
        if(multi) {
            var set=(MultiSelectSetting)setting;
            hitRects.add(new HitRect(x,y,w,19,null,()->{
                set.setSelectedValues(set.getSelectedCount()==choices.size()?List.of():choices);
                playUiClick();
            }));
        }
        ctx.fillRoundedRect(x,y+20,w,22*Math.ceilDiv(choices.size(),n)-2,6,
                ColorUtil.scaleAlpha(s.shadow(),a*(.17f-.125f*lightness(s))));
        int tint=ColorUtil.lerp(s.onSurface(),s.primary(),.57f);
        if (setting instanceof ModeSetting mode) {
            int index = choices.indexOf(mode.get());
            if (index >= 0) {
                ChoiceMarker marker = markers.computeIfAbsent(mode, _ -> new ChoiceMarker());
                marker.advance(index,n,dt);
                float left=x+marker.x()*pitch, top=y+20+marker.y()*22;
                ctx.fillRoundedRectGradientV(left,top,pitch-3,20,6,
                        ColorUtil.scaleAlpha(tint,.23f*a),ColorUtil.scaleAlpha(tint,.135f*a));
                ctx.strokeRoundedRect(left,top,pitch-3,20,6,.65f,ColorUtil.scaleAlpha(tint,.36f*a));
            }
        }
        for(int i=0;i<choices.size();i++) {
            String opt=choices.get(i);
            boolean on=setting instanceof ModeSetting mode ? mode.is(opt) : ((MultiSelectSetting)setting).isSelected(opt);
            float left=x+i%n*pitch,top=y+20+i/n*22,cell=pitch-3;
            boolean over=mx>=left && mx<left+cell && my>=top && my<top+20;
            String id="cell:"+System.identityHashCode(setting)+":"+i;
            float selected=updateUiActive(id,on,dt), focus=updateUiHover(id,over,dt);
            float fill = multi ? selected : 0;
            if (focus + fill > .01f) {
                float inset = multi ? 1.6f * (1 - selected) * (1 - focus) : 0;
                ctx.fillRoundedRectGradientV(left+inset,top+inset,cell-2*inset,20-2*inset,6,
                        ColorUtil.scaleAlpha(tint,(.23f*fill+.09f*focus)*a),
                        ColorUtil.scaleAlpha(tint,(.135f*fill+.045f*focus)*a));
                ctx.strokeRoundedRect(left+inset,top+inset,cell-2*inset,20-2*inset,6,.65f,
                        ColorUtil.scaleAlpha(tint,(.32f*fill+.14f*focus)*a));
            }
            String label=optionLabel(setting,opt);
            ctx.drawCenteredText(ctx.truncateText(label,cell-6,8.6f,false),left+cell/2,top+10-.7f*focus,8.6f,
                    ColorUtil.scaleAlpha(ColorUtil.lerp(s.onSurfaceVariant(),s.onSurface(),Math.max(selected,focus)),a),false);
            hitRects.add(new HitRect(left,top,cell,20,()->{
                if(setting instanceof ModeSetting mode) mode.setValue(opt);
                else ((MultiSelectSetting)setting).toggle(opt);
                playUiClick();
            },null));
        }
    }

    private static boolean hasRotationEditor(Module module) {
        if (!(module instanceof KillAuraModule aura)) return false;
        var mode = aura.getRotationSetting();
        return mode.is("Neuro") || mode.is("Custom");
    }

    private static float rotationPreviewRowHeight(boolean visible) {
        return visible ? 36.0f : 0.0f;
    }

    private void renderRotationPreviewButton(
            PulseDrawContext ctx, M3ColorScheme s, float x, float y, float w,
            float mx, float my, float alpha, float dt
    ) {
        boolean hover = mx >= x - 4 && mx <= x + w + 4 && my >= y && my < y + 36;
        float t = updateUiHover("rotation-preview-button", hover, dt);
        int fill = ColorUtil.scaleAlpha(s.primary(), alpha * (0.09f + 0.10f * t));
        ctx.fillRoundedRect(x - 4, y + 2, w + 8, 32, 7, fill);
        ctx.strokeRoundedRect(x - 4, y + 2, w + 8, 32, 7, 0.7f,
                ColorUtil.scaleAlpha(s.primary(), alpha * (0.24f + 0.28f * t)));
        ctx.drawIcon(PulseIcon.AURORA, x + 6, y + 18, 13 + t, ColorUtil.scaleAlpha(s.primary(), alpha));
        MenuFrame.label(ctx, ctx.truncateText(PulseLocalization.ui("Редактор ротаций", "Rotation editor"), w - 24, 10.0f, false),
                x + 17, y + 15, 10.0f, ColorUtil.scaleAlpha(s.onSurface(), alpha));
        MenuFrame.label(ctx, ctx.truncateText(ModuleManager.getInstance().getKillAura().getRotationSetting().is("Neuro")
                ? PulseLocalization.ui("Neuro · Авто и моя рука", "Neuro · Auto and my style")
                : PulseLocalization.ui("Custom · Кривые и точки", "Custom · Curves and points"), w - 24, 8.0f, false),
                x + 17, y + 26, 8.0f, ColorUtil.scaleAlpha(s.onSurfaceVariant(), alpha));
        hitRects.add(new HitRect(x - 4, y + 2, w + 8, 32, () -> {
            if (minecraft != null && minecraft.gui != null && hasRotationEditor(ModuleManager.getInstance().getKillAura())) {
                minecraft.gui.setScreen(rotationPreview(this));
            }
            playUiClick();
        }, null));
    }

    private void renderInspector(PulseDrawContext ctx,M3ColorScheme s,float x,float y,float w,float h,
                                 float mx,float my,float a,float dt) {
        Module m=expandedModule;
        int start=hitRects.size();
        float t=Mth.clamp(expansion.getValue(),0,1);
        a*=t;
        float bottom=y+h;
        y+=11*(1-t);
        int ink=ColorUtil.scaleAlpha(s.onSurface(),a);
        int muted=ColorUtil.scaleAlpha(s.onSurfaceVariant(),a);
        int accent=ColorUtil.scaleAlpha(s.primary(),a);
        int rule=ColorUtil.scaleAlpha(s.onSurface(),a*.105f);
        ModuleIcons.draw(ctx,m.getId(),x+13,y+15,17,accent);
        ctx.drawBoldText(ctx.truncateText(m.getName(),w-54,11,true),x+29,y+2,11,ink);
        MenuFrame.label(ctx,PulseLocalization.categoryName(m.getCategory()),x+29,y+23,8,muted);
        float close=updateUiHover("detail:close",Math.abs(mx-x-w+11)<11 && Math.abs(my-y-12)<11,dt);
        ctx.fillCircle(x+w-11,y+12,9,ColorUtil.scaleAlpha(s.onSurface(),.085f*close*a));
        ctx.drawIcon(PulseIcon.CLOSE,x+w-11,y+12,10+close,muted);
        hitRects.add(new HitRect(x+w-24,y,24,27,()->selectModule(null),null));
        float after=drawDescription(ctx,m,x+5,y+38,w-10,9.2f,12,muted);
        float cy=after+17;
        boolean listening=listeningModule==m;
        String bind=listening?formatListeningLabel("..."):m.getBind().isBound()?m.getBind().getCompactLabel()
                : PulseLocalization.ui("Без бинда","Unbound");
        ctx.fillRoundedRect(x+5,cy-10,80,20,6,ColorUtil.scaleAlpha(s.onSurface(),.056f*a));
        ctx.strokeRoundedRect(x+5,cy-10,80,20,6,.65f,listening?accent:rule);
        ctx.drawIcon(PulseIcon.KEYBINDS,x+16,cy,10,muted);
        ctx.drawCenteredText(ctx.truncateText(bind,54,8.6f,false),x+53,cy,8.6f,listening?accent:ink,false);
        hitRects.add(new HitRect(x+5,cy-11,80,22,()->listenForBind(m),()->{
            m.setBind(m.getBind().withMode(m.getBind().mode().toggled()));
            playUiClick();
        }));
        boolean pinned=PulseConfig.getInstance().isFavorite(m.getId());
        float mark = updateUiActive("detail:fav:"+m.getId(),pinned,dt);
        float starHover = updateUiHover("detail:star",Math.abs(mx-x-101)<12 && Math.abs(my-cy)<11,dt);
        star(ctx,x+101,cy-starHover,ColorUtil.lerp(muted,accent,Math.max(mark,starHover)),mark);
        hitRects.add(new HitRect(x+89,cy-11,24,22,()->toggleFavorite(m),null));
        renderM3Switch("inspector", dt, ctx,s,x+w-33,cy-7,27,14,Mth.clamp(m.getToggleAnim().getValue(),0,1),mx,my,a);
        hitRects.add(new HitRect(x+w-41,cy-13,41,26,m::toggle,null));
        ctx.fillRect(x+5,cy+21,w-10,.7f,rule);
        float top=cy+27,view=bottom-top,left=x+5,contentW=w-16;
        boolean rotationPreviewButton = hasRotationEditor(m);
        float total=rotationPreviewRowHeight(rotationPreviewButton);
        for(var setting:m.getSettings()) if(setting.isVisible()) total+=inspectorRowHeight(ctx,setting,contentW);
        if(total==0) {
            ctx.drawCenteredText(PulseLocalization.ui("Нет дополнительных настроек","No additional settings"),
                    x+w/2,top+24,9,muted,false);
        }
        inspectorLimit=Math.max(0,total+3-view);
        inspectorScroll=Math.min(inspectorScroll,inspectorLimit);
        inspectorMotion.setTarget(inspectorScroll);
        float offset=Mth.clamp(inspectorMotion.update(dt),0,inspectorLimit);
        float sy=top-offset;
        int first=hitRects.size();
        ctx.pushScissor(x,top,w-5,view);
        if(rotationPreviewButton) {
            if(sy+36>top && sy<bottom) {
                renderRotationPreviewButton(ctx,s,left,sy,contentW,mx,my>=top && my<bottom?my:-10000,a,dt);
            }
            sy+=36;
        }
        for(var setting:m.getSettings()) {
            if(!setting.isVisible()) continue;
            if(sy>=bottom) break;
            float height=inspectorRowHeight(ctx,setting,contentW);
            if(sy+height>top) {
                if(!optionsOf(setting).isEmpty()) {
                    renderChoices(ctx,s,setting,left,sy,contentW,mx,my>=top && my<bottom?my:-10000,a,dt);
                } else if(setting instanceof BooleanSetting flag) {
                    MenuFrame.label(ctx,ctx.truncateText(PulseLocalization.settingLabel(flag.getName()),contentW-34,9.7f,false),
                            left,sy+14,9.7f,ink);
                    float value=updateUiActive(m.getId()+":flag:"+flag.getName(),flag.get(),dt);
                    renderM3Switch(flag, dt, ctx,s,left+contentW-24,sy+7.5f,24,13,value,mx,my,a);
                    hitRects.add(new HitRect(left,sy,contentW,height,()->{flag.toggle();playUiClick();},null));
                } else if(!(setting instanceof ModeSetting || setting instanceof MultiSelectSetting)) {
                    renderSettingRow(ctx,s,m.getId(),setting,left,sy,contentW,mx,my,a,dt,top,bottom);
                }
            }
            sy+=height;
        }
        ctx.popScissor();
        clipHitRects(first,x,top,x+w-5,bottom);
        if(inspectorLimit>0) {
            float thumb=Math.max(20,view*view/(view+inspectorLimit));
            float track=view-thumb;
            float thumbY=top+track*offset/inspectorLimit;
            ctx.fillPill(x+w-2,top,2,view,rule);
            ctx.fillPill(x+w-2,thumbY,2,thumb,ColorUtil.scaleAlpha(s.onSurface(),.53f*a));
            hitRects.add(new HitRect(x+w-5,top,9,view,()->{
                float grip=my>=thumbY && my<=thumbY+thumb ? my-thumbY : thumb/2;
                activeDrag=(lx,ly)->{
                    inspectorScroll=Mth.clamp((ly-top-grip)/track,0,1)*inspectorLimit;
                    inspectorMotion.snapTo(inspectorScroll);
                };
                activeDrag.onDrag(mx,my);
            },null));
        }
        if(selectedModule==null) hitRects.subList(start,hitRects.size()).clear();
    }

    private void toggleFavorite(Module module) {
        PulseConfig.getInstance().toggleFavorite(module.getId());
        if (favoritesOnly && selectedModule==module) selectModule(null);
        playUiClick();
    }

    private void rememberCategoryScroll() {
        if (dialog==null && !favoritesOnly && searchQuery.isBlank() && filter==ModuleFilter.ALL)
            lastScrollByTab.put(activeTab, singleColumn ? gridScroll : targetScroll);
    }

    private void switchTab(NavTab tab) {
        atmosphereEditor = null;
        rememberCategoryScroll();
        favoritesOnly=false;
        filter = ModuleFilter.ALL;
        filterSlide.snapTo(0);
        selectModule(null);
        preview=false;
        groupedQuery=null;
        tabDirection = tab.ordinal() < activeTab.ordinal() ? -1 : 1;
        activeTab = tab;
        releasedCard = null;
        if (tab.category != null) {
            lastActiveTab = tab;
            M3ThemeManager.getInstance().setMenuCategory(tab.category);
            PulseConfig.getInstance().markDirty();
        }
        searchQuery = "";
        searchFocused = configInputFocused = false;
        expandedModule=null;
        singleColumn=false;
        targetScroll = lastScrollByTab.getOrDefault(tab, 0f);
        scrollAnim.snapTo(targetScroll);
        tabEnterAnim.snapTo(0);
        tabEnterAnim.setTarget(1);
        playUiClick();
    }

    private boolean matchesFilter(Module m) {
        if(favoritesOnly && !PulseConfig.getInstance().isFavorite(m.getId())) return false;
        return switch (filter) {
            case ALL -> true;
            case ENABLED -> m.isEnabled();
            case BOUND -> m.getBind().isBound();
        };
    }

    private void renderFilter(PulseDrawContext ctx, M3ColorScheme scheme, float x, float cy, float w,
                              float mx, float my, float alpha, float dt) {
        if (w < 148) return;
        if (activeTab == NavTab.COSMETICS) {
            ctx.drawCenteredText(PulseLocalization.ui("Примерочная","Dressing room"),x+w/2,cy,11,
                    ColorUtil.scaleAlpha(scheme.onSurfaceVariant(),alpha),true);
            return;
        }
        float cell = (w-6)/3;
        filterSlide.setTarget(filter.ordinal());
        float pos = filterSlide.update(dt);
        ctx.fillRoundedRect(x,cy-14,w,28,8,ColorUtil.scaleAlpha(scheme.surfaceContainerHigh(),.56f*alpha));
        ctx.fillRoundedRect(x+3+pos*cell,cy-11,cell,22,6,ColorUtil.scaleAlpha(scheme.primary(),.2f*alpha));
        for (var entry : FILTERS) {
            float left=x+3+entry.ordinal()*cell;
            String name=switch(entry) {
                case ALL -> PulseLocalization.ui("Все","All");
                case ENABLED -> PulseLocalization.ui("Включены","Enabled");
                case BOUND -> PulseLocalization.ui("Бинды","Bound");
            };
            boolean over=mx>=left && mx<left+cell && Math.abs(my-cy)<13;
            float t=updateUiHover(entry.name(),over,dt);
            int color=ColorUtil.lerp(scheme.onSurfaceVariant(),scheme.onSurface(),Math.max(t,1-Math.min(1,Math.abs(pos-entry.ordinal()))));
            ctx.drawCenteredText(name,left+cell/2,cy-t*.7f,9.3f,ColorUtil.scaleAlpha(color,alpha),false);
            hitRects.add(new HitRect(left,cy-13,cell,26,()->{
                if (filter==entry) return;
                rememberCategoryScroll();
                selectModule(null);
                filter=entry;
                scrollAnim.snapTo(0);
                targetScroll=0;
                tabEnterAnim.snapTo(.38f);
                tabEnterAnim.setTarget(1);
                playUiClick();
            },null));
        }
    }

    private void renderAppBar(
            PulseDrawContext ctx, M3ColorScheme scheme,
            float x, float y, float w, float h,
            float mx, float my, float alpha, float dt
    ) {
        float pad = 9.0f;
        float cy = y + 27;
        float right = x + w - 12;
        float profileLimit = columnsVisible() ? 144 : frostLayout() ? 148 : 132;
        float profileW = Math.min(profileLimit, Math.max(32, w - (searchFocused || !searchQuery.isEmpty() ? 205 : 99)));
        float profileX = x + pad;
        ConfigManager cm = ConfigManager.getInstance();
        String name = cm.getActiveConfigName();
        float open=profileMenuEnter.getValue();
        float focus=updateUiHover("profiles:header",mx>=profileX && mx<profileX+profileW && Math.abs(my-cy)<14,dt);
        int base=ColorUtil.lerp(ClickGuiStyle.selection(scheme),scheme.surfaceContainerHigh(),open);
        ctx.fillRoundedRect(profileX,cy-14,profileW,28,6,ColorUtil.scaleAlpha(ColorUtil.stateLayer(base,scheme.primary(),focus*.09f),alpha));
        int muted = ColorUtil.scaleAlpha(scheme.onSurfaceVariant(), alpha);
        ctx.fillRoundedRect(profileX, cy - 14, 32, 28, 6, 0, 0, 6, ColorUtil.scaleAlpha(scheme.surfaceContainerLow(), .6f * alpha));
        ctx.drawIcon(PulseIcon.SAVE, profileX+16, cy, 15, muted);
        if (profileW > 66) {
            String label = name.isBlank() ? PulseLocalization.ui("Конфиги", "Configs") : name;
            MenuFrame.label(ctx, ctx.truncateText(label, profileW - 65, 11.5f, false), profileX + 43, cy, 11.5f, ColorUtil.scaleAlpha(scheme.onSurface(), alpha));
            chevron(ctx,profileX+profileW-13,cy,9+focus,ColorUtil.scaleAlpha(scheme.onSurface(),alpha),open);
        }
        hitRects.add(new HitRect(profileX, cy - 14, profileW, 28, () -> {
            cm.refreshCache();
            profilesOpen = true;
            setConfigFeedback("");
            profileOffset = -1;
            hitRects.clear();
            searchFocused = configInputFocused = false;
            playUiClick();
        }, null));
        // Animated search
        searchFocusAnim.setTarget(searchFocused || !searchQuery.isEmpty() ? 1.0f : 0.0f);
        float sf = Mth.clamp(searchFocusAnim.update(dt), 0.0f, 1.0f);
        float maxSearch = Math.max(27, right - profileX - profileW - 15);
        float minSearch = Math.min(157f,maxSearch);
        float searchW = Mth.lerp(Mth.clamp(sf, 0, 1), minSearch, Math.min(180.0f, maxSearch));
        float searchH = 27.0f;
        float searchX = right - 6.0f - searchW;
        float searchY = cy - searchH * 0.5f;
        if (!columnsVisible()) {
            float gap = searchX-profileX-profileW;
            float fw = Math.min(240,gap-24);
            renderFilter(ctx,scheme,profileX+profileW+(gap-fw)/2,cy,fw,mx,my,alpha,dt);
        }
        boolean searchHovered = mx >= searchX && mx <= searchX + searchW && my >= searchY && my <= searchY + searchH;
        float searchHovT = updateUiHover("appbar:search", searchHovered, dt);
        int searchBg = ColorUtil.lerp(
                ColorUtil.stateLayer(scheme.surfaceContainerHigh(), scheme.onSurface(), 0.06f * searchHovT),
                scheme.surfaceContainerHighest(), sf);
        ctx.fillRoundedRect(searchX, searchY, searchW, searchH, 6, ColorUtil.scaleAlpha(searchBg, alpha * (.48f+.46f*Math.max(sf,searchHovT))));
        if (sf > 0.05f) {
            ctx.strokeRoundedRect(searchX, searchY, searchW, searchH, 6, 1.2f, ColorUtil.scaleAlpha(scheme.primary(), sf * alpha));
        }
        ctx.drawIcon(PulseIcon.SEARCH, searchX + 13.0f, cy, 14.0f,
                ColorUtil.scaleAlpha(ColorUtil.lerp(scheme.onSurfaceVariant(), scheme.primary(), sf), alpha));

        if (sf<.99f && searchW>108 && searchQuery.isEmpty()) {
            float fade=(1-sf)*alpha;
            ctx.fillRoundedRect(right-47,cy-8,34,16,4,ColorUtil.scaleAlpha(scheme.onSurface(),fade*.07f));
            ctx.drawCenteredText("Ctrl F",right-30,cy,8,ColorUtil.scaleAlpha(scheme.onSurfaceVariant(),fade),false);
        }
        int matches = activeTab == NavTab.COSMETICS ? wardrobeItems.size() : searchResultsScratch.size();
        if (!columnsVisible() && activeTab != NavTab.COSMETICS && !searchQuery.isBlank() && (favoritesOnly || filter != ModuleFilter.ALL)) {
            matches = 0;
            for (Module m : searchResultsScratch) if (matchesFilter(m)) matches++;
        }
        String countBadgeStr = !searchQuery.isEmpty() ? String.valueOf(matches) : "";
        float countBadgeW = countBadgeStr.isEmpty() ? 0.0f : Math.max(14.0f, ctx.measureBoldText(countBadgeStr, 7.0f) + 7.0f);
        float rightSearchReserve = searchQuery.isEmpty() ? 30.0f : (44.0f + countBadgeW);

        String displaySearch = searchQuery.isEmpty() && !searchFocused ? PulseLocalization.ui("Поиск...", "Search...") : searchQuery;
        int searchTextCol = searchQuery.isEmpty() && !searchFocused ? scheme.onSurfaceVariant() : scheme.onSurface();
        float available = Math.max(24,searchW - rightSearchReserve - 8);
        String clipped = fieldText(ctx, displaySearch, available, searchFocused);
        if (selectSearchText && !clipped.isEmpty()) {
            ctx.fillRoundedRect(searchX+22,cy-7,ctx.measureText(clipped,9)+4,14,3,ColorUtil.scaleAlpha(scheme.primary(),.35f*alpha));
        }
        if (searchW > 65) ctx.drawText(clipped, searchX + 24.0f, cy - ctx.lineHeight(9.0f) * 0.5f, 9.0f,
                ColorUtil.scaleAlpha(searchTextCol, alpha));

        if (searchFocused && !selectSearchText && (System.currentTimeMillis() / 500L) % 2L == 0L) {
            float caretX = searchX + 24.0f + ctx.measureText(clipped, 9.0f) + 1.0f;
            ctx.fillPill(caretX, cy - 5.5f, 1.2f, 11.0f, ColorUtil.scaleAlpha(scheme.primary(), alpha));
        }

        if (!searchQuery.isEmpty()) {
            float clrSize = 18.0f;
            float clrX = searchX + searchW - clrSize - 4.0f;
            float clrY = cy - clrSize * 0.5f;
            float cntX = clrX - countBadgeW - 2.0f;
            ctx.fillPill(cntX, cy - 6.0f, countBadgeW, 12.0f, ColorUtil.scaleAlpha(scheme.primaryContainer(), alpha));
            ctx.drawCenteredText(countBadgeStr, cntX + countBadgeW * 0.5f, cy, 7.0f,
                    ColorUtil.scaleAlpha(scheme.onPrimaryContainer(), alpha), true);

            boolean clrHov = mx >= clrX && mx <= clrX + clrSize && my >= clrY && my <= clrY + clrSize;
            float clrHovT = updateUiHover("appbar:clearsearch", clrHov, dt);
            if (clrHovT > 0.02f) {
                ctx.fillCircle(clrX + clrSize * 0.5f, cy, clrSize * 0.5f,
                        ColorUtil.scaleAlpha(scheme.onSurface(), 0.12f * clrHovT * alpha));
            }
            ctx.drawIcon(PulseIcon.CLOSE, clrX + clrSize * 0.5f, cy, 8.0f,
                    ColorUtil.scaleAlpha(ColorUtil.lerp(scheme.onSurfaceVariant(), scheme.onSurface(), clrHovT), alpha));
            hitRects.add(new HitRect(clrX, clrY, clrSize, clrSize, () -> {
                updateSearch("");
                selectModule(null);
                playUiClick();
            }, null));
        }

        hitRects.add(new HitRect(searchX, searchY, searchW - (searchQuery.isEmpty() ? 0.0f : 22.0f), searchH, () -> {
            selectModule(null);
            searchFocused = true;
            configInputFocused = false;
            listeningModule = null;
            listeningClickGuiKey = false;
            clearPendingBindModifiers();
            playUiClick();
        }, null));
    }

    private enum CollectionTab {
        ALL("Все", "All"), HATS("Шапки", "Hats"), WINGS("Крылья", "Wings"),
        BODY("Одежда", "Outfits"), PETS("Питомцы", "Pets"), FACE("Маски", "Masks"),
        WATCHES("Часы", "Watches"), FAVORITES("Избранное", "Favorites"), EQUIPPED("Надето", "Worn");
        final String ru, en;
        CollectionTab(String ru, String en) { this.ru = ru; this.en = en; }
        boolean matches(String type) {
            return this == ALL || this == switch (type) {
                case "hat", "headwear" -> HATS;
                case "wings" -> WINGS;
                case "bodywear", "cape" -> BODY;
                case "pet" -> PETS;
                case "watch" -> WATCHES;
                case "mask" -> FACE;
                default -> ALL;
            };
        }
    }

    private final List<CosmeticDef> wardrobeItems = new ArrayList<>();
    private Audience audience = Audience.SELF;
    private CollectionTab collection = CollectionTab.ALL;
    private final WardrobeCamera wardrobeCamera = new WardrobeCamera();
    private List<Integer> previewLook;
    private CosmeticDef previewItem;
    private ReleasedCard releasedCard;

    // Removing an item must take precedence over hover, including a card sliding into its place.
    private record ReleasedCard(float x, float y, float w, float h) {
        boolean contains(float mx, float my) {
            return mx>=x && mx<x+w && my>=y && my<y+h;
        }
    }
    private List<Integer> previewOutfit;
    private dev.workutadlc.cosmetic.CosmeticRenderer.PreviewBounds outfitBounds;
    private final SpringAnimation collectionEnter = new SpringAnimation(1, GLIDE);
    private float previewLeft, previewTop, previewWidth, previewHeight;
    private long messageUntil;
    private String wardrobeMessage = "";
    private int pendingSlot = -1;
    private List<Integer> previousLook;
    private String lastFilter;
    private CollectionTab lastCollection;
    private Audience lastAudience;
    private long lastRevision = -1;

    private void filterCosmetics() {
        long revision = CosmeticCatalog.revision();
        boolean changed = collection != lastCollection || audience != lastAudience || !searchQuery.equals(lastFilter);
        if (!changed && revision == lastRevision) return;
        lastRevision = revision;
        lastFilter = searchQuery;
        lastCollection = collection;
        lastAudience = audience;
        wardrobeItems.clear();
        String query = searchQuery.strip().toLowerCase(Locale.ROOT);
        MenuSearch words = new MenuSearch(query);
        for (CosmeticDef item : CosmeticCatalog.entries()) {
            boolean included = switch (collection) {
                case FAVORITES -> CosmeticCatalog.favorite(item);
                case EQUIPPED -> CosmeticCatalog.equipped(audience, item);
                default -> collection.matches(item.type);
            };
            if (included && (words.matches(item.displayName + ("watch".equals(item.type) ? " часы watch" : "")
                    + ("mask".equals(item.type) ? " маска маски mask" : "") + (item.index == 168 ? " Кагуне" : ""))
                    || query.equals("#" + item.index) || query.equals(Integer.toString(item.index))))
                wardrobeItems.add(item);
        }
        wardrobeItems.sort(java.util.Comparator.comparing(item -> item.displayName, String.CASE_INSENSITIVE_ORDER));
        if (changed) {
            releasedCard = null;
            frameWardrobe();
            scrollAnim.snapTo(targetScroll = 0);
            collectionEnter.snapTo(query.isEmpty() ? 0 : .52f);
            collectionEnter.setTarget(1);
        }
    }

    private void frameWardrobe() {
        var view = WardrobeCamera.View.FRONT;
        if (collection == CollectionTab.WINGS) view = WardrobeCamera.View.WINGS;
        else if (collection == CollectionTab.BODY) view = WardrobeCamera.View.BACK;
        else if (collection == CollectionTab.WATCHES) view = WardrobeCamera.View.WRIST;
        else if (!searchQuery.isBlank() && wardrobeItems.size() == 1)
            view = WardrobeCamera.View.forItem(wardrobeItems.getFirst());
        else if (collection == CollectionTab.ALL || collection == CollectionTab.EQUIPPED) {
            for (int id : CosmeticCatalog.selection(audience, null)) {
                var item = CosmeticCatalog.get(id);
                if (item == null) continue;
                var side = WardrobeCamera.View.forItem(item);
                if (side != WardrobeCamera.View.FRONT) view = side;
                if (view == WardrobeCamera.View.WINGS) break;
            }
        }
        wardrobeCamera.focus(view);
    }

    private void wardrobeMessage(String message) {
        wardrobeMessage = message;
        messageUntil = System.currentTimeMillis() + 2000;
        pendingSlot = -1;
    }

    private void changeLook(List<Integer> next) {
        var current = CosmeticCatalog.selection(audience, null);
        if (next == null || CosmeticCatalog.sameOutfit(next,current)) return;
        previousLook = current;
        CosmeticCatalog.apply(audience, next);
        frameWardrobe();
        wardrobeMessage("");
        PulseConfig.getInstance().markDirty();
    }

    private void usePreset(int slot, boolean save) {
        var stored = CosmeticCatalog.preset(audience, slot);
        var worn = CosmeticCatalog.selection(audience, null);
        if (save || stored.isEmpty()) {
            if (worn.isEmpty()) {
                wardrobeMessage(PulseLocalization.ui("Сначала надень предмет", "Equip an item first"));
                return;
            }
            if (!stored.isEmpty() && !CosmeticCatalog.sameOutfit(stored,worn)
                    && (pendingSlot != slot || System.currentTimeMillis() >= messageUntil)) {
                wardrobeMessage(PulseLocalization.ui("Ещё раз ПКМ для замены", "Right-click again to replace"));
                pendingSlot = slot;
                return;
            }
            CosmeticCatalog.savePreset(audience,slot);
            PulseConfig.getInstance().markDirty();
            wardrobeMessage(PulseLocalization.ui("Сохранён набор ", "Saved outfit ") + (slot+1));
        } else {
            changeLook(stored);
            wardrobeMessage(PulseLocalization.ui("Надет набор ", "Equipped outfit ") + (slot+1));
        }
        playUiClick();
    }

    private void choiceButton(PulseDrawContext ctx, M3ColorScheme s, String label, boolean active,
                              float x, float y, float w, float h, float mx, float my, float alpha, float dt, Runnable click) {
        choiceButton(ctx,s,null,label,active,x,y,w,h,mx,my,alpha,dt,click);
    }

    private void choiceButton(PulseDrawContext ctx, M3ColorScheme s, PulseIcon icon, String label, boolean active,
                              float x, float y, float w, float h, float mx, float my, float alpha, float dt, Runnable click) {
        boolean hover = mx >= x && mx < x + w && my >= y && my < y + h;
        String key = "choice:" + (icon == null ? label : icon.name());
        float focus = updateUiHover(key,hover,dt);
        float on = updateUiActive(key,active,dt);
        float lift = .85f * focus;
        ctx.fillRoundedRect(x, y-lift, w, h, 5 + 1.5f*focus,
                ColorUtil.scaleAlpha(ColorUtil.lerp(s.surfaceContainerHigh(),s.primary(),on),
                        alpha * (.5f + .5f * Math.max(on, .9f*focus))));
        float size = w < 60 ? 8 : 10;
        float inset = icon == null ? 0 : 20;
        if (icon != null) ctx.drawIcon(icon,x+14,y+h/2-lift,13+focus,
                ColorUtil.scaleAlpha(ColorUtil.lerp(s.primary(),s.onPrimary(),on),alpha));
        ctx.drawCenteredText(ctx.truncateText(label, w - 4 - inset, size, false), x + (w+inset) / 2, y + h / 2-lift, size,
                ColorUtil.scaleAlpha(ColorUtil.lerp(s.onSurface(),s.onPrimary(),on),alpha),false);
        hitRects.add(new HitRect(x, y, w, h, () -> { click.run(); playUiClick(); }, null));
    }

    private void renderWardrobe(PulseDrawContext ctx, M3ColorScheme s, float x, float y, float w, float h,
                                float mx, float my, float alpha, float dt) {
        float enter = Mth.clamp(tabEnterAnim.getValue(), 0, 1);
        alpha *= enter;
        float gridEnter = collectionEnter.update(dt);
        y += 8 * (1-enter);
        float previewW = Math.min(196, w * .36f);
        float gridX = x + previewW + 8, gridW = w - previewW - 8;
        float chipW = (w - 8) / 3;
        for (Audience who : Audience.values()) {
            String title = switch (who) {
                case SELF -> PulseLocalization.ui("Для себя", "My look");
                case FRIENDS -> PulseLocalization.ui("Друзья", "Friends");
                case OTHERS -> PulseLocalization.ui("Остальные", "Others");
            };
            choiceButton(ctx, s, title, who == audience, x + who.ordinal() * (chipW + 4), y,
                    chipW, 21, mx, my, alpha, dt, () -> {
                        if (audience != who) {
                            audience = who;
                            previousLook = null;
                            wardrobeMessage("");
                        }
                    });
        }
        float top = y + 27, bottom = y + h;
        int perLine = gridW >= 565 ? 9 : 5;
        float tabW = (gridW + 3) / perLine - 3;
        for (CollectionTab tab : CollectionTab.values()) {
            float tx = gridX + tab.ordinal() % perLine * (tabW + 3);
            float ty = top + tab.ordinal() / perLine * 21;
            choiceButton(ctx, s, PulseLocalization.ui(tab.ru, tab.en), collection == tab, tx, ty,
                    tabW, 18, mx, my, alpha, dt, () -> {
                        collection = tab;
                    });
        }

        float gridTop = top + (perLine == 9 ? 24 : 45);
        float gridH = bottom - gridTop;
        int cols = Math.max(2, (int)((gridW - 3) / 70));
        float cell = (gridW - 5) / cols, step = Math.min(83, cell + 8);
        float total = Math.ceilDiv(wardrobeItems.size(), cols) * step;
        maxScroll = Math.max(0, total - gridH);
        targetScroll = Math.clamp(targetScroll, 0f, maxScroll);
        scrollAnim.setTarget(targetScroll);
        float scroll = Mth.clamp(scrollAnim.update(dt), 0, maxScroll);
        int ink = ColorUtil.scaleAlpha(s.onSurface(), alpha);
        int accent = ColorUtil.scaleAlpha(s.primary(), alpha);
        int muted = ColorUtil.scaleAlpha(s.onSurfaceVariant(), alpha);
        int start = hitRects.size();
        ctx.pushScissor(gridX, gridTop, gridW, gridH);
        CosmeticDef hovered = null;
        if (releasedCard != null && !releasedCard.contains(mx,my)) releasedCard = null;
        for (int i = 0; i < wardrobeItems.size(); i++) {
            float ty = gridTop + i / cols * step - scroll;
            if (ty >= bottom) break;
            if (ty + step <= gridTop) continue;
            float delay = .04f * (i % cols) + Math.max(0,(ty-gridTop)/gridH)*.17f;
            float show = stagger(gridEnter,delay);
            if (show < .02f) continue;
            ty += 9 * (1-show);
            float itemAlpha = alpha * show;
            CosmeticDef item = wardrobeItems.get(i);
            float tx = gridX + i % cols * cell, cw = cell - 4, ch = step - 5;
            boolean hover = mx >= tx && mx < tx + cw && my >= Math.max(gridTop, ty) && my < Math.min(bottom, ty + ch);
            if (hover && releasedCard == null) hovered = item;
            boolean equipped = CosmeticCatalog.equipped(audience, item);
            float emphasis = updateUiHover("cosmetic:" + item.index, hover, dt);
            float selected = updateUiActive("worn:" + item.index, equipped, dt);
            boolean saved = CosmeticCatalog.favorite(item);
            float starred = updateUiActive("starred:" + item.index, saved, dt);
            ctx.fillRoundedRect(tx, ty, cw, ch, 7, ColorUtil.scaleAlpha(
                    ColorUtil.lerp(s.surfaceContainerHigh(),s.primaryContainer(),selected),
                    (.48f + .30f*emphasis + .19f*selected) * itemAlpha));
            if (selected+emphasis > .01f) ctx.strokeRoundedRect(tx,ty,cw,ch,7,.9f,
                    ColorUtil.scaleAlpha(accent,show*Math.max(selected*.85f,emphasis*.4f)));
            float image = Math.min(cw - 8, ch - 18) * (.88f + .08f * emphasis + .04f*show);
            if ("watch".equals(item.type)) {
                dev.workutadlc.cosmetic.WristWatch.icon(ctx,item.index,tx+cw/2,ty+(ch-12)/2,image,itemAlpha);
            } else ctx.drawTexture(item.icon,tx+(cw-image)/2,ty+(ch-12-image)/2,image,image,itemAlpha);
            if (selected > .02f) {
                ctx.fillCircle(tx+cw-9,ty+9,6*selected,ColorUtil.scaleAlpha(accent,show));
                ctx.drawIcon(PulseIcon.CHECK,tx+cw-9,ty+9,7*selected,ColorUtil.scaleAlpha(s.onPrimary(),itemAlpha*selected));
            }
            if (starred+emphasis > .02f) star(ctx,tx+10,ty+10,
                    ColorUtil.scaleAlpha(ColorUtil.lerp(ink,accent,starred),show*Math.max(starred,emphasis)),starred);
            ctx.drawCenteredText(ctx.truncateText(item.displayName,cw-6,8.5f,false),tx+cw/2,ty+ch-8,8.5f,
                    ColorUtil.scaleAlpha(ColorUtil.lerp(ink,accent,selected),show),false);
            Runnable favorite = () -> {
                CosmeticCatalog.toggleFavorite(item);
                PulseConfig.getInstance().markDirty();
                wardrobeMessage(CosmeticCatalog.favorite(item) ? PulseLocalization.ui("В избранном", "Added to favorites")
                        : PulseLocalization.ui("Убрано из избранного", "Removed from favorites"));
                playUiClick();
            };
            float cardY = ty;
            hitRects.add(new HitRect(tx, ty, cw, ch, () -> {
                var before = CosmeticCatalog.selection(audience,null);
                if (CosmeticCatalog.toggle(audience,item)) {
                    previousLook = before;
                    if (CosmeticCatalog.equipped(audience,item)) {
                        releasedCard = null;
                        wardrobeCamera.focus(WardrobeCamera.View.forItem(item));
                    } else {
                        releasedCard = new ReleasedCard(tx,cardY,cw,ch);
                        frameWardrobe();
                    }
                    PulseConfig.getInstance().markDirty();
                    wardrobeMessage("");
                    playUiClick();
                } else wardrobeMessage(PulseLocalization.ui("Сними другой предмет", "Remove another item"));
            },favorite));
            hitRects.add(new HitRect(tx,ty,19,19,favorite,favorite));
        }
        if (wardrobeItems.isEmpty()) ctx.drawCenteredText(PulseLocalization.ui("Ничего не найдено", "No results"),
                gridX + gridW / 2, gridTop + gridH / 2, 10, muted, false);
        ctx.popScissor();
        clipHitRects(start, gridX, gridTop, gridX + gridW, bottom);
        if (maxScroll > 0) {
            float thumb = Math.max(16, gridH * gridH / total);
            float track = gridH - thumb;
            ctx.fillPill(x + w - 4, gridTop + track * scroll / maxScroll, 3, thumb,
                    ColorUtil.scaleAlpha(accent, .55f));
            hitRects.add(new HitRect(x + w - 8, gridTop, 8, gridH, () -> {
                activeDrag = (lx, ly) -> {
                    targetScroll = Mth.clamp((ly - gridTop - thumb / 2) / track, 0, 1) * maxScroll;
                    scrollAnim.snapTo(targetScroll);
                };
                activeDrag.onDrag(mx, my);
            }, null));
        }
        float center = x + previewW / 2;
        float stageH = bottom - top - 53;
        ctx.fillRoundedRectGradientV(x, top, previewW, stageH, 10,
                ColorUtil.scaleAlpha(s.primaryContainer(), alpha*.40f),
                ColorUtil.scaleAlpha(s.surfaceContainerHigh(), alpha*.62f));
        var outfit = CosmeticCatalog.selection(audience,null);
        boolean blocked = hovered != null && !CosmeticCatalog.canEquip(audience,hovered);
        boolean feedback = !wardrobeMessage.isEmpty() && System.currentTimeMillis() < messageUntil;
        String caption = feedback ? wardrobeMessage : blocked ? (outfit.size() < CosmeticCatalog.LIMIT
                ? PulseLocalization.ui("Основные слоты заняты", "Standard slots full")
                : PulseLocalization.ui("Все слоты заняты", "All slots full"))
                : hovered == null ? PulseLocalization.ui("Примерка", "Preview") : hovered.displayName;
        MenuFrame.label(ctx,ctx.truncateText(caption, previewW-37,9,false),x+7,top+11,9,
                blocked ? ColorUtil.scaleAlpha(s.error(),alpha) : feedback ? accent : ink);
        ctx.drawCenteredText(outfit.size()+"/"+CosmeticCatalog.LIMIT,x+previewW-16,top+11,9,accent,true);
        float stageY=top+19, bodyH=stageH-36;
        previewLeft=x;
        previewTop=stageY;
        previewWidth=previewW;
        previewHeight=bodyH;
        wardrobeCamera.update(dt, hovered == null || blocked ? null : WardrobeCamera.View.forItem(hovered));
        float yaw = wardrobeCamera.yaw();
        if (previewLook != outfit || previewItem != hovered) {
            previewLook = outfit;
            previewItem = hovered;
            previewOutfit = CosmeticCatalog.selection(audience,hovered);
            outfitBounds = CosmeticCatalog.previewBounds(previewOutfit);
        }
        wardrobeCamera.fitOutfit(outfitBounds.fit(previewW, bodyH));
        float zoom = wardrobeCamera.scale() * (.87f + .13f * enter);
        float foot = stageY + bodyH * .5f + Math.min(previewW * .60f, bodyH * .39f) * 1.02f * zoom;
        float shadow = previewW * .22f * zoom;
        if (foot < stageY + bodyH) ctx.fillPill(center-shadow,foot,shadow*2,4,ColorUtil.scaleAlpha(s.shadow(),.28f*alpha));
        if (minecraft.player != null && alpha > .15f) {
            ctx.drawWardrobePreview(x,stageY,previewW,bodyH,yaw,previewOutfit,zoom);
        }
        hitRects.add(new HitRect(x, stageY, previewW, bodyH, () -> {
            float initial = wardrobeCamera.yaw();
            activeDrag = (lx,ly) -> wardrobeCamera.drag(initial+(lx-mx)*220/previewW);
        }, wardrobeCamera::reset));
        float flipX = x + previewW - 14, flipY = stageY + 13;
        boolean overFlip = Math.abs(mx - flipX) <= 11 && Math.abs(my - flipY) <= 11;
        float flipFocus = updateUiHover("wardrobe:flip",overFlip,dt);
        ctx.fillCircle(flipX,flipY,9 + flipFocus,ColorUtil.scaleAlpha(s.surfaceContainerHigh(),alpha*.9f));
        ctx.drawIcon(PulseIcon.RENDER,flipX,flipY,11 + flipFocus,ColorUtil.lerp(muted,accent,flipFocus));
        hitRects.add(new HitRect(flipX-11,flipY-11,22,22,wardrobeCamera::flip,wardrobeCamera::reset));
        boolean onModel = mx>=x && mx<x+previewW && my>=stageY && my<stageY+bodyH;
        String hint = overFlip ? PulseLocalization.ui("Повернуть на 180°", "Turn 180°")
                : onModel ? PulseLocalization.ui("Колесо • масштаб   ПКМ • сброс", "Scroll • zoom   RMB • reset")
                : hovered != null ? PulseLocalization.ui("ПКМ • в избранное", "Right-click • favorite")
                : PulseLocalization.ui("Тяни для поворота", "Drag to rotate");
        float slotWidth = (previewW-8) / CosmeticCatalog.SLOTS;
        for (int i=0; i<CosmeticCatalog.SLOTS; i++) {
            int slot = i;
            var saved = CosmeticCatalog.preset(audience,slot);
            boolean active = !saved.isEmpty() && CosmeticCatalog.sameOutfit(saved,outfit);
            float left = x+i*(slotWidth+4);
            boolean over = mx>=left && mx<left+slotWidth && my>=bottom-47 && my<bottom-26;
            float focus = updateUiHover("preset:"+i,over,dt);
            float filled = updateUiActive("preset:"+i,active,dt);
            ctx.fillRoundedRect(left,bottom-47-focus,slotWidth,21,6,ColorUtil.scaleAlpha(
                    ColorUtil.lerp(s.surfaceContainerHigh(),s.primary(),filled),(.68f+.3f*focus)*alpha));
            int tone = ColorUtil.scaleAlpha(ColorUtil.lerp(s.onSurfaceVariant(),s.onPrimary(),filled),alpha);
            if (!saved.isEmpty()) ctx.drawIcon(PulseIcon.WARDROBE,left+slotWidth/2-7,bottom-36.5f-focus,10,tone);
            ctx.drawCenteredText((saved.isEmpty()?"+  ":"")+(i+1),left+slotWidth/2+(saved.isEmpty()?0:6),
                    bottom-36.5f-focus,9,tone,true);
            if (over) hint = saved.isEmpty() ? PulseLocalization.ui("Сохранить этот набор", "Save this outfit")
                    : PulseLocalization.ui("ЛКМ • надеть   ПКМ • заменить", "LMB • wear   RMB • replace");
            hitRects.add(new HitRect(left,bottom-47,slotWidth,21,()->usePreset(slot,false),()->usePreset(slot,true)));
        }
        ctx.drawCenteredText(ctx.truncateText(hint,previewW-6,8,false),center,top+stageH-9,8,muted,false);
        float half = (previewW-4)/2;
        choiceButton(ctx,s,PulseLocalization.ui("Снять всё","Clear"),false,x,bottom-21,half,21,mx,my,alpha,dt,
                () -> changeLook(List.of()));
        choiceButton(ctx,s,PulseLocalization.ui("Вернуть","Restore"),false,x+half+4,bottom-21,half,21,mx,my,
                previousLook==null ? alpha*.45f : alpha,dt,()->changeLook(previousLook));
    }

    record ModuleGrid(int columns, int expanded, float extra, float[] offsets, float[] heights) {
        ModuleGrid(int columns,int expanded,float extra) {
            this(columns,expanded,extra,null,null);
        }
        float drawer(int index) {
            return heights==null?(index==expanded?extra:0):heights[index];
        }
        static ModuleGrid fit(float width, int expanded, float extra) {
            return new ModuleGrid(width >= 410 ? 2 : 1, expanded, extra);
        }

        float top(int index) {
            if(offsets!=null) return offsets[index];
            boolean follows = expanded >= 0 && index > expanded && index % columns == expanded % columns;
            return 6 + index / columns * (columns==3?43:35) + (follows ? extra : 0);
        }

        float height(int count) {
            if (count == 0) return 100;
            float bottom = 0;
            for (int i = Math.max(0, count - columns); i < count; i++) {
                bottom = Math.max(bottom, top(i) + (columns==3?43:35) + drawer(i));
            }
            return bottom;
        }
    }

    // Each column may retain its own open cards, even when a neighbour changes height.
    private final java.util.Set<Module> pinned=new java.util.HashSet<>();
    private float[] frostOffsets=new float[0], frostHeights=new float[0];
    private ModuleGrid frostGrid(List<Module> modules,int expanded,float dt) {
        if(frostOffsets.length<modules.size()) {
            frostOffsets=new float[modules.size()];
            frostHeights=new float[modules.size()];
        }
        for(int i=0;i<modules.size();i++) {
            Module m=modules.get(i);
            frostOffsets[i]=i<3?6:frostOffsets[i-3]+43+frostHeights[i-3];
            frostHeights[i]=i==expanded?expansionHeight:pinned.contains(m)?40+computeDrawerHeight(m,dt):0;
        }
        return new ModuleGrid(3,expanded,expansionHeight,frostOffsets,frostHeights);
    }

    private void renderContent(
            PulseDrawContext ctx, M3ColorScheme scheme,
            float x, float y, float w, float h,
            float mx, float my, float alpha, float dt
    ) {
        ctx.pushScissor(x, y, w, h);

        float tabT = Mth.clamp(tabEnterAnim.getValue(), 0.0f, 1.0f);
        float contentAlpha = alpha * tabT;
        float cascadeSlide = (1.0f-tabT) * (frostLayout()?4:9) * tabDirection;
        float scroll = Math.max(0,scrollAnim.update(dt));
        float startY = y + cascadeSlide - scroll;
        float endY;

        float viewTop = y;
        float viewBottom = y + h;
        int contentHitStart = hitRects.size();
        if (dialog == Dialog.PROFILE) {
            endY = renderProfileSettings(ctx, scheme, x, startY, w, mx, my, contentAlpha, dt, viewTop, viewBottom);
        } else if (dialog == Dialog.ROTATION_PREVIEW) {
            endY = renderRotationPreviewDialog(ctx, scheme, x, startY, w, h, mx, my, contentAlpha, dt, viewTop, viewBottom);
        } else {
            List<Module> modules=searchResultsScratch;
            if(searchQuery.isBlank()) modules=favoritesOnly ? ModuleManager.getInstance().getModules()
                    : ModuleManager.getInstance().getModules(activeTab.category);
            if (favoritesOnly || filter != ModuleFilter.ALL) {
                filteredModules.clear();
                for (Module m : modules) {
                    if (matchesFilter(m)) filteredModules.add(m);
                }
                modules = filteredModules;
            }
            visibleModules=modules;
            boolean frost=frostLayout() && w>=560;
            int expanded=frost && expandedModule!=null?modules.indexOf(expandedModule):-1;
            var grid = frost?frostGrid(modules,expanded,dt):ModuleGrid.fit(w,-1,0);
            float limit = Math.max(0, grid.height(modules.size()) - h);
            if(singleColumn != (grid.columns()==1)) {
                singleColumn=grid.columns()==1;
                if(singleColumn) gridScroll=targetScroll;
                targetScroll=Math.min(limit,singleColumn?gridScroll*2:gridScroll);
                scrollAnim.snapTo(targetScroll);
                scroll=targetScroll;
                startY=y+cascadeSlide-scroll;
            }
            if(focusExpanded && frost && expanded>=0) {
                float top=grid.top(expanded)-5;
                targetScroll=Mth.clamp(targetScroll,Math.min(limit,Math.max(0,top+Math.min(h,expansionHeight+44)-h)),Math.min(limit,top));
                scrollAnim.setTarget(targetScroll);
                focusExpanded=expansion.getValue()<.94f;
            }
            if(focusExpanded && singleColumn) {
                int index=modules.indexOf(selectedModule);
                if(index>=0) {
                    float top=grid.top(index);
                    targetScroll=Mth.clamp(targetScroll,Math.max(0,top+35-h),Math.min(limit,top-5));
                    scrollAnim.setTarget(targetScroll);
                }
                focusExpanded=false;
            }
            // A collapsing dropdown can shrink faster than the scroll spring.
            if (scroll > limit) {
                scroll = limit;
                scrollAnim.snapTo(limit);
                scrollAnim.setTarget(Math.min(limit, targetScroll));
                startY = y + cascadeSlide - limit;
            }
            endY=renderModuleList(ctx,scheme,modules,grid,x,startY,w,mx,my,contentAlpha,dt,viewTop,viewBottom);
        }

        float totalContentH = Math.max(0.0f, endY - startY);
        this.maxScroll = Math.max(0.0f, totalContentH - h);
        if (targetScroll > maxScroll) {
            targetScroll = maxScroll;
            scrollAnim.setTarget(targetScroll);
        }

        Iterator<RippleEffect> it = ripples.iterator();
        while (it.hasNext()) {
            RippleEffect r = it.next();
            if (r.isClipToContent()) {
                r.render(ctx);
                if (r.update(dt)) {
                    it.remove();
                }
            }
        }
        ctx.popScissor();
        clipHitRects(contentHitStart, x, y, x + w, y + h);

        if (maxScroll > 1.0f) {
            float trackX = x + w + 2;
            float trackY = y + 4.0f;
            float trackH = h - 8.0f;
            float thumbH = Math.max(24.0f, trackH * (h / totalContentH));
            float ratio = Mth.clamp(scroll / maxScroll, 0.0f, 1.0f);
            float thumbY = trackY + (trackH - thumbH) * ratio;

            boolean sbHovered = mx >= trackX - 4.0f && mx <= trackX + 7.0f && my >= trackY && my <= trackY + trackH;
            scrollbarHoverAnim.setTarget((sbHovered || draggingScrollbar) ? 1.0f : 0.0f);
            float sbHovT = Mth.clamp(scrollbarHoverAnim.update(dt), 0.0f, 1.0f);
            float thumbW = Mth.lerp(sbHovT, 3.0f, 4.5f);
            float thumbX = trackX;

            ctx.fillPill(trackX, trackY, 2.0f, trackH,
                    ColorUtil.scaleAlpha(scheme.surfaceContainerHighest(), (0.05f + 0.25f * sbHovT) * alpha));
            int thumbCol = ColorUtil.lerp(scheme.outline(), scheme.primary(), sbHovT);
            ctx.fillPill(thumbX, thumbY, thumbW, thumbH,
                    ColorUtil.scaleAlpha(thumbCol, (0.07f + 0.70f * sbHovT) * alpha));

            final float dragRange = Math.max(1.0f, trackH - thumbH);
            hitRects.add(new HitRect(trackX - 4.0f, trackY, 11.0f, trackH, () -> {
                draggingScrollbar = true;
                activeDrag = (lx, ly) -> {
                    float newRatio = Mth.clamp((ly - trackY - thumbH * 0.5f) / dragRange, 0.0f, 1.0f);
                    targetScroll = newRatio * maxScroll;
                    rememberCategoryScroll();
                    scrollAnim.setTarget(targetScroll);
                };
                activeDrag.onDrag(mx, my);
            }, null));
        }
    }

    private float renderModuleList(
            PulseDrawContext ctx, M3ColorScheme scheme, List<Module> modules, ModuleGrid grid,
            float x, float y, float w, float mx, float my, float alpha, float dt,
            float viewTop, float viewBottom
    ) {
        if (modules.isEmpty()) {
            ctx.drawCenteredText(
                    !searchQuery.isBlank() || filter!=ModuleFilter.ALL
                            ? PulseLocalization.ui("Ничего не найдено", "No matches")
                            : favoritesOnly ? PulseLocalization.ui("Нажми на звезду рядом с модулем", "Click the star next to a module")
                            : PulseLocalization.ui("Нет модулей в этом разделе", "No modules in this section"),
                    x + w * 0.5f, y + 60.0f, 11.5f,
                    ColorUtil.scaleAlpha(scheme.onSurfaceVariant(), alpha), false
            );
            return y + 100.0f;
        }

        int columns=grid.columns();
        float cardWidth=MenuFrame.columnWidth(w,columns);
        ctx.beginRowBatch();
        for(int index=0;index<modules.size();index++) {
            float base=y+grid.top(index);
            if(columns!=3 && base>viewBottom+12) break;
            float delay=.30f*Mth.clamp((base-viewTop)/(viewBottom-viewTop),0,1);
            int column=index%columns;
            float shown=stagger(tabEnterAnim.getValue(),delay+column*.055f);
            if (shown*alpha < .035f) continue;
            float search = stagger(searchResultsEnter.getValue(),delay);
            float top=base+(1-shown)*(columns==3?10:delay*23)*tabDirection+3*(1-search);
            boolean inline=columns==3 && grid.drawer(index)>0;
            if(top>=viewBottom || top+(columns==3?38:30)+(inline?grid.drawer(index):0)<=viewTop) continue;
            float direction = columns==3 ? column-1 : tabDirection;
            float left=x+column*(cardWidth+9)+(1-shown)*direction*6+3*(1-search);
            shown *= .66f+.34f*search;
            if(columns==3) {
                if(top+38>viewTop) renderFrostCard(ctx,scheme,modules.get(index),left,top,cardWidth,mx,
                        my>=viewTop && my<viewBottom?my:-10000,alpha*shown,dt);
                if(inline) {
                    ctx.endRowBatch();
                    boolean live=index==grid.expanded();
                    renderDrawer(ctx,scheme,left,top+39,cardWidth,viewTop,viewBottom,mx,my,alpha*shown,dt,
                            modules.get(index),grid.drawer(index),live?expansion.getValue():1,!live || selectedModule!=null);
                    ctx.beginRowBatch();
                }
            } else renderModuleCard(ctx,scheme,modules.get(index),left,top,cardWidth,mx,
                    my>=viewTop && my<viewBottom ? my : -10000,alpha*shown,dt);
        }
        ctx.endRowBatch();
        return y + grid.height(modules.size());
    }

    private void renderFrostCard(PulseDrawContext ctx,M3ColorScheme s,Module m,float x,float y,
                                 float w,float mx,float my,float a,float dt) {
        boolean over=mx>=x && mx<x+w && my>=y && my<y+37;
        if(over) hoveredModule=m;
        boolean selected=selectedModule==m || pinned.contains(m);
        float focus=updateUiHover(m.getId(),over,dt);
        float on=updateUiActive(m.getId(),selected || m.isEnabled(),dt);
        float cy=y+11.5f-focus*.6f;
        int ink=ColorUtil.scaleAlpha(s.onSurface(),a);
        int muted=ColorUtil.scaleAlpha(s.onSurfaceVariant(),.94f*a);
        int accent=ColorUtil.scaleAlpha(ColorUtil.lerp(s.onSurface(),s.primary(),on),a);
        ctx.fillRoundedRectGradientV(x,y,w,37,6,ColorUtil.scaleAlpha(s.onSurface(),(.079f+.044f*focus)*a),
                ColorUtil.scaleAlpha(s.primary(),(.045f+.063f*on)*a));
        ctx.strokeRoundedRect(x,y,w,37,6,.68f,ColorUtil.scaleAlpha(accent,.14f+.27f*focus+.25f*on));
        if(prismGlass()) {
            float shine=.25f+.42f*focus+.28f*on;
            ctx.fillRoundedRectGradientH(x+6,y-.45f,w-12,1,.5f,ColorUtil.scaleAlpha(0xfff3f5ff,a*shine),0x00ccd9ff);
            ctx.fillRoundedRectGradientH(x+6,y+36.5f,w-12,.8f,.4f,0x00ccd9ff,ColorUtil.scaleAlpha(0xffd0dbff,shine*a));
        }
        ModuleIcons.draw(ctx,m.getId(),x+11,cy,11+focus,accent);
        ctx.drawBoldText(ctx.truncateText(m.getName(),w-95,9.5f,true),x+21,cy-6,9.5f,ink);
        MenuFrame.label(ctx,ctx.truncateText(PulseLocalization.moduleSummary(m),w-14,8.35f,false),x+8,y+27,8.35f,muted);
        chevron(ctx,x+w-69,cy,9,muted,disclosure(m));
        boolean saved=PulseConfig.getInstance().isFavorite(m.getId());
        float marked=updateUiActive("fav:"+m.getId(),saved,dt);
        float hot=updateUiHover("star:"+m.getId(),Math.abs(mx-x-w+35)<8 && Math.abs(my-cy)<11,dt);
        star(ctx,x+w-35,cy-hot,ColorUtil.lerp(muted,ColorUtil.scaleAlpha(s.primary(),a),Math.max(marked,hot)),marked);
        if(listeningModule==m || m.getBind().isBound()) {
            String key=listeningModule==m?"...":m.getBind().getCompactLabel();
            ctx.drawCenteredText(ctx.truncateText(key,19,7,false),x+w-52,cy,7,accent,true);
        } else ctx.drawIcon(PulseIcon.KEYBINDS,x+w-52,cy,10,muted);
        renderM3Switch(m, dt, ctx,s,x+w-24,cy-5.8f,19,11.6f,Mth.clamp(m.getToggleAnim().getValue(),0,1),mx,my,a);
        Runnable open=()->{
            if(selectedModule!=null && selectedModule!=m) pinned.add(selectedModule);
            pinned.remove(m);
            if(selected) {
                expandedModule=m;
                expansion.snapTo(1);
                var remaining=new java.util.HashSet<>(pinned);
                selectModule(null);
                pinned.addAll(remaining);
            } else selectModule(m);
            playUiClick();
        };
        hitRects.add(new HitRect(x,y,w,37,m::toggle,open,()->listenForBind(m)));
        hitRects.add(new HitRect(x+w-77,y,16,22,open,null));
        hitRects.add(new HitRect(x+w-61,y,18,22,()->listenForBind(m),null));
        hitRects.add(new HitRect(x+w-43,y,16,22,()->toggleFavorite(m),null));
    }

    private void renderModuleCard(PulseDrawContext ctx, M3ColorScheme s, Module module,
                                 float x, float y, float w, float mx, float my, float alpha, float dt) {
        boolean selected = selectedModule == module;
        boolean hover = mx >= x && mx < x + w && my >= y && my < y + 30;
        if (hover) {
            hoveredModule = module;
        }
        float cy = y + 15;
        float focus = updateUiHover(module.getId(), hover, dt);
        float active = updateUiActive(module.getId(), selected || module.isEnabled(), dt);
        int ink=ColorUtil.scaleAlpha(s.onSurface(),alpha);
        int muted=ColorUtil.scaleAlpha(s.onSurfaceVariant(),alpha*.89f);
        int accent=ColorUtil.scaleAlpha(s.primary(),alpha);
        float lift=focus*.8f;
        cy-=lift;
        ctx.fillRoundedRect(x,y-lift,w,30,7,ColorUtil.scaleAlpha(
                ColorUtil.lerp(s.onSurface(),s.primary(),active),alpha*(.075f*active+.06f*focus)));
        ctx.fillRoundedRect(x+5,cy-10,20,20,6,ColorUtil.scaleAlpha(
                ColorUtil.lerp(s.onSurface(),s.primary(),active),alpha*(.059f+.11f*active)));
        ModuleIcons.draw(ctx,module.getId(),x+15,cy,13+focus,ColorUtil.lerp(muted,accent,active));
        float tw=w-135;
        ctx.drawBoldText(ctx.truncateText(module.getName(),tw,10.6f,true),x+32,cy-12,10.6f,ink);
        MenuFrame.label(ctx,ctx.truncateText(PulseLocalization.moduleSummary(module),tw,8.2f,false),
                x+32,cy+7,8.2f,muted);
        boolean saved=PulseConfig.getInstance().isFavorite(module.getId());
        float sx=x+w-94, bx=x+w-65;
        float fav=updateUiActive("fav:"+module.getId(),saved,dt);
        float hot=updateUiHover("star:"+module.getId(),Math.abs(mx-sx)<9 && hover,dt);
        star(ctx,sx,cy-hot,ColorUtil.scaleAlpha(ColorUtil.lerp(muted,accent,Math.max(hot,fav)),
                Math.max(fav,focus)),fav);
        chevron(ctx,x+w-76,cy,9+focus,accent,disclosure(module));
        boolean listening=listeningModule==module;
        if(listening || module.getBind().isBound()) {
            String key=listening?formatListeningLabel("..."):module.getBind().getCompactLabel();
            ctx.drawCenteredText(ctx.truncateText(key,30,8.3f,false),bx+14,cy,8.3f,listening?accent:muted,false);
        } else if(focus>.01f) {
            ctx.drawIcon(PulseIcon.KEYBINDS,bx+14,cy,11,ColorUtil.scaleAlpha(muted,focus));
        }
        renderM3Switch(module, dt, ctx,s,x+w-31,cy-8,24,16,Mth.clamp(module.getToggleAnim().getValue(),0,1),mx,my,alpha);
        Runnable settings=()->{
            selectModule(selected?null:module);
            playUiClick();
        };
        hitRects.add(new HitRect(x,y,w,30,module::toggle,settings,()->listenForBind(module)));
        hitRects.add(new HitRect(sx-9,y,18,30,()->toggleFavorite(module),null));
        hitRects.add(new HitRect(x+w-85,y,19,30,settings,null));
        hitRects.add(new HitRect(bx,y+4,30,22,()->listenForBind(module),null));
    }

    private void closeAtmosphere() {
        atmosphereEditor = null;
        hitRects.clear();
        PulseConfig.getInstance().saveAsync();
        playUiClick();
    }

    private void selectModule(Module module) {
        if (module instanceof dev.workutadlc.module.impl.AmbienceModule atmosphere && minecraft != null) {
            boolean panels = columnsVisible();
            if (!panels && (activeTab != NavTab.RENDER || !searchQuery.isBlank() || favoritesOnly)) switchTab(NavTab.RENDER);
            else selectModule(null);
            if (!panels) {
                preview = false;
                panX = panY = 0;
            }
            profilesOpen = searchFocused = false;
            expandedModule = null;
            expansion.snapTo(0);
            hitRects.clear();
            atmosphereEditor = new AtmosphereEditor(atmosphere, this::closeAtmosphere);
            return;
        }
        if(module==null || !frostLayout()) pinned.clear();
        inspectorScroll=inspectorLimit=0;
        inspectorMotion.snapTo(0);
        selectedModule = module;
        if(module!=null) {
            if(expandedModule!=module) expansion.snapTo(0);
            expandedModule=module;
        }
        focusExpanded=module!=null;
        expansion.setTarget(module==null?0:1);
        if (module != null && !frostLayout() && switch (module.getId()) {
            case "target_esp", "entity_esp", "name_tags", "arrows" -> true;
            default -> false;
        }) {
            preview=true;
            espView=module.getId().equals("target_esp") ? EspPreviewRenderer.View.TARGET : EspPreviewRenderer.View.ITEMS;
        }
        openMode = null;
        activeDrag = null;
        draggingSliderKey = null;
        listeningKeybindSetting = null;
        searchFocused = false;
        ripples.removeIf(RippleEffect::isClipToContent);
    }

    private void listenForBind(Module module) {
        searchFocused = configInputFocused = listeningClickGuiKey = false;
        listeningKeybindSetting = null;
        clearPendingBindModifiers();
        listeningModule = listeningModule == module ? null : module;
        playUiClick();
    }

    private String openMode;
    private Module selectedModule, expandedModule;
    private boolean focusExpanded;
    private boolean singleColumn;
    private float gridScroll;
    private final SpringAnimation expansion=new SpringAnimation(0,GLIDE);
    private float expansionHeight;

    private void updateExpansion(float dt) {
        float t=Mth.clamp(expansion.update(dt),0,1);
        if(selectedModule==null && t<.002f) expandedModule=null;
        expansionHeight = expandedModule==null || !(columnsVisible() || frostLayout()) ? 0 : (40+computeDrawerHeight(expandedModule,dt))*t;
    }

    private void renderInline(PulseDrawContext ctx,M3ColorScheme s,float x,float y,float w,
                              float viewTop,float viewBottom,float mx,float my,float a,float dt) {
        if(expandedModule!=null) renderDrawer(ctx,s,x,y,w,viewTop,viewBottom,mx,my,a,dt,
                expandedModule,expansionHeight,expansion.getValue(),selectedModule!=null);
    }

    private void renderDrawer(PulseDrawContext ctx,M3ColorScheme s,float x,float y,float w,
                              float viewTop,float viewBottom,float mx,float my,float a,float dt,
                              Module module,float height,float reveal,boolean interactive) {
        float h=height-3, top=Math.max(viewTop,y), bottom=Math.min(viewBottom,y+h);
        if(bottom-top<1) return;
        float alpha=a*Mth.clamp(reveal,0,1);
        int start=hitRects.size();
        ctx.pushScissor(x,top,w,bottom-top);
        float opacity = M3ThemeManager.getInstance().getEffectiveMenuSurfaceAlpha();
        // Keep the same underlying glass visible through the row and its expanded body.
        ctx.fillRoundedRect(x,y,w,h,7,ColorUtil.scaleAlpha(s.primary(),(columnsVisible()?.095f+.06f*opacity:.022f)*alpha));
        ctx.strokeRoundedRect(x,y,w,h,7,.65f,ColorUtil.scaleAlpha(s.primary(),.22f*alpha));
        int muted=ColorUtil.scaleAlpha(s.onSurfaceVariant(),alpha);
        MenuFrame.label(ctx,PulseLocalization.ui("Бинд","Bind"),x+8,y+17,10,muted);
        String bind=listeningModule==module ? formatListeningLabel("...") :
                module.getBind().isBound()?module.getBind().getCompactLabel():PulseLocalization.ui("Назначить","Assign");
        float bw=Math.min(105,w*.53f), bx=x+w-bw-7;
        ctx.fillRoundedRect(bx,y+6,bw,22,5,ColorUtil.scaleAlpha(s.onSurface(),.067f*alpha));
        ctx.fillPill(x+9,y+32,w-18,.7f,ColorUtil.scaleAlpha(s.primary(),.16f*alpha));
        ctx.drawCenteredText(ctx.truncateText(bind,bw-8,9,false),bx+bw/2,y+17,9,muted,false);
        hitRects.add(new HitRect(bx,y+6,bw,22,()->listenForBind(module),()->{
            module.setBind(module.getBind().withMode(module.getBind().mode().toggled()));
            playUiClick();
        }));
        float sy=y+33;
        if(hasRotationEditor(module)) {
            if(sy+36>top && sy<bottom) {
                renderRotationPreviewButton(ctx,s,x+8,sy,w-16,mx,my,alpha,dt);
            }
            sy+=36;
        }
        for(var setting:module.getSettings()) {
            if(!setting.isVisible()) continue;
            if(sy>=bottom) break;
            sy=renderSettingRow(ctx,s,module.getId(),setting,x+8,sy,w-16,mx,my,alpha,dt,top,bottom);
        }
        ctx.popScissor();
        if(!interactive || alpha < .16f) hitRects.subList(start,hitRects.size()).clear();
        else clipHitRects(start,x,top,x+w,bottom);
    }

    private float computeDrawerHeight(Module module, float dt) {
        float height = rotationPreviewRowHeight(hasRotationEditor(module));
        for (Setting<?> setting : module.getSettings()) {
            boolean visible = setting.isVisible();
            if (setting instanceof ModeSetting || setting instanceof MultiSelectSetting) {
                String id = module.getId() + ":" + setting.getName();
                boolean open = setting instanceof ModeSetting ? id.equals(openMode)
                        : expandedMultiSelects.getOrDefault(id, false);
                SpringAnimation anim = dropdownAnims.computeIfAbsent(setting,
                        _ -> new SpringAnimation(0, SpringAnimation.EFFECTS_DEFAULT));
                if (!visible) {
                    anim.snapTo(0);
                    if (id.equals(openMode)) openMode = null;
                    continue;
                }
                anim.setTarget(open ? 1 : 0);
                anim.update(dt);
                float rows = setting instanceof ModeSetting mode ? mode.getModes().size() * 24f
                        : ((MultiSelectSetting) setting).getOptions().size() * 21f;
                height += dropdownHeight(rows, dropdownProgress(setting));
            }
            if (visible) height += setting instanceof ColorSetting ? 39 : 36;
        }
        return height;
    }

    private float dropdownProgress(Setting<?> setting) {
        return Mth.clamp(dropdownAnims.get(setting).getValue(), 0, 1);
    }

    static float dropdownHeight(float rows, float progress) {
        return rows > 0 ? (rows + 6) * progress : 0;
    }

    private static void drawDropdownBackground(PulseDrawContext ctx, M3ColorScheme s,
                                               float x, float y, float w, float h, float alpha) {
        float radius = Math.min(8, h / 2);
        ctx.fillRoundedRect(x, y, w, h, radius, ColorUtil.scaleAlpha(s.surfaceContainerHighest(), .95f * alpha));
        ctx.strokePanel(x, y, w, h, radius, .7f, ColorUtil.scaleAlpha(s.outlineVariant(), .52f * alpha));
    }

    private static void drawChoice(PulseDrawContext ctx, M3ColorScheme s, float x, float y,
                                   float w, float alpha, String label, String value, float open) {
        float boxW = Math.min(120, w * .5f);
        float left = x + w - boxW;
        int text = ColorUtil.scaleAlpha(s.onSurface(), alpha);
        MenuFrame.label(ctx, ctx.truncateText(PulseLocalization.settingLabel(label), w - boxW - 7, 11.5f, false), x, y + 18, 11.5f, text);
        ctx.strokeRoundedRect(left, y + 8, boxW, 20, 4, .65f,
                ColorUtil.scaleAlpha(ColorUtil.lerp(s.outlineVariant(),s.primary(),open),alpha*(.24f+.41f*open)));
        MenuFrame.label(ctx, ctx.truncateText(value, boxW - 24, 11, false), left + 5, y + 18, 11, text);
        chevron(ctx,x+w-10,y+18,8,text,open);
    }

    private float renderSettingRow(
            PulseDrawContext ctx, M3ColorScheme scheme, String moduleId, Setting<?> setting,
            float x, float y, float w, float mx, float my, float alpha, float dt,
            float viewTop, float viewBottom
    ) {
        if (y + 39 <= viewTop) {
            float height = setting instanceof ColorSetting ? 39 : 36;
            if (setting instanceof ModeSetting mode) height += dropdownHeight(mode.getModes().size()*24f,dropdownProgress(mode));
            if (setting instanceof MultiSelectSetting multi) height += dropdownHeight(multi.getOptions().size()*21f,dropdownProgress(multi));
            if (y+height <= viewTop) return y+height;
        }
        boolean inView = my >= viewTop && my <= viewBottom;
        if (y + 36 >= viewTop) {
            boolean hover = inView && mx >= x-4 && mx <= x+w+4 && my >= y && my < y+36;
            float t = updateUiHover("option:"+moduleId+":"+setting.getName(),hover,dt);
            if (t>.01f) ctx.fillRoundedRect(x-4,y+2,w+8,32,5,ColorUtil.scaleAlpha(scheme.primary(),alpha*.08f*t));
        }
        return switch (setting) {
            case BooleanSetting bs -> {
                String label=PulseLocalization.settingLabel(bs.getName());
                int ink=ColorUtil.scaleAlpha(scheme.onSurface(),alpha);
                if ((columnsVisible() || frostLayout()) && ctx.measureText(label,10)>w-35) {
                    var lines=wrapDescription(label,w-35,line->ctx.measureText(line,9));
                    if(!lines.isEmpty()) MenuFrame.label(ctx,lines.getFirst(),x,y+12,9,ink);
                    if(lines.size()>1) MenuFrame.label(ctx,ctx.truncateText(String.join(" ",lines.subList(1,lines.size())),w-35,9,false),x,y+23,9,ink);
                } else {
                    float size=columnsVisible() || frostLayout()?10:11.5f;
                    MenuFrame.label(ctx,ctx.truncateText(label,w-35,size,false),x,y+18,size,ink);
                }
                SpringAnimation anim = booleanAnims.computeIfAbsent(moduleId + ":" + bs.getName(),
                        _ -> new SpringAnimation(bs.get() ? 1.0f : 0.0f, SpringAnimation.SPATIAL_FAST));
                anim.setTarget(bs.get() ? 1.0f : 0.0f);
                float t = Mth.clamp(anim.update(dt), 0.0f, 1.0f);
                float sw = 28.0f;
                float sh = 19.0f;
                float sx = x + w - sw;
                float sy = y + 8.5f;
                renderM3Switch(bs, dt, ctx, scheme, sx, sy, sw, sh, t, mx, my, alpha);
                hitRects.add(new HitRect(x, y, w, 36, () -> {
                    bs.toggle();
                    playUiClick();
                    addRipple(mx, my, sx, sy, sw, sh, sh * 0.5f, scheme.primary());
                }, null));
                yield y + 36.0f;
            }
            case NumberSetting ns -> {
                renderExpressiveSlider(ctx, scheme, ns, PulseLocalization.settingLabel(ns.getName()), ns.formatValue(), ns.getNormalized(),
                        x, y, w, mx, my, alpha, dt, viewTop, viewBottom,
                        draggingSliderKey == ns,
                        t -> ns.setNormalized(t),
                        () -> draggingSliderKey = ns,
                        false);
                yield y + 36.0f;
            }
            case ModeSetting ms -> {
                String id = moduleId + ":" + ms.getName();
                boolean open = id.equals(openMode);
                float progress = dropdownProgress(ms);
                drawChoice(ctx, scheme, x, y, w, alpha, ms.getName(), optionLabel(ms, ms.get()), progress);
                hitRects.add(new HitRect(x, y, w, 36, () -> {
                    openMode = open ? null : id;
                    playUiClick();
                }, null));
                float rows = ms.getModes().size() * 24f;
                float top = y + 36;
                float visible = rows * progress;
                if (visible > .5f) {
                    float opacity = alpha * progress;
                    drawDropdownBackground(ctx, scheme, x, top, w, visible, opacity);
                    int start = hitRects.size();
                    ctx.pushScissor(x, top, w, visible);
                    float next = top - (1 - progress) * 6;
                    for (String option : ms.getModes()) {
                        if (next >= top + visible) break;
                        boolean selected = ms.is(option);
                        boolean hover = open && inView && my >= top && my < top + visible
                                && my >= next && my < next + 24 && mx >= x && mx < x + w;
                        if (next >= viewBottom) break;
                        if (next+24 <= viewTop) { next += 24; continue; }
                        float focus = updateUiHover("dropdown:"+id+":"+option,hover,dt);
                        float row = stagger(progress,.32f*(next-top+6)/rows);
                        float fade = opacity*(.48f+.52f*row);
                        if (selected || focus>.01f) {
                            ctx.fillRoundedRect(x + 3, next + 2, w - 6, 20, 5,
                                    ColorUtil.scaleAlpha(selected ? scheme.primary() : scheme.onSurface(),
                                            (selected ? .15f : .08f*focus) * fade));
                        }
                        int ink = ColorUtil.scaleAlpha(selected ? scheme.primary() : scheme.onSurface(), fade);
                        MenuFrame.label(ctx, ctx.truncateText(optionLabel(ms, option), w - 34, 10.5f, false),
                                x+10+3*(1-row)+focus*1.5f, next + 12, 10.5f, ink);
                        if (selected) ctx.drawIcon(PulseIcon.CHECK, x + w - 14, next + 12, 7+2*row, ink);
                        if (open && progress > .22f) hitRects.add(new HitRect(x, next, w, 24, () -> {
                            ms.setValue(option);
                            openMode = null;
                            playUiClick();
                        }, null));
                        next += 24;
                    }
                    ctx.popScissor();
                    clipHitRects(start, x, top, x + w, top + visible);
                }
                yield top + dropdownHeight(rows, progress);
            }
            case MultiSelectSetting mss -> {
                String msKey = moduleId + ":" + mss.getName();
                boolean msOpen = expandedMultiSelects.getOrDefault(msKey, false);
                float openT = dropdownProgress(mss);
                List<String> opts = mss.getOptions();
                StringBuilder summary = new StringBuilder();
                for (String opt : opts) {
                    if (!mss.isSelected(opt)) continue;
                    if (!summary.isEmpty()) summary.append(", ");
                    summary.append(PulseLocalization.optionLabel(opt));
                }
                drawChoice(ctx, scheme, x, y, w, alpha, mss.getName(),
                        summary.isEmpty() ? PulseLocalization.ui("Нет", "None") : summary.toString(), openT);
                hitRects.add(new HitRect(x, y, w, 36, () -> {
                    expandedMultiSelects.put(msKey, !msOpen);
                    playUiClick();
                }, () -> {
                    mss.setSelectedValues(mss.getSelectedCount() < opts.size() ? opts : List.of());
                    playUiClick();
                }));
                float rowH = 21.0f;
                float boxH = opts.size() * rowH;
                if (openT > 0.015f && !opts.isEmpty()) {
                    float boxY = y + 36;
                    float visH = Math.max(2.0f, boxH * openT);
                    float listAlpha = alpha * Mth.clamp((openT - 0.06f) / 0.65f, 0.0f, 1.0f);
                    ctx.pushScissor(x - 1.0f, boxY - 0.5f, w + 2.0f, visH + 1.5f);
                    drawDropdownBackground(ctx, scheme, x, boxY, w, visH, listAlpha);
                    float slideOffset = (1.0f - openT) * -6.0f;
                    int msHitStart = hitRects.size();
                    boolean msInView = inView && my >= boxY && my <= boxY + visH;
                    for (int i = 0; i < opts.size(); i++) {
                        float rowTop = boxY + i * rowH + slideOffset;
                        if (rowTop >= viewBottom || rowTop >= boxY+visH) break;
                        if (rowTop + rowH <= viewTop) continue;
                        String opt = opts.get(i);
                        boolean checked = mss.isSelected(opt);
                        SpringAnimation chkAnim = multiSelectCheckAnims.computeIfAbsent(msKey + ":" + opt,
                                _ -> new SpringAnimation(checked ? 1.0f : 0.0f, SpringAnimation.SPATIAL_FAST));
                        chkAnim.setTarget(checked ? 1.0f : 0.0f);
                        float chkT = Mth.clamp(chkAnim.update(dt), 0.0f, 1.0f);

                        float rowReveal = Mth.clamp((openT * opts.size() - i * 0.45f) * 1.15f, 0.0f, 1.0f);
                        float rowSlide = (1.0f - rowReveal) * -5.0f;
                        float rowAlpha = listAlpha * rowReveal;

                        float ry = rowTop;
                        boolean rowHov = msOpen && msInView && mx >= x && mx <= x + w && my >= ry && my <= ry + rowH;
                        SpringAnimation rHovAnim = multiSelectHoverAnims.computeIfAbsent(msKey + ":" + opt,
                                _ -> new SpringAnimation(0.0f, SpringAnimation.EFFECTS_FAST));
                        rHovAnim.setTarget(rowHov ? 1.0f : 0.0f);
                        float rowHovT = Mth.clamp(rHovAnim.update(dt), 0.0f, 1.0f);

                        if (chkT > 0.02f || rowHovT > 0.02f) {
                            int rowTint = ColorUtil.lerp(
                                    ColorUtil.scaleAlpha(scheme.onSurface(), 0.08f * rowHovT * rowAlpha),
                                    ColorUtil.scaleAlpha(scheme.primaryContainer(), (0.24f * chkT + 0.08f * rowHovT) * rowAlpha),
                                    chkT
                            );
                            if ((rowTint >>> 24) > 0) {
                                ctx.fillRoundedRect(x + 2.0f, ry + 1.5f, w - 4.0f, rowH - 3.0f, 6.5f, rowTint);
                            }
                        }

                        float cbSize = 11.0f;
                        float cbx = x + 8.0f + rowSlide;
                        float cby = ry + (rowH - cbSize) * 0.5f;
                        int boxFill = ColorUtil.lerp(scheme.surfaceContainer(), scheme.primary(), chkT);
                        int boxStroke = ColorUtil.lerp(scheme.outline(), scheme.primary(), chkT);
                        ctx.fillRoundedRect(cbx, cby, cbSize, cbSize, 3.5f, ColorUtil.scaleAlpha(boxFill, rowAlpha));
                        ctx.strokeRoundedRect(cbx, cby, cbSize, cbSize, 3.5f, 0.9f, ColorUtil.scaleAlpha(boxStroke, rowAlpha));
                        if (chkT > 0.08f) {
                            ctx.drawIcon(PulseIcon.CHECK, cbx + cbSize * 0.5f, cby + cbSize * 0.5f, 7.2f * (0.65f + 0.35f * chkT),
                                    ColorUtil.scaleAlpha(scheme.onPrimary(), rowAlpha * chkT));
                        }
                        int txtCol = ColorUtil.lerp(scheme.onSurfaceVariant(), scheme.onSurface(), chkT);
                        ctx.drawText(ctx.truncateText(PulseLocalization.optionLabel(opt), w - 28.0f, 8.4f, checked),
                                cbx + cbSize + 7.0f, ry + (rowH - ctx.lineHeight(8.4f)) * 0.5f, 8.4f,
                                ColorUtil.scaleAlpha(txtCol, rowAlpha));
                        if (msOpen && openT > 0.45f) {
                            hitRects.add(new HitRect(x, ry, w, rowH, () -> {
                                mss.toggle(opt);
                                playUiClick();
                                addRipple(mx, my, x + 2.0f, ry + 1.0f, w - 4.0f, rowH - 2.0f, 6.5f, scheme.primary());
                            }, null));
                        }
                    }
                    ctx.popScissor();
                    clipHitRects(msHitStart, x, boxY, x + w, boxY + visH);
                }
                yield y + 36.0f + dropdownHeight(boxH, openT);
            }
            case KeybindSetting ks -> {
                boolean listening = listeningKeybindSetting == ks;
                String label = listening
                        ? formatListeningLabel(PulseLocalization.ui("Клавиша...", "Key..."))
                        : (ks.get().isBound() ? ks.get().getKeyDisplayName() : PulseLocalization.ui("Бинд", "Bind"));
                float chipW = Math.max(46.0f, ctx.measureBoldText(label, 8.2f) + 14.0f);
                ctx.drawText(ctx.truncateText(PulseLocalization.settingLabel(ks.getName()), Math.max(24.0f, w - chipW - 8.0f), 9.2f, false),
                        x, y + 11, 9.2f, ColorUtil.scaleAlpha(scheme.onSurface(), alpha));
                float chipH = 20.0f;
                float chipX = x + w - chipW;
                float chipY = y + 8;
                boolean hover = inView && mx >= chipX && mx <= chipX + chipW && my >= chipY && my <= chipY + chipH;
                float hovT = updateUiHover("ks:" + moduleId + ":" + ks.getName(), hover, dt);
                int bg = listening ? scheme.tertiaryContainer()
                        : ColorUtil.stateLayer(scheme.surfaceContainerHighest(), scheme.onSurface(), 0.10f * hovT);
                int fg = listening ? scheme.onTertiaryContainer() : (ks.get().isBound() ? scheme.primary() : scheme.onSurfaceVariant());
                ctx.fillRoundedRect(chipX, chipY, chipW, chipH, 4, ColorUtil.scaleAlpha(bg, alpha));
                if (listening) {
                    ctx.strokeRoundedRect(chipX, chipY, chipW, chipH, 4, 1.0f, ColorUtil.scaleAlpha(scheme.tertiary(), alpha));
                }
                ctx.drawCenteredText(label, chipX + chipW * 0.5f, chipY + chipH * 0.5f, 8.2f, ColorUtil.scaleAlpha(fg, alpha), true);
                hitRects.add(new HitRect(chipX, chipY, chipW, chipH, () -> {
                    searchFocused = false;
                    configInputFocused = false;
                    listeningModule = null;
                    listeningClickGuiKey = false;
                    clearPendingBindModifiers();
                    listeningKeybindSetting = (listeningKeybindSetting == ks) ? null : ks;
                    playUiClick();
                    addRipple(mx, my, chipX, chipY, chipW, chipH, chipH * 0.5f, scheme.tertiary());
                }, () -> {
                    ks.setValue(Bind.NONE);
                    playUiClick();
                    addRipple(mx, my, chipX, chipY, chipW, chipH, chipH * 0.5f, scheme.error());
                }));
                yield y + 36.0f;
            }
            case ColorSetting cs -> {
                ctx.fillCircle(x + w - 9.0f, y + 6.0f, 5.5f, ColorUtil.scaleAlpha(cs.get(), alpha));
                ctx.strokeCircle(x + w - 9.0f, y + 6.0f, 5.5f, 0.9f, ColorUtil.scaleAlpha(scheme.outline(), alpha));
                ctx.strokeCircle(x + w - 9.0f, y + 6.0f, 4.4f, 0.5f, ColorUtil.scaleAlpha(0xFFFFFFFF, 0.35f * alpha));
                renderExpressiveSlider(ctx, scheme, cs, PulseLocalization.settingLabel(cs.getName()), cs.formatHex(), cs.getHueNormalized(),
                        x, y, w - 16.0f, mx, my, alpha, dt, viewTop, viewBottom,
                        draggingSliderKey == cs,
                        t -> cs.setHueNormalized(t),
                        () -> draggingSliderKey = cs,
                        true);
                yield y + 39.0f;
            }
            default -> y + 36.0f;
        };
    }

    private float renderRotationPreviewDialog(
            PulseDrawContext ctx, M3ColorScheme s, float x, float y, float w, float h,
            float mx, float my, float alpha, float dt, float viewTop, float viewBottom
    ) {
        KillAuraModule aura = ModuleManager.getInstance().getKillAura();
        if (aura == null) {
            return y;
        }
        CustomRotationProfile profile = CustomRotationProfile.get();
        float tabBarH = 28.0f;
        float controlsH = 34.0f;
        float panelsH = Math.max(180.0f, h - tabBarH - controlsH - 6.0f);
        int ink = ColorUtil.scaleAlpha(s.onSurface(), alpha);
        int muted = ColorUtil.scaleAlpha(s.onSurfaceVariant(), alpha);
        int accent = ColorUtil.scaleAlpha(s.primary(), alpha);

        boolean neuroEditor = aura.getRotationSetting().is("Neuro");
        if (neuroEditor) {
            renderRotationWindowTab(ctx,s,x,y,136,24,PulseLocalization.ui("Ротация","Rotation"),2,mx,my,alpha,dt);
        } else {
            renderRotationWindowTab(ctx,s,x,y,136,24,PulseLocalization.ui("Кривые","Curves"),0,mx,my,alpha,dt);
            renderRotationWindowTab(ctx,s,x+142,y,136,24,PulseLocalization.ui("Настройки","Settings"),1,mx,my,alpha,dt);
        }
        renderRotationWindowTab(ctx,s,x+(neuroEditor ? 142 : 284),y,134,24,PulseLocalization.ui("Сравнение","Comparison"),COMPARISON_TAB,mx,my,alpha,dt);
        if (rotationWindowTab==PRESETS_TAB) {
            renderRotationPreviewAction(ctx,s,x+w-126,y,126,24,PulseLocalization.ui("Назад · Esc","Back · Esc"),
                    false,mx,my,alpha,dt,this::toggleRotationPresets);
            renderRotationPresets(ctx,s,aura,x,y+tabBarH,w,h-tabBarH,mx,my,alpha,dt);
            return y+h;
        }
        if (rotationWindowTab==TRAINING_TAB) {
            renderRotationPreviewAction(ctx,s,x+w-126,y,126,24,PulseLocalization.ui("Назад · Esc","Back · Esc"),
                    false,mx,my,alpha,dt,()->switchRotationTab(beforeTraining));
            renderTraining(ctx,s,aura,x,y+tabBarH,w,h-tabBarH,mx,my,alpha,dt);
            return y+h;
        }
        float contentY = y + tabBarH;
        if (rotationWindowTab >= 2) {
            renderTrackingPreview(ctx,s,aura,x,contentY,w,panelsH,mx,my,alpha,dt,viewTop,viewBottom);
            return y + tabBarH + panelsH + controlsH;
        }
        if (rotationWindowTab == 0) {
            float leftW = Math.max(196.0f, Math.min(312.0f, w * 0.44f));
            float rightX = x + leftW + 12.0f;
            float rightW = Math.max(140.0f, w - leftW - 12.0f);
            float top = contentY;

            AABB box = RotationPreview.CUSTOM_BOX;
            Vec3 eye = RotationPreview.EYE;
            List<Vec3> points = profile.multiPoints(box);
            if (rotationPreviewLockedPoint >= points.size()) rotationPreviewLockedPoint = -1;
            double sensitivity = minecraft.options.sensitivity().get();
            double range = aura.getRangeSetting().get();
            Vec3 locked = rotationPreviewLockedPoint < 0 ? null : points.get(rotationPreviewLockedPoint);
            int steps = simulation.steps(lastFrameNanos);
            for (int i = 0; i < steps; i++) {
                simulation.advanceCustom(profile,locked,sensitivity,range);
            }
            int previewTick = Math.max(0,simulation.tick()-1);
            int activeSafe = locked == null ? profile.pointIndex(previewTick) : rotationPreviewLockedPoint;
            Vec3 aimPoint = locked == null ? profile.aimPoint(box,previewTick) : locked;
            Rotation targetRot = Rotation.between(eye, aimPoint);
            float distNorm = (float)Math.min(1,eye.distanceTo(aimPoint)/Math.max(.5,range));
            float rotationPreviewYaw = simulation.current().yaw(), rotationPreviewPitch = simulation.current().pitch();
            CustomRotationProfile.StepResult step = profile.step(
                    rotationPreviewYaw, rotationPreviewPitch, targetRot.yaw(), targetRot.pitch(), distNorm, sensitivity, previewTick);

            // Left: interactive multi-point preview stage
            ctx.fillRoundedRect(x, top, leftW, panelsH, 10, ColorUtil.scaleAlpha(s.surfaceContainer(), alpha * 0.56f));
            ctx.strokeRoundedRect(x, top, leftW, panelsH, 10, 0.7f, ColorUtil.scaleAlpha(s.outlineVariant(), alpha * 0.55f));
            MenuFrame.label(ctx, ctx.truncateText(PulseLocalization.ui("Живая ротация", "Live rotation"), leftW - 20, 10.0f, false),
                    x + 10, top + 15, 10.0f, ink);
            String guide = profile.wholeHitbox()
                    ? PulseLocalization.ui("Все 36 точек · Нажми на зону для выхода из сетки", "All 36 points · Choose a zone to exit grid mode")
                    : PulseLocalization.ui("Тяни для поворота · Нажми на точку для фиксации", "Drag scene · Click a point to lock");
            MenuFrame.label(ctx, ctx.truncateText(guide, leftW - 20, 7.6f, false),
                    x + 10, top + 27, 7.6f, muted);

            List<String> zones = CustomRotationProfile.AIM_ZONES;
            float chipGap = 4.0f;
            float chipW = (leftW - 20.0f - chipGap * 2.0f) / 3.0f;
            float chipH = 18.0f;
            for (int i = 0; i < zones.size(); i++) {
                String zone = zones.get(i);
                boolean selected = !profile.wholeHitbox() && profile.isAimZoneSelected(zone);
                float cx = x + 10.0f + (i % 3) * (chipW + chipGap);
                float cy = top + 36.0f + (i / 3) * (chipH + 3.0f);
                boolean over = mx >= cx && mx <= cx + chipW && my >= cy && my <= cy + chipH;
                float hoverT = updateUiHover("rotation-zone:" + zone, over, dt);
                int fill = selected ? s.primary() : s.surfaceContainerHigh();
                ctx.fillRoundedRect(cx, cy, chipW, chipH, 5.0f,
                        ColorUtil.scaleAlpha(fill, alpha * (selected ? 0.24f + 0.08f * hoverT : 0.28f + 0.10f * hoverT)));
                ctx.strokeRoundedRect(cx, cy, chipW, chipH, 5.0f, 0.65f,
                        ColorUtil.scaleAlpha(selected ? s.primary() : s.outlineVariant(), alpha * (selected ? 0.55f : 0.35f + 0.2f * hoverT)));
                ctx.drawCenteredText(ctx.truncateText(PulseLocalization.optionLabel(zone), chipW - 4.0f, 7.8f, false),
                        cx + chipW * 0.5f, cy + chipH * 0.5f, 7.8f,
                        ColorUtil.scaleAlpha(selected ? s.primary() : s.onSurfaceVariant(), alpha), false);
                hitRects.add(new HitRect(cx, cy, chipW, chipH, () -> {
                    if (profile.wholeHitbox()) {
                        profile.setWholeHitbox(false);
                        profile.setAimZones(java.util.Set.of(zone));
                    } else profile.toggleAimZone(zone);
                    PulseConfig.getInstance().markDirty();
                    rotationPreviewLockedPoint = -1;
                    simulation.play(true);
                    playUiClick();
                }, null));
            }

            float stageX = x + 10.0f;
            float stageY = top + 80.0f;
            float stageW = Math.max(80.0f, leftW - 20.0f);
            float stageH = Math.max(80.0f, panelsH - 80.0f - 48.0f);
            ctx.fillRoundedRectGradientV(stageX, stageY, stageW, stageH, 8.0f,
                    ColorUtil.scaleAlpha(s.primaryContainer(), alpha * 0.30f),
                    ColorUtil.scaleAlpha(s.surfaceContainerLow(), alpha * 0.64f));
            ctx.strokeRoundedRect(stageX, stageY, stageW, stageH, 8.0f, 0.7f,
                    ColorUtil.scaleAlpha(s.primary(), alpha * 0.20f));

            float sceneCx = stageX + stageW * 0.68f;
            float sceneCy = stageY + stageH * 0.45f;
            float sceneScale = Math.min(stageH / 3.7f, stageW / 4.3f);
            Vec3 center = box.getCenter();

            hitRects.add(new HitRect(stageX, stageY, stageW, stageH, () -> {
                float initial = rotationPreviewOrbit;
                activeDrag = (lx, ly) -> {
                    rotationPreviewOrbit = initial + (lx - mx) * 0.012f;
                };
            }, () -> {
                rotationPreviewOrbit = 0.0f;
                rotationPreviewLockedPoint = -1;
                playUiClick();
            }));

            ctx.pushScissor(stageX, stageY, stageW, stageH);
            int gridColor = ColorUtil.scaleAlpha(s.outlineVariant(), alpha * 0.22f);
            for (int i = 1; i <= 3; i++) {
                float gy = stageY + stageH * i / 4.0f;
                ctx.drawLine(stageX + 6, gy, stageX + stageW - 6, gy, 0.55f, gridColor);
            }
            float[][] corners = new float[8][];
            for (int i = 0; i < 8; i++) {
                Vec3 corner = new Vec3(
                        (i & 1) == 0 ? box.minX : box.maxX,
                        (i & 2) == 0 ? box.minY : box.maxY,
                        (i & 4) == 0 ? box.minZ : box.maxZ
                );
                corners[i] = projectRotationPreview(corner, center, rotationPreviewOrbit, sceneCx, sceneCy, sceneScale);
            }
            int[][] edges = {
                    {0, 1}, {2, 3}, {4, 5}, {6, 7}, {0, 2}, {1, 3},
                    {4, 6}, {5, 7}, {0, 4}, {1, 5}, {2, 6}, {3, 7}
            };
            int wire = ColorUtil.scaleAlpha(s.primary(), alpha * 0.36f);
            for (int[] edge : edges) {
                ctx.drawLine(corners[edge[0]][0], corners[edge[0]][1], corners[edge[1]][0], corners[edge[1]][1], 1.0f, wire);
            }

            float[] eyeProjected = projectRotationPreview(eye, center, rotationPreviewOrbit, sceneCx, sceneCy, sceneScale);
            float[] activeProjected = projectRotationPreview(aimPoint, center, rotationPreviewOrbit, sceneCx, sceneCy, sceneScale);
            ctx.drawLine(eyeProjected[0], eyeProjected[1], activeProjected[0], activeProjected[1], 0.8f,
                    ColorUtil.scaleAlpha(s.tertiary(), alpha * 0.28f));

            for (int i = 0; i < points.size(); i++) {
                float[] pp = projectRotationPreview(points.get(i), center, rotationPreviewOrbit, sceneCx, sceneCy, sceneScale);
                boolean active = i == activeSafe && (locked != null || !"Glide".equals(profile.pointPath()));
                int markerColor = active ? s.tertiary() : s.primary();
                if (active) {
                    ctx.fillCircle(pp[0], pp[1], 7.0f, ColorUtil.scaleAlpha(s.tertiary(), alpha * 0.22f));
                    ctx.strokeCircle(pp[0], pp[1], 5.5f, 1.2f, ColorUtil.scaleAlpha(s.tertiary(), alpha));
                }
                ctx.fillCircle(pp[0], pp[1], active ? 3.1f : 2.0f,
                        ColorUtil.scaleAlpha(markerColor, alpha * (active ? 1.0f : 0.55f)));
                final int markerIndex = i;
                hitRects.add(new HitRect(pp[0] - 8.0f, pp[1] - 8.0f, 16.0f, 16.0f, () -> {
                    rotationPreviewLockedPoint = rotationPreviewLockedPoint == markerIndex ? -1 : markerIndex;
                    simulation.play(true);
                    playUiClick();
                }, () -> {
                    rotationPreviewLockedPoint = -1;
                    playUiClick();
                }));
            }

            if (locked == null && "Glide".equals(profile.pointPath())) {
                ctx.fillCircle(activeProjected[0],activeProjected[1],3.5f,ColorUtil.scaleAlpha(s.tertiary(),alpha));
            }
            float lookDistance = (float) Math.max(0.5, eye.distanceTo(aimPoint));
            Vec3 currentLook = eye.add(Vec3.directionFromRotation(rotationPreviewPitch, rotationPreviewYaw).scale(lookDistance));
            float[] currentProjected = projectRotationPreview(currentLook, center, rotationPreviewOrbit, sceneCx, sceneCy, sceneScale);
            float[] previousTrail = null;
            int trail = Math.min(simulation.count(),24);
            for (int t = 0; t < trail; t++) {
                var angle = simulation.angle(trail-1-t);
                Vec3 tp = eye.add(angle.directionVector().scale(lookDistance));
                float[] pp = projectRotationPreview(tp, center, rotationPreviewOrbit, sceneCx, sceneCy, sceneScale);
                float fade = (t + 1f) / trail;
                if (previousTrail != null) {
                    ctx.drawLine(previousTrail[0], previousTrail[1], pp[0], pp[1], 0.8f,
                            ColorUtil.scaleAlpha(s.primary(), alpha * 0.24f * fade));
                }
                ctx.fillCircle(pp[0], pp[1], 1.5f, ColorUtil.scaleAlpha(s.primary(), alpha * 0.30f * fade));
                previousTrail = pp;
            }
            ctx.drawLine(eyeProjected[0], eyeProjected[1], currentProjected[0], currentProjected[1], 1.3f,
                    ColorUtil.scaleAlpha(s.primary(), alpha * 0.86f));
            ctx.fillCircle(eyeProjected[0], eyeProjected[1], 3.0f, ColorUtil.scaleAlpha(s.primary(), alpha));
            ctx.fillCircle(currentProjected[0], currentProjected[1], 3.4f, ColorUtil.scaleAlpha(s.surface(), alpha));
            ctx.strokeCircle(currentProjected[0], currentProjected[1], 5.2f, 1.3f, ColorUtil.scaleAlpha(s.primary(), alpha));
            ctx.popScissor();

            float telemetryY = stageY + stageH + 10.0f;
            MenuFrame.label(ctx, String.format(Locale.ROOT, "Yaw %.1f\u00b0   Pitch %.1f\u00b0", rotationPreviewYaw, rotationPreviewPitch),
                    x + 10, telemetryY + 2, 8.4f, ink);
            String pointLine = PulseLocalization.ui("Точка", "Point") + " " + (activeSafe + 1) + "/" + points.size()
                    + "   " + PulseLocalization.ui("Ошибка", "Error") + " " + Math.round(step.error() * 100.0f) + "%";
            MenuFrame.label(ctx, ctx.truncateText(pointLine, leftW - 20.0f, 8.0f, false),
                    x + 10, telemetryY + 14, 8.0f, muted);
            String gainLine = String.format(Locale.ROOT, PulseLocalization.ui("Усиление %.2f / %.2f   Шум %.2f   %s",
                    "Gain %.2f / %.2f   Noise %.2f   %s"),
                    step.yawGain(), step.pitchGain(), step.noise(), profile.easing());
            MenuFrame.label(ctx, ctx.truncateText(gainLine, leftW - 20.0f, 8.0f, false),
                    x + 10, telemetryY + 26, 8.0f, muted);

            // Right: four interactive Catmull-Rom curve graphs
            float graphGap = 10.0f;
            float graphW = Math.max(70.0f, (rightW - graphGap) * 0.5f);
            float graphH = Math.max(90.0f, (panelsH - graphGap) * 0.5f);
            for (int i = 0; i < CustomRotationProfile.CURVE_COUNT; i++) {
                float gx = rightX + (i % 2) * (graphW + graphGap);
                float gy = top + (i / 2) * (graphH + graphGap);
                float input = switch (i) {
                    case CustomRotationProfile.SPEED_CURVE -> distNorm;
                    case CustomRotationProfile.NOISE_CURVE -> (previewTick*.045f)%1;
                    default -> step.error();
                };
                renderCustomRotationGraph(ctx, s, profile, i, input, gx, gy, graphW, graphH, mx, my, alpha, dt);
            }
        } else {
            renderCustomSettingsTab(ctx, s, profile, x, contentY, w, panelsH, mx, my, alpha, dt, viewTop, viewBottom);
        }

        // Bottom action row
        float controlsY = contentY + panelsH + 8.0f;
        if (rotationWindowTab == 0) {
            renderPlayback(ctx,s,x,controlsY,mx,my,alpha,dt);
            renderRotationPreviewAction(ctx,s,x+322,controlsY,112,26,
                    PulseLocalization.ui("Сброс кривых","Reset curves"),false,mx,my,alpha,dt,()->{
                        profile.resetCurves();
                        PulseConfig.getInstance().markDirty();
                    });
            renderRotationPreviewAction(ctx,s,x+442,controlsY,106,26,
                    PulseLocalization.ui("Авто точки","Auto points"),rotationPreviewLockedPoint<0,mx,my,alpha,dt,()->{
                        rotationPreviewLockedPoint=-1;
                        simulation.play(true);
                    });
            MenuFrame.label(ctx,PulseLocalization.ui("ПКМ по кривой для сброса","Right-click a curve to reset it"),
                    x+561,controlsY+13,8,muted);
        } else {
            renderRotationPreviewAction(ctx, s, x, controlsY, 142.0f, 26.0f,
                    PulseLocalization.ui("Сброс настроек", "Reset settings"), false, mx, my, alpha, dt, () -> {
                        profile.resetSettings();
                        rotationPreviewLockedPoint = -1;
                        simulation.restart();
                        PulseConfig.getInstance().markDirty();
                    });
            String hint = PulseLocalization.ui("Здесь сбрасываются параметры и зоны. Кривые сохраняются.",
                    "Reset restores parameters and zones and preserves the curves.");
            float hintW = ctx.measureText(hint, 7.8f);
            if (x + w - hintW - 4.0f > x + 152.0f) {
                MenuFrame.label(ctx, hint, x + w - hintW - 4.0f, controlsY + 13.0f, 7.8f, muted);
            }
        }
        return y + tabBarH + panelsH + controlsH;
    }

    private void renderTraining(PulseDrawContext ctx, M3ColorScheme s, KillAuraModule aura,
                                float x,float y,float w,float h,float mx,float my,float alpha,float dt) {
        var data=aura.neuroSettings().training;
        var track=data.track(maceData);
        DuelPanel.draw(ctx,s,aura,maceData,x,y,w,h,alpha);
        boolean running=data.teaching();
        float left=x+14;
        if (running || !data.busy()) renderRotationPreviewAction(ctx,s,left,y+73,145,26,
                !running ? PulseLocalization.ui("Начать запись","Start recording") : data.paused()
                        ? PulseLocalization.ui("Продолжить","Resume") : PulseLocalization.ui("Пауза","Pause"),
                !running || data.paused(),mx,my,alpha,dt,()->{
                    if (running) data.pause(!data.paused());
                    else aura.startTeaching();
                });
        if (running) renderRotationPreviewAction(ctx,s,left+153,y+73,149,26,
                PulseLocalization.ui("Завершить и сохранить","Finish and save"),false,mx,my,alpha,dt,aura::finishTeaching);
        renderRotationPreviewAction(ctx,s,left,y+150,145,25,PulseLocalization.ui("Обычное","Standard"),!maceData,
                mx,my,alpha,dt,()->{maceData=false;confirmClear=0;});
        renderRotationPreviewAction(ctx,s,left+153,y+150,149,25,PulseLocalization.ui("Булава","Mace"),maceData,
                mx,my,alpha,dt,()->{maceData=true;confirmClear=0;});
        if (!running && !data.busy() && track.canFit() && (track.model()==null || track.model().size()<track.size())) {
            renderRotationPreviewAction(ctx,s,left,y+h-48,145,28,
                    PulseLocalization.ui("Применить запись","Use recording"),
                    true,mx,my,alpha,dt,()->{ confirmClear=0;simulation.forgetPersonal(track.model());data.fitRecording(maceData); });
        }
        if (!running && !data.busy() && (track.size()>0 || track.failed())) {
            renderRotationPreviewAction(ctx,s,left+153,y+h-48,149,28,
                    confirmClear>lastFrameNanos ? PulseLocalization.ui("Точно удалить?","Confirm clear?") : PulseLocalization.ui("Очистить выборку","Clear samples"),
                    false,mx,my,alpha,dt,()->{
                        if (confirmClear>lastFrameNanos) {simulation.forgetPersonal(track.model());track.clear();confirmClear=0;}
                        else confirmClear=lastFrameNanos+3_000_000_000L;
                    });
        }
        if (!running && !data.busy() && track.model()!=null) {
            renderRotationPreviewAction(ctx,s,x+356,y+h-48,172,28,
                    PulseLocalization.ui("Сравнить с авто","Compare with Auto"),false,mx,my,alpha,dt,()->{
                        simulation.previewMace(maceData);
                        simulation.comparePersonal(track.model(),maceData ? PulseLocalization.ui("Булава","Mace") : PulseLocalization.ui("Обычное","Standard"));
                        switchRotationTab(2);
                        simulation.play(true);
                    });
            renderRotationPreviewAction(ctx,s,x+w-178,y+h-48,162,28,
                    PulseLocalization.ui("Мои ротации","My rotations"),true,mx,my,alpha,dt,this::toggleRotationPresets);
        }
    }

    private void appendPresetName(String text) {
        String suffix=RotationPresets.label(text);
        if (suffix.isEmpty()) return;
        presetName=RotationPresets.label((selectPresetName ? "" : presetName)+suffix);
        selectPresetName=false;
    }

    private void finishPresetName(boolean save) {
        if (editingSlot<0) return;
        if (save) {
            var aura=ModuleManager.getInstance().getKillAura();
            if (aura.getRotationSetting().is("Neuro")) aura.neuroSettings().training.library.rename(editingSlot,presetName);
            else {
                aura.rotationPresets().rename(editingSlot,presetName);
                PulseConfig.getInstance().markDirty();
            }
        }
        editingSlot=-1;
        selectPresetName=false;
    }

    private void renderPresetName(PulseDrawContext ctx, M3ColorScheme s, String name, int index,
                                  float x, float y, float w, float mx, float my, float a, float dt) {
        boolean focused=editingSlot==index;
        float hover=updateUiHover("preset-name:"+index,mx>=x && mx<x+w && my>=y && my<y+26,dt);
        int accent=ColorUtil.scaleAlpha(s.primary(),a);
        String value=focused ? presetName : name;
        boolean hint=value.isEmpty() && !focused;
        String label=hint ? PulseLocalization.ui("Назвать набор…","Name this preset…") : fieldText(ctx,value,w-20,focused);
        ctx.fillRoundedRect(x,y,w,26,5,ColorUtil.scaleAlpha(s.surfaceContainerLowest(),a*(.52f+.17f*hover)));
        ctx.strokeRoundedRect(x,y,w,26,5,.8f,focused ? accent : ColorUtil.scaleAlpha(s.outlineVariant(),a*(.42f+.4f*hover)));
        float width=ctx.measureText(label,9);
        if (focused && selectPresetName) ctx.fillRoundedRect(x+7,y+5,width+4,16,3,ColorUtil.scaleAlpha(accent,.34f));
        MenuFrame.label(ctx,label,x+9,y+13,9,ColorUtil.scaleAlpha(hint?s.onSurfaceVariant():s.onSurface(),a));
        if (focused && !selectPresetName && (lastFrameNanos/500_000_000L)%2==0) {
            ctx.fillPill(x+10+width,y+6,1,14,accent);
        }
        hitRects.add(new HitRect(x,y,w,26,()->{
            editingSlot=index;
            presetName=name;
            selectPresetName=!presetName.isEmpty();
            pendingSlotAction=-1;
        },null));
    }

    private void toggleRotationPresets() {
        switchRotationTab(rotationWindowTab==PRESETS_TAB ? tabBeforePresets : PRESETS_TAB);
    }

    private void loadRotationPreset(int index) {
        if (activeDrag!=null) return;
        var aura=ModuleManager.getInstance().getKillAura();
        if (aura.getRotationSetting().is("Neuro")) {
            var data=aura.neuroSettings().training;
            if (data.busy() || data.teaching() || !data.library.filled(index)) return;
            data.library.select(index);
            simulation.clearReference();
        } else {
            var presets=aura.rotationPresets();
            var saved=presets.slot(index);
            if (saved==null) return;
            presets.applyToEditor(saved, aura);
            rotationHistory.record();
        }
        rotationPreviewLockedPoint=-1;
        int tab = aura.getRotationSetting().is("Neuro") ? 2 : 0;
        if (tab==rotationWindowTab) simulation.restart();
        else switchRotationTab(tab);
        PulseConfig.getInstance().markDirty();
    }

    private void updateRotationPreset(KillAuraModule aura, int index, boolean remove) {
        var presets=aura.rotationPresets();
        var data=aura.neuroSettings().training;
        boolean neuro=aura.getRotationSetting().is("Neuro");
        if (neuro && (data.busy() || data.teaching())) return;
        int action=index+(remove ? RotationPresets.SIZE : 0);
        if ((neuro ? data.library.filled(index) : presets.slot(index)!=null) && (action!=pendingSlotAction || lastFrameNanos>slotConfirmUntil)) {
            pendingSlotAction=action;
            slotConfirmUntil=lastFrameNanos+3_000_000_000L;
            return;
        }
        pendingSlotAction=-1;
        if (neuro) {
            if (remove) data.library.clear(index);
            else data.saveSlot(index);
            return;
        }
        if (remove) presets.clear(index);
        else presets.save(index);
        PulseConfig.getInstance().markDirty();
    }

    private void renderRotationPresets(PulseDrawContext ctx, M3ColorScheme s, KillAuraModule aura,
                                       float x, float y, float w, float h, float mx, float my, float a, float dt) {
        var presets=aura.rotationPresets();
        boolean neuro=aura.getRotationSetting().is("Neuro");
        var data=aura.neuroSettings().training;
        var library=data.library;
        boolean locked=neuro && (data.busy() || data.teaching());
        if (lastFrameNanos>slotConfirmUntil) pendingSlotAction=-1;
        int ink=ColorUtil.scaleAlpha(s.onSurface(),a);
        int muted=ColorUtil.scaleAlpha(s.onSurfaceVariant(),a);
        int primary=ColorUtil.scaleAlpha(s.primary(),a);
        MenuFrame.label(ctx,PulseLocalization.ui("Мои наборы ротаций","My rotation presets"),x+12,y+20,12,ink);
        String current=PulseLocalization.ui("Сейчас выбран ","Active mode · ")+(neuro ? DuelPanel.activeName(data) : aura.getRotationSetting().get());
        MenuFrame.label(ctx,current,x+w-12-ctx.measureText(current,9.5f),y+20,9.5f,primary);
        String help=!neuro ? PulseLocalization.ui("Загрузка применяет настройки открытого режима.","Load settings for the current mode.")
                :library.failed()?PulseLocalization.ui("Ошибка файла ротаций. Проверь папку workuta-duels.","Rotation file error. Check the workuta-duels folder.")
                :data.teaching()?PulseLocalization.ui("Сначала заверши запись.","Finish recording first.")
                :locked?PulseLocalization.ui("Обработка ротации…","Processing rotation…")
                :PulseLocalization.ui("Слот хранит копию обеих моделей. Новые бои её не меняют.","A slot keeps both models unchanged when you record more fights.");
        MenuFrame.label(ctx,help,x+12,y+42,9,muted);
        float rowH=(h-134)/RotationPresets.SIZE;
        for (int i=0;i<RotationPresets.SIZE;i++) {
            int index=i;
            float top=y+60+(rowH+9)*i;
            float mid=top+rowH/2;
            var saved=presets.slot(i);
            boolean empty=neuro ? !library.filled(i) : saved==null;
            boolean overwrite=pendingSlotAction==i, remove=pendingSlotAction==i+RotationPresets.SIZE;
            int tone=empty ? s.onSurfaceVariant() : s.primary();
            ctx.fillRoundedRect(x,top,w,rowH,10,ColorUtil.scaleAlpha(s.surfaceContainer(),a*.68f));
            ctx.strokeRoundedRect(x,top,w,rowH,10,.8f,ColorUtil.scaleAlpha(tone,a*(empty?.17f:.38f)));
            ctx.fillRoundedRect(x+14,mid-20,40,40,9,ColorUtil.scaleAlpha(tone,a*.14f));
            ctx.drawCenteredText("0"+(i+1),x+34,mid,12,empty?muted:primary,true);
            if (empty) {
                MenuFrame.label(ctx,PulseLocalization.ui("Свободный слот","Empty slot"),x+68,mid-12,10.5f,ink);
            } else {
                renderPresetName(ctx,s,neuro?library.name(i):presets.name(i),i,x+68,mid-27,218,mx,my,a,dt);
                MenuFrame.label(ctx,(neuro ? "Neuro" : saved.mode())+"   ·   Ctrl + "+(i+1),x+302,mid-14,9.4f,ink);
            }
            String details=empty ? PulseLocalization.ui("Сохрани текущие ротации в этом слоте.",
                    "Save your current rotations in this slot.") :
                    neuro ? PulseLocalization.ui("Обычное · ","Standard · ")+DuelPanel.samples(library.size(i,false))
                            +PulseLocalization.ui("    Булава · ","    Mace · ")+DuelPanel.samples(library.size(i,true))
                    : "Custom · "+PulseLocalization.optionLabel(saved.customPath());
            MenuFrame.label(ctx,ctx.truncateText(details,w-404,8.6f,false),x+68,mid+12,8.6f,muted);
            if (locked) continue;
            if (!empty) {
                renderRotationPreviewAction(ctx,s,x+w-322,mid-13,92,26,PulseLocalization.ui("Загрузить","Load"),
                        true,mx,my,a,dt,()->loadRotationPreset(index),"load-slot"+i);
            }
            String save=overwrite ? PulseLocalization.ui("Подтвердить","Confirm")
                    : empty ? PulseLocalization.ui("Сохранить","Save") : PulseLocalization.ui("Заменить","Replace");
            renderRotationPreviewAction(ctx,s,x+w-(empty?130:223),mid-13,115,26,save,empty||overwrite,
                    mx,my,a,dt,()->updateRotationPreset(aura,index,false),"save-slot"+i);
            if (!empty) {
                String action=remove ? PulseLocalization.ui("Точно?","Confirm") : PulseLocalization.ui("Очистить","Clear");
                renderRotationPreviewAction(ctx,s,x+w-101,mid-13,86,26,action,remove,mx,my,a,dt,
                        ()->updateRotationPreset(aura,index,true),"clear-slot"+i);
            }
        }
        MenuFrame.label(ctx,PulseLocalization.ui("Наборы хранятся на этом устройстве. Смена конфига их не затронет.",
                "Presets stay on this device when you switch configs."),x+12,y+h-36,8.8f,muted);
        MenuFrame.label(ctx,neuro ? PulseLocalization.ui("Ctrl + 1 / 2 / 3 загружает ротацию. Название можно изменить по клику.","Ctrl + 1 / 2 / 3 loads a rotation. Click the title to rename it.") : PulseLocalization.ui("Ctrl + 1 / 2 / 3 загружает набор в редакторе. Ctrl + Z отменяет загрузку.",
                "Ctrl + 1 / 2 / 3 loads a preset in the editor. Ctrl + Z undoes the load."),x+12,y+h-17,8.8f,muted);
    }

    private void drawHistoryButton(PulseDrawContext ctx, M3ColorScheme s, float x, float y,
                                   float mx, float my, float a, float dt, boolean forward) {
        boolean enabled = forward ? rotationHistory.canRedo() : rotationHistory.canUndo();
        String label = forward ? PulseLocalization.ui("Повторить · Ctrl Y","Redo · Ctrl Y")
                : PulseLocalization.ui("Отменить · Ctrl Z","Undo · Ctrl Z");
        float hover = updateUiHover("history:"+forward,enabled && mx>=x && mx<x+110 && my>=y && my<y+22,dt);
        ctx.fillRoundedRect(x,y,110,22,5,ColorUtil.scaleAlpha(s.onSurface(),a*(.045f+.06f*hover)));
        ctx.drawCenteredText(label,x+55,y+11,8.4f,ColorUtil.scaleAlpha(s.onSurface(),a*(enabled?1:.4f)),false);
        if (enabled) hitRects.add(new HitRect(x,y,110,22,()->moveHistory(forward),null));
    }

    private void moveHistory(boolean forward) {
        if (activeDrag != null || !rotationHistory.move(forward)) return;
        pendingSlotAction=-1;
        rotationPreviewLockedPoint = -1;
        simulation.restart();
        PulseConfig.getInstance().markDirty();
        playUiClick();
    }

    private void renderPlayback(PulseDrawContext ctx, M3ColorScheme s, float x, float y, float mx, float my,
                                float a, float dt) {
        renderRotationPreviewAction(ctx,s,x,y,82,26,simulation.playing() ? PulseLocalization.ui("Пауза","Pause")
                : PulseLocalization.ui("Играть","Play"),simulation.playing(),mx,my,a,dt,()->simulation.play(!simulation.playing()));
        renderRotationPreviewAction(ctx,s,x+88,y,61,26,PulseLocalization.ui("+1 тик","+1 tick"),false,mx,my,a,dt,simulation::singleStep);
        renderRotationPreviewAction(ctx,s,x+155,y,62,26,simulation.slow()?"0.5×":"1×",simulation.slow(),mx,my,a,dt,simulation::toggleSlow);
        renderRotationPreviewAction(ctx,s,x+223,y,89,26,PulseLocalization.ui("Сначала","Restart"),false,mx,my,a,dt,simulation::restart);
    }

    private void renderTrackingPreview(PulseDrawContext ctx, M3ColorScheme s, KillAuraModule aura,
                                       float x, float y, float w, float h, float mx, float my, float a, float dt,
                                       float viewTop, float viewBottom) {
        var neuro = aura.neuroSettings();
        simulation.previewMace(maceData);
        var matrix = aura.matrixSettings();
        boolean adaptive = rotationWindowTab == 2;
        RotationPreview.Comparison group = rotationWindowTab==COMPARISON_TAB ? simulation.comparison() : null;
        double sensitivity = minecraft.options.sensitivity().get();
        float grid = RotationSmoother.sensitivityStep(sensitivity);
        int steps = simulation.steps(lastFrameNanos);
        for (int i=0;i<steps;i++) {
            if (group!=null) group.advance(neuro,matrix,CustomRotationProfile.get(),sensitivity,aura.getRangeSetting().get());
            else simulation.advance(neuro,matrix,adaptive,grid,aura.getRangeSetting().get());
        }
        float left=392, gap=10, px=x+left+gap, right=w-left-gap;
        int ink=ColorUtil.scaleAlpha(s.onSurface(),a);
        int muted=ColorUtil.scaleAlpha(s.onSurfaceVariant(),a);
        for (int i=0;i<2;i++) {
            float bx=i==0 ? x:px, bw=i==0 ? left:right;
            ctx.fillRoundedRect(bx,y,bw,h,10,ColorUtil.scaleAlpha(s.surfaceContainer(),a*.63f));
            ctx.strokeRoundedRect(bx,y,bw,h,10,.75f,ColorUtil.scaleAlpha(s.outlineVariant(),a*.55f));
        }
        if (group!=null) renderComparisonCards(ctx,s,group,aura,x+12,y,left-24,h,mx,my,a,dt);
        else renderTrackingControls(ctx,s,aura,adaptive,x+12,y,left-24,h,mx,my,a,dt,viewTop,viewBottom);

        float rx=px+10,rw=right-20;
        MenuFrame.label(ctx,PulseLocalization.ui("Движение цели","Target movement"),rx,y+16,10,ink);
        float cell=(rw-16)/SCENES.length;
        for (int i=0;i<SCENES.length;i++) {
            var scene=SCENES[i];
            String label=switch(scene) {
                case STRAFE -> PulseLocalization.ui("Стрейф","Strafe");
                case JUMP -> PulseLocalization.ui("Прыжок","Jump");
                case RUSH -> PulseLocalization.ui("Рывок","Rush");
                case REVERSE -> PulseLocalization.ui("Разворот","Reverse");
                case FREE -> PulseLocalization.ui("Курсор","Cursor");
            };
            renderRotationPreviewAction(ctx,s,rx+(cell+4)*i,y+29,cell,23,label,simulation.scene()==scene,
                    mx,my,a,dt,()->simulation.scene(scene));
        }
        float plotY=y+62,plotH=h-206;
        RotationPreview active = group==null ? simulation : group.trace(selectedTrace);
        RotationPlot.draw(ctx,s,active,group,selectedTrace,showAllTraces,rx,plotY,rw,plotH,a);
        hitRects.add(new HitRect(rx,plotY,rw,plotH,()->{
            activeDrag=(ux,uy)->RotationPlot.drag(simulation,(ux-rx)/rw,(uy-plotY)/plotH);
            activeDrag.onDrag(mx,my);
        },()->simulation.scene(RotationPreview.Scene.STRAFE)));
        MenuFrame.label(ctx,PulseLocalization.ui("Перетащи цель мышью · ПКМ вернёт стрейф",
                "Drag the target · Right-click to restore strafe"),rx,plotY+plotH+12,8.2f,muted);
        RotationPlot.chart(ctx,s,active,rx,plotY+plotH+28,rw,106,a);
        renderPlayback(ctx,s,x,y+h+8,mx,my,a,dt);
        if (group!=null) {
            renderRotationPreviewAction(ctx,s,x+320,y+h+8,139,26,
                    PulseLocalization.ui("Все траектории","All trails"),showAllTraces,mx,my,a,dt,()->showAllTraces=!showAllTraces);
            renderRotationPreviewAction(ctx,s,x+w-147,y+h+8,147,26,
                    PulseLocalization.ui("К ротации","Back to editor"),false,
                    mx,my,a,dt,()->switchRotationTab(aura.getRotationSetting().is("Neuro") ? 2 : 0));
            return;
        }
        boolean comparing = simulation.baseline()!=null;
        var recorded=neuro.training.track(maceData).model();
        var live=neuro.training.active(maceData);
        boolean canCompare=!adaptive || live!=null || recorded!=null;
        if (comparing || canCompare) renderRotationPreviewAction(ctx,s,x+320,y+h+8,111,26,
                comparing?PulseLocalization.ui("Убрать эталон","Clear reference"):PulseLocalization.ui("Сравнить","Compare"),
                comparing,mx,my,a,dt,()->{
                    if (!comparing && adaptive && live==null) simulation.comparePersonal(recorded,PulseLocalization.ui("Моя рука","My style"));
                    else simulation.toggleReference(neuro,matrix,adaptive);
                });
        if (comparing) {
            String score=PulseLocalization.ui("В цели ","On target ")+coverageText(simulation)
                    +PulseLocalization.ui("  ·  Эталон ","  ·  Reference ")+coverageText(simulation.baseline());
            MenuFrame.label(ctx,score,x+442,y+h+21,8.5f,ink);
        } else {
            String hint=canCompare ? PulseLocalization.ui("Сравни два варианта на одной сцене","Compare two variants on one scene")
                    : PulseLocalization.ui("Сравнение с авто появится после записи.","Record your turns to compare them with Auto.");
            MenuFrame.label(ctx,hint,x+(canCompare?442:320),y+h+21,8,muted);
        }
        renderRotationPreviewAction(ctx,s,x+w-134,y+h+8,134,26,
                adaptive?PulseLocalization.ui("Сохранить · Ctrl S","Save · Ctrl S"):PulseLocalization.ui("Сбросить Matrix","Reset Matrix"),
                false,mx,my,a,dt,()->{
                    if (adaptive) { toggleRotationPresets(); return; }
                    matrix.reset();
                    simulation.restart();
                });
    }

    private void renderComparisonCards(PulseDrawContext ctx, M3ColorScheme s, RotationPreview.Comparison group,
                                       KillAuraModule aura, float x, float y, float w, float h,
                                       float mx, float my, float a, float dt) {
        int ink=ColorUtil.scaleAlpha(s.onSurface(),a);
        int muted=ColorUtil.scaleAlpha(s.onSurfaceVariant(),a);
        MenuFrame.label(ctx,PulseLocalization.ui("Три режима на одной цели","Three modes, one target"),x,y+17,10,ink);
        String heading=PulseLocalization.ui("В цели за 3,2 с","On target · 3.2 s");
        MenuFrame.label(ctx,heading,x+w-ctx.measureText(heading,8.7f),y+17,8.7f,muted);
        float cardH=(h-112)/3;
        for (int i=0;i<3;i++) {
            int index=i;
            float top=y+33+i*(cardH+8);
            String detail=PulseLocalization.optionLabel(switch (i) {
                case 0 -> DuelPanel.activeName(aura.neuroSettings().training);
                case 1 -> aura.matrixSettings().focus.get();
                default -> CustomRotationProfile.get().pointPath();
            });
            boolean hover=mx>=x && mx<x+w && my>=top && my<top+cardH;
            float t=updateUiHover("comparison:"+i,hover,dt);
            RotationPlot.card(ctx,s,group.trace(i),i,ROTATION_TYPES[i],detail,selectedTrace==i,t,x,top,w,cardH,a);
            hitRects.add(new HitRect(x,top,w,cardH,()->{
                selectedTrace=index;
                playUiClick();
            },null));
        }
        MenuFrame.label(ctx,PulseLocalization.ui("Нажми на режим, чтобы увидеть его график.",
                "Select a mode to inspect its graph."),x,y+h-46,8.7f,ink);
        MenuFrame.label(ctx,PulseLocalization.ui("Yaw и Pitch показывают средний поворот за тик.",
                "Yaw and pitch show the mean turn per tick."),x,y+h-29,8.2f,muted);
        MenuFrame.label(ctx,PulseLocalization.ui("Симуляция удара раз в 12 тиков. Процент учитывает только цель в радиусе.",
                "Simulated swings every 12 ticks. Coverage excludes time out of reach."),x,y+h-13,8.2f,muted);
    }

    private void renderTrackingControls(PulseDrawContext ctx, M3ColorScheme s, KillAuraModule aura, boolean adaptive,
                                        float lx, float y, float inner, float h, float mx, float my, float a, float dt,
                                        float viewTop, float viewBottom) {
        var matrix=aura.matrixSettings();
        int ink=ColorUtil.scaleAlpha(s.onSurface(),a);
        int muted=ColorUtil.scaleAlpha(s.onSurfaceVariant(),a);
        if (adaptive) {
            var data=aura.neuroSettings().training;
            var lib=data.library;
            int accent=ColorUtil.scaleAlpha(s.primary(),a);
            float half=(inner-8)/2;
            MenuFrame.label(ctx,PulseLocalization.ui("Активная ротация","Active rotation"),lx,y+21,10,muted);
            MenuFrame.label(ctx,ctx.truncateText(DuelPanel.activeName(data),inner,16,true),lx,y+47,16,ink);
            boolean auto=data.active(false)==null && data.active(true)==null;
            if (!data.busy() && !data.teaching()) {
                renderRotationPreviewAction(ctx,s,lx,y+69,half,28,PulseLocalization.ui("Авто","Auto"),auto,mx,my,a,dt,()->{
                    lib.select(NeuroLibrary.AUTO);
                    simulation.clearReference();
                });
                renderRotationPreviewAction(ctx,s,lx+half+8,y+69,half,28,PulseLocalization.ui("Моя рука","My style"),
                        !auto && lib.selected()==NeuroLibrary.CURRENT,mx,my,a,dt,()->{
                            if (data.hasModel()) { data.useCurrent(); simulation.clearReference(); }
                            else switchRotationTab(TRAINING_TAB);
                        });
            } else {
                MenuFrame.label(ctx,data.teaching()?DuelPanel.status(data):PulseLocalization.ui("Обработка ротации…","Processing rotation…"),lx,y+83,10,accent);
            }
            MenuFrame.label(ctx,PulseLocalization.ui("Авто учитывает скорость и направление движения цели.",
                    "Auto adapts to the target’s speed and direction."),lx,y+120,9,muted);
            MenuFrame.label(ctx,PulseLocalization.ui("Для личной ротации запиши свои движения в бою.",
                    "Record your own turns in combat to learn your style."),lx,y+138,9,muted);
            ctx.fillPill(lx,y+161,inner,1,ColorUtil.scaleAlpha(muted,.2f));
            MenuFrame.label(ctx,PulseLocalization.ui("Предпросмотр по оружию","Weapon preview"),lx,y+183,10,ink);
            for (int i=0;i<2;i++) {
                boolean heavy=i==1;
                var model=data.active(heavy);
                String title=heavy?PulseLocalization.ui("Булава","Mace"):PulseLocalization.ui("Обычное","Standard");
                String detail=model==null ? "" : " · "+DuelPanel.time(model.size());
                renderRotationPreviewAction(ctx,s,lx+i*(half+8),y+200,half,31,title+detail,
                        maceData==heavy,mx,my,a,dt,()->{ maceData=heavy; simulation.previewMace(heavy); });
            }
            MenuFrame.label(ctx,PulseLocalization.ui("В игре оружие определяется автоматически.",
                    "In game, the held weapon is detected automatically."),lx,y+252,9,muted);
            MenuFrame.label(ctx,PulseLocalization.ui("Если записи нет, включается авто.",
                    "Auto takes over when no recording is available."),lx,y+270,9,muted);
            ctx.fillPill(lx,y+292,inner,1,ColorUtil.scaleAlpha(muted,.2f));
            renderRotationPreviewAction(ctx,s,lx,y+310,inner,30,data.teaching()
                    ?PulseLocalization.ui("К записи","Recording"):PulseLocalization.ui("Подстроить под руку","Learn my style"),
                    true,mx,my,a,dt,()->switchRotationTab(TRAINING_TAB));
            renderRotationPreviewAction(ctx,s,lx,y+349,inner,30,PulseLocalization.ui("Мои ротации · Ctrl S","My rotations · Ctrl S"),
                    false,mx,my,a,dt,this::toggleRotationPresets);
            boolean error=lib.failed() || data.track(false).failed() || data.track(true).failed();
            String note=error?PulseLocalization.ui("Ошибка файла. Проверь папку workuta-duels.","File error. Check the workuta-duels folder.")
                    :PulseLocalization.ui("Три локальных слота. Записи не попадают в общий конфиг.",
                            "Three local slots. Recordings stay out of shared configs.");
            MenuFrame.label(ctx,note,lx,y+h-17,8.5f,error?ColorUtil.scaleAlpha(s.error(),a):muted);
            return;
        }
        MenuFrame.label(ctx,PulseLocalization.ui("Прямой поворот Matrix","Matrix direct turn"),lx,y+16,10,ink);
        MenuFrame.label(ctx,PulseLocalization.ui("Скорости заданы в градусах за игровой тик.",
                "Speeds are in degrees per game tick."),lx,y+38,9,muted);
        MenuFrame.label(ctx,PulseLocalization.ui("Область наведения","Focus region"),lx,y+68,9.5f,ink);
        renderRotationChoices(ctx,s,matrix.focus,lx,y+80,inner,mx,my,a,dt);
        for (int i=0;i<matrix.controls.size();i++) {
            var setting=matrix.controls.get(i);
            renderTrackingSlider(ctx,s,setting,setting.getInt(),lx,y+118+i*58,inner,mx,my,a,dt,viewTop,viewBottom,
                    next->setting.setValue((double)next));
        }
        ctx.fillPill(lx,y+353,inner,1,ColorUtil.scaleAlpha(s.outlineVariant(),.6f*a));
        MenuFrame.label(ctx,PulseLocalization.ui("Торможение смягчает конец поворота.",
                "Braking slows the end of a turn."),lx,y+376,9,muted);
        MenuFrame.label(ctx,PulseLocalization.ui("Покачивание действует между ударами.",
                "Sway is applied between swings."),lx,y+395,9,muted);
    }

    private static String coverageText(RotationPreview trace) {
        int value=trace.coverage();
        return value < 0 ? "—" : value+"%";
    }

    private void renderRotationChoices(PulseDrawContext ctx, M3ColorScheme s, ModeSetting setting,
                                       float x, float y, float w, float mx, float my, float a, float dt) {
        var modes=setting.getModes();
        float cw=(w+4)/modes.size()-4;
        for (int i=0;i<modes.size();i++) {
            String option=modes.get(i);
            renderRotationPreviewAction(ctx,s,x+(cw+4)*i,y,cw,23,PulseLocalization.optionLabel(option),
                    setting.is(option),mx,my,a,dt,()->{
                        if (!setting.is(option)) {
                            setting.setValue(option);
                            simulation.restart();
                        }
                    });
        }
    }

    private void renderTrackingSlider(PulseDrawContext ctx,M3ColorScheme s,NumberSetting setting,int value,
                                      float x,float y,float w,float mx,float my,float a,float dt,
                                      float viewTop,float viewBottom,Consumer<Float> action) {
        float min=(float)setting.getMin(), span=(float)(setting.getMax()-setting.getMin());
        String label=PulseLocalization.settingLabel(setting.getName());
        renderExpressiveSlider(ctx,s,setting,label,value+setting.getSuffix(),(value-min)/span,
                x,y,w,mx,my,a,dt,viewTop,viewBottom,draggingSliderKey==setting,
                amount->action.accept(min+amount*span),()->draggingSliderKey=setting,false);
    }

    private void renderRotationWindowTab(
            PulseDrawContext ctx, M3ColorScheme s, float x, float y, float w, float h,
            String label, int tab, float mx, float my, float alpha, float dt
    ) {
        boolean active = rotationWindowTab == tab;
        boolean hover = mx >= x && mx <= x + w && my >= y && my <= y + h;
        float hoverT = updateUiHover("rotation-window-tab:" + tab, hover, dt);
        int fill = active ? s.primary() : s.surfaceContainerHigh();
        ctx.fillRoundedRect(x, y, w, h, 6.0f,
                ColorUtil.scaleAlpha(fill, alpha * (active ? 0.24f + 0.06f * hoverT : 0.28f + 0.10f * hoverT)));
        ctx.strokeRoundedRect(x, y, w, h, 6.0f, 0.7f,
                ColorUtil.scaleAlpha(active ? s.primary() : s.outlineVariant(), alpha * (active ? 0.58f : 0.34f + 0.2f * hoverT)));
        ctx.drawCenteredText(ctx.truncateText(label, w - 10.0f, 8.6f, false), x + w * 0.5f, y + h * 0.5f, 8.6f,
                ColorUtil.scaleAlpha(active ? s.primary() : s.onSurfaceVariant(), alpha), active);
        hitRects.add(new HitRect(x, y, w, h, () -> {
            switchRotationTab(tab);
            playUiClick();
        }, null));
    }

    private void switchRotationTab(int tab) {
        if (rotationWindowTab == tab) return;
        if (tab==TRAINING_TAB) beforeTraining=rotationWindowTab==PRESETS_TAB ? tabBeforePresets : rotationWindowTab;
        if (tab==PRESETS_TAB) tabBeforePresets=rotationWindowTab==TRAINING_TAB ? beforeTraining : rotationWindowTab;
        confirmClear=0;
        if (tab==COMPARISON_TAB && rotationWindowTab!=PRESETS_TAB) {
            selectedTrace=rotationWindowTab==2 ? 0 : rotationWindowTab==3 ? 1 : 2;
        }
        pendingSlotAction=-1;
        rotationWindowTab = tab;
        simulation.restart();
        targetScroll = 0;
        scrollAnim.snapTo(0);
        tabEnterAnim.snapTo(.45f);
        tabEnterAnim.setTarget(1);
    }

    private void renderCustomSettingsTab(
            PulseDrawContext ctx, M3ColorScheme s, CustomRotationProfile profile,
            float x, float y, float w, float h, float mx, float my,
            float alpha, float dt, float viewTop, float viewBottom
    ) {
        int ink = ColorUtil.scaleAlpha(s.onSurface(), alpha);
        int muted = ColorUtil.scaleAlpha(s.onSurfaceVariant(), alpha);
        ctx.fillRoundedRect(x, y, w, h, 10.0f, ColorUtil.scaleAlpha(s.surfaceContainer(), alpha * 0.56f));
        ctx.strokeRoundedRect(x, y, w, h, 10.0f, 0.7f, ColorUtil.scaleAlpha(s.outlineVariant(), alpha * 0.55f));
        float pad = 12.0f;
        float innerX = x + pad;
        float innerW = w - pad * 2.0f;
        float cy = y + 12.0f;

        MenuFrame.label(ctx, PulseLocalization.ui("Форма ускорения", "Easing"),
                innerX, cy + 4.0f, 9.6f, ink);
        cy += 13.0f;

        int cols = 5;
        float gap = 5.0f;
        float chipW = (innerW - gap * (cols - 1)) / cols;
        float chipH = 22.0f;
        List<String> easings = CustomRotationProfile.EASINGS;
        for (int i = 0; i < easings.size(); i++) {
            String mode = easings.get(i);
            boolean selected = mode.equals(profile.easing());
            float cx = innerX + (i % cols) * (chipW + gap);
            float chipY = cy + (i / cols) * (chipH + 4.0f);
            boolean over = mx >= cx && mx <= cx + chipW && my >= chipY && my <= chipY + chipH;
            float hoverT = updateUiHover("rotation-easing:" + mode, over, dt);
            int fill = selected ? s.primary() : s.surfaceContainerHigh();
            ctx.fillRoundedRect(cx, chipY, chipW, chipH, 5.0f,
                    ColorUtil.scaleAlpha(fill, alpha * (selected ? 0.24f + 0.08f * hoverT : 0.28f + 0.10f * hoverT)));
            ctx.strokeRoundedRect(cx, chipY, chipW, chipH, 5.0f, 0.65f,
                    ColorUtil.scaleAlpha(selected ? s.primary() : s.outlineVariant(), alpha * (selected ? 0.56f : 0.34f + 0.2f * hoverT)));
            ctx.drawCenteredText(ctx.truncateText(mode, chipW - 5.0f, 8.2f, false),
                    cx + chipW * 0.5f, chipY + chipH * 0.5f, 8.2f,
                    ColorUtil.scaleAlpha(selected ? s.primary() : s.onSurfaceVariant(), alpha), selected);
            hitRects.add(new HitRect(cx, chipY, chipW, chipH, () -> {
                profile.setEasing(mode);
                PulseConfig.getInstance().markDirty();
                simulation.play(true);
                playUiClick();
            }, null));
        }
        cy += 2 * (chipH + 4.0f) + 4.0f;

        float togGap = 8.0f;
        float togW = (innerW - togGap * 2.0f) / 3.0f;
        float togH = 32.0f;
        renderCustomProfileToggle(ctx, s, "noStop", PulseLocalization.ui("Не останавливать", "No Stop"),
                profile.noStop(), innerX, cy, togW, togH, mx, my, alpha, dt, profile::setNoStop);
        renderCustomProfileToggle(ctx, s, "overshoot", PulseLocalization.ui("Перелёт", "Overshoot"),
                profile.overshoot(), innerX + togW + togGap, cy, togW, togH, mx, my, alpha, dt, profile::setOvershoot);
        renderCustomProfileToggle(ctx, s, "wholeHitbox", PulseLocalization.ui("Весь хитбокс", "Whole Hitbox"),
                profile.wholeHitbox(), innerX + (togW + togGap) * 2.0f, cy, togW, togH, mx, my, alpha, dt, enabled -> {
                    profile.setWholeHitbox(enabled);
                    rotationPreviewLockedPoint = -1;
                });
        cy += togH + 8.0f;

        MenuFrame.label(ctx,PulseLocalization.ui("Порядок точек","Point order"),innerX,cy+10,9,ink);
        float choiceW=(innerW-118)/4;
        for (int i=0;i<CustomRotationProfile.POINT_PATHS.size();i++) {
            String path = CustomRotationProfile.POINT_PATHS.get(i);
            renderRotationPreviewAction(ctx,s,innerX+106+i*(choiceW+4),cy,choiceW,21,
                    PulseLocalization.optionLabel(path),path.equals(profile.pointPath()),mx,my,alpha,dt,()->{
                        profile.setPointPath(path);
                        rotationPreviewLockedPoint=-1;
                        simulation.restart();
                        PulseConfig.getInstance().markDirty();
                    });
        }
        cy+=31;
        float colGap = 20.0f;
        float colW = (innerW - colGap) * 0.5f;
        float rightX = innerX + colW + colGap;
        float rowH = 36.0f;
        float lx = innerX;
        float rx = rightX;
        renderCustomProfileSlider(ctx, s, "yawAccel", PulseLocalization.ui("Горизонтальное ускорение", "Yaw acceleration"),
                profile.yawAccel(), 0.0f, 1.0f, "%.2f", lx, cy, colW, mx, my, alpha, dt, viewTop, viewBottom,
                profile::setYawAccel);
        cy += rowH;
        renderCustomProfileSlider(ctx, s, "pitchAccel", PulseLocalization.ui("Вертикальное ускорение", "Pitch acceleration"),
                profile.pitchAccel(), 0.0f, 1.0f, "%.2f", lx, cy, colW, mx, my, alpha, dt, viewTop, viewBottom,
                profile::setPitchAccel);
        cy += rowH;
        renderCustomProfileSlider(ctx, s, "interpSpeed", PulseLocalization.ui("Скорость интерполяции", "Interp Speed"),
                profile.interpSpeed(), 0.2f, 2.0f, "%.2f", lx, cy, colW, mx, my, alpha, dt, viewTop, viewBottom,
                profile::setInterpSpeed);
        cy += rowH;
        renderCustomProfileSlider(ctx, s, "smoothness", PulseLocalization.ui("Сглаживание", "Smoothing"),
                profile.smoothness(), 0.0f, 0.9f, "%.2f", lx, cy, colW, mx, my, alpha, dt, viewTop, viewBottom,
                profile::setSmoothness);
        cy += rowH;
        renderCustomProfileSlider(ctx, s, "pointHold", PulseLocalization.ui("Время на точке", "Point hold"),
                profile.pointHoldValue(), 1.0f, 20.0f, "%.0f t", lx, cy, colW, mx, my, alpha, dt, viewTop, viewBottom,
                profile::setPointHold);

        float ry = cy - rowH * 4.0f;
        renderCustomProfileSlider(ctx, s, "minSpeed", PulseLocalization.ui("Мин. скорость", "Min speed"),
                profile.minSpeed(), 2.0f, 40.0f, "%.0f\u00b0", rx, ry, colW, mx, my, alpha, dt, viewTop, viewBottom,
                profile::setMinSpeed);
        ry += rowH;
        renderCustomProfileSlider(ctx, s, "maxSpeed", PulseLocalization.ui("Макс. скорость", "Max speed"),
                profile.maxSpeed(), 20.0f, 180.0f, "%.0f\u00b0", rx, ry, colW, mx, my, alpha, dt, viewTop, viewBottom,
                profile::setMaxSpeed);
        ry += rowH;
        renderCustomProfileSlider(ctx, s, "overshootAmount", PulseLocalization.ui("Сила перелёта", "Overshoot Amount"),
                profile.overshootAmount(), 0.0f, 1.0f, "%.2f", rx, ry, colW, mx, my, alpha, dt, viewTop, viewBottom,
                profile::setOvershootAmount);
        ry += rowH;
        renderCustomProfileSlider(ctx, s, "noStopStrength", PulseLocalization.ui("Движение у цели", "Continuous motion"),
                profile.noStopStrength(), 0.0f, 1.0f, "%.2f", rx, ry, colW, mx, my, alpha, dt, viewTop, viewBottom,
                profile::setNoStopStrength);
        ry += rowH + 4.0f;
        MenuFrame.label(ctx,PulseLocalization.ui("Плавный переход между точками включается в режиме «Скольжение».",
                "Select Glide to move smoothly between points."),rx,ry+13,8,muted);

        float sectionY=y+h-95;
        ctx.fillPill(innerX,sectionY,innerW,.8f,ColorUtil.scaleAlpha(s.outlineVariant(),alpha*.45f));
        MenuFrame.label(ctx,PulseLocalization.ui("Шаблоны кривых","Curve templates"),innerX,sectionY+15,9.6f,ink);
        MenuFrame.label(ctx,PulseLocalization.ui("Меняются только кривые. Зоны и скорости сохраняются.",
                "Only the curves change. Zones and speed limits stay the same."),innerX+129,sectionY+15,8,muted);
        float tileW=(innerW-18)/4, tileY=sectionY+30;
        for (int i=0;i<TEMPLATES.length;i++) {
            var template=TEMPLATES[i];
            String label=switch(template) {
                case BALANCED -> PulseLocalization.ui("Баланс","Balanced");
                case QUICK -> PulseLocalization.ui("Рывок","Quick turn");
                case STEADY -> PulseLocalization.ui("Без шума","No noise");
                case VERTICAL -> PulseLocalization.ui("Вертикаль","Vertical");
            };
            float tileX=innerX+i*(tileW+6);
            boolean selected=profile.matches(template);
            float hover=updateUiHover("rotation-template:"+i,mx>=tileX && mx<=tileX+tileW && my>=tileY && my<=tileY+48,dt);
            ctx.fillRoundedRect(tileX,tileY,tileW,48,7,ColorUtil.scaleAlpha(selected?s.primary():s.onSurface(),
                    alpha*((selected?.19f:.044f)+hover*.07f)));
            ctx.strokeRoundedRect(tileX,tileY,tileW,48,7,.8f,ColorUtil.scaleAlpha(selected?s.primary():s.outlineVariant(),
                    alpha*((selected?.64f:.22f)+hover*.2f)));
            MenuFrame.label(ctx,label,tileX+11,tileY+24,9.5f,selected?ColorUtil.scaleAlpha(s.primary(),alpha):ink);
            ctx.beginMeshBatch();
            for (int curve=0;curve<2;curve++) {
                int line=ColorUtil.scaleAlpha(curve==0?s.primary():s.tertiary(),alpha*(curve==0?.94f:.7f));
                float startX=tileX+tileW-82;
                float prevY=tileY+38-template.sample(curve,0)*28;
                for (int j=1;j<=14;j++) {
                    float nextY=tileY+38-template.sample(curve,j/14f)*28;
                    ctx.drawLine(startX+(j-1)*5,prevY,startX+j*5,nextY,1.05f,line);
                    prevY=nextY;
                }
            }
            ctx.endMeshBatch();
            hitRects.add(new HitRect(tileX,tileY,tileW,48,()->{
                profile.applyTemplate(template);
                PulseConfig.getInstance().markDirty();
                simulation.restart();
                playUiClick();
            },null));
        }
    }

    private void renderCustomProfileToggle(
            PulseDrawContext ctx, M3ColorScheme s, String key, String label, boolean value,
            float x, float y, float w, float h, float mx, float my, float alpha, float dt,
            Consumer<Boolean> onChange
    ) {
        boolean hover = mx >= x && mx <= x + w && my >= y && my <= y + h;
        float hoverT = updateUiHover("rotation-toggle:" + key, hover, dt);
        int fill = ColorUtil.lerp(s.surfaceContainerHigh(), s.primary(), value ? 0.22f : 0.0f);
        ctx.fillRoundedRect(x, y, w, h, 8.0f, ColorUtil.scaleAlpha(fill, alpha * (0.34f + 0.10f * hoverT)));
        ctx.strokeRoundedRect(x, y, w, h, 8.0f, 0.7f,
                ColorUtil.scaleAlpha(value ? s.primary() : s.outlineVariant(), alpha * (value ? 0.55f : 0.32f + 0.18f * hoverT)));
        MenuFrame.label(ctx, ctx.truncateText(label, w - 44.0f, 8.8f, false),
                x + 10.0f, y + h * 0.5f, 8.8f,
                ColorUtil.scaleAlpha(value ? s.onSurface() : s.onSurfaceVariant(), alpha));
        SpringAnimation anim = booleanAnims.computeIfAbsent("rotation-toggle:" + key,
                _ -> new SpringAnimation(value ? 1.0f : 0.0f, SpringAnimation.SPATIAL_FAST));
        anim.setTarget(value ? 1.0f : 0.0f);
        float t = Mth.clamp(anim.update(dt), 0.0f, 1.0f);
        renderM3Switch(key, dt, ctx, s, x + w - 35.0f, y + (h - 14.0f) * 0.5f, 25.0f, 14.0f, t, mx, my, alpha);
        hitRects.add(new HitRect(x, y, w, h, () -> {
            onChange.accept(!value);
            PulseConfig.getInstance().markDirty();
            simulation.play(true);
            playUiClick();
        }, null));
    }

    private void renderCustomProfileSlider(
            PulseDrawContext ctx, M3ColorScheme s, String key, String label,
            float value, float min, float max, String format,
            float x, float y, float w, float mx, float my, float alpha, float dt,
            float viewTop, float viewBottom, Consumer<Float> setter
    ) {
        String sliderKey = "customRotation:" + key;
        float normalized = Mth.clamp((value - min) / Math.max(1.0e-5f, max - min), 0.0f, 1.0f);
        boolean dragging = sliderKey.equals(draggingSliderKey);
        renderExpressiveSlider(ctx, s, sliderKey, label, String.format(Locale.ROOT, format, value), normalized,
                x, y, w, mx, my, alpha, dt, viewTop, viewBottom, dragging,
                t -> {
                    setter.accept(min + t * (max - min));
                    PulseConfig.getInstance().markDirty();
                    simulation.play(true);
                },
                () -> draggingSliderKey = sliderKey,
                false);
    }

    private void renderRotationPreviewAction(
            PulseDrawContext ctx, M3ColorScheme s, float x, float y, float w, float h,
            String label, boolean active, float mx, float my, float alpha, float dt, Runnable action
    ) {
        renderRotationPreviewAction(ctx,s,x,y,w,h,label,active,mx,my,alpha,dt,action,label);
    }

    private void renderRotationPreviewAction(
            PulseDrawContext ctx, M3ColorScheme s, float x, float y, float w, float h,
            String label, boolean active, float mx, float my, float alpha, float dt, Runnable action, String key
    ) {
        boolean hover = mx >= x && mx <= x + w && my >= y && my <= y + h;
        float t = updateUiHover("rotation-preview-action:" + key, hover, dt);
        int fill = active ? s.primary() : s.surfaceContainerHigh();
        ctx.fillRoundedRect(x, y, w, h, 7.0f, ColorUtil.scaleAlpha(fill, alpha * (active ? 0.26f + 0.08f * t : 0.32f + 0.10f * t)));
        ctx.strokeRoundedRect(x, y, w, h, 7.0f, 0.7f,
                ColorUtil.scaleAlpha(active ? s.primary() : s.outlineVariant(), alpha * (active ? 0.56f : 0.34f + 0.2f * t)));
        ctx.drawCenteredText(ctx.truncateText(label, w - 8.0f, 8.8f, false), x + w * 0.5f, y + h * 0.5f, 8.8f,
                ColorUtil.scaleAlpha(active ? s.primary() : s.onSurface(), alpha), false);
        hitRects.add(new HitRect(x, y, w, h, () -> {
            action.run();
            playUiClick();
        }, null));
    }

    private void renderCustomRotationGraph(
            PulseDrawContext ctx, M3ColorScheme s, CustomRotationProfile profile, int curveIndex, float input,
            float x, float y, float w, float h, float mx, float my, float alpha, float dt
    ) {
        boolean hover = mx >= x && mx <= x + w && my >= y && my <= y + h;
        float padL = 10.0f;
        float padR = 10.0f;
        float padT = 28.0f;
        float padB = 12.0f;
        float plotX = x + padL;
        float plotY = y + padT;
        float plotW = Math.max(10.0f, w - padL - padR);
        float plotH = Math.max(10.0f, h - padT - padB);
        ctx.fillRoundedRect(x, y, w, h, 10.0f,
                ColorUtil.scaleAlpha(s.surfaceContainerLow(), alpha * (hover ? 0.86f : 0.72f)));
        ctx.strokeRoundedRect(x, y, w, h, 10.0f, 0.7f,
                ColorUtil.scaleAlpha(hover ? s.primary() : s.outlineVariant(), alpha * (hover ? 0.45f : 0.24f)));
        int lineColor = switch (curveIndex) {
            case CustomRotationProfile.YAW_CURVE -> s.primary();
            case CustomRotationProfile.PITCH_CURVE -> s.tertiary();
            case CustomRotationProfile.SPEED_CURVE -> s.secondary();
            default -> ColorUtil.lerp(s.onSurfaceVariant(), s.tertiary(), 0.45f);
        };
        String title = switch (curveIndex) {
            case CustomRotationProfile.YAW_CURVE -> PulseLocalization.ui("Усиление Yaw", "Yaw Gain");
            case CustomRotationProfile.PITCH_CURVE -> PulseLocalization.ui("Усиление Pitch", "Pitch Gain");
            case CustomRotationProfile.SPEED_CURVE -> PulseLocalization.ui("Скорость", "Speed");
            default -> PulseLocalization.ui("Шум", "Noise");
        };
        MenuFrame.label(ctx, ctx.truncateText(title, w - 20.0f, 9.0f, true), x + 10.0f, y + 14.0f, 9.0f,
                ColorUtil.scaleAlpha(s.onSurface(), alpha));
        int gridColor = ColorUtil.scaleAlpha(s.outlineVariant(), alpha * 0.28f);
        for (int i = 1; i <= 2; i++) {
            float gy = plotY + plotH * i / 2.0f;
            ctx.drawLine(plotX, gy, plotX + plotW, gy, 0.6f, gridColor);
            float gx = plotX + plotW * i / 2.0f;
            ctx.drawLine(gx, plotY, gx, plotY + plotH, 0.6f, gridColor);
        }
        ctx.strokeRoundedRect(plotX, plotY, plotW, plotH, 3.0f, 0.55f,
                ColorUtil.scaleAlpha(s.outlineVariant(), alpha * 0.22f));

        float cursor = hover ? Mth.clamp((mx-plotX)/plotW,0,1) : input;
        float valueAtCursor = profile.evaluate(curveIndex,cursor);
        String level = Math.round(valueAtCursor*100)+"%";
        MenuFrame.label(ctx,level,x+w-10-ctx.measureText(level,9),y+14,9,ColorUtil.scaleAlpha(lineColor,alpha));
        float markX=plotX+cursor*plotW,markY=plotY+(1-valueAtCursor)*plotH;
        ctx.fillPill(markX-.5f,plotY,1,plotH,ColorUtil.scaleAlpha(lineColor,alpha*.27f));
        ctx.fillCircle(markX,markY,6,ColorUtil.scaleAlpha(lineColor,alpha*.25f));
        ctx.fillCircle(markX,markY,2.7f,ColorUtil.scaleAlpha(lineColor,alpha));
        int samples = 36;
        float prevX = plotX;
        float prevY = plotY + (1.0f - profile.evaluate(curveIndex, 0.0f)) * plotH;
        for (int i = 1; i <= samples; i++) {
            float t = i / (float) samples;
            float px = plotX + t * plotW;
            float py = plotY + (1.0f - profile.evaluate(curveIndex, t)) * plotH;
            ctx.drawLine(prevX, prevY, px, py, 1.8f, ColorUtil.scaleAlpha(lineColor, alpha));
            prevX = px;
            prevY = py;
        }
        for (int i = 0; i < CustomRotationProfile.CURVE_POINTS; i++) {
            float px = plotX + plotW * i / (float) (CustomRotationProfile.CURVE_POINTS - 1);
            float py = plotY + (1.0f - profile.point(curveIndex, i)) * plotH;
            boolean pointHover = hover && Math.abs(mx - px) < 8.0f && Math.abs(my - py) < 8.0f;
            float radius = pointHover ? 5.0f : 3.6f;
            if (pointHover) {
                ctx.fillCircle(px, py, radius + 3.5f, ColorUtil.scaleAlpha(lineColor, alpha * 0.22f));
            }
            ctx.fillCircle(px, py, radius, ColorUtil.scaleAlpha(s.surface(), alpha));
            ctx.strokeCircle(px, py, radius, 1.4f, ColorUtil.scaleAlpha(lineColor, alpha));
            ctx.fillCircle(px, py, Math.max(1.2f, radius - 2.0f), ColorUtil.scaleAlpha(lineColor, alpha));
        }
        hitRects.add(new HitRect(plotX-6,plotY-6,plotW+12,plotH+12, () -> {
            int idx = Mth.clamp(Math.round((mx - plotX) / Math.max(1.0f, plotW)
                    * (CustomRotationProfile.CURVE_POINTS - 1)), 0, CustomRotationProfile.CURVE_POINTS - 1);
            activeDrag = (lx, ly) -> {
                float value = 1.0f - (ly - plotY) / Math.max(1.0f, plotH);
                profile.setPoint(curveIndex, idx, value);
                PulseConfig.getInstance().markDirty();
                simulation.play(true);
            };
            activeDrag.onDrag(mx, my);
            playUiClick();
        }, () -> {
            profile.resetCurve(curveIndex);
            PulseConfig.getInstance().markDirty();
            playUiClick();
        }));
    }

    private static float[] projectRotationPreview(
            Vec3 point, Vec3 center, float orbit, float cx, float cy, float scale
    ) {
        double dx = point.x - center.x;
        double dy = point.y - center.y;
        double dz = point.z - center.z;
        double cos = Math.cos(orbit);
        double sin = Math.sin(orbit);
        double rx = dx * cos - dz * sin;
        double rz = dx * sin + dz * cos;
        float px = cx + (float) (rx * scale * 1.90 + rz * scale * 0.50);
        float py = cy - (float) (dy * scale * 1.55) - (float) (rz * scale * 0.42);
        return new float[]{px, py};
    }

    private float renderProfileSettings(
            PulseDrawContext ctx, M3ColorScheme scheme,
            float x, float y, float w, float mx, float my, float alpha, float dt,
            float viewTop, float viewBottom
    ) {
        M3ThemeManager theme = M3ThemeManager.getInstance();
        float curY = y + 4.0f;
        boolean inView = my >= viewTop && my <= viewBottom;

        ctx.drawBoldText(PulseLocalization.ui("Вид меню","Menu layout"),x,curY,11,ColorUtil.scaleAlpha(scheme.onSurface(),alpha));
        curY+=17;
        float layoutWidth=(w-12)/3;
        for(var opt:M3ThemeManager.ClickLayout.values()) {
            String title=opt==M3ThemeManager.ClickLayout.FROST?"Frost":opt==M3ThemeManager.ClickLayout.CLASSIC ? PulseLocalization.ui("Классика","Classic")
                    : PulseLocalization.ui("Панели","Panels");
            choiceButton(ctx,scheme,title,theme.clickLayout()==opt,x+opt.ordinal()*(layoutWidth+6),curY,
                    layoutWidth,26,mx,my,alpha,dt,()->{
                        theme.setClickLayout(opt);
                        PulseConfig.getInstance().markDirty();
                    });
        }
        curY+=38;
        int percent=theme.getClickGuiScale();
        renderExpressiveSlider(ctx,scheme,SCALE_SLIDER,PulseLocalization.ui("Масштаб ClickGUI","ClickGUI Scale"),
                percent+"%",(percent-50)/100f,x+5,curY,w-10,mx,my,alpha,dt,
                viewTop,viewBottom,SCALE_SLIDER.equals(draggingSliderKey),
                value->theme.setClickGuiScale(50+Math.round(value*100)),
                ()->draggingSliderKey=SCALE_SLIDER,false);
        curY+=44;
        for(int i=0;i<4;i++) {
            int index=i;
            String id="winter:"+index;
            String label=switch(i) {
                case 0->PulseLocalization.ui("Темп анимаций","Animation speed");
                case 1->PulseLocalization.ui("Размытие фона","Background blur");
                case 2->PulseLocalization.ui("Сглаживание краёв","Edge softness");
                default->PulseLocalization.ui("Снег на интерфейсе","Interface snow");
            };
            int current=switch(i) {
                case 0->theme.motion();
                case 1->theme.isBlurEnabled()?theme.getBlurStrength():0;
                case 2->theme.edgeSoftness();
                default->theme.snow();
            };
            int min=i==0?50:0, max=switch(i){case 0->175;case 1->6;case 2->7;default->100;};
            renderExpressiveSlider(ctx,scheme,id,label,current+((i==0 || i==3)?"%":""),
                    (current-min)/(float)(max-min),x+5,curY,w-10,mx,my,alpha,dt,viewTop,viewBottom,
                    id.equals(draggingSliderKey),v->{
                        int value=min+Math.round(v*(max-min));
                        switch(index) {
                            case 0->theme.setMotion(value);
                            case 1->{theme.setBlurEnabled(value>0);if(value>0)theme.setBlurStrength(value);}
                            case 2->theme.setEdgeSoftness(value);
                            default->theme.setSnow(value);
                        }
                        PulseConfig.getInstance().markDirty();
                    },()->draggingSliderKey=id,false);
            curY+=42;
        }
        // 1. Brightness Mode
        ctx.drawBoldText(PulseLocalization.ui("Тема и стиль", "Theme & Appearance"), x, curY, 11.0f, ColorUtil.scaleAlpha(scheme.onSurface(), alpha));
        curY += 18.0f;
        {
            float segH = 28.0f;
            float halfW = (w - 4.0f) * 0.5f;
            final float segY = curY;
            for (int i = 0; i < 2; i++) {
                boolean isDarkOpt = (i == 0);
                boolean active = theme.isDarkMode() == isDarkOpt;
                float sx = x + i * (halfW + 4.0f);
                boolean hovered = inView && mx >= sx && mx <= sx + halfW && my >= segY && my <= segY + segH;
                float hovT = updateUiHover("theme:mode:" + i, hovered, dt);
                float actT = updateUiActive("theme:modeact:" + i, active, dt);
                float rL = Mth.lerp(actT, (i == 0) ? 14.0f : 5.0f, 14.0f);
                float rR = Mth.lerp(actT, (i == 1) ? 14.0f : 5.0f, 14.0f);
                int inBg = ColorUtil.stateLayer(scheme.surfaceContainerHigh(), scheme.onSurface(), 0.08f * hovT);
                int bg = ColorUtil.lerp(inBg, scheme.primaryContainer(), actT);
                int fg = ColorUtil.lerp(scheme.onSurfaceVariant(), scheme.onPrimaryContainer(), actT);
                ctx.fillRoundedRect(sx, segY, halfW, segH, rL, rR, rR, rL, ColorUtil.scaleAlpha(bg, alpha));
                ctx.drawIcon(isDarkOpt ? PulseIcon.MOON : PulseIcon.SUN, sx + halfW * 0.5f - 20.0f, segY + segH * 0.5f,
                        11.0f, ColorUtil.scaleAlpha(fg, alpha));
                ctx.drawCenteredText(isDarkOpt ? PulseLocalization.ui("Тёмная", "Dark") : PulseLocalization.ui("Светлая", "Light"),
                        sx + halfW * 0.5f + 6.0f, segY + segH * 0.5f, 9.8f, ColorUtil.scaleAlpha(fg, alpha), active);
                hitRects.add(new HitRect(sx, segY, halfW, segH, () -> {
                    theme.setDarkMode(isDarkOpt);
                    PulseConfig.getInstance().markDirty();
                    playUiClick();
                    addRipple(mx, my, sx, segY, halfW, segH, rL, rR, scheme.primary(), true);
                }, null));
            }
            curY += segH + 8.0f;

        }
        float styleWidth = (w - 8) / 3;
        float styleY = curY;
        for (M3ThemeManager.Style style : M3ThemeManager.Style.values()) {
            float left = x + style.ordinal() * (styleWidth + 4);
            boolean selected = theme.style() == style;
            boolean hover = inView && mx >= left && mx < left + styleWidth && my >= styleY && my < styleY + 27;
            float selectedT=updateUiActive("style:"+style.name(),selected,dt);
            float focus=updateUiHover("style:"+style.name(),hover,dt);
            int base = ColorUtil.lerp(scheme.surfaceContainerHigh(),scheme.primaryContainer(),selectedT);
            ctx.fillRoundedRect(left, styleY-focus, styleWidth, 27, 7+3*selectedT,
                    ColorUtil.scaleAlpha(ColorUtil.stateLayer(base, scheme.onSurface(), .08f*focus), alpha));
            String label = switch (style) {
                case NORMAL -> PulseLocalization.ui("Обычный", "Normal");
                case BLUR -> PulseLocalization.ui("Блюр", "Blur");
                case LIQUID_GLASS -> "Liquid Glass";
            };
            ctx.drawCenteredText(label, left + styleWidth / 2, styleY + 13.5f-focus, 10,
                    ColorUtil.scaleAlpha(ColorUtil.lerp(scheme.onSurfaceVariant(),scheme.onPrimaryContainer(),selectedT),alpha),false);
            hitRects.add(new HitRect(left, styleY, styleWidth, 27, () -> {
                theme.setStyle(style);
                PulseConfig.getInstance().markDirty();
                playUiClick();
            }, null));
        }
        curY += 38;
        {
            float hue = theme.isCustomThemeActive() ? theme.getCustomHueDeg() : theme.getPreset().getHueDeg();
            renderExpressiveSlider(ctx, scheme, "profile:hue", PulseLocalization.ui("Цвет", "Color"),
                    Math.round(hue) + "°", hue / 360, x + 5, curY, w - 10, mx, my, alpha, dt,
                    viewTop, viewBottom, "profile:hue".equals(draggingSliderKey),
                    value -> theme.setCustomParameters(value * 359.99f, .88f, 38, theme.getCustomSurfaceTint()),
                    () -> draggingSliderKey = "profile:hue", true);
            curY += 44;
        }

        if(theme.isLiquidGlass()) {
            renderExpressiveSlider(ctx,scheme,"glass:tint",PulseLocalization.ui("Оттенок стекла","Glass tint"),
                    Math.round(theme.getCustomSurfaceTint()*100)+"%",theme.getCustomSurfaceTint(),x+5,curY,w-10,mx,my,alpha,dt,
                    viewTop,viewBottom,"glass:tint".equals(draggingSliderKey),
                    v->theme.setCustomParameters(theme.isCustomThemeActive()?theme.getCustomHueDeg():theme.getPreset().getHueDeg(),
                            theme.getCustomChroma(),38,v),()->draggingSliderKey="glass:tint",false);
            curY+=43;
            renderExpressiveSlider(ctx,scheme,"glass:alpha",PulseLocalization.ui("Плотность стекла","Glass opacity"),
                    Math.round(theme.getSurfaceAlpha()*100)+"%",(theme.getSurfaceAlpha()-.55f)/.43f,x+5,curY,w-10,mx,my,alpha,dt,
                    viewTop,viewBottom,"glass:alpha".equals(draggingSliderKey),
                    v->theme.setSurfaceAlpha(.55f+v*.43f),()->draggingSliderKey="glass:alpha",false);
            curY+=43;
        }
        // 2. Language & Menu Bind Card
        curY = renderLanguageAndMenuKeyCard(ctx, scheme, x, curY, w, mx, my, alpha, dt, viewTop, viewBottom) + 12.0f;

        // 3. GUI-Chan Mascot Selector Card
        curY = renderAnimeMascotCard(ctx, scheme, theme, x, curY, w, mx, my, alpha, dt, viewTop, viewBottom) + 14.0f;

        return curY;
    }

    private float renderLanguageAndMenuKeyCard(
            PulseDrawContext ctx, M3ColorScheme scheme,
            float x, float y, float w, float mx, float my, float alpha, float dt,
            float viewTop, float viewBottom
    ) {
        float cardH = 88.0f;
        boolean inView = my >= viewTop && my <= viewBottom;
        ctx.fillRoundedRect(x, y, w, cardH, 10, ColorUtil.scaleAlpha(scheme.surfaceContainer(), alpha * .53f));
        ctx.strokePanel(x, y, w, cardH, 10, 0.65f, ColorUtil.scaleAlpha(scheme.outlineVariant(), 0.7f * alpha));

        float px = x + 14.0f;
        float pw = w - 28.0f;
        ctx.drawBoldText(PulseLocalization.ui("Язык интерфейса", "Interface Language"), px, y + 11.0f, 10.6f,
                ColorUtil.scaleAlpha(scheme.onSurface(), alpha));

        PulseLocalization.Language[] langs = LANGUAGES;
        float segY = y + 29.0f;
        float segH = 24.0f;
        float gap = 4.0f;
        float segW = (pw - gap * (langs.length - 1)) / langs.length;
        PulseLocalization.Language curLang = PulseLocalization.getLanguage();
        for (int i = 0; i < langs.length; i++) {
            PulseLocalization.Language l = langs[i];
            boolean active = curLang == l;
            float sx = px + i * (segW + gap);
            boolean hovered = inView && mx >= sx && mx <= sx + segW && my >= segY && my <= segY + segH;
            float hovT = updateUiHover("langHov:" + l.name(), hovered, dt);
            float actT = updateUiActive("langAct:" + l.name(), active, dt);
            float rL = Mth.lerp(actT, (i == 0) ? 12.0f : 4.0f, 12.0f);
            float rR = Mth.lerp(actT, (i == langs.length - 1) ? 12.0f : 4.0f, 12.0f);
            int inBg = ColorUtil.stateLayer(scheme.surfaceContainerHighest(), scheme.onSurface(), 0.08f * hovT);
            int bg = ColorUtil.lerp(inBg, scheme.secondaryContainer(), actT);
            int fg = ColorUtil.lerp(scheme.onSurfaceVariant(), scheme.onSecondaryContainer(), actT);
            ctx.fillRoundedRect(sx, segY, segW, segH, rL, rR, rR, rL, ColorUtil.scaleAlpha(bg, alpha));
            ctx.drawCenteredText(l.getDisplayName(), sx + segW * 0.5f, segY + segH * 0.5f, 9.0f,
                    ColorUtil.scaleAlpha(fg, alpha), active);
            hitRects.add(new HitRect(sx, segY, segW, segH, () -> {
                PulseLocalization.setLanguage(l);
                playUiClick();
                addRipple(mx, my, sx, segY, segW, segH, rL, rR, scheme.secondary(), true);
            }, null));
        }

        // ClickGUI open key row
        float keyRowY = y + 60.0f;
        ctx.drawText(PulseLocalization.ui("Клавиша ClickGUI", "ClickGUI Menu Key"), px, keyRowY + 4.0f, 9.0f,
                ColorUtil.scaleAlpha(scheme.onSurfaceVariant(), alpha));
        String guiKeyLabel = listeningClickGuiKey
                ? PulseLocalization.ui("Клавиша...", "Key...")
                : BindManager.getInstance().getClickGuiKeyDisplayName();
        float keyW = Math.max(54.0f, ctx.measureBoldText(guiKeyLabel, 8.2f) + 16.0f);
        float keyH = 20.0f;
        float keyX = x + w - 14.0f - keyW;
        ctx.fillPill(keyX, keyRowY, keyW, keyH, ColorUtil.scaleAlpha(
                listeningClickGuiKey ? scheme.tertiaryContainer() : scheme.primaryContainer(), alpha));
        ctx.drawCenteredText(guiKeyLabel, keyX + keyW * 0.5f, keyRowY + keyH * 0.5f, 8.2f,
                ColorUtil.scaleAlpha(listeningClickGuiKey ? scheme.onTertiaryContainer() : scheme.onPrimaryContainer(), alpha), true);
        hitRects.add(new HitRect(keyX, keyRowY, keyW, keyH, () -> {
            searchFocused = false;
            configInputFocused = false;
            listeningModule = null;
            listeningKeybindSetting = null;
            clearPendingBindModifiers();
            listeningClickGuiKey = !listeningClickGuiKey;
            playUiClick();
            addRipple(mx, my, keyX, keyRowY, keyW, keyH, keyH * 0.5f, scheme.primary());
        }, null));

        return y + cardH;
    }

    private void renderAnimeMascotOverlay(
            PulseDrawContext ctx, M3ColorScheme scheme, M3ThemeManager theme, float open, float alpha
    ) {
        AnimeMascot mascot = theme.getClickGuiMascot();
        if (mascot == null || mascot == AnimeMascot.NONE || mascot.getTextureId() == null) {
            return;
        }
        float mAlpha = Mth.clamp(alpha * theme.getMascotAlpha(), 0.0f, 1.0f);
        if (mAlpha <= 0.02f) {
            return;
        }
        float[] rect = AnimeMascot.computeOverlayRect(
                ctx.getLogicalWidth(),
                ctx.getLogicalHeight(),
                theme.getMascotSide(),
                theme.getMascotScale(),
                open
        );
        float bob = (float) Math.sin((System.currentTimeMillis() % 60_000L) * 0.0022) * 2.2f;
        float x = rect[0];
        float y = rect[1] + bob;
        float w = rect[2];
        float h = rect[3];

        int glowCol = ColorUtil.lerp(mascot.getAccentArgb(), scheme.primary(), 0.35f);
        ctx.drawShadow(x + w * 0.12f, y + h * 0.14f, w * 0.76f, h * 0.72f, w * 0.35f, 44.0f, 0.0f,
                ColorUtil.scaleAlpha(glowCol, 0.20f * mAlpha));
        ctx.drawTexture(mascot.getTextureId(), x, y, w, h, mAlpha);
    }

    private float renderAnimeMascotCard(
            PulseDrawContext ctx, M3ColorScheme scheme, M3ThemeManager theme,
            float x, float y, float w, float mx, float my, float alpha, float dt,
            float viewTop, float viewBottom
    ) {
        List<AnimeMascot> chars = AnimeMascot.characters();
        int cols = w >= 420.0f ? 5 : 4;
        int rows = (chars.size() + cols - 1) / cols;
        float tileH = 54.0f;
        float tileGap = 6.0f;
        float cardH = 82.0f + rows * tileH + Math.max(0, rows - 1) * tileGap;
        if (y + cardH < viewTop - 8.0f || y > viewBottom + 8.0f) {
            return y + cardH;
        }

        boolean en = PulseLocalization.isEnglish();
        boolean inView = my >= viewTop && my <= viewBottom;
        ctx.fillRoundedRect(x, y, w, cardH, 10, ColorUtil.scaleAlpha(scheme.surfaceContainer(), alpha * .53f));
        ctx.strokePanel(x, y, w, cardH, 10, 0.65f, ColorUtil.scaleAlpha(scheme.outlineVariant(), 0.7f * alpha));

        float px = x + 14.0f;
        float pw = w - 28.0f;
        ctx.drawBoldText("GUI-Chan",
                px, y + 11.0f, 10.6f, ColorUtil.scaleAlpha(scheme.onSurface(), alpha));

        // Top-right pills: Side toggle & Off toggle
        String offLabel = en ? "Off" : "Выкл";
        boolean isOff = theme.getClickGuiMascot() == AnimeMascot.NONE;
        float offW = Math.max(42.0f, ctx.measureBoldText(offLabel, 7.6f) + 16.0f);
        float offX = x + w - 14.0f - offW;
        float pillY = y + 9.0f;
        float pillH = 18.0f;
        boolean offHov = inView && mx >= offX && mx <= offX + offW && my >= pillY && my <= pillY + pillH;
        float offHovT = updateUiHover("mascotOff", offHov, dt);
        float offActT = updateUiActive("mascotOffAct", isOff, dt);
        int offBg = ColorUtil.lerp(ColorUtil.stateLayer(scheme.surfaceContainerHigh(), scheme.onSurface(), 0.08f * offHovT),
                scheme.errorContainer(), offActT);
        int offFg = ColorUtil.lerp(scheme.onSurfaceVariant(), scheme.onErrorContainer(), offActT);
        ctx.fillPill(offX, pillY, offW, pillH, ColorUtil.scaleAlpha(offBg, alpha));
        ctx.drawCenteredText(offLabel, offX + offW * 0.5f, pillY + pillH * 0.5f, 7.6f, ColorUtil.scaleAlpha(offFg, alpha), true);
        hitRects.add(new HitRect(offX, pillY, offW, pillH, () -> {
            theme.setClickGuiMascot(AnimeMascot.NONE);
            PulseConfig.getInstance().markDirty();
            playUiClick();
            addRipple(mx, my, offX, pillY, offW, pillH, pillH * 0.5f, scheme.error());
        }, null));

        AnimeMascot.MascotSide side = theme.getMascotSide();
        String sideLabel = (en ? "Side: " : "Сторона: ") + side.getLabel(en);
        float sideW = Math.max(70.0f, ctx.measureBoldText(sideLabel, 7.6f) + 16.0f);
        float sideX = offX - sideW - 6.0f;
        boolean sideHov = inView && mx >= sideX && mx <= sideX + sideW && my >= pillY && my <= pillY + pillH;
        float sideHovT = updateUiHover("mascotSide", sideHov, dt);
        ctx.fillPill(sideX, pillY, sideW, pillH,
                ColorUtil.scaleAlpha(ColorUtil.stateLayer(scheme.secondaryContainer(), scheme.onSecondaryContainer(), 0.08f * sideHovT), alpha));
        ctx.drawCenteredText(sideLabel, sideX + sideW * 0.5f, pillY + pillH * 0.5f, 7.6f,
                ColorUtil.scaleAlpha(scheme.onSecondaryContainer(), alpha), true);
        hitRects.add(new HitRect(sideX, pillY, sideW, pillH, () -> {
            theme.setMascotSide(side == AnimeMascot.MascotSide.RIGHT ? AnimeMascot.MascotSide.LEFT : AnimeMascot.MascotSide.RIGHT);
            PulseConfig.getInstance().markDirty();
            playUiClick();
            addRipple(mx, my, sideX, pillY, sideW, pillH, pillH * 0.5f, scheme.secondary());
        }, null));

        // Character portrait grid
        float gridY = y + 34.0f;
        float tileW = (pw - tileGap * (cols - 1)) / cols;
        for (int i = 0; i < chars.size(); i++) {
            AnimeMascot m = chars.get(i);
            int col = i % cols;
            int row = i / cols;
            float tx = px + col * (tileW + tileGap);
            float ty = gridY + row * (tileH + tileGap);
            boolean active = theme.getClickGuiMascot() == m;
            boolean hov = inView && mx >= tx && mx <= tx + tileW && my >= ty && my <= ty + tileH;
            float hovT = updateUiHover("mcHov:" + m.getId(), hov, dt);
            float actT = updateUiActive("mcAct:" + m.getId(), active, dt);

            float tileScale = 1.0f + 0.025f * hovT;
            boolean doScale = Math.abs(tileScale - 1.0f) > 0.002f;
            if (doScale) {
                ctx.pushTransform();
                ctx.scaleAround(tx + tileW * 0.5f, ty + tileH * 0.5f, tileScale, tileScale);
            }
            int bg = ColorUtil.lerp(
                    ColorUtil.stateLayer(scheme.surfaceContainerHigh(), scheme.onSurface(), 0.06f * hovT),
                    scheme.primaryContainer(),
                    actT * 0.85f
            );
            ctx.fillRoundedRect(tx, ty, tileW, tileH, 12.0f, ColorUtil.scaleAlpha(bg, alpha));
            int border = ColorUtil.lerp(scheme.outlineVariant(), m.getAccentArgb(), Math.max(actT, 0.35f * hovT));
            ctx.strokeRoundedRect(tx, ty, tileW, tileH, 12.0f, 0.75f + 0.85f * actT, ColorUtil.scaleAlpha(border, alpha));

            // Portrait thumbnail preview
            float thumbH = 34.0f;
            float thumbW = thumbH * (2.0f / 3.0f);
            float thumbX = tx + (tileW - thumbW) * 0.5f;
            float thumbY = ty + 3.0f;
            if (m.getTextureId() != null) {
                ctx.drawTexture(m.getTextureId(), thumbX, thumbY, thumbW, thumbH, alpha);
            }
            ctx.drawCenteredText(ctx.truncateText(m.getName(en), Math.max(20.0f, tileW - 6.0f), 7.6f, active),
                    tx + tileW * 0.5f, ty + tileH - 8.5f, 7.6f,
                    ColorUtil.scaleAlpha(active ? scheme.onPrimaryContainer() : scheme.onSurface(), alpha), active);
            if (actT > 0.05f) {
                ctx.fillCircle(tx + tileW - 8.0f, ty + 8.0f, 4.5f * actT, ColorUtil.scaleAlpha(m.getAccentArgb(), alpha * actT));
                ctx.drawIcon(PulseIcon.CHECK, tx + tileW - 8.0f, ty + 8.0f, 5.2f * actT, ColorUtil.scaleAlpha(scheme.surface(), alpha * actT));
            }
            if (doScale) ctx.popTransform();

            hitRects.add(new HitRect(tx, ty, tileW, tileH, () -> {
                theme.setClickGuiMascot(m);
                PulseConfig.getInstance().markDirty();
                playUiClick();
                addRipple(mx, my, tx, ty, tileW, tileH, 12.0f, m.getAccentArgb());
            }, null));
        }

        // Bottom sliders: Size & Opacity
        float sliderY = gridY + rows * tileH + Math.max(0, rows - 1) * tileGap + 10.0f;
        float halfW = (pw - 8.0f) * 0.5f;
        renderExpressiveSlider(ctx, scheme, "theme:mascotScale",
                en ? "Character Size" : "Размер тянки",
                Math.round(theme.getMascotScale() * 100.0f) + "%",
                (theme.getMascotScale() - 0.60f) / 0.90f,
                px, sliderY, halfW, mx, my, alpha, dt, viewTop, viewBottom,
                "theme:mascotScale".equals(draggingSliderKey),
                t -> {
                    theme.setMascotScale(0.60f + t * 0.90f);
                    PulseConfig.getInstance().markDirty();
                },
                () -> draggingSliderKey = "theme:mascotScale",
                false);

        renderExpressiveSlider(ctx, scheme, "theme:mascotAlpha",
                en ? "Opacity" : "Прозрачность",
                Math.round(theme.getMascotAlpha() * 100.0f) + "%",
                (theme.getMascotAlpha() - 0.35f) / 0.65f,
                px + halfW + 8.0f, sliderY, halfW, mx, my, alpha, dt, viewTop, viewBottom,
                "theme:mascotAlpha".equals(draggingSliderKey),
                t -> {
                    theme.setMascotAlpha(0.35f + t * 0.65f);
                    PulseConfig.getInstance().markDirty();
                },
                () -> draggingSliderKey = "theme:mascotAlpha",
                false);

        return y + cardH;
    }

    private boolean confirmConfig(String key, String prompt) {
        if (configConfirm.accept(key)) return true;
        showConfigFeedback(prompt);
        return false;
    }

    private void saveProfile(String input, boolean clearField) {
        String safe = ConfigManager.sanitizeConfigName(input);
        var manager = ConfigManager.getInstance();
        if (safe == null) {
            setConfigFeedback(PulseLocalization.ui("Укажи имя профиля", "Enter a profile name"));
            return;
        }
        if (manager.configExists(safe) && !confirmConfig("save:" + safe,
                PulseLocalization.ui("Заменить ", "Replace ") + safe + "?")) return;
        boolean ok = manager.saveConfig(safe);
        if (ok) profileOffset = -1;
        if (ok && clearField) {
            configInput = "";
            selectConfigText = false;
        }
        setConfigFeedback((ok ? PulseLocalization.ui("Сохранён · ", "Saved · ")
                : PulseLocalization.ui("Ошибка записи · ", "Save failed · ")) + safe);
    }

    private void setConfigFeedback(String text) {
        configConfirm.cancel();
        showConfigFeedback(text);
    }

    private void showConfigFeedback(String text) {
        configMessage.snapTo(0);
        configMessage.setTarget(1);
        this.configFeedback = text;
        this.configFeedbackUntilMs = System.currentTimeMillis() + 2500L;
    }

    private void renderM3Switch(Object key, float dt, PulseDrawContext ctx, M3ColorScheme scheme,
                                float x, float y, float w, float h, float t, float mx, float my, float alpha) {
        float focus = switchHover.sample(key, mx >= x && mx <= x+w && my >= y && my <= y+h, dt);
        int off = ColorUtil.lerp(scheme.surfaceContainerHigh(),scheme.onSurface(),.08f+.045f*focus);
        int track = ColorUtil.lerp(off, scheme.primary(), t);
        float cy = y + h*.5f;
        float cx = x + h*.5f + (w-h)*t;
        float stretch = Math.min(h*.19f, (w-h)*.32f) * (4*t*(1-t));
        float size = h*(.68f+.06f*t+.055f*focus);
        if (focus > .01f) {
            ctx.fillPill(x-2*focus,y-2*focus,w+4*focus,h+4*focus,
                    ColorUtil.scaleAlpha(scheme.primary(),.14f*focus*alpha));
        }
        ctx.fillPill(x,y,w,h,ColorUtil.scaleAlpha(track,alpha));
        // A short stretch through the midpoint, round and centred at both ends.
        int thumb = ColorUtil.lerp(ColorUtil.lerp(scheme.outline(),scheme.onSurface(),.13f*focus),
                scheme.onPrimary(),t);
        ctx.fillPill(cx-(size+stretch)*.5f,cy-size*.5f,size+stretch,size,ColorUtil.scaleAlpha(thumb,alpha));
    }

    private void renderExpressiveSlider(
            PulseDrawContext ctx, M3ColorScheme scheme,
            Object key, String label, String formattedVal, float normalized,
            float rowX, float y, float rowW, float mx, float my, float alpha, float dt,
            float viewTop, float viewBottom,
            boolean dragging,
            Consumer<Float> onValue,
            Runnable onStartDrag,
            boolean rainbowTrack
    ) {
        float x=rowX+3, w=rowW-6, trackY=y+17, handleH=17;
        boolean over=my>=viewTop && my<viewBottom && mx>=x-4 && mx<=x+w+4 && my>=trackY-3 && my<=trackY+20;
        String id="slider:"+System.identityHashCode(key);
        float focus=updateUiHover(id,dragging || over,dt);
        float press=updateUiActive(id,dragging,dt);
        float clamped=Mth.clamp(normalized,0,1);
        SpringAnimation sAnim=sliderAnims.computeIfAbsent(key,_ -> new SpringAnimation(clamped,SpringAnimation.EFFECTS_DEFAULT));
        sAnim.setTarget(clamped);
        if(dragging) sAnim.snapTo(clamped);
        float shown=Mth.clamp(sAnim.update(dt),0,1);
        float handleCx=x+w*shown,cy=trackY+handleH/2;
        float valueSize=8.7f;
        float valW=Math.max(27,ctx.measureText(formattedVal,valueSize)+12);
        float valX=rowX+rowW-valW;
        int accent=scheme.primary();
        int ink=ColorUtil.scaleAlpha(scheme.onSurface(),alpha);
        ctx.drawIcon(rainbowTrack?PulseIcon.PALETTE:PulseIcon.MISC,rowX+5,y+9,10,ColorUtil.scaleAlpha(accent,alpha));
        MenuFrame.label(ctx,ctx.truncateText(label,rowW-valW-19,9.5f,false),rowX+14,y+9,9.5f,
                ColorUtil.scaleAlpha(scheme.onSurfaceVariant(),alpha));
        ctx.fillRoundedRect(valX,y+2,valW,14,4,ColorUtil.scaleAlpha(scheme.onSurface(),alpha*(.07f+.05f*focus)));
        ctx.strokeRoundedRect(valX,y+2,valW,14,4,.65f,ColorUtil.scaleAlpha(
                ColorUtil.lerp(scheme.onSurface(),accent,focus),alpha*(.12f+.25f*focus)));
        ctx.drawCenteredText(formattedVal,valX+valW/2,y+9,valueSize,ink,false);
        float thick=5.1f+.65f*focus, ty=cy-thick/2, radius=thick/2;
        ctx.fillPill(x,ty,w,thick,ColorUtil.scaleAlpha(scheme.shadow(),(.45f-.34f*lightness(scheme))*alpha));
        if(rainbowTrack) {
            float seg=w/RAINBOW_LUT.length;
            for(int i=0;i<RAINBOW_LUT.length;i++) {
                float l=i==0?radius:0, r=i==RAINBOW_LUT.length-1?radius:0;
                ctx.fillRoundedRect(x+i*seg,ty,seg+.3f,thick,l,r,r,l,ColorUtil.scaleAlpha(RAINBOW_LUT[i],alpha));
            }
        } else if(shown>.001f) {
            float fill=Math.max(thick,w*shown);
            ctx.fillRoundedRectGradientH(x,ty,fill,thick,radius,ColorUtil.scaleAlpha(accent,.43f*alpha),
                    ColorUtil.scaleAlpha(accent,(.61f+.17f*focus)*alpha));
            ctx.strokePill(x,ty,fill,thick,.6f,ColorUtil.scaleAlpha(accent,.5f*alpha));
        }
        ctx.strokePill(x,ty,w,thick,.55f,ColorUtil.scaleAlpha(scheme.onSurface(),.065f*alpha));
        float knob=4.5f+.55f*focus+.75f*press;
        if(focus>.01f) ctx.fillCircle(handleCx,cy,knob+3,ColorUtil.scaleAlpha(accent,.19f*focus*alpha));
        ctx.fillCircle(handleCx,cy+.55f,knob+.65f,ColorUtil.scaleAlpha(scheme.shadow(),.32f*alpha));
        ctx.fillCircle(handleCx,cy,knob,ColorUtil.scaleAlpha(ColorUtil.lerp(0xFFFAF9FF,accent,.07f*press),alpha));

        hitRects.add(new HitRect(x - 4.0f, trackY - 3.0f, w + 8.0f, handleH + 6.0f, () -> {
            onStartDrag.run();
            lastSliderPosition = clamped;
            lastSliderTickNanos = 0;
            activeDrag = (lx, ly) -> {
                float value = Mth.clamp((lx - x) / w, 0f, 1f);
                onValue.accept(value);
                float actual = key instanceof NumberSetting ns ? ns.getNormalized() : value;
                sAnim.snapTo(actual);
                float distance = Math.abs(actual - lastSliderPosition);
                if (distance == 0 || (!(key instanceof NumberSetting) && distance < .015f)) return;
                lastSliderPosition = actual;
                long now = System.nanoTime();
                if (lastSliderTickNanos != 0 && now - lastSliderTickNanos < 75_000_000L) return;
                lastSliderTickNanos = now;
                ClientSoundModule sound = ModuleManager.getInstance().getClientSound();
                if (sound != null) sound.playSliderTick(actual);
            };
        }, null));
    }

    private float updateUiHover(String key, boolean hovered, float dt) {
        return uiHoverAnims.sample(key, hovered, dt);
    }

    private float updateUiActive(String key, boolean active, float dt) {
        SpringAnimation anim = uiActiveAnims.get(key);
        if (anim == null) {
            anim = new SpringAnimation(active ? 1 : 0, SpringAnimation.SPATIAL_FAST);
            uiActiveAnims.put(key, anim);
        }
        anim.setTarget(active ? 1.0f : 0.0f);
        return Mth.clamp(anim.update(dt), 0.0f, 1.0f);
    }

    private void playUiClick() {
        ClientSoundModule cs = ModuleManager.getInstance().getClientSound();
        if (cs != null) {
            cs.playUiClick();
        }
    }

    private void playMenuSound(boolean opening) {
        ClientSoundModule cs = ModuleManager.getInstance().getClientSound();
        if (cs != null) {
            cs.playMenuOpen(opening);
        }
    }

    private void addRipple(float cx, float cy, float bx, float by, float bw, float bh, float radius, int color) {
        addRipple(cx, cy, bx, by, bw, bh, radius, radius, color, true);
    }

    private void addRipple(
            float cx, float cy,
            float bx, float by, float bw, float bh,
            float rLeft, float rRight,
            int color,
            boolean clipToContent
    ) {
        if (ripples.size() >= 16) ripples.removeFirst();
        ripples.add(new RippleEffect(cx, cy, bx, by, bw, bh, rLeft, rRight, color, clipToContent));
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
        try {
            return handleMouseClicked(event, doubled);
        } finally {
            syncTextInputFocus();
        }
    }

    private boolean handleMouseClicked(MouseButtonEvent event, boolean doubled) {
        if (closing) {
            return true;
        }
        float mx = transform.localX(event.x());
        float my = transform.localY(event.y());
        int button = event.button();
        if (atmosphereEditor != null) {
            if (button != InputConstants.MOUSE_BUTTON_LEFT || atmosphereEditor.click(mx,my)
                    || atmosphereEditor.side() || atmosphereEditor.sideAmount()>0) return true;
            if (columnsVisible()) {
                // A click outside dismisses the editor without triggering the module underneath.
                if (mx<lastWinX || mx>lastWinX+lastWinW || my<lastWinY || my>lastWinY+lastWinH) closeAtmosphere();
                return true;
            }
        }
        if (editingSlot>=0) finishPresetName(true);

        if (listeningModule != null) {
            if (button == InputConstants.MOUSE_BUTTON_LEFT) {
                listeningModule = null;
                clearPendingBindModifiers();
                return true;
            } else {
                int mods = Bind.sanitizeModifiers(Bind.fromInputModifiers(event.modifiers()) | pendingModifierMask, Bind.InputType.MOUSE, button);
                listeningModule.setBind(Bind.ofMouse(button, listeningModule.getBind().mode(), mods));
                listeningModule = null;
                clearPendingBindModifiers();
                playUiClick();
                return true;
            }
        }
        if (listeningKeybindSetting != null) {
            if (button == InputConstants.MOUSE_BUTTON_LEFT) {
                listeningKeybindSetting = null;
                clearPendingBindModifiers();
                return true;
            } else {
                int mods = Bind.sanitizeModifiers(Bind.fromInputModifiers(event.modifiers()) | pendingModifierMask, Bind.InputType.MOUSE, button);
                listeningKeybindSetting.setValue(Bind.ofMouse(button, listeningKeybindSetting.get().mode(), mods));
                listeningKeybindSetting = null;
                clearPendingBindModifiers();
                playUiClick();
                return true;
            }
        }
        if (listeningClickGuiKey) {
            if (button == InputConstants.MOUSE_BUTTON_LEFT) {
                listeningClickGuiKey = false;
                clearPendingBindModifiers();
                return true;
            } else {
                BindManager.getInstance().setClickGuiKey(InputConstants.Type.MOUSE, button);
                PulseConfig.getInstance().markDirty();
                listeningClickGuiKey = false;
                clearPendingBindModifiers();
                playUiClick();
                return true;
            }
        }

        if (dialog != null && (mx < lastWinX || mx > lastWinX + lastWinW || my < lastWinY || my > lastWinY + lastWinH)) {
            if (button == InputConstants.MOUSE_BUTTON_LEFT) requestClose();
            return true;
        }
        boolean popup = profilesOpen;
        for (int i = hitRects.size() - 1; i >= 0; i--) {
            HitRect hr = hitRects.get(i);
            if (hr.contains(mx, my)) {
                if (popup) configInputFocused = false;
                if (dialog==null) searchFocused=false;
                if (button == InputConstants.MOUSE_BUTTON_LEFT && hr.onLeftClick != null) {
                    hr.onLeftClick.run();
                    if (draggingSliderKey != null && activeDrag != null) activeDrag.onDrag(mx, my);
                    return true;
                }
                if (button == InputConstants.MOUSE_BUTTON_RIGHT && hr.onRightClick != null) {
                    hr.onRightClick.run();
                    return true;
                }
                if (button == InputConstants.MOUSE_BUTTON_MIDDLE && hr.onMiddleClick != null) {
                    hr.onMiddleClick.run();
                    return true;
                }
                if (popup) return true;
            }
        }
        if (popup) { closeProfiles(); return true; }
        searchFocused = false;
        configInputFocused = false;
        // The narrow handle and any unused header space can move the window.
        boolean grip = my>=lastWinY && my<=lastWinY+50;
        if (dialog == null && !columnsVisible() && button == InputConstants.MOUSE_BUTTON_LEFT
                && mx >= lastWinX && mx <= lastWinX + lastWinW
                && grip) {
            if (doubled) {
                menuOffsetX = 0.0f;
                menuOffsetY = 0.0f;
                draggingWindow = false;
            } else {
                draggingWindow = true;
                dragStartMouseX = event.x();
                dragStartMouseY = event.y();
                dragStartOffsetX = menuOffsetX;
                dragStartOffsetY = menuOffsetY;
            }
            return true;
        }
        return true;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (atmosphereEditor != null && atmosphereEditor.release(transform.localX(event.x()))) return true;
        if (activeDrag != null) {
            if (draggingSliderKey != null) {
                activeDrag.onDrag(transform.localX(event.x()), transform.localY(event.y()));
                if (simulation!=null && simulation.baseline()!=null) simulation.restart();
            }
            PulseConfig.getInstance().markDirty();
        }
        if (rotationHistory != null) rotationHistory.record();
        activeDrag = null;
        draggingSliderKey = null;
        draggingScrollbar = false;
        draggingWindow = false;
        return super.mouseReleased(event);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (atmosphereEditor != null && atmosphereEditor.drag(transform.localX(event.x()))) return true;
        if (draggingWindow && !columnsVisible()) {
            float boundX=Math.max(0,transform.cx()-lastWinW*transform.scale()/2);
            float boundY=Math.max(0,transform.cy()-lastWinH*transform.scale()/2);
            menuOffsetX=Mth.clamp(dragStartOffsetX+(float)(event.x()-dragStartMouseX),-boundX,boundX);
            menuOffsetY=Mth.clamp(dragStartOffsetY+(float)(event.y()-dragStartMouseY),-boundY,boundY);
            dragStartMouseX=event.x(); dragStartMouseY=event.y();
            dragStartOffsetX=menuOffsetX; dragStartOffsetY=menuOffsetY;
            return true;
        }
        float mx = transform.localX(event.x());
        float my = transform.localY(event.y());
        if (activeDrag != null) {
            activeDrag.onDrag(mx, my);
            return true;
        }
        return super.mouseDragged(event, dx, dy);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        if (atmosphereEditor != null) {
            atmosphereEditor.scroll(verticalAmount);
            return true;
        }
        if (closing) return true;
        if (profilesOpen) {
            profileOffset = Math.max(0, profileOffset - (int)Math.signum(verticalAmount));
            return true;
        }
        float mx = transform.localX(mouseX);
        float my = transform.localY(mouseY);
        if (mx >= lastWinX && mx <= lastWinX + lastWinW && my >= lastWinY && my <= lastWinY + lastWinH) {
            if (dialog == null && activeTab == NavTab.COSMETICS) releasedCard = null;
            if (dialog == null && activeTab == NavTab.COSMETICS && mx >= previewLeft && mx < previewLeft+previewWidth
                    && my >= previewTop && my < previewTop+previewHeight) {
                wardrobeCamera.scroll((float)verticalAmount);
                return true;
            }
            if(dialog==null && !columnsVisible() && !frostLayout() && expandedModule!=null && mx>=lastWinX+inspectorDivider(lastWinW)) {
                inspectorScroll=Mth.clamp(inspectorScroll-(float)verticalAmount*32,0,inspectorLimit);
                inspectorMotion.setTarget(inspectorScroll);
                return true;
            }
            if (columnsVisible() && activeTab!=NavTab.COSMETICS) {
                int i=(int)((mx-lastWinX)/STEP);
                if (i<5) COLUMN_OFFSETS[i]=Mth.clamp(COLUMN_OFFSETS[i]-(float)verticalAmount*36,0,limits[i]);
                return true;
            }
            targetScroll = Mth.clamp(targetScroll - (float) verticalAmount * 28.0f, 0.0f, maxScroll);
            rememberCategoryScroll();
            scrollAnim.setTarget(targetScroll);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        try {
            return handleKeyPressed(event);
        } finally {
            syncTextInputFocus();
        }
    }

    private boolean handleKeyPressed(KeyEvent event) {
        if (atmosphereEditor != null) {
            var key = BindManager.getInstance().getClickGuiBoundKey();
            if (event.key() == InputConstants.KEY_ESCAPE ||
                    (key.getType() == InputConstants.Type.KEYBOARD && key.getValue() == event.key())) requestClose();
            return true;
        }
        if (closing) return true;
        int keyCode = event.key();
        if (profilesOpen) {
            if (keyCode == InputConstants.KEY_ESCAPE) {
                if (configConfirm.remaining() > 0) setConfigFeedback(PulseLocalization.ui("Отменено", "Cancelled"));
                else closeProfiles();
            } else if (configInputFocused) {
                handleConfigKey(event);
            }
            return true;
        }
        if (editingSlot>=0) {
            if (keyCode==InputConstants.KEY_ESCAPE) finishPresetName(false);
            else if (keyCode==InputConstants.KEY_RETURN || keyCode==InputConstants.KEY_NUMPADENTER) finishPresetName(true);
            else if (event.hasControlDown() && keyCode==InputConstants.KEY_A) selectPresetName=!presetName.isEmpty();
            else if (keyCode==InputConstants.KEY_BACKSPACE || (selectPresetName && keyCode==InputConstants.KEY_DELETE)) {
                presetName=MenuSearch.backspace(presetName,selectPresetName || event.hasControlDown());
                selectPresetName=false;
            } else if (event.isPaste()) {
                appendPresetName(appendClipboardText("",96,false));
            }
            return true;
        }
        if (simulation != null) {
            if (event.hasControlDown() && (keyCode == InputConstants.KEY_Z || keyCode == InputConstants.KEY_Y)
                    && !ModuleManager.getInstance().getKillAura().getRotationSetting().is("Neuro")) {
                moveHistory(keyCode == InputConstants.KEY_Y || event.hasShiftDown());
                return true;
            }
            if (event.hasControlDown() && keyCode>=InputConstants.KEY_1 && keyCode<=InputConstants.KEY_3) {
                loadRotationPreset(keyCode-InputConstants.KEY_1);
                return true;
            }
            if ((keyCode==InputConstants.KEY_S && event.hasControlDown())
                    || (keyCode==InputConstants.KEY_ESCAPE && rotationWindowTab==PRESETS_TAB)) {
                if (activeDrag==null) toggleRotationPresets();
                return true;
            }
            if (rotationWindowTab==TRAINING_TAB && keyCode==InputConstants.KEY_ESCAPE) {
                switchRotationTab(beforeTraining);
                return true;
            }
            if (!event.hasControlDown() && rotationWindowTab != 1 && rotationWindowTab != PRESETS_TAB && rotationWindowTab != TRAINING_TAB) {
                switch (keyCode) {
                    case InputConstants.KEY_SPACE -> { simulation.play(!simulation.playing()); return true; }
                    case InputConstants.KEY_RIGHT -> { simulation.singleStep(); return true; }
                    case InputConstants.KEY_R -> { simulation.restart(); return true; }
                }
            }
        }

        if (keyCode == InputConstants.KEY_ESCAPE && (listeningModule != null || listeningKeybindSetting != null)) {
            listeningModule = null;
            listeningKeybindSetting = null;
            clearPendingBindModifiers();
            return true;
        }
        if (listeningModule != null) {
            if (keyCode == InputConstants.KEY_BACKSPACE || keyCode == InputConstants.KEY_DELETE) {
                listeningModule.setBind(Bind.NONE);
                listeningModule = null;
                clearPendingBindModifiers();
                playUiClick();
                return true;
            }
            if (Bind.isModifierKey(keyCode)) {
                pendingModifierKey = keyCode;
                pendingModifierMask |= Bind.modifierBitForKey(keyCode);
                return true;
            }
            int mods = Bind.sanitizeModifiers(Bind.fromInputModifiers(event.modifiers()) | pendingModifierMask, Bind.InputType.KEY, keyCode);
            listeningModule.setBind(Bind.ofKey(keyCode, listeningModule.getBind().mode(), mods));
            listeningModule = null;
            clearPendingBindModifiers();
            playUiClick();
            return true;
        }
        if (listeningKeybindSetting != null) {
            if (keyCode == InputConstants.KEY_BACKSPACE || keyCode == InputConstants.KEY_DELETE) {
                listeningKeybindSetting.setValue(Bind.NONE);
                listeningKeybindSetting = null;
                clearPendingBindModifiers();
                playUiClick();
                return true;
            }
            if (Bind.isModifierKey(keyCode)) {
                pendingModifierKey = keyCode;
                pendingModifierMask |= Bind.modifierBitForKey(keyCode);
                return true;
            }
            int mods = Bind.sanitizeModifiers(Bind.fromInputModifiers(event.modifiers()) | pendingModifierMask, Bind.InputType.KEY, keyCode);
            listeningKeybindSetting.setValue(Bind.ofKey(keyCode, listeningKeybindSetting.get().mode(), mods));
            listeningKeybindSetting = null;
            clearPendingBindModifiers();
            playUiClick();
            return true;
        }
        if (listeningClickGuiKey) {
            if (keyCode != InputConstants.KEY_ESCAPE) {
                BindManager.getInstance().setClickGuiKey(InputConstants.Type.KEYBOARD, keyCode);
                PulseConfig.getInstance().markDirty();
            }
            listeningClickGuiKey = false;
            clearPendingBindModifiers();
            playUiClick();
            return true;
        }

        if (dialog==null && event.hasControlDown() && keyCode==InputConstants.KEY_F) {
            selectModule(null);
            searchFocused=true;
            selectSearchText=!searchQuery.isEmpty();
            return true;
        }
        if (searchFocused) {
            if (event.hasControlDown() && keyCode == InputConstants.KEY_A) {
                selectSearchText = !searchQuery.isEmpty();
            } else if (keyCode == InputConstants.KEY_ESCAPE) {
                if (!searchQuery.isEmpty()) updateSearch("");
                else searchFocused = false;
            } else if (keyCode == InputConstants.KEY_BACKSPACE || (selectSearchText && keyCode == InputConstants.KEY_DELETE)) {
                updateSearch(MenuSearch.backspace(searchQuery, selectSearchText || event.hasControlDown()));
            } else if (event.isPaste()) {
                updateSearch(appendClipboardText(selectSearchText ? "" : searchQuery, 32, false));
            } else if (keyCode == InputConstants.KEY_RETURN || keyCode == InputConstants.KEY_NUMPADENTER) {
                searchFocused = false;
                if (activeTab != NavTab.COSMETICS && !searchQuery.isBlank()) {
                    filterColumns();
                    Module only = null;
                    for (Module m : searchResultsScratch) {
                        if (!columnsVisible() && !matchesFilter(m)) continue;
                        if (only != null) return true;
                        only = m;
                    }
                    if (only != null) selectModule(only);
                }
            }
            return true;
        }

        if (keyCode == InputConstants.KEY_ESCAPE) {
            if (selectedModule != null || !pinned.isEmpty()) selectModule(null);
            else if (dialog == null && activeTab == NavTab.COSMETICS) switchTab(lastActiveTab);
            else requestClose();
            return true;
        }

        InputConstants.Key guiKey = BindManager.getInstance().getClickGuiBoundKey();
        if (guiKey.getType() == InputConstants.Type.KEYBOARD && guiKey.getValue() == keyCode) {
            requestClose();
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public boolean keyReleased(KeyEvent event) {
        if (event.key() == InputConstants.KEY_RETURN || event.key() == InputConstants.KEY_NUMPADENTER)
            submitDown = false;
        if (listeningModule != null || listeningKeybindSetting != null) {
            int keyCode = event.key();
            if (Bind.isModifierKey(keyCode)) {
                int bit = Bind.modifierBitForKey(keyCode);
                if (keyCode == pendingModifierKey && (pendingModifierMask & ~bit) == 0) {
                    if (listeningModule != null) {
                        listeningModule.setBind(Bind.ofKey(pendingModifierKey, listeningModule.getBind().mode(), 0));
                        listeningModule = null;
                    } else if (listeningKeybindSetting != null) {
                        listeningKeybindSetting.setValue(Bind.ofKey(pendingModifierKey, listeningKeybindSetting.get().mode(), 0));
                        listeningKeybindSetting = null;
                    }
                    clearPendingBindModifiers();
                    playUiClick();
                    return true;
                }
                pendingModifierMask &= ~bit;
                if (pendingModifierKey == keyCode) {
                    pendingModifierKey = -1;
                }
                return true;
            }
        }
        return super.keyReleased(event);
    }

    private void clipHitRects(int startIdx, float vx0, float vy0, float vx1, float vy1) {
        for (int i = hitRects.size() - 1; i >= startIdx; i--) {
            HitRect hr = hitRects.get(i);
            float nx0 = Math.max(hr.x(), vx0);
            float ny0 = Math.max(hr.y(), vy0);
            float nx1 = Math.min(hr.x() + hr.w(), vx1);
            float ny1 = Math.min(hr.y() + hr.h(), vy1);
            if (nx1 <= nx0 || ny1 <= ny0) {
                hitRects.remove(i);
            } else if (nx0 != hr.x() || ny0 != hr.y() || nx1 != hr.x() + hr.w() || ny1 != hr.y() + hr.h()) {
                hitRects.set(i, new HitRect(nx0, ny0, nx1 - nx0, ny1 - ny0,
                        hr.onLeftClick(), hr.onRightClick(), hr.onMiddleClick()));
            }
        }
    }

    private void updateSearch(String text) {
        selectSearchText = false;
        if (text.equals(searchQuery)) return;
        searchQuery = text;
        scrollAnim.snapTo(targetScroll = 0);
        if (activeTab != NavTab.COSMETICS && dialog == null) {
            searchResultsEnter.snapTo(.28f);
            searchResultsEnter.setTarget(1);
        }
    }

    // When editing, keep the caret and the last typed code point visible.
    private static String fieldText(PulseDrawContext ctx, String value, float width, boolean focused) {
        if (!focused) return ctx.truncateText(value,width,9,false);
        return MenuSearch.visibleSuffix(value, width, candidate -> ctx.measureText(candidate,9));
    }

    private String appendClipboardText(String current, int maxLen, boolean strictNameChars) {
        if (this.minecraft == null || this.minecraft.keyboardHandler == null) {
            return current;
        }
        String clip = this.minecraft.keyboardHandler.getClipboard();
        if (clip == null || clip.isEmpty()) {
            return current;
        }
        StringBuilder sb = new StringBuilder(current);
        for (int i=0; i<clip.length() && sb.length()<maxLen;) {
            int cp = clip.codePointAt(i);
            i += Character.charCount(cp);
            if (Character.isISOControl(cp) || cp == 0xa7 || Character.getType(cp) == Character.SURROGATE) continue;
            if (strictNameChars && (!Character.isBmpCodePoint(cp) || !ConfigManager.isValidNameChar((char)cp))) continue;
            if (sb.length()+Character.charCount(cp)>maxLen) break;
            sb.appendCodePoint(cp);
        }
        return sb.toString();
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        if (editingSlot>=0) {
            if (event.isAllowedChatCharacter()) appendPresetName(event.codepointAsString());
            return true;
        }
        if (profilesOpen && configInputFocused && listeningModule == null && listeningKeybindSetting == null
                && !listeningClickGuiKey && event.isAllowedChatCharacter()) {
            String cp = event.codepointAsString();
            if (cp.length()==1 && (selectConfigText || configInput.length()<24) && ConfigManager.isValidNameChar(cp.charAt(0))) {
                if (configConfirm.remaining() > 0) setConfigFeedback("");
                configInput = (selectConfigText ? "" : configInput)+cp;
                selectConfigText = false;
            }
            return true;
        }
        if (searchFocused && listeningModule == null && listeningKeybindSetting == null
                && !listeningClickGuiKey && event.isAllowedChatCharacter()) {
            String next = (selectSearchText ? "" : searchQuery)+event.codepointAsString();
            if (next.length() <= 32) updateSearch(next);
            return true;
        }
        return super.charTyped(event);
    }
}
