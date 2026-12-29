package dev.workutadlc.theme;

import dev.workutadlc.render.anim.SpringAnimation;
import net.minecraft.client.Minecraft;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Manages active Material You Expressive theme, Dark/Light mode, SchemeVariant, Custom Theme Studio, and DPI scaling.
 */
public final class M3ThemeManager {
    public enum DpiScaleMode {
        AUTO("Auto"),
        SYNC_MC("Sync MC"),
        MANUAL("Manual");

        private final String label;

        DpiScaleMode(String label) {
            this.label = label;
        }

        public String getLabel() {
            return label;
        }
    }

    public record CustomThemeSlot(
            String name,
            float hueDeg,
            float chroma,
            float tertiaryShiftDeg,
            float surfaceTint,
            TonalPalette.SchemeVariant variant
    ) {
        public M3ColorScheme previewScheme(boolean dark) {
            return TonalPalette.buildScheme(hueDeg, chroma, tertiaryShiftDeg, surfaceTint, variant, dark, false);
        }
    }

    public enum Style { NORMAL, BLUR, LIQUID_GLASS }

    private boolean liquidGlass;

    public Style style() {
        return liquidGlass ? Style.LIQUID_GLASS : blurEnabled ? Style.BLUR : Style.NORMAL;
    }

    public boolean isLiquidGlass() { return liquidGlass; }

    public void setStyle(Style style) {
        liquidGlass = style == Style.LIQUID_GLASS;
        blurEnabled = style != Style.NORMAL;
        glassStyle = blurEnabled;
        schemeVariant = style == Style.BLUR ? TonalPalette.SchemeVariant.BLUR : TonalPalette.SchemeVariant.EXPRESSIVE;
        targetScheme = resolveTargetScheme();
        fromScheme = activeScheme = targetScheme;
        morphProgress.snapTo(1);
    }

    private static final M3ThemeManager INSTANCE = new M3ThemeManager();

    private M3ThemePreset preset = M3ThemePreset.VIOLET_EXPRESSIVE;
    private TonalPalette.SchemeVariant schemeVariant = TonalPalette.SchemeVariant.EXPRESSIVE;
    private boolean darkMode = true;
    private boolean blurEnabled = true;
    private int blurStrength = 2;
    private boolean glassStyle = true;
    private float surfaceAlpha = 0.88f;

    // Dynamic Seasonal Themes & Custom Main Menu GUI
    private SeasonalTheme.SeasonalMode seasonalMode = SeasonalTheme.SeasonalMode.AUTO;
    public enum ClickLayout { CLASSIC, PANELS, FROST }
    private int snow=80;
    private int motion=100;
    private volatile int edgeSoftness=3;
    public int snow(){return snow;}
    public void setSnow(int value){snow=Math.clamp(value,0,100);}
    public int motion(){return motion;}
    public void setMotion(int value){motion=Math.clamp(value,50,175);}
    public float animationDelta(float dt) {
        return Float.isFinite(dt) && dt > 0 ? Math.min(.075f, dt * motion * .01f) : 0;
    }
    public int edgeSoftness(){return edgeSoftness;}
    public void setEdgeSoftness(int value){edgeSoftness=Math.clamp(value,0,7);}

    private int clickGuiScale = 100;
    public int getClickGuiScale() { return clickGuiScale; }
    public void setClickGuiScale(int percent) {
        clickGuiScale = Math.round(Math.clamp(percent, 50, 150) / 5f) * 5;
    }

    // Interface preferences; keep the wardrobe's back target separate from the current page.
    private boolean sideAtmosphere;
    private dev.workutadlc.module.Category menuCategory = dev.workutadlc.module.Category.COMBAT;
    public boolean sideAtmosphere() { return sideAtmosphere; }
    public void setSideAtmosphere(boolean side) { sideAtmosphere = side; }
    public dev.workutadlc.module.Category menuCategory() { return menuCategory; }
    public void setMenuCategory(dev.workutadlc.module.Category category) { menuCategory = category; }

