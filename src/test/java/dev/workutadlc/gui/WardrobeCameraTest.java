package dev.workutadlc.gui;

import dev.workutadlc.cosmetic.CosmeticCatalog;
import org.junit.jupiter.api.Test;
import static dev.workutadlc.gui.WardrobeCamera.View.*;
import static org.junit.jupiter.api.Assertions.*;

class WardrobeCameraTest {
    private final WardrobeCamera camera = new WardrobeCamera();

    private void settle(WardrobeCamera.View view) {
        for (int i = 0; i < 100; i++) camera.update(.016f, view);
    }

    @Test void focusTheSideThatShowsTheAccessory() {
        assertSame(BACK, WardrobeCamera.View.forItem(CosmeticCatalog.get(28)));
        assertSame(FRONT, WardrobeCamera.View.forItem(CosmeticCatalog.get(63)));
        assertSame(WRIST, WardrobeCamera.View.forItem(CosmeticCatalog.get(206)));
    }

    @Test void frameWingsFromBehindAndKeepUserZoom() {
        camera.scroll(2);
        camera.focus(WINGS);
        settle(null);
        assertEquals(-182, camera.yaw(), .01f);
        assertEquals(.71f * 1.16f, camera.scale(), .001f);
        camera.reset();
        settle(null);
        assertEquals(.71f, camera.scale(), .001f);
    }

    @Test void widerOutfitsFitOnTheFirstFrameAndPreserveUserZoom() {
        camera.scroll(2);
        settle(null);
        camera.fitOutfit(.5f);
        assertEquals(.58f, camera.scale(), .001f);
        camera.fitOutfit(1);
        camera.update(.016f, null);
        assertTrue(camera.scale() > .58f && camera.scale() < 1.16f);
        settle(null);
        assertEquals(1.16f, camera.scale(), .001f);
    }

    @Test void crossingCardsDoesNotSpinTheModel() {
        for (int i = 0; i < 6; i++) camera.update(.016f, WINGS);
        settle(null);
        assertEquals(-20, camera.yaw(), .01f);
        settle(WINGS);
        assertEquals(-182, camera.yaw(), .01f);
        settle(null);
        assertEquals(-20, camera.yaw(), .01f);
    }

    @Test void manualViewSurvivesHoverAndFlipAndResetUseTheShortestPath() {
        camera.drag(35);
        settle(WINGS);
        assertEquals(35, camera.yaw(), .01f);
        camera.flip();
        settle(null);
        assertEquals(215, camera.yaw(), .01f);
        camera.reset();
        settle(null);
        assertEquals(340, camera.yaw(), .01f);
    }
}
