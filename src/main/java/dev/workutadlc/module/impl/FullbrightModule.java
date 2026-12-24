package dev.workutadlc.module.impl;

import dev.workutadlc.bind.Bind;
import dev.workutadlc.module.Category;
import dev.workutadlc.module.Module;
import dev.workutadlc.module.setting.ModeSetting;
import dev.workutadlc.module.setting.NumberSetting;

import java.util.List;

/**
 * Render module: illuminates dark areas cleanly via LightmapRenderStateExtractorMixin.
 */
public final class FullbrightModule extends Module {
    private final ModeSetting mode = addSetting(new ModeSetting(
            "Mode", "Gamma raises brightness directly; Night Vision applies night vision tint",
            List.of("Gamma", "Night Vision"), "Gamma"
    ));
    private final NumberSetting brightness = addSetting(new NumberSetting(
            "Brightness", "Lightmap brightness multiplier in Gamma mode", 1.0, 15.0, 0.5, 12.0, "x"
    ));

    private boolean dirtyAfterToggle;

    public FullbrightModule() {
        super("fullbright", "Fullbright", "Brightens dark caves and night environments",
                Category.RENDER, Bind.NONE, false);
    }

    @Override
    protected void onEnable() {
        dirtyAfterToggle = true;
    }

    @Override
    protected void onDisable() {
        dirtyAfterToggle = true;
    }

    public boolean shouldForceLightmapUpdate() {
        if (isEnabled()) {
            return true;
        }
        if (dirtyAfterToggle) {
            dirtyAfterToggle = false;
            return true;
        }
        return false;
    }

    public boolean isGammaMode() {
        return mode.is("Gamma");
    }

    public float getBrightnessValue() {
        return brightness.getFloat();
    }

    public int getLightmapSignature() {
        if (!isEnabled()) {
            return 0;
        }
        int h = isGammaMode() ? 2 : 1;
        h = 31 * h + Float.floatToIntBits(brightness.getFloat());
        return h;
    }
}