    private ClickLayout clickLayout = ClickLayout.FROST;
    public ClickLayout clickLayout() { return clickLayout; }
    public void setClickLayout(ClickLayout layout) { clickLayout = layout; }

    private boolean customMainMenuEnabled = true;
    private boolean menuMusicEnabled = true;
    private MenuBackdrop menuBackdrop = MenuBackdrop.AURORA;

    public MenuBackdrop getMenuBackdrop() { return menuBackdrop; }
    public void setMenuBackdrop(MenuBackdrop backdrop) { menuBackdrop = backdrop; }

    // ClickGUI Mascots (GUI-Chan)
    private AnimeMascot clickGuiMascot = AnimeMascot.MIKU;
    private AnimeMascot.MascotSide mascotSide = AnimeMascot.MascotSide.RIGHT;
    private float mascotScale = 1.00f;
    private float mascotAlpha = 0.96f;

    // Custom Theme Studio state
    private boolean customThemeActive = false;
    private float customHueDeg = 278.0f;
    private float customChroma = 0.82f;
    private float customTertiaryShiftDeg = 60.0f;
    private float customSurfaceTint = 0.42f;
    private final List<CustomThemeSlot> savedCustomThemes = new ArrayList<>();

    private M3ColorScheme fromScheme;
    private M3ColorScheme targetScheme;
    private M3ColorScheme activeScheme;
    private final SpringAnimation morphProgress = new SpringAnimation(1.0f, new SpringAnimation.SpringSpec(176f, 1f));

    private M3ThemeManager() {
        this.targetScheme = resolveTargetScheme();
        this.fromScheme = this.targetScheme;
        this.activeScheme = this.targetScheme;
    }

    public static M3ThemeManager getInstance() {
        return INSTANCE;
    }

    public void setPreset(M3ThemePreset preset) {
        if (preset == null) {
            return;
        }
        boolean variantChanged = false;
        if (preset == M3ThemePreset.FROST_BLUR) {
            if (this.schemeVariant != TonalPalette.SchemeVariant.BLUR) {
                this.schemeVariant = TonalPalette.SchemeVariant.BLUR;
                variantChanged = true;
            }
            this.blurEnabled = true;
            this.glassStyle = true;
        } else if (this.schemeVariant == TonalPalette.SchemeVariant.BLUR) {
            this.schemeVariant = TonalPalette.SchemeVariant.EXPRESSIVE;
            variantChanged = true;
        }
        boolean changed = (preset != this.preset) || this.customThemeActive || variantChanged;
        this.preset = preset;
        this.customThemeActive = false;
        this.customHueDeg = preset.getHueDeg();
        if (changed) {
            beginTransition();
        }
    }

    public void setSchemeVariant(TonalPalette.SchemeVariant variant) {
        if (variant == null || this.schemeVariant == variant) {
            return;
        }
        this.schemeVariant = variant;
        if (variant == TonalPalette.SchemeVariant.BLUR) {
            this.blurEnabled = true;
            this.glassStyle = true;
        }
        beginTransition();
    }

    public void setDarkMode(boolean darkMode) {
        if (this.darkMode == darkMode) {
            return;
        }
        this.darkMode = darkMode;
        beginTransition();
    }

    public void toggleDarkMode() {
        setDarkMode(!darkMode);
    }

    public void setCustomThemeActive(boolean active) {
        if (this.customThemeActive == active) {
            return;
        }
        this.customThemeActive = active;
        beginTransition();
    }

    public void setCustomParameters(float hueDeg, float chroma, float tertiaryShiftDeg, float surfaceTint) {
        this.customThemeActive = true;
        this.customHueDeg = ((hueDeg % 360.0f) + 360.0f) % 360.0f;
        this.customChroma = Math.max(0.05f, Math.min(1.0f, chroma));
        this.customTertiaryShiftDeg = Math.max(-180.0f, Math.min(180.0f, tertiaryShiftDeg));
        this.customSurfaceTint = Math.max(0.0f, Math.min(1.0f, surfaceTint));
        // Live custom slider tuning updates immediately for fluid 60fps feedback
        this.targetScheme = resolveTargetScheme();
        this.fromScheme = this.targetScheme;
        this.activeScheme = this.targetScheme;
        this.morphProgress.snapTo(1.0f);
    }

