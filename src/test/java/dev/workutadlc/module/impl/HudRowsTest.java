package dev.workutadlc.module.impl;

import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class HudRowsTest {
    record Item(int id, String title) {}
    private static final Item A = new Item(1,"A"), B = new Item(2,"B");
    private final HudRows<Item,Integer> rows = new HudRows<>(Item::id);

    private void settle(List<Item> items) {
        for (int n=0; n<100; n++) rows.update(items,false,1f/60);
    }

    @Test void closingKeepsLastLabelAndMovesTheNextRowContinuously() {
        settle(List.of(A,B));
        rows.update(List.of(B), false, 1f/60);
        assertEquals(1, rows.count());
        assertEquals(2, rows.size());
        assertTrue(rows.alpha(0) > 0 && rows.alpha(0) < 1);
        assertEquals(A,rows.get(0));
        assertTrue(rows.y(1) > 0 && rows.y(1) < 1);
        assertTrue(rows.extent() > 1 && rows.extent() < 2);
        settle(List.of(B));
        assertEquals(1,rows.size());
        assertEquals(0,rows.y(0));
        settle(List.of());
        assertTrue(rows.isEmpty());
        assertEquals(0,rows.extent());
    }

    @Test void rapidReactivationResumesTheSameRowWithFreshText() {
        settle(List.of(A,B));
        rows.update(List.of(B),false,.032f);
        float fade = rows.alpha(0);
        Item refreshed = new Item(1,"updated");
        rows.update(List.of(B,refreshed),false,0);
        assertEquals(2,rows.size());
        assertEquals(refreshed,rows.get(0));
        assertEquals(fade,rows.alpha(0));
        settle(List.of(B,refreshed));
        assertEquals(1,rows.alpha(0));
        assertEquals(1,rows.y(0));
        assertEquals(0,rows.y(1));
    }

    @Test void editorIsIsolatedAndWorldResetDropsAllRows() {
        settle(List.of(A));
        rows.update(List.of(B),true,.016f);
        assertEquals(B,rows.get(0));
        rows.update(List.of(A),false,.016f);
        assertEquals(A,rows.get(0));
        assertEquals(1,rows.size());
        assertEquals(1,rows.alpha(0));
        rows.clear();
        assertTrue(rows.isEmpty());
        assertEquals(0,rows.count());
    }
}
