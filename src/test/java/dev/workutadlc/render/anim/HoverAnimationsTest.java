package dev.workutadlc.render.anim;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class HoverAnimationsTest {
    @Test void duplicateDrawDoesNotAdvanceTheSameControlTwice() {
        HoverAnimations hover = new HoverAnimations();
        hover.beginFrame();
        float first = hover.sample("button", true, .016f);
        assertTrue(first > 0 && first < 1);
        assertEquals(first, hover.sample("button", true, .016f));
        hover.beginFrame();
        assertTrue(hover.sample("button", true, .016f) > first);
    }

    @Test void staleAndSettledEntriesAreReleasedEvenWithChangingLabels() {
        HoverAnimations hover = new HoverAnimations();
        for (int i = 0; i < 5000; i++) {
            hover.beginFrame();
            hover.sample(i, true, .016f);
            hover.sample(-i, false, .016f);
            assertTrue(hover.size() <= 2);
        }
        hover.beginFrame();
        for (int i=0; i<60; i++) {
            hover.sample(4999, false, .016f);
            hover.beginFrame();
        }
        assertEquals(0, hover.size());
    }
}
