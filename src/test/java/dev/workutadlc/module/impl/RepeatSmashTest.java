package dev.workutadlc.module.impl;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class RepeatSmashTest {
    @Test void rocketBudgetAndCooldown() {
        assertTrue(AutoMaceModule.canBoost(3,2,12,22,0));
        assertFalse(AutoMaceModule.canBoost(2,2,12,22,0));
        assertFalse(AutoMaceModule.canBoost(3,2,22,22,0));
        assertFalse(AutoMaceModule.canBoost(3,2,12,22,1));
    }

    @Test void requireRoomForTheFall() {
        assertFalse(AutoMaceModule.readyToDrop(3,0,10));
        assertFalse(AutoMaceModule.readyToDrop(6,4,10));
        assertTrue(AutoMaceModule.readyToDrop(4.5,1,10));
        assertFalse(AutoMaceModule.readyToDrop(4.5,1,14));
    }

    @Test void unenchantedSmashBonus() {
        assertEquals(0,AutoMaceModule.fallBonus(1.5));
        assertEquals(12,AutoMaceModule.fallBonus(3));
        assertEquals(22,AutoMaceModule.fallBonus(8));
        assertEquals(25,AutoMaceModule.fallBonus(11));
    }
}
