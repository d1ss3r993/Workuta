package dev.workutadlc.gui;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class FrostTest {
    @Test void snowFitsTheEdgeAndRespondsToDensity() {
        float peak = 0;
        for (int i = 0; i <= 160; i++) {
            float height = Frost.depth(i, 160, 1, 37);
            assertEquals(0f, Frost.depth(i, 160, 0, 37));
            assertTrue(height >= Frost.depth(i, 160, .5f, 37));
            assertTrue(height >= 0 && height < 7);
            if (i == 0 || i == 160) assertEquals(0f, height);
            if (i <= 156) assertEquals(height, Frost.depth(i, 220, 1, 37));
            peak = Math.max(peak, height);
        }
        assertTrue(peak > 2);
    }
}
