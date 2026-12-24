package dev.workutadlc.theme;

import dev.workutadlc.render.ColorUtil;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class TonalPaletteTest {
    private static double relativeLuminance(int argb) {
        double r = linearize(ColorUtil.red(argb) / 255.0);
        double g = linearize(ColorUtil.green(argb) / 255.0);
        double b = linearize(ColorUtil.blue(argb) / 255.0);
        return 0.2126 * r + 0.7152 * g + 0.0722 * b;
    }

    private static double linearize(double c) {
        return c <= 0.03928 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4);
    }

    private static double contrastRatio(int c1, int c2) {
        double l1 = relativeLuminance(c1);
        double l2 = relativeLuminance(c2);
        double hi = Math.max(l1, l2);
        double lo = Math.min(l1, l2);
        return (hi + 0.05) / (lo + 0.05);
    }

    @Test
    void allPresetsAndVariantsGenerateHighContrastDarkAndLightSchemes() {
        assertTrue(M3ThemePreset.values().length >= 20, "Expected 20+ curated themes");
        for (M3ThemePreset preset : M3ThemePreset.values()) {
            for (TonalPalette.SchemeVariant variant : TonalPalette.SchemeVariant.values()) {
                for (boolean dark : new boolean[]{true, false}) {
                    M3ColorScheme s = preset.getScheme(dark, variant);
                    assertNotNull(s);
                    assertEquals(255, ColorUtil.alpha(s.primary()), "primary must be opaque for " + preset);
                    assertEquals(255, ColorUtil.alpha(s.surface()), "surface must be opaque for " + preset);
                    assertTrue(contrastRatio(s.surface(), s.onSurface()) >= 7.0,
                            "Expected strong surface contrast for " + preset + "/" + variant + " dark=" + dark);
                    assertTrue(contrastRatio(s.primary(), s.onPrimary()) >= 3.5,
                            "Expected clear primary contrast for " + preset + "/" + variant + " dark=" + dark);
                    assertTrue(contrastRatio(s.primaryContainer(), s.onPrimaryContainer()) >= 4.0,
                            "Expected clear primaryContainer contrast for " + preset + "/" + variant + " dark=" + dark);
                }
            }
        }
    }

    @Test
    void customHueThemesMaintainContrastAndAmoledUsesTrueBlack() {
        for (float hue : new float[]{0.0f, 60.0f, 120.0f, 180.0f, 240.0f, 300.0f}) {
            M3ColorScheme dark = TonalPalette.buildScheme(hue, 0.85f, 60.0f, 0.5f, TonalPalette.SchemeVariant.EXPRESSIVE, true, false);
            M3ColorScheme light = TonalPalette.buildScheme(hue, 0.85f, -45.0f, 0.3f, TonalPalette.SchemeVariant.VIBRANT, false, false);
            assertTrue(contrastRatio(dark.surface(), dark.onSurface()) >= 7.0);
            assertTrue(contrastRatio(light.primary(), light.onPrimary()) >= 3.5);
        }

        M3ColorScheme amoled = M3ThemePreset.VIOLET_EXPRESSIVE.getScheme(true, TonalPalette.SchemeVariant.AMOLED);
        assertTrue(ColorUtil.red(amoled.surfaceContainerLowest()) <= 3);
        assertTrue(ColorUtil.red(amoled.surface()) <= 8);
    }

    @Test
    void allPresetsHaveUniqueEmblemsAndCustomPrismFallback() {
        Set<M3ThemePreset.Emblem> seen = new HashSet<>();
        for (M3ThemePreset preset : M3ThemePreset.values()) {
            assertNotNull(preset.getEmblem());
            assertNotEquals(M3ThemePreset.Emblem.CUSTOM_PRISM, preset.getEmblem());
            assertTrue(seen.add(preset.getEmblem()), "Duplicate emblem for " + preset);
        }
        assertEquals(M3ThemePreset.values().length, seen.size());

        M3ThemeManager tm = M3ThemeManager.getInstance();
        tm.applyFullImmediate(M3ThemePreset.SAKURA_BLOSSOM, TonalPalette.SchemeVariant.EXPRESSIVE,
                true, M3ThemeManager.DpiScaleMode.AUTO, 1.0f, false, 0f, 0.8f, 60f, 0.4f);
        assertEquals(M3ThemePreset.Emblem.SAKURA, tm.getActiveEmblem());

        tm.setCustomThemeActive(true);
        assertEquals(M3ThemePreset.Emblem.CUSTOM_PRISM, tm.getActiveEmblem());
    }

    @Test
    void schemeLerpTransitionsSmoothly() {
        M3ColorScheme dark = M3ThemePreset.VIOLET_EXPRESSIVE.getScheme(true);
        M3ColorScheme light = M3ThemePreset.OCEAN_TEAL.getScheme(false);
        assertEquals(dark, M3ColorScheme.lerp(dark, light, 0.0f));
        assertEquals(light, M3ColorScheme.lerp(dark, light, 1.0f));

        M3ColorScheme mid = M3ColorScheme.lerp(dark, light, 0.5f);
        assertNotEquals(dark.surface(), mid.surface());
        assertNotEquals(light.surface(), mid.surface());
        assertEquals(255, ColorUtil.alpha(mid.surface()));
    }
}