    public void applyCustomSlot(CustomThemeSlot slot) {
        if (slot == null) {
            return;
        }
        this.customThemeActive = true;
        float h = Float.isFinite(slot.hueDeg()) ? slot.hueDeg() : 278.0f;
        float c = Float.isFinite(slot.chroma()) ? slot.chroma() : 0.82f;
        float s = Float.isFinite(slot.tertiaryShiftDeg()) ? slot.tertiaryShiftDeg() : 60.0f;
        float t = Float.isFinite(slot.surfaceTint()) ? slot.surfaceTint() : 0.42f;
        this.customHueDeg = ((h % 360.0f) + 360.0f) % 360.0f;
        this.customChroma = Math.max(0.05f, Math.min(1.0f, c));
        this.customTertiaryShiftDeg = Math.max(-180.0f, Math.min(180.0f, s));
        this.customSurfaceTint = Math.max(0.0f, Math.min(1.0f, t));
        if (slot.variant() != null) {
            this.schemeVariant = slot.variant();
        }
        beginTransition();
    }

    public CustomThemeSlot saveCurrentCustomTheme() {
        int nextNum = 1;
        while (true) {
            String candidate = "Custom #" + nextNum;
            boolean used = false;
            for (CustomThemeSlot existing : savedCustomThemes) {
                if (candidate.equals(existing.name())) {
                    used = true;
                    break;
                }
            }
            if (!used) {
                break;
            }
            nextNum++;
        }
        String name = "Custom #" + nextNum;
        CustomThemeSlot slot = new CustomThemeSlot(
                name, customHueDeg, customChroma, customTertiaryShiftDeg, customSurfaceTint, schemeVariant
        );
        savedCustomThemes.add(slot);
        if (savedCustomThemes.size() > 8) {
            savedCustomThemes.removeFirst();
        }
        return slot;
    }

    public void removeCustomSlot(int index) {
        if (index >= 0 && index < savedCustomThemes.size()) {
            savedCustomThemes.remove(index);
        }
    }

    public void setSavedCustomThemes(List<CustomThemeSlot> slots) {
        savedCustomThemes.clear();
        if (slots != null) {
            savedCustomThemes.addAll(slots);
        }
    }

    public void applyImmediate(M3ThemePreset preset, boolean darkMode, boolean autoDpi, float manualDpiScale) {
        applyImmediate(preset, darkMode, autoDpi ? DpiScaleMode.AUTO : DpiScaleMode.MANUAL, manualDpiScale);
    }

    public void applyImmediate(M3ThemePreset preset, boolean darkMode, DpiScaleMode mode, float manualDpiScale) {
        applyFullImmediate(preset, TonalPalette.SchemeVariant.EXPRESSIVE, darkMode, mode, manualDpiScale,
                false, preset != null ? preset.getHueDeg() : 278.0f, 0.82f, 60.0f, 0.42f);
    }

    public void applyFullImmediate(
            M3ThemePreset preset,
            TonalPalette.SchemeVariant variant,
            boolean darkMode,
            DpiScaleMode mode,
            float manualDpiScale,
            boolean customActive,
            float customHue,
            float customChroma,
            float customTertiaryShift,
            float customSurfaceTint
    ) {
        this.preset = preset != null ? preset : M3ThemePreset.VIOLET_EXPRESSIVE;
        this.schemeVariant = variant != null ? variant : TonalPalette.SchemeVariant.EXPRESSIVE;
        this.darkMode = darkMode;
        this.liquidGlass = false;
        this.customThemeActive = customActive;
        this.customHueDeg = ((customHue % 360.0f) + 360.0f) % 360.0f;
        this.customChroma = Math.max(0.05f, Math.min(1.0f, customChroma));
        this.customTertiaryShiftDeg = Math.max(-180.0f, Math.min(180.0f, customTertiaryShift));
        this.customSurfaceTint = Math.max(0.0f, Math.min(1.0f, customSurfaceTint));
        this.targetScheme = resolveTargetScheme();
        this.fromScheme = this.targetScheme;
        this.activeScheme = this.targetScheme;
        this.morphProgress.snapTo(1.0f);
    }

