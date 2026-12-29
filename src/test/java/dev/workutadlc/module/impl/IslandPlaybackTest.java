package dev.workutadlc.module.impl;
import com.mojang.blaze3d.platform.InputConstants;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class IslandPlaybackTest {
    @Test void rightClickDismissesTheRowUnderThePointer() {
        var journal = new IslandJournal();
        journal.anchor(50,5,160,76,38);
        for (int row=0; row<2; row++) {
            var events = new IslandEvents();
            long now = System.currentTimeMillis();
            events.push("first","First","",true,now);
            events.push("second","Second","",true,now);
            assertTrue(journal.click(row==0 ? 190 : 55, 24+38*row, InputConstants.MOUSE_BUTTON_RIGHT, events));
            assertEquals(row==0 ? "second" : "first",events.current(now).id());
            assertNull(events.second());
        }
    }

    @Test void controlsAreBoundedAndOrdered() {
        assertEquals(-1,IslandJournal.buttonAt(300,20,219,58));
        assertEquals(0,IslandJournal.buttonAt(300,20,232,58));
        assertEquals(1,IslandJournal.buttonAt(300,20,256,58));
        assertEquals(2,IslandJournal.buttonAt(300,20,280,58));
        assertEquals(-1,IslandJournal.buttonAt(300,20,292,58));
        assertEquals(-1,IslandJournal.buttonAt(300,20,256,70));
    }
}
