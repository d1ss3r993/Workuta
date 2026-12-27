package dev.workutadlc.module.impl;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class IslandPlaybackTest {
    @Test void controlsAreBoundedAndOrdered() {
        assertEquals(-1,IslandJournal.buttonAt(300,20,219,58));
        assertEquals(0,IslandJournal.buttonAt(300,20,232,58));
        assertEquals(1,IslandJournal.buttonAt(300,20,256,58));
        assertEquals(2,IslandJournal.buttonAt(300,20,280,58));
        assertEquals(-1,IslandJournal.buttonAt(300,20,292,58));
        assertEquals(-1,IslandJournal.buttonAt(300,20,256,70));
    }
}
