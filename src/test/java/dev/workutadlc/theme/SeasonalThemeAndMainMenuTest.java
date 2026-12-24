package dev.workutadlc.theme;

import com.google.gson.JsonObject;
import dev.workutadlc.config.PulseConfig;
import dev.workutadlc.gui.WorkutaDLCMainMenuScreen;
import dev.workutadlc.media.MenuMusicPlayer;
import dev.workutadlc.render.ColorUtil;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Month;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SeasonalThemeAndMainMenuTest {

    @Test
    void calendarMonthsMapToExpectedFourSeasons() {
        assertEquals(SeasonalTheme.Season.WINTER, SeasonalTheme.fromMonth(Month.DECEMBER));
        assertEquals(SeasonalTheme.Season.WINTER, SeasonalTheme.fromMonth(Month.JANUARY));
        assertEquals(SeasonalTheme.Season.WINTER, SeasonalTheme.fromMonth(Month.FEBRUARY));

        assertEquals(SeasonalTheme.Season.SPRING, SeasonalTheme.fromMonth(Month.MARCH));
        assertEquals(SeasonalTheme.Season.SPRING, SeasonalTheme.fromMonth(Month.APRIL));
        assertEquals(SeasonalTheme.Season.SPRING, SeasonalTheme.fromMonth(Month.MAY));

        assertEquals(SeasonalTheme.Season.SUMMER, SeasonalTheme.fromMonth(Month.JUNE));
        assertEquals(SeasonalTheme.Season.SUMMER, SeasonalTheme.fromMonth(Month.JULY));
        assertEquals(SeasonalTheme.Season.SUMMER, SeasonalTheme.fromMonth(Month.AUGUST));

        assertEquals(SeasonalTheme.Season.AUTUMN, SeasonalTheme.fromMonth(Month.SEPTEMBER));
        assertEquals(SeasonalTheme.Season.AUTUMN, SeasonalTheme.fromMonth(Month.OCTOBER));
        assertEquals(SeasonalTheme.Season.AUTUMN, SeasonalTheme.fromMonth(Month.NOVEMBER));

        assertNull(SeasonalTheme.resolveActiveSeason(SeasonalTheme.SeasonalMode.OFF, Month.JULY));
        assertEquals(SeasonalTheme.Season.SUMMER, SeasonalTheme.resolveActiveSeason(SeasonalTheme.SeasonalMode.AUTO, Month.JULY));
        assertEquals(SeasonalTheme.Season.WINTER, SeasonalTheme.resolveActiveSeason(SeasonalTheme.SeasonalMode.WINTER, Month.JULY));
    }

    @Test
    void seasonalAtmosphereDoesNotOverrideClientColorThemeOrPreset() {
        M3ThemeManager tm = M3ThemeManager.getInstance();
        M3ThemePreset prevPreset = tm.getPreset();
        TonalPalette.SchemeVariant prevVariant = tm.getSchemeVariant();
        boolean prevDark = tm.isDarkMode();
        SeasonalTheme.SeasonalMode prevSeason = tm.getSeasonalMode();
        boolean prevMenu = tm.isCustomMainMenuEnabled();
        boolean prevMusic = tm.isMenuMusicEnabled();
        try {
            tm.applyFullImmediate(M3ThemePreset.RUBY_FLAME, TonalPalette.SchemeVariant.EXPRESSIVE,
                    true, M3ThemeManager.DpiScaleMode.AUTO, 1.0f, false,
                    M3ThemePreset.RUBY_FLAME.getHueDeg(), 0.82f, 60.0f, 0.42f);
            M3ColorScheme rubyScheme = tm.getScheme();
            M3ThemePreset.Emblem rubyEmblem = tm.getActiveEmblem();

            tm.setSeasonalModeImmediate(SeasonalTheme.SeasonalMode.WINTER);
            assertEquals(M3ThemePreset.RUBY_FLAME, tm.getPreset());
            assertEquals(rubyEmblem, tm.getActiveEmblem());
            assertEquals(rubyScheme, tm.getScheme());

            tm.setSeasonalModeImmediate(SeasonalTheme.SeasonalMode.SUMMER);
            assertEquals(M3ThemePreset.RUBY_FLAME, tm.getPreset());
            assertEquals(rubyScheme, tm.getScheme());

            tm.setPreset(M3ThemePreset.COBALT_PIXEL);
            assertEquals(SeasonalTheme.SeasonalMode.SUMMER, tm.getSeasonalMode());
            assertEquals(M3ThemePreset.COBALT_PIXEL, tm.getPreset());

            tm.setCustomMainMenuEnabled(false);
            tm.setMenuMusicEnabled(false);
            JsonObject serialized = PulseConfig.getInstance().serialize(false);
            assertEquals("SUMMER", serialized.getAsJsonObject("theme").get("seasonalMode").getAsString());
            assertFalse(serialized.getAsJsonObject("theme").get("customMainMenu").getAsBoolean());
            assertFalse(serialized.getAsJsonObject("theme").get("menuMusicEnabled").getAsBoolean());

            tm.setSeasonalModeImmediate(SeasonalTheme.SeasonalMode.OFF);
            tm.setCustomMainMenuEnabled(true);
            tm.setMenuMusicEnabled(true);
            PulseConfig.getInstance().deserialize(serialized, false);
            assertEquals(SeasonalTheme.SeasonalMode.SUMMER, tm.getSeasonalMode());
            assertFalse(tm.isCustomMainMenuEnabled());
            assertFalse(tm.isMenuMusicEnabled());
        } finally {
            tm.applyFullImmediate(prevPreset, prevVariant, prevDark,
                    M3ThemeManager.DpiScaleMode.AUTO, 1.0f, false, prevPreset.getHueDeg(), 0.82f, 60.0f, 0.42f);
            tm.setSeasonalModeImmediate(prevSeason);
            tm.setCustomMainMenuEnabled(prevMenu);
            tm.setMenuMusicEnabled(prevMusic);
        }
    }

    @Test
    void winterMenuMusicRulesAndAudioAssetExist() throws Exception {
        assertTrue(MenuMusicPlayer.shouldPlayWinterMenuMusic(true, SeasonalTheme.Season.WINTER, true, false));
        assertFalse(MenuMusicPlayer.shouldPlayWinterMenuMusic(false, SeasonalTheme.Season.WINTER, true, false));
        assertFalse(MenuMusicPlayer.shouldPlayWinterMenuMusic(true, SeasonalTheme.Season.SUMMER, true, false));
        assertFalse(MenuMusicPlayer.shouldPlayWinterMenuMusic(true, SeasonalTheme.Season.WINTER, false, false));
        assertFalse(MenuMusicPlayer.shouldPlayWinterMenuMusic(true, SeasonalTheme.Season.WINTER, true, true));
        assertFalse(MenuMusicPlayer.shouldPlayWinterMenuMusic(true, null, true, false));

        try (InputStream in = SeasonalThemeAndMainMenuTest.class.getResourceAsStream(MenuMusicPlayer.WINTER_BGM_RESOURCE_PATH)) {
            assertNotNull(in, "Missing extracted winter menu BGM OGG");
            byte[] header = in.readNBytes(4);
            assertEquals("OggS", new String(header, StandardCharsets.US_ASCII));
            assertTrue(in.readAllBytes().length > 100_000, "Winter OGG should contain full track audio");
        }

        try (InputStream sj = SeasonalThemeAndMainMenuTest.class.getResourceAsStream("/assets/workutadlc/sounds.json")) {
            assertNotNull(sj);
            String json = new String(sj.readAllBytes(), StandardCharsets.UTF_8);
            assertTrue(json.contains("\"winter_menu_bgm\""));
            assertTrue(json.contains("\"stream\": true"));
        }
    }

    @Test
    void customMainMenuRespectsPanicAndToggle() {
        assertTrue(WorkutaDLCMainMenuScreen.shouldInterceptTitleScreen(true, false, true));
        assertFalse(WorkutaDLCMainMenuScreen.shouldInterceptTitleScreen(false, false, true));
        assertFalse(WorkutaDLCMainMenuScreen.shouldInterceptTitleScreen(true, true, true));
        assertFalse(WorkutaDLCMainMenuScreen.shouldInterceptTitleScreen(true, false, false));
    }
}
