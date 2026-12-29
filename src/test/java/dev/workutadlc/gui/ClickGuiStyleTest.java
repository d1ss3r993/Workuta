package dev.workutadlc.gui;

import dev.workutadlc.render.ColorUtil;
import dev.workutadlc.theme.M3ColorScheme;
import dev.workutadlc.theme.M3ThemePreset;
import dev.workutadlc.theme.TonalPalette;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ClickGuiStyleTest {
    private static final M3ColorScheme VIOLET = M3ThemePreset.VIOLET_EXPRESSIVE.getScheme(true);

    @Test
    void modeSelectorRetargetsInPlaceAndResetsWhenGridWraps() {
        var marker = new PulseClickGuiScreen.ChoiceMarker();
        marker.advance(0, 3, .016f);
        marker.advance(5, 3, .016f);
        assertTrue(marker.x() > 0 && marker.x() < 2);
        assertTrue(marker.y() > 0 && marker.y() < 1);
        float x = marker.x();
        marker.advance(1, 3, 0);
        assertEquals(x, marker.x());
        marker.advance(4, 2, .016f);
        assertEquals(0, marker.x());
        assertEquals(2, marker.y());
    }

    @Test
    void dropdownSpaceFollowsAnimatedRows() {
        assertEquals(0f, PulseClickGuiScreen.dropdownHeight(0, 1));
        for (float rows : new float[]{3 * 24f, 5 * 21f}) {
            assertEquals(0f, PulseClickGuiScreen.dropdownHeight(rows, 0));
            assertEquals(rows / 2 + 3, PulseClickGuiScreen.dropdownHeight(rows, .5f));
            assertEquals(rows + 6, PulseClickGuiScreen.dropdownHeight(rows, 1));
        }
    }

    private static void near(int expected, int actual, int tolerance) {
        for (int shift : new int[]{0, 8, 16}) {
            assertEquals((expected >> shift) & 255, (actual >> shift) & 255, tolerance);
        }
    }

    @Test
    void violetSurfacesAgainstDarkBackground() {
        // Sampled from the reference at (480,40), (95,350), (126,133).
        for (float opacity : new float[]{.65f, .88f, .96f}) {
            int panel = ColorUtil.compositeOver(0xFF08070D,
                    ColorUtil.scaleAlpha(ClickGuiStyle.panel(VIOLET, opacity), opacity));
            int rail = ColorUtil.compositeOver(panel, ColorUtil.scaleAlpha(ClickGuiStyle.rail(VIOLET), opacity));
            near(0xFF14121D, panel, 3);
            near(0xFF0E0E16, rail, 3);
            near(0xFF1B1B23, ClickGuiStyle.selection(VIOLET), 2);
            near(panel, ColorUtil.compositeOver(panel, ClickGuiStyle.sectionEdge(VIOLET, 1)), 5);
        }
    }

    @Test
    void glowUsesTheActiveAccentAndFadesWithTheWindow() {
        int glow = ClickGuiStyle.glow(VIOLET, .46f);
        assertTrue(ColorUtil.blue(glow) > ColorUtil.red(glow));
        assertTrue(ColorUtil.red(glow) > ColorUtil.green(glow));
        assertEquals(117, ColorUtil.alpha(glow));
        assertEquals(0, ColorUtil.alpha(ClickGuiStyle.glow(VIOLET, 0)));
        for (var preset : M3ThemePreset.values()) {
            for (var variant : TonalPalette.SchemeVariant.values()) {
                for (boolean dark : new boolean[]{false, true}) {
                    var scheme = preset.getScheme(dark, variant);
                    if (scheme.equals(VIOLET)) continue;
                    assertEquals(scheme.surface(), ClickGuiStyle.panel(scheme, .65f));
                    assertEquals(ColorUtil.lerp(scheme.primary(), scheme.surface(), .12f), ClickGuiStyle.glow(scheme, 1));
                }
            }
        }
    }

    @Test
    void dropdownFitsAndShowsTheActiveProfile() {
        assertEquals(0, ClickGuiStyle.visibleProfiles(390, 0));
        assertEquals(101f, ClickGuiStyle.profileHeight(0));
        assertEquals(6, ClickGuiStyle.visibleProfiles(390, 50));
        assertEquals(3, ClickGuiStyle.visibleProfiles(390, 3));
        for (int available : new int[]{156, 240, 390}) {
            int rows = ClickGuiStyle.visibleProfiles(available, 30);
            assertTrue(ClickGuiStyle.profileHeight(rows) <= available);
            for (int selected = 0; selected < 30; selected++) {
                int start = ClickGuiStyle.profileStart(selected, rows, 30);
                assertTrue(start >= 0 && start + rows <= 30);
                assertTrue(selected >= start && selected < start + rows);
            }
        }
    }
}
