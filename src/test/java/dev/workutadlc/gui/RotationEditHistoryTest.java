package dev.workutadlc.gui;

import dev.workutadlc.module.impl.KillAuraModule;
import dev.workutadlc.module.impl.killaura.CustomRotationProfile;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class RotationEditHistoryTest {
    @Test void preservesUnrelatedModuleSettingsAndTreatsEachGestureAsOneEdit() {
        var aura=new KillAuraModule();
        var profile=CustomRotationProfile.get();
        var original=profile.toJson();
        try {
            profile.resetAll();
            var history=new RotationEditHistory(aura);
            history.record();
            assertFalse(history.canUndo());
            aura.getRotationSetting().setValueQuiet("Custom");
            aura.matrixSettings().yaw.setValueQuiet(30d);
            history.record();
            profile.setPointPath("Shuffle");
            profile.applyTemplate(CustomRotationProfile.Template.QUICK);
            aura.getRangeSetting().setValueQuiet(4.5);
            history.record();
            assertTrue(history.move(false));
            assertTrue(profile.matches(CustomRotationProfile.Template.BALANCED));
            assertEquals("Cycle",profile.pointPath());
            assertTrue(aura.getRotationSetting().is("Custom"));
            assertTrue(history.move(false));
            assertFalse(history.canUndo());
            assertTrue(aura.getRotationSetting().is("Grim"));
            assertEquals(aura.matrixSettings().yaw.getDefaultValue(),aura.matrixSettings().yaw.getValue());
            assertTrue(history.move(true));
            assertTrue(history.move(true));
            assertTrue(profile.matches(CustomRotationProfile.Template.QUICK));
            assertEquals("Shuffle",profile.pointPath());
            assertEquals(4.5,aura.getRangeSetting().get());
            history.move(false);
            aura.matrixSettings().brake.setValueQuiet(80d);
            history.record();
            assertFalse(history.canRedo());
        } finally {
            profile.fromJson(original);
        }
    }
}
