package dev.workutadlc.module.impl;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class OptimizationTest {
    @Test void preserveNearbyLocalAndZoomedModels() {
        assertFalse(OptimizationModule.beyond(48*48,48,false,false));
        assertTrue(OptimizationModule.beyond(49*49,48,false,false));
        assertFalse(OptimizationModule.beyond(49*49,48,true,false));
        assertFalse(OptimizationModule.beyond(49*49,48,false,true));
    }
}
