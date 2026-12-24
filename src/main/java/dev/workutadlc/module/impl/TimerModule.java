package dev.workutadlc.module.impl;

import dev.workutadlc.bind.Bind;
import dev.workutadlc.module.Category;
import dev.workutadlc.module.Module;
import dev.workutadlc.module.ModuleTier;
import dev.workutadlc.module.setting.BooleanSetting;
import dev.workutadlc.module.setting.NumberSetting;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;

/**
 * Misc module: speeds up or slows down the client game tick timer multiplier.
 */
public final class TimerModule extends Module {
    private final NumberSetting speed = addSetting(new NumberSetting(
            "Speed", "Client game tick speed multiplier", 0.2, 3.0, 0.05, 1.25, "x"
    ));
    private final BooleanSetting movingOnly = addSetting(new BooleanSetting(
            "Moving Only", "Only apply custom timer speed while moving", false
    ));
    private final BooleanSetting smartCap = addSetting(new BooleanSetting(
            "Smart Cap", "Clamp timer speed to 2.0x to avoid severe server setbacks", true
    ));

    public TimerModule() {
        super("timer", "Timer", "Modifies the client tick timer speed multiplier",
                Category.MISC, Bind.NONE, false, ModuleTier.RAGE);
    }

    public static float resolveTickMultiplier(
            boolean enabled,
            double speed,
            boolean movingOnly,
            boolean moving,
            boolean smartCap
    ) {
        if (!enabled || (movingOnly && !moving)) {
            return 1.0f;
        }
        double clamped = Mth.clamp(speed, 0.1, smartCap ? 2.0 : 3.5);
        return (float) clamped;
    }

    public float getEffectiveMultiplier() {
        if (!isEnabled()) {
            return 1.0f;
        }
        boolean moving = true;
        if (movingOnly.get()) {
            Minecraft mc = Minecraft.getInstance();
            moving = mc != null && mc.player != null && mc.player.input != null
                    && mc.player.input.getMoveVector().lengthSquared() > 0.01f;
        }
        return resolveTickMultiplier(true, speed.get(), movingOnly.get(), moving, smartCap.get());
    }
}