    public SeasonalTheme.SeasonalMode getSeasonalMode() {
        return seasonalMode;
    }

    public boolean isSeasonalThemeActive() {
        return seasonalMode != SeasonalTheme.SeasonalMode.OFF;
    }

    public SeasonalTheme.Season getActiveSeason() {
        return SeasonalTheme.resolveActiveSeason(seasonalMode, LocalDate.now().getMonth());
    }

    public SeasonalTheme.Season getDisplaySeason() {
        SeasonalTheme.Season active = getActiveSeason();
        return active != null ? active : SeasonalTheme.currentCalendarSeason();
    }

    public void setSeasonalMode(SeasonalTheme.SeasonalMode mode) {
        if (mode != null) {
            this.seasonalMode = mode;
        }
    }

    public void setSeasonalModeImmediate(SeasonalTheme.SeasonalMode mode) {
        if (mode != null) {
            this.seasonalMode = mode;
        }
    }

    public void cycleSeasonalMode() {
        SeasonalTheme.SeasonalMode[] vals = SeasonalTheme.SeasonalMode.values();
        SeasonalTheme.SeasonalMode next = vals[(this.seasonalMode.ordinal() + 1) % vals.length];
        setSeasonalMode(next);
    }

    public boolean isCustomMainMenuEnabled() {
        return customMainMenuEnabled;
    }

    public void setCustomMainMenuEnabled(boolean enabled) {
        this.customMainMenuEnabled = enabled;
    }

    public boolean isMenuMusicEnabled() {
        return menuMusicEnabled;
    }

    public void setMenuMusicEnabled(boolean enabled) {
        this.menuMusicEnabled = enabled;
    }

    public AnimeMascot getClickGuiMascot() {
        return clickGuiMascot;
    }

    public void setClickGuiMascot(AnimeMascot mascot) {
        if (mascot != null) {
            this.clickGuiMascot = mascot;
        }
    }

    public AnimeMascot.MascotSide getMascotSide() {
        return mascotSide;
    }

    public void setMascotSide(AnimeMascot.MascotSide side) {
        if (side != null) {
            this.mascotSide = side;
        }
    }

    public float getMascotScale() {
        return mascotScale;
    }

    public void setMascotScale(float scale) {
        float clamped = Math.max(0.60f, Math.min(1.50f, scale));
        this.mascotScale = Math.round(clamped * 20.0f) / 20.0f;
    }

    public float getMascotAlpha() {
        return mascotAlpha;
    }

    public void setMascotAlpha(float alpha) {
        float clamped = Math.max(0.35f, Math.min(1.00f, alpha));
        this.mascotAlpha = Math.round(clamped * 20.0f) / 20.0f;
    }

    private M3ColorScheme resolveTargetScheme() {
        if (customThemeActive) {
            return TonalPalette.buildScheme(
                    customHueDeg, customChroma, customTertiaryShiftDeg, customSurfaceTint,
                    schemeVariant, isDarkMode(), false
            );
        }
        return preset.getScheme(isDarkMode(), schemeVariant);
    }

    private void beginTransition() {
        this.fromScheme = this.activeScheme;
        this.targetScheme = resolveTargetScheme();
        this.morphProgress.snapTo(0.0f);
        this.morphProgress.setTarget(1.0f);
    }

    public void update(float deltaSeconds) {
        if (!morphProgress.isSettled()) {
            float t = morphProgress.update(deltaSeconds);
            this.activeScheme = M3ColorScheme.lerp(fromScheme, targetScheme, t);
        } else {
            this.activeScheme = targetScheme;
        }
    }

