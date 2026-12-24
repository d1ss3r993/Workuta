package dev.workutadlc.mixin;

import dev.workutadlc.module.ModuleManager;
import dev.workutadlc.module.impl.NoPushModule;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.FishingHook;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Cancels fishing rod hook pull impulse when NoPush ("Удочки") is active.
 */
@Mixin(FishingHook.class)
public final class FishingHookMixin {
    @Inject(method = "pullEntity", at = @At("HEAD"), cancellable = true)
    private void pulse$cancelRodPull(Entity entity, CallbackInfo ci) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null || entity == null) {
            return;
        }
        if (entity != mc.player && entity.getId() != mc.player.getId()) {
            return;
        }
        NoPushModule noPush = ModuleManager.getInstance().getNoPush();
        if (noPush != null && noPush.isEnabled() && noPush.isFishingRods()) {
            ci.cancel();
        }
    }

    @Inject(method = "handleEntityEvent", at = @At("HEAD"), cancellable = true)
    private void pulse$cancelRodReelEvent(byte id, CallbackInfo ci) {
        if (id != 31) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null) {
            return;
        }
        Entity hooked = ((FishingHook) (Object) this).getHookedIn();
        if (hooked == null || (hooked != mc.player && hooked.getId() != mc.player.getId())) {
            return;
        }
        NoPushModule noPush = ModuleManager.getInstance().getNoPush();
        if (noPush != null && noPush.isEnabled() && noPush.isFishingRods()) {
            ci.cancel();
        }
    }
}
