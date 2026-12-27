package dev.workutadlc.module.impl;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class IslandEventsTest {
    @Test
    void switchesSurviveAnUnrelatedWarningAndCanBeDismissedIndividually() {
        var events = new IslandEvents();
        events.alert("a", "notifier", "First", "", false, 2500, 0);
        events.alert("b", "notifier", "Second", "", false, 2500, 0);
        events.push("one", "Module 1", "ON", true, 10);
        events.alert("c", "notifier", "Third", "", false, 2500, 20);
        events.push("two", "Module 2", "ON", true, 30);
        events.dismiss(true, 100);
        assertEquals("a", events.current(100).id());
        assertEquals("one", events.second().id());
        events.dismiss(false, 101);
        assertEquals("one", events.current(101).id());
        assertEquals("c", events.second().id());
        events.dismiss(false, 102);
        assertEquals("two", events.second().id());
    }

    @Test
    void historyKeepsRealChangesInOrderAndNeverLeaksToTheNextWorld() {
        var events = new IslandEvents();
        events.push("a", "Module", "ON", true, 0);
        events.push("a", "Module", "ON", true, 10);
        events.push("a", "Module", "OFF", false, 20);
        var frozen = events.history();
        assertEquals(2, frozen.size());
        assertFalse(frozen.getFirst().positive());
        for (int i=0; i<100; i++) events.push("m"+i, "Test", "", true, 30+i);
        assertEquals(24, events.history().size());
        assertEquals("m99", events.history().getFirst().id());
        assertEquals(2, frozen.size());
        events.clear();
        assertTrue(events.history().isEmpty());
    }

    @Test
    void warningsSurviveToggleBurstsAndQueuedUpdatesUseOneSlot() {
        var events = new IslandEvents();
        events.alert("head", "auto_armor", "Helmet", "5%", false, 2600, 0);
        events.alert("feet", "auto_armor", "Boots", "8%", false, 2600, 100);
        events.alert("gps", "notifier", "GPS", "old", true, 1900, 200);
        events.alert("gps", "notifier", "GPS", "new", true, 1900, 300);
        events.push("a", "Alpha", "ON", true, 310);
        assertEquals("head", events.current(2000).id());
        assertEquals("feet", events.current(2600).id());
        assertEquals("new", events.second().detail());
        assertEquals(1f, events.second().remaining(2600));
        assertEquals("gps", events.current(2700).id());
        assertEquals("a", events.second().id());
        assertNull(events.current(4500));
    }

    @Test
    void switchingWorldsDiscardsPendingAlerts() {
        var events = new IslandEvents();
        for (int i=0; i<4; i++) events.alert("slot"+i, "auto_armor", "", "", false, 2600, 0);
        events.clear();
        assertNull(events.current(2800));
        assertNull(events.second());
    }

    @Test
    void contextualMetersTrackRemainingAirWearAndElapsedUse() {
        assertTrue(IslandStatus.air(60, 300).warning());
        assertFalse(IslandStatus.air(61, 300).warning());
        assertEquals(0f, IslandStatus.air(-5, 300).progress());
        assertEquals(0, IslandStatus.wearLevel(11,100));
        assertEquals(1, IslandStatus.wearLevel(10,100));
        assertEquals(2, IslandStatus.wearLevel(2,100));
        assertEquals(0, IslandStatus.wearLevel(0,0));
        assertEquals(.1f, IslandStatus.wear("Pickaxe", 10, 100).progress());
        assertEquals(.75f, IslandStatus.use("Apple", 8, 32).progress());
        assertTrue(IslandStatus.use("Apple", 1, 32).detail().startsWith("0.1"));
    }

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