    public M3ThemePreset getPreset() { return preset; }
    public M3ThemePreset.Emblem getActiveEmblem() {
        return customThemeActive ? M3ThemePreset.Emblem.CUSTOM_PRISM : preset.getEmblem();
    }
    public TonalPalette.SchemeVariant getSchemeVariant() { return schemeVariant; }
    public boolean isDarkMode() { return darkMode; }
    public boolean prefersDarkMode() { return darkMode; }
    public boolean isCustomThemeActive() { return customThemeActive; }
    public float getCustomHueDeg() { return customHueDeg; }
    public float getCustomChroma() { return customChroma; }
    public float getCustomTertiaryShiftDeg() { return customTertiaryShiftDeg; }
    public float getCustomSurfaceTint() { return customSurfaceTint; }
    public List<CustomThemeSlot> getSavedCustomThemes() { return Collections.unmodifiableList(savedCustomThemes); }

    public M3ColorScheme getScheme() {
        return activeScheme;
    }

    public M3ColorScheme getTargetScheme() {
        return targetScheme;
    }

    public String getActiveThemeDisplayName() {
        return customThemeActive ? "Custom Theme" : preset.getDisplayName();
    }

    // Legacy theme snapshots may still supply a mode. Rendering always follows Minecraft.
    public DpiScaleMode getDpiScaleMode() { return DpiScaleMode.SYNC_MC; }

    public float getManualDpiScale() { return 1; }

    public boolean isBlurEnabled() {
        return blurEnabled;
    }

    public void setBlurEnabled(boolean blurEnabled) {
        this.blurEnabled = blurEnabled;
    }

    public int getBlurStrength() {
        return blurStrength;
    }

    public void setBlurStrength(int blurStrength) {
        this.blurStrength = Math.max(1, Math.min(6, blurStrength));
    }

    public boolean isBlurVariant() {
        return schemeVariant == TonalPalette.SchemeVariant.BLUR;
    }

    public boolean isGlassStyle() {
        return glassStyle;
    }

    public void setGlassStyle(boolean glassStyle) {
        this.glassStyle = glassStyle;
    }

    public float getSurfaceAlpha() {
        return surfaceAlpha;
    }

    public void setSurfaceAlpha(float surfaceAlpha) {
        float clamped = Math.max(0.55f, Math.min(0.98f, surfaceAlpha));
        this.surfaceAlpha = Math.round(clamped * 100.0f) / 100.0f;
    }

    public float getEffectiveMenuScrimAlpha() {
        if (liquidGlass) return .17f;
        if (isBlurVariant()) {
            return 0.34f;
        }
        return blurEnabled ? 0.48f : 0.70f;
    }

    public float getEffectiveMenuSurfaceAlpha() {
        if (liquidGlass) return surfaceAlpha;
        if (isBlurVariant()) {
            return Math.min(surfaceAlpha, 0.78f);
        }
        return glassStyle ? surfaceAlpha : 0.96f;
    }

    public float getEffectiveCardAlpha() {
        if (liquidGlass) return .38f;
        if (isBlurVariant()) {
            return Math.min(surfaceAlpha, 0.80f);
        }
        return glassStyle ? Math.min(0.95f, surfaceAlpha + 0.05f) : 1.0f;
    }

    public float getEffectiveHudAlpha() {
        if (liquidGlass) return Math.max(.60f,surfaceAlpha-.08f);
        if (isBlurVariant()) {
            return Math.min(surfaceAlpha, 0.76f);
        }
        return glassStyle ? surfaceAlpha : 0.94f;
    }

    public float getEffectiveGlassSheenAlpha() {
        if (liquidGlass) return .105f;
        if (isBlurVariant()) {
            return 0.065f;
        }
        return glassStyle ? 0.042f : 0.0f;
    }

    static float minecraftScale(int guiScale) {
        return Math.max(1, guiScale) / 2f;
    }

    public float getEffectiveDpiScale() {
        Minecraft mc = Minecraft.getInstance();
        return mc == null || mc.getWindow() == null ? 1 : minecraftScale(mc.getWindow().getGuiScale());
    }
}
