package dev.workutadlc.module.impl;

import dev.workutadlc.bind.Bind;
import dev.workutadlc.module.Category;
import dev.workutadlc.module.Module;
import dev.workutadlc.module.ModuleManager;
import dev.workutadlc.module.setting.BooleanSetting;
import dev.workutadlc.module.setting.ModeSetting;
import dev.workutadlc.module.setting.NumberSetting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;

import java.util.List;

/**
 * Movement module: customizable auto-jump (Always, Sprint Only, or Water Swim).
 */
public final class AutoJumpModule extends Module {
    private final ModeSetting mode = addSetting(new ModeSetting(
            "Mode", "Auto-jump trigger condition", List.of("Always", "Sprint Only", "Water Swim"), "Sprint Only"
    ));
    private final NumberSetting delay = addSetting(new NumberSetting(
            "Delay", "Minimum ticks between consecutive auto-jumps", 0.0, 10.0, 1.0, 0.0, "t"
    ));
    private final BooleanSetting pauseOnSneak = addSetting(new BooleanSetting(
            "Pause On Sneak", "Do not jump while holding sneak", true
    ));

    private int cooldownTicks;

    public AutoJumpModule() {
        super("auto_jump", "AutoJump", "Customizable auto-jump while moving or swimming",
                Category.MOVEMENT, Bind.NONE, false);
    }

    public static boolean shouldJumpPure(
            String mode,
            boolean onGround,
            boolean inWater,
            boolean moving,
            boolean sprinting,
            boolean sneaking,
            boolean pauseSneak,
            int cooldownTicks
    ) {
        if (cooldownTicks > 0 || (pauseSneak && sneaking)) {
            return false;
        }
        if ("Water Swim".equals(mode)) {
            return inWater;
        }
        if (!onGround || !moving) {
            return false;
        }
        return !"Sprint Only".equals(mode) || sprinting;
    }

    @Override
    protected void onDisable() {
        cooldownTicks = 0;
    }

    @Override
    public void onTick(Minecraft mc) {
        if (cooldownTicks > 0) {
            cooldownTicks--;
        }
    }

    public boolean shouldPressJump(LocalPlayer player) {
        if (!isEnabled() || player == null || !player.isAlive() || player.isSpectator()
                || player.isFallFlying() || player.isPassenger() || player.getAbilities().flying) {
            return false;
        }
        FreecamModule freecam = ModuleManager.getInstance().getFreecam();
        if (freecam != null && freecam.isEnabled()) {
            return false;
        }
        boolean moving = player.input != null && player.input.getMoveVector().lengthSquared() > 0.01f;
        boolean trigger = shouldJumpPure(
                mode.get(),
                player.onGround(),
                player.isInWater(),
                moving,
                player.isSprinting(),
                player.isShiftKeyDown(),
                pauseOnSneak.get(),
                cooldownTicks
        );
        if (trigger && !"Water Swim".equals(mode.get())) {
            cooldownTicks = Math.max(0, delay.getInt());
        }
        return trigger;
    }
}
