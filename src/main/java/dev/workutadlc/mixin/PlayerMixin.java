package dev.workutadlc.mixin;

import dev.workutadlc.module.ModuleManager;
import dev.workutadlc.module.impl.NoPushModule;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Cancels fluid pushing on Player (MC's Player.isPushedByFluid overrides Entity without calling super).
 */
@Mixin(Player.class)
public final class PlayerMixin {
    @Inject(method = "isPushedByFluid", at = @At("HEAD"), cancellable = true)
    private void pulse$cancelPlayerFluidPush(CallbackInfoReturnable<Boolean> cir) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || (Object) this != mc.player) {
            return;
        }
        NoPushModule noPush = ModuleManager.getInstance().getNoPush();
        if (noPush != null && noPush.isEnabled() && noPush.isWater()) {
            cir.setReturnValue(false);
        }
    }
}
