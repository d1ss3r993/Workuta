package dev.workutadlc.module.impl;

import dev.workutadlc.module.setting.MultiSelectSetting;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class SprintResetTest {
    @Test void attacksDoNotOfferSprintReset() {
        for (var module : List.of(new KillAuraModule(), new AutoMaceModule())) {
            for (var setting : module.getSettings()) {
                assertNotEquals("Sprint Reset", setting.getName());
                if (setting instanceof MultiSelectSetting multi) {
                    assertFalse(multi.getOptions().contains("Sprint Reset"));
                }
            }
        }
    }

    @Test void legacyMaceOptionsDropResetAndKeepUnrelatedChoices() {
        var options = (MultiSelectSetting) new AutoMaceModule().getSettings().stream()
                .filter(s -> s.getName().equals("Options")).findFirst().orElseThrow();
        options.setSelectedValuesQuiet(List.of("Sprint Reset", "Through Walls"));
        assertEquals(Set.of("Through Walls"), options.get());
    }

    @Test void preservingMomentumIsOptIn() {
        var keep = new AutoSprintModule().getSettings().stream()
                .filter(s -> s.getName().equals("Keep Sprint")).findFirst().orElseThrow();
        assertEquals(Boolean.FALSE, keep.getDefaultValue());
    }
}
