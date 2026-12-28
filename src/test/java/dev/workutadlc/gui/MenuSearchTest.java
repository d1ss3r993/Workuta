package dev.workutadlc.gui;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class MenuSearchTest {
    @Test void suffixFitsWithoutSplittingUnicodeOrRemeasuringEveryCharacter() {
        var calls = new java.util.concurrent.atomic.AtomicInteger();
        String text = "я".repeat(400) + "🌍ok";
        assertEquals("🌍ok", MenuSearch.visibleSuffix(text, 3, value -> {
            calls.incrementAndGet();
            return value.codePointCount(0,value.length());
        }));
        assertTrue(calls.get() <= 11);
        assertEquals("", MenuSearch.visibleSuffix("wide", .5f, String::length));
        assertEquals("ok", MenuSearch.visibleSuffix("ok", 2, String::length));
    }

    @Test void matchesMultipleWordsAndKeyboardLayout() {
        assertTrue(new MenuSearch("  hud  visual ").matches("Visuals  Target_HUD"));
        assertTrue(new MenuSearch("bynthatqc").matches("Интерфейс"));
        assertTrue(new MenuSearch("лфпгту").matches("Kagune"));
        assertTrue(new MenuSearch("темный").matches("Тёмный"));
        assertFalse(new MenuSearch("visual missing").matches("Visuals • HUD"));
        assertTrue(new MenuSearch("  ").matches("Any"));
    }

    @Test void backspaceRemovesAnEntireCodePoint() {
        assertEquals("Test",MenuSearch.backspace("Test⚡",false));
        assertEquals("К",MenuSearch.backspace("К🌙",false));
        assertEquals("",MenuSearch.backspace("Примерка",true));
        assertEquals("",MenuSearch.backspace("",false));
    }
}
