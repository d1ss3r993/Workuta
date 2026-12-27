package dev.workutadlc.mixin;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import dev.workutadlc.module.ModuleManager;
import dev.workutadlc.module.impl.DragonFlyModule;
import dev.workutadlc.module.impl.NoPushModule;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Cancels fluid pushing on Player and applies DragonFly creative flight velocity.
 */
@Mixin(Player.class)
public final class PlayerMixin {
    @WrapWithCondition(method = "causeExtraKnockback", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/player/Player;setDeltaMovement(Lnet/minecraft/world/phys/Vec3;)V"))
    private boolean workuta$applyHitSlowdown(Player player, Vec3 movement) {
        return !workuta$keepSprint(player);
    }

    @WrapWithCondition(method = "causeExtraKnockback", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/player/Player;setSprinting(Z)V"))
    private boolean workuta$applySprintChange(Player player, boolean sprint) {
        return sprint || !workuta$keepSprint(player);
    }

    private static boolean workuta$keepSprint(Player player) {
        if (!(player instanceof LocalPlayer local) || local != Minecraft.getInstance().player) return false;
        var auto = ModuleManager.getInstance().getAutoSprint();
        return auto != null && auto.keepSprintOnHit(local);
    }


    @Inject(
            method = "travel",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/entity/Avatar;travel(Lnet/minecraft/world/phys/Vec3;)V",
                    ordinal = 1
            )
    )
    private void pulse$dragonFlyTravel(Vec3 movement, CallbackInfo ci) {
        Player self = (Player) (Object) this;
        if (!(self instanceof LocalPlayer player) || player != Minecraft.getInstance().player || player.input == null) {
            return;
        }
        DragonFlyModule dragon = ModuleManager.getInstance().getDragonFly();
        if (dragon != null && dragon.isEnabled()) {
            Vec3 modified = dragon.modifyTravelVelocity(
                    player.getDeltaMovement(),
                    player.getYRot(),
                    player.input.getMoveVector(),
                    player.input.keyPresses,
                    player.getAbilities().getFlyingSpeed(),
                    player.isSprinting(),
                    dragon.getSpeedXZSetting().getFloat(),
                    dragon.getSpeedYSetting().getFloat()
            );
            player.setDeltaMovement(modified);
        }
    }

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
