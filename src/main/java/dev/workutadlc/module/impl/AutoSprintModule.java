package dev.workutadlc.module.impl;

import dev.workutadlc.bind.Bind;
import dev.workutadlc.event.MovementInput;
import dev.workutadlc.module.Category;
import dev.workutadlc.module.ModuleManager;
import dev.workutadlc.module.Module;
import dev.workutadlc.module.setting.BooleanSetting;
import dev.workutadlc.module.setting.NumberSetting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.effect.MobEffects;

/**
 * Request sprint on the current movement sample without changing the physical key or its toggle.
 */
public final class AutoSprintModule extends Module {
    private final NumberSetting minHunger = addSetting(new NumberSetting(
            "Min Hunger", "Minimum food level required to sprint", 0.0, 20.0, 1.0, 6.0, ""
    ));
    private final BooleanSetting keepInAir = addSetting(new BooleanSetting(
            "Keep In Air", "Continue sprinting while airborne", true
    ));

    private final BooleanSetting keepSprint = addSetting(new BooleanSetting(
            "Keep Sprint", "Preserve sprint and horizontal momentum on hit", false
    ));

    public boolean keepSprintOnHit(LocalPlayer player) {
        return isEnabled() && keepSprint.get() && player.isSprinting();
    }

    public AutoSprintModule() {
        super("auto_sprint", "AutoSprint", "Sprint automatically when moving forward",
                Category.MOVEMENT, Bind.NONE, false);
    }

    static boolean wantsSprint(MovementInput input, boolean onGround, boolean keepInAir,
                               int food, int threshold, boolean mayFly) {
        return !input.isCancelled() && !input.isSneaking() && !input.isSprinting()
                && input.getForwardImpulse() > 0.0f && !input.isBackwardPressed()
                && (keepInAir || onGround) && (mayFly || food > threshold);
    }

    @Override
    public void onMovementInput(MovementInput input) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.gui == null || mc.player == null) return;
        LocalPlayer player = mc.player;
        if (!wantsSprint(input, player.onGround(), keepInAir.get(), player.getFoodData().getFoodLevel(),
                minHunger.getInt(), player.getAbilities().mayfly)
                || !player.isAlive() || player.isPassenger() || player.hasEffect(MobEffects.BLINDNESS)) {
            return;
        }

        ModuleManager modules = ModuleManager.getInstance();
        GuiMoveModule guiMove = modules.getGuiMove();
        if (mc.gui.screen() != null && (guiMove == null || !guiMove.isEnabled()
                || !guiMove.isAllowedScreen(mc.gui.screen()) || !guiMove.isSprintAllowedInGui())) {
            return;
        }
        ScaffoldModule scaffold = modules.getScaffold();
        if (scaffold != null && scaffold.shouldSuppressSprint()) return;
        NoSlowModule noSlow = modules.getNoSlow();
        if (player.isUsingItem() && (noSlow == null || !noSlow.shouldPreventSlowFlag(player))) return;

        // LocalPlayer handles collision, double-taps and the vanilla restart after a hit.
        input.setSprinting(true);
    }
}
