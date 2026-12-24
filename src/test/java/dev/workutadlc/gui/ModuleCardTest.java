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

    @Test void allCardsHaveShortRussianLabelsAndExplanations() {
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
                assertTrue(shortText.matches(".*[А-Яа-яЁё].*") && shortText.length() <= 28, m.getId());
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
}
