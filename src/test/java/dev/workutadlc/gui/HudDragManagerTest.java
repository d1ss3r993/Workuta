package dev.workutadlc.gui;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class HudDragManagerTest {
    private final HudDragManager hud = new HudDragManager();

    private void move(int x) {
        hud.setPositionFromPixels("watermark", x, 45, 100, 20, 600, 300);
    }

    @Test void toolbarAvoidsStackedBottomRightWidgets() {
        hud.recordBounds("armor_hud", "Armor", 600, 417, 115, 29);
        hud.recordBounds("media_hud", "Player", 560, 368, 154, 42);
        float y = ChatHudEditor.toolbarY(713, 450, hud.getRenderedBounds());
        assertEquals(343, y);
        assertEquals(405, ChatHudEditor.toolbarY(713,450,java.util.List.of()));
    }

    @Test void oneDragIsOneUndoStepAndNoOpKeepsRedo() {
        var initial = hud.getAnchor("watermark");
        hud.beginEdit();
        for (int x=1; x<=80; x++) move(x);
        hud.finishEdit();
        var moved = hud.getAnchor("watermark");
        assertNotEquals(initial, moved);
        hud.undo();
        assertEquals(initial, hud.getAnchor("watermark"));
        assertFalse(hud.canUndo());
        hud.beginEdit();
        hud.finishEdit();
        hud.redo();
        assertEquals(moved, hud.getAnchor("watermark"));
        hud.undo();
        hud.beginEdit();
        move(110);
        hud.finishEdit();
        assertFalse(hud.canRedo());
    }

    @Test void resetOneOrAllIsReversibleAndLoadingIsAHardBoundary() {
        var original = hud.serializeToJson();
        move(180);
        hud.setPositionFromPixels("potion_hud", 140, 65, 90, 35, 480, 270);
        var layout = hud.serializeToJson();
        hud.restoreDefault("watermark");
        assertEquals(original.get("watermark"), hud.serializeToJson().get("watermark"));
        assertEquals(layout.get("potion_hud"), hud.serializeToJson().get("potion_hud"));
        hud.undo();
        assertEquals(layout, hud.serializeToJson());
        hud.restoreDefault(null);
        assertEquals(original, hud.serializeToJson());
        hud.undo();
        assertEquals(layout, hud.serializeToJson());
        hud.deserializeFromJson(original);
        assertFalse(hud.canUndo());
        assertFalse(hud.canRedo());
    }

    @Test void oldOverlayPositionsCannotMakeIslandDraggable() {
        hud.deserializeFromJson(JsonParser.parseString("""
                {"dynamic_island":{"x":0,"y":1},"notifications":{"x":0,"y":0}}
                """).getAsJsonObject());
        hud.setPositionFromPixels("dynamic_island", 0, 100, 90, 30, 480, 270);
        assertFalse(hud.serializeToJson().has("dynamic_island"));
        assertFalse(hud.serializeToJson().has("notifications"));
    }
}
