package dev.workutadlc.module.impl;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class IslandEventsTest {
    @Test
    void bothAppearImmediatelyAndExpireIndependently() {
        var events = new IslandEvents();
        events.push("a","Alpha","ON",true,0);
        events.push("b","Beta","ON",true,20);
        assertEquals("a",events.current(20).id());
        assertEquals("b",events.second().id());
        assertEquals("b",events.current(1550).id());
        assertNull(events.second());
        assertNull(events.current(1570));
    }

    @Test
    void consecutiveTogglesSupersedeOldState() {
        var events = new IslandEvents();
        events.push("a", "Alpha", "ON", true, 10);
        events.push("b", "Beta", "ON", true, 50);
        events.push("a", "Alpha", "OFF", false, 80);
        assertFalse(events.current(100).positive());
        assertEquals("b", events.second().id());
        assertEquals(1f, events.current(80).remaining(80));
        assertNull(events.current(2400));
    }

    @Test
    void burstsAreBoundedAndNeverSurviveAWorldChange() {
        var events = new IslandEvents();
        for (int i=0; i<10; i++) events.push(""+i, "", "", true, i);
        assertEquals("8", events.current(700).id());
        assertEquals("9", events.second().id());
        assertEquals("8", events.current(1400).id());
        events.clear();
        assertNull(events.current(1401));
        events.push("a", "", "", false, 0);
        events.push("b", "", "", true, 1);
        assertNull(events.current(5000));
    }

    @Test
    void signalUsesActualServerLatency() {
        assertEquals(0, IslandEvents.signalBars(-1));
        assertEquals(4, IslandEvents.signalBars(60));
        assertEquals(3, IslandEvents.signalBars(61));
        assertEquals(2, IslandEvents.signalBars(121));
        assertEquals(1, IslandEvents.signalBars(221));
    }
}
