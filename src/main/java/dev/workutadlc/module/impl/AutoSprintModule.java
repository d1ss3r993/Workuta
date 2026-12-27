package dev.workutadlc.module.impl;

import dev.workutadlc.bind.Bind;
import dev.workutadlc.module.Category;
import dev.workutadlc.module.Module;
import dev.workutadlc.module.setting.BooleanSetting;
import dev.workutadlc.module.setting.NumberSetting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.effect.MobEffects;

/**
 * Movement module: simple legit AutoSprint holding the sprint key while moving forward.
 */
public final class AutoSprintModule extends Module {
    private final NumberSetting minHunger = addSetting(new NumberSetting(
            "Min Hunger", "Minimum food level required to sprint", 0.0, 20.0, 1.0, 6.0, ""
    ));
    private final BooleanSetting keepInAir = addSetting(new BooleanSetting(
            "Keep In Air", "Continue sprinting while airborne", true
    ));

    private final BooleanSetting keepSprint = addSetting(new BooleanSetting(
            "Keep Sprint", "Preserve sprint and horizontal momentum on hit, except during Sprint Reset", false
    ));

    private boolean forcedSprint;

    public boolean keepSprintOnHit(LocalPlayer player) {
        var aura = dev.workutadlc.module.ModuleManager.getInstance().getKillAura();
        return isEnabled() && keepSprint.get() && player.isSprinting()
                && (aura == null || !aura.isResettingSprint(player));
    }

    public AutoSprintModule() {
        super("auto_sprint", "AutoSprint", "Legit auto sprint holding sprint key while moving forward",
                Category.MOVEMENT, Bind.NONE, false);
    }

    public boolean isForcingSprint() {
        return isEnabled() && forcedSprint;
    }

    @Override
    protected void onDisable() {
        Minecraft mc = Minecraft.getInstance();
        if (forcedSprint && mc != null && mc.options != null) {
            mc.options.keySprint.setDown(false);
        }
        forcedSprint = false;
    }

    @Override
    public void onTick(Minecraft mc) {
        if (mc == null || mc.options == null || mc.gui == null) {
            forcedSprint = false;
            return;
        }
        LocalPlayer player = mc.player;
        if (player == null) {
            forcedSprint = false;
            return;
        }
        GuiMoveModule guiMove = dev.workutadlc.module.ModuleManager.getInstance().getGuiMove();
        boolean screenBlocks = mc.gui.screen() != null
                && (guiMove == null || !guiMove.isEnabled()
                || !guiMove.isAllowedScreen(mc.gui.screen())
                || !guiMove.isSprintAllowedInGui());
        if (screenBlocks) {
            if (forcedSprint) {
                mc.options.keySprint.setDown(false);
                forcedSprint = false;
            }
            return;
        }

        boolean hasFood = player.getFoodData().getFoodLevel() > minHunger.getInt() || player.getAbilities().mayfly;
        boolean forward = player.input != null && player.input.hasForwardImpulse();
        boolean airborneAllowed = keepInAir.get() || player.onGround();
        ScaffoldModule sc = dev.workutadlc.module.ModuleManager.getInstance().getScaffold();
        NoSlowModule noSlow = dev.workutadlc.module.ModuleManager.getInstance().getNoSlow();
        boolean usingSlow = player.isUsingItem() && (noSlow == null || !noSlow.shouldPreventSlowFlag(player));
        var aura = dev.workutadlc.module.ModuleManager.getInstance().getKillAura();
        boolean canSprint = forward
                && (aura == null || !aura.isResettingSprint(player))
                && hasFood
                && airborneAllowed
                && (sc == null || !sc.shouldSuppressSprint())
                && !player.isShiftKeyDown()
                && !player.horizontalCollision
                && !usingSlow
                && !player.isPassenger()
                && !player.hasEffect(MobEffects.BLINDNESS);

        if (canSprint) {
            mc.options.keySprint.setDown(true);
            forcedSprint = true;
        } else if (forcedSprint) {
            mc.options.keySprint.setDown(false);
            forcedSprint = false;
        }
    }
}
