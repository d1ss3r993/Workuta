package dev.workutadlc.module.impl;

import dev.workutadlc.bind.Bind;
import dev.workutadlc.module.Category;
import dev.workutadlc.module.Module;
import dev.workutadlc.module.setting.BooleanSetting;
import dev.workutadlc.module.setting.NumberSetting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.entity.player.Player;

/**
 * Combat module: S-Tap (ignores W and moves backward briefly on ground hits)
 * and Shift-Tap (taps sneak on airborne crits).
 */
public final class TapModule extends Module {
    private final BooleanSetting sTap = addSetting(new BooleanSetting(
            "S-Tap", "Ignore W and step backward briefly after attacking on ground", true
    ));
    private final NumberSetting sTapTime = addSetting(new NumberSetting(
            "S-Tap Time", "Duration to step backward after a ground hit", 0.1, 1.0, 0.05, 0.5, "s"
    ));
    private final BooleanSetting shiftTap = addSetting(new BooleanSetting(
            "Shift-Tap", "Tap Shift when landing an airborne critical hit", true
    ));
    private final NumberSetting shiftTapTicks = addSetting(new NumberSetting(
            "Shift-Tap Ticks", "Ticks to hold Shift on airborne crit", 1.0, 5.0, 1.0, 2.0, "t"
    ));
    private final BooleanSetting onlyPlayers = addSetting(new BooleanSetting(
            "Only Players", "Trigger only when hitting players", false
    ));

    private int sTapTicksRemaining = 0;
    private int shiftTapTicksRemaining = 0;

    public TapModule() {
        super("tap", "Tap", "S-Tap backward step on ground hits & Shift-Tap on airborne crits",
                Category.COMBAT, Bind.NONE, false);
    }

    public boolean isSTapActive() {
        return isEnabled() && sTapTicksRemaining > 0;
    }

    public boolean isShiftTapActive() {
        return isEnabled() && shiftTapTicksRemaining > 0;
    }

    public static Input applyTapInput(Input current, boolean sTapActive, boolean shiftTapActive) {
        if (!sTapActive && !shiftTapActive) {
            return current;
        }
        boolean forward = !sTapActive && current.forward();
        boolean backward = sTapActive || current.backward();
        boolean shift = shiftTapActive || current.shift();
        boolean sprint = !sTapActive && current.sprint();
        return new Input(forward, backward, current.left(), current.right(), current.jump(), shift, sprint);
    }

    public static boolean shouldTriggerSTap(boolean sTapEnabled, boolean onGround) {
        return sTapEnabled && onGround;
    }

    public static boolean shouldTriggerShiftTap(boolean shiftTapEnabled, boolean onGround,
                                                double fallDistance, boolean inWater, boolean onClimbable) {
        return shiftTapEnabled && !onGround && fallDistance > 0.05 && !inWater && !onClimbable;
    }

    public void onPostAttack(Player attacker, Entity target) {
        if (!isEnabled() || target == null) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null || attacker != mc.player) {
            return;
        }
        if (!(target instanceof LivingEntity living) || !living.isAlive()) {
            return;
        }
        if (onlyPlayers.get() && !(target instanceof Avatar)) {
            return;
        }

        LocalPlayer player = mc.player;
        boolean forwardHeld = player.input != null && player.input.keyPresses.forward();
        boolean passengerOrBlind = player.isPassenger() || player.hasEffect(MobEffects.BLINDNESS);
        if (shouldTriggerSTap(sTap.get(), player.onGround()) && forwardHeld && !player.isShiftKeyDown()) {
            sTapTicksRemaining = Math.max(1, (int) Math.round(sTapTime.get() * 20.0));
            if (player.isSprinting()) {
                player.setSprinting(false);
            }
        } else if (!passengerOrBlind && shouldTriggerShiftTap(shiftTap.get(), player.onGround(), player.fallDistance,
                player.isInWater(), player.onClimbable())) {
            shiftTapTicksRemaining = Math.max(1, shiftTapTicks.getInt());
        }
    }

    public void consumeTick() {
        if (sTapTicksRemaining > 0) {
            sTapTicksRemaining--;
        }
        if (shiftTapTicksRemaining > 0) {
            shiftTapTicksRemaining--;
        }
    }

    @Override
    public void onTick(Minecraft mc) {
        if (mc == null || mc.player == null) {
            sTapTicksRemaining = 0;
            shiftTapTicksRemaining = 0;
        }
    }

    @Override
    protected void onDisable() {
        sTapTicksRemaining = 0;
        shiftTapTicksRemaining = 0;
    }
}
