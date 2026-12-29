package dev.workutadlc.module.impl;

import dev.workutadlc.module.setting.MultiSelectSetting;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class SprintResetTest {
    @Test void originalSprintSwitchIsPartOfAttackOptions() {
        for (var module : List.of(new KillAuraModule(), new AutoMaceModule())) {
            var options = (MultiSelectSetting) module.getSettings().stream()
                    .filter(s -> s.getName().equals("Options")).findFirst().orElseThrow();
            assertTrue(options.isSelected("Sprint Reset"));
            options.setSelectedValuesQuiet(List.of("Shield Break"));
            assertEquals(Set.of("Shield Break"), options.get());
        }
    }

    @Test void preservingMomentumIsOptIn() {
        var keep = new AutoSprintModule().getSettings().stream()
                .filter(s -> s.getName().equals("Keep Sprint")).findFirst().orElseThrow();
        assertEquals(Boolean.FALSE, keep.getDefaultValue());
    }
}
