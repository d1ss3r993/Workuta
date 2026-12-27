package dev.workutadlc.gui;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class MenuSearchTest {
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
