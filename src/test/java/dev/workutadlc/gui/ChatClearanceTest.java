package dev.workutadlc.gui;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ChatClearanceTest {
    @Test void respectsVisibleLinesScaleAndInputWithoutMovingTheSavedAnchor() {
        var hud = new HudDragManager();
        var saved = hud.getAnchor("coordinates");
        assertEquals(400,hud.avoidChat(4,400,19,450,1,false));
        hud.noteChat(320,27);
        assertEquals(400,hud.avoidChat(350,400,19,450,1,false));
        assertEquals(40,hud.avoidChat(4,40,19,450,1,false));
        assertTrue(hud.avoidChat(4,400,19,450,1,false) >= 418);
        assertTrue(hud.avoidChat(4,400,19,450,1,true) + 19 < 383);
        assertTrue(hud.avoidChat(4,361,19,450,2,false) >= 378);
        hud.noteChat(320,0);
        assertEquals(400,hud.avoidChat(4,400,19,450,1,false));
        assertEquals(saved,hud.getAnchor("coordinates"));
    }
}
