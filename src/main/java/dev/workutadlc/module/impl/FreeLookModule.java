package dev.workutadlc.module.impl;

import dev.workutadlc.bind.Bind;
import dev.workutadlc.module.Category;
import dev.workutadlc.module.Module;
import dev.workutadlc.module.setting.BooleanSetting;
import dev.workutadlc.module.setting.NumberSetting;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;

/**
 * Render module: unlocks 360-degree camera orbit without rotating your player's actual head/movement direction.
 */
public final class FreeLookModule extends Module {
    private final BooleanSetting thirdPerson = addSetting(new BooleanSetting(
            "Third Person", "Automatically switch to third-person view while active", true
    ));
    private final NumberSetting distance = addSetting(new NumberSetting(
            "Distance", "Third-person camera orbit distance", 2.0, 8.0, 0.25, 4.0, "m"
    ));
    private final BooleanSetting invertPitch = addSetting(new BooleanSetting(
            "Invert Pitch", "Invert vertical mouse look in FreeLook", false
    ));

    private float freeYaw;
    private float freePitch;
    private CameraType previousCameraType;

    public FreeLookModule() {
        super("free_look", "FreeLook", "Look freely in 360° around your character without changing movement yaw",
                Category.RENDER, Bind.NONE, false);
    }

    public float getYaw() {
        return freeYaw;
    }

    public float getPitch() {
        return freePitch;
    }

    public float getDistance() {
        return distance.getFloat();
    }

    @Override
    protected void onEnable() {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.player != null) {
            freeYaw = mc.player.getYRot();
            freePitch = mc.player.getXRot();
            if (mc.options != null) {
                previousCameraType = mc.options.getCameraType();
                if (thirdPerson.get()) {
                    mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
                }
            }
        }
    }

    @Override
    protected void onDisable() {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.options != null && previousCameraType != null) {
            mc.options.setCameraType(previousCameraType);
        }
        previousCameraType = null;
    }

    public void onMouseDelta(double dx, double dy, double sensitivity) {
        double f = sensitivity * 0.6 + 0.2;
        double scale = f * f * f * 8.0 * 0.15;
        freeYaw += (float) (dx * scale);
        double pitchSign = invertPitch.get() ? -1.0 : 1.0;
        freePitch = Mth.clamp(freePitch + (float) (dy * scale * pitchSign), -90.0f, 90.0f);
    }
}
