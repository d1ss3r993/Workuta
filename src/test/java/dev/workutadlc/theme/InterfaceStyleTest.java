package dev.workutadlc.theme;

import dev.workutadlc.config.PulseConfig;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class InterfaceStyleTest {
    @Test
    void minecraftGuiControlsLogicalCoordinates() {
        for (int guiScale = 1; guiScale <= 12; guiScale++) {
            assertEquals(guiScale, M3ThemeManager.minecraftScale(guiScale) * 2);
        }
    }

    @Test
    void glassSwitchesBothWaysAndPersistsBrightness() {
        var theme = M3ThemeManager.getInstance();
        var config = PulseConfig.getInstance();
        var saved = config.serialize(false);
        try {
            theme.setStyle(M3ThemeManager.Style.NORMAL);
            theme.setDarkMode(true);
            theme.setStyle(M3ThemeManager.Style.LIQUID_GLASS);
            var dark = theme.getScheme();
            theme.toggleDarkMode();
            assertFalse(theme.isDarkMode());
            assertTrue(theme.isBlurEnabled());
            assertNotEquals(dark.surface(), theme.getTargetScheme().surface());
            for (int i=0;i<120;i++) theme.update(1f/60);
            assertEquals(theme.getTargetScheme(), theme.getScheme());
            config.deserialize(config.serialize(false), false);
            assertTrue(theme.isLiquidGlass());
            assertFalse(theme.isDarkMode());
            theme.toggleDarkMode();
            assertTrue(theme.isDarkMode());
            assertTrue(theme.isLiquidGlass());
            theme.setDarkMode(false);
            theme.setStyle(M3ThemeManager.Style.BLUR);
            assertFalse(theme.isDarkMode());
        } finally {
            config.deserialize(saved, false);
        }
    }

    @Test
    void glassUsesChosenHueAndRestoresItAfterReload() {
        var manager = M3ThemeManager.getInstance();
        var config = PulseConfig.getInstance();
        var saved = config.serialize(false);
        try {
            manager.setStyle(M3ThemeManager.Style.NORMAL);
            assertFalse(manager.isBlurEnabled());
            manager.setCustomParameters(42, .88f, 38, .28f);
            var orange = manager.getScheme();
            manager.setStyle(M3ThemeManager.Style.LIQUID_GLASS);
            var glass = manager.getScheme();
            assertTrue(manager.isBlurEnabled());
            manager.setCustomParameters(210, .88f, 38, .28f);
            assertNotEquals(glass.primary(),manager.getScheme().primary());
            var blue=manager.getScheme();
            manager.setSurfaceAlpha(.74f);
            assertEquals(.74f,manager.getEffectiveMenuSurfaceAlpha(),.001f);
            var copy = config.serialize(false);
            assertFalse(copy.getAsJsonObject("theme").has("manualDpiScale"));
            manager.setStyle(M3ThemeManager.Style.BLUR);
            assertTrue(manager.isBlurVariant());
            assertNotEquals(glass, manager.getScheme());
            config.deserialize(copy, false);
            assertTrue(manager.isLiquidGlass());
            assertEquals(blue, manager.getScheme());
            manager.setStyle(M3ThemeManager.Style.NORMAL);
            assertNotEquals(orange, manager.getScheme());
            assertEquals(210, manager.getCustomHueDeg());
        } finally {
            config.deserialize(saved, false);
        }
    }
}
