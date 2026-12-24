package dev.workutadlc.module.impl;

import dev.workutadlc.bind.Bind;
import dev.workutadlc.module.Category;
import dev.workutadlc.module.Module;
import dev.workutadlc.module.setting.NumberSetting;

/**
 * Render module (RockstarClient style): custom screen aspect ratio for stretched PvP view.
 */
public final class AspectRatioModule extends Module {
    private final NumberSetting ratio = addSetting(new NumberSetting(
            "Ratio", "Custom horizontal/vertical screen aspect ratio", 0.80, 2.40, 0.05, 1.60, ""
    ));

    public AspectRatioModule() {
        super("aspect_ratio", "AspectRatio",
                "RockstarClient custom screen aspect ratio / stretched PvP view",
                Category.RENDER, Bind.NONE, false);
    }

    public float getRatio() {
        return ratio.getFloat();
    }
}
