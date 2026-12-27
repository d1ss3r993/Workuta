package dev.workutadlc.gui;

import dev.workutadlc.config.PulseConfig;
import dev.workutadlc.module.ModuleManager;
import org.junit.jupiter.api.Test;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class ModuleCardTest {
    @Test void descriptionsWrapWithoutLosingWords() {
        assertEquals(List.of("Тест", "длины", "строки"), PulseClickGuiScreen.wrapDescription("Тест   длины строки", 6, String::length));
        assertEquals(List.of("abc", "def", "g"), PulseClickGuiScreen.wrapDescription("abcdefg", 3, String::length));
        assertTrue(PulseClickGuiScreen.wrapDescription("  ", 8, String::length).isEmpty());
    }

    @Test void cardsUseExpectedLanguageAndShortLabels() {
        var old = PulseLocalization.getLanguage();
        try {
            PulseLocalization.setLanguageQuiet(PulseLocalization.Language.RU);
            var manager = ModuleManager.getInstance();
            manager.init();
            assertFalse(manager.getModules().isEmpty());
            for (var m : manager.getModules()) {
                var shortText = PulseLocalization.moduleSummary(m);
                var fullText = PulseLocalization.moduleDescription(m);
                assertFalse(m.getName().isBlank(), m.getId());
                if (m.getId().equals("optimization")) {
                    assertEquals("Optimization", m.getName());
                    assertEquals("Detail distance and LOD", shortText);
                    assertTrue(fullText.matches("[ -~]+"));
                } else {
                    assertTrue(shortText.matches(".*[А-Яа-яЁё].*") && shortText.length() <= 28, m.getId());
                }
                assertTrue(fullText.length() > shortText.length(), m.getId());
                assertTrue(fullText.endsWith("."), m.getId());
            }
        } finally {
            PulseLocalization.setLanguageQuiet(old);
        }
    }

    @Test void favoritesSurviveReloadAndOldProfilesDoNotInheritThem() {
        var config = PulseConfig.getInstance();
        var original = config.serialize(false);
        try {
            var legacy = original.deepCopy();
            legacy.getAsJsonObject("theme").remove("favorites");
            config.deserialize(legacy,false);
            assertEquals(0, config.favoriteCount());
            config.toggleFavorite("air_stuck");
            var saved = config.serialize(false);
            config.deserialize(legacy,false);
            assertFalse(config.isFavorite("air_stuck"));
            config.deserialize(saved,false);
            assertTrue(config.isFavorite("air_stuck"));
        } finally {
            config.deserialize(original,false);
        }
    }

    @Test void frostMasonryKeepsSettingsInTheirOwnColumn() {
        var grid=new PulseClickGuiScreen.ModuleGrid(3,1,160);
        assertEquals(grid.top(0)+43,grid.top(3));
        assertEquals(grid.top(1)+203,grid.top(4));
        assertEquals(grid.top(4)+43,grid.height(6));
        assertEquals(grid.top(1)+203,grid.height(3));
    }

    @Test void frostSettingsRoundTrip() {
        var cfg=PulseConfig.getInstance();
        var original=cfg.serialize(false);
        var theme=dev.workutadlc.theme.M3ThemeManager.getInstance();
        try {
            theme.setSnow(0);theme.setEdgeSoftness(6);theme.setMotion(75);
            theme.setClickLayout(dev.workutadlc.theme.M3ThemeManager.ClickLayout.FROST);
            var custom=cfg.serialize(false);
            theme.setSnow(92);theme.setEdgeSoftness(1);theme.setMotion(150);
            cfg.deserialize(custom,false);
            assertEquals(0,theme.snow());assertEquals(6,theme.edgeSoftness());
            assertEquals(75,theme.motion());assertEquals("FROST",theme.clickLayout().name());
        } finally {cfg.deserialize(original,false);}
    }
}
