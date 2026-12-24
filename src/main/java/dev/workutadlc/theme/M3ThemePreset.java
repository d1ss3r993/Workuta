package dev.workutadlc.theme;

import java.util.EnumMap;
import java.util.Map;

/**
 * Curated Material You color theme presets across the entire hue spectrum, each with its own emblem.
 */
public enum M3ThemePreset {
    VIOLET_EXPRESSIVE("Violet Pulse", 0xFFB45CFF, false, Emblem.FLAME),
    AMETHYST_ROYAL("Amethyst Royal", 0xFFA855F7, false, Emblem.CROWN),
    LAVENDER_MIST("Lavender Mist", 0xFF9D8CFF, false, Emblem.CLOUD),
    SAKURA_BLOSSOM("Sakura Blossom", 0xFFF472B6, false, Emblem.SAKURA),
    CRIMSON_BERRY("Crimson Berry", 0xFFE5396B, false, Emblem.BERRY),
    RUBY_FLAME("Ruby Flame", 0xFFEF4444, false, Emblem.RUBY),
    CORAL_PEACH("Coral Peach", 0xFFFB7185, false, Emblem.CORAL),
    TANGERINE_GLOW("Tangerine Glow", 0xFFF97316, false, Emblem.CITRUS),
    AMBER_SUNSET("Amber Sunset", 0xFFF59E0B, false, Emblem.SUNSET),
    HONEY_GOLD("Honey Gold", 0xFFEAB308, false, Emblem.HONEYCOMB),
    LIME_ACID("Lime Acid", 0xFF84CC16, false, Emblem.BOLT),
    MATCHA_LEAF("Matcha Leaf", 0xFF4ADE80, false, Emblem.LEAF),
    EMERALD_SAGE("Emerald Sage", 0xFF10B981, false, Emblem.CRYSTAL),
    MINT_FROST("Mint Frost", 0xFF2DD4BF, false, Emblem.SNOWFLAKE),
    OCEAN_TEAL("Ocean Teal", 0xFF00A896, false, Emblem.WAVE),
    CYAN_ELECTRIC("Cyan Electric", 0xFF06B6D4, false, Emblem.ATOM),
    SKY_AZURE("Sky Azure", 0xFF38BDF8, false, Emblem.WING),
    COBALT_PIXEL("Cobalt Pixel", 0xFF3B82F6, false, Emblem.PIXEL),
    INDIGO_NIGHT("Indigo Night", 0xFF6366F1, false, Emblem.CRESCENT),
    ESPRESSO_MOCHA("Espresso Mocha", 0xFFB45309, false, Emblem.COFFEE),
    SLATE_GRAPHITE("Slate Graphite", 0xFF64748B, false, Emblem.SHIELD),
    MONOCHROME_INK("Monochrome Ink", 0xFF78716C, true, Emblem.CONTRAST),
    FROST_BLUR("Frost Blur", 0xFF93C5FD, false, Emblem.DROPLET);

    public enum Emblem {
        FLAME,
        CROWN,
        CLOUD,
        SAKURA,
        BERRY,
        RUBY,
        CORAL,
        CITRUS,
        SUNSET,
        HONEYCOMB,
        BOLT,
        LEAF,
        CRYSTAL,
        SNOWFLAKE,
        WAVE,
        ATOM,
        WING,
        PIXEL,
        CRESCENT,
        COFFEE,
        SHIELD,
        CONTRAST,
        DROPLET,
        CUSTOM_PRISM
    }

    private final String displayName;
    private final int seedColor;
    private final float hueDeg;
    private final boolean monochrome;
    private final Emblem emblem;
    private final Map<TonalPalette.SchemeVariant, M3ColorScheme> darkSchemes = new EnumMap<>(TonalPalette.SchemeVariant.class);
    private final Map<TonalPalette.SchemeVariant, M3ColorScheme> lightSchemes = new EnumMap<>(TonalPalette.SchemeVariant.class);

    M3ThemePreset(String displayName, int seedColor, boolean monochrome, Emblem emblem) {
        this.displayName = displayName;
        this.seedColor = seedColor;
        this.hueDeg = TonalPalette.extractHueDegrees(seedColor);
        this.monochrome = monochrome;
        this.emblem = emblem;
        for (TonalPalette.SchemeVariant variant : TonalPalette.SchemeVariant.values()) {
            this.darkSchemes.put(variant, TonalPalette.buildScheme(hueDeg, 0.84f, 60.0f, 0.38f, variant, true, monochrome));
            this.lightSchemes.put(variant, TonalPalette.buildScheme(hueDeg, 0.84f, 60.0f, 0.38f, variant, false, monochrome));
        }
    }

    public String getDisplayName() {
        return displayName;
    }

    public int getSeedColor() {
        return seedColor;
    }

    public float getHueDeg() {
        return hueDeg;
    }

    public boolean isMonochrome() {
        return monochrome;
    }

    public Emblem getEmblem() {
        return emblem;
    }

    public M3ColorScheme getScheme(boolean dark) {
        return getScheme(dark, TonalPalette.SchemeVariant.EXPRESSIVE);
    }

    public M3ColorScheme getScheme(boolean dark, TonalPalette.SchemeVariant variant) {
        TonalPalette.SchemeVariant v = variant != null ? variant : TonalPalette.SchemeVariant.EXPRESSIVE;
        if (this == VIOLET_EXPRESSIVE && dark && v == TonalPalette.SchemeVariant.EXPRESSIVE) {
            return VIOLET_NIGHT;
        }
        return dark ? darkSchemes.get(v) : lightSchemes.get(v);
    }

    private static final M3ColorScheme VIOLET_NIGHT = new M3ColorScheme(
            0xFFB45CFF, 0xFF190925, 0xFF322040, 0xFFEACFFF,
            0xFFC9A1F5, 0xFF231632, 0xFF20202A, 0xFFF4F2FA,
            0xFF9381FF, 0xFF130D25, 0xFF252039, 0xFFE3DFFF,
            0xFF14131C, 0xFF0D0D14, 0xFF282734, 0xFF0D0D15,
            0xFF101019, 0xFF16151F, 0xFF1D1C27, 0xFF292834,
            0xFFF1EFF7, 0xFF9997A8, 0xFF848592, 0xFF2B2937,
            0xFF070610, 0xFF030208,
            0xFFFF889F, 0xFF370918, 0xFF401A29, 0xFFFFD9E1);
}
