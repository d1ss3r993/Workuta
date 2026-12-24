package dev.workutadlc.mixin;

import dev.workutadlc.event.PlayerSync;
import dev.workutadlc.module.ModuleManager;
import dev.workutadlc.module.impl.AirStuckModule;
import dev.workutadlc.module.impl.NoSlowModule;
import dev.workutadlc.util.SilentRotationManager;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LocalPlayer.class)
public final class LocalPlayerMixin {
    @Unique
    private boolean pulse$silentPitchApplied;
    @Unique
    private float pulse$savedXRot;
    @Unique
    private float pulse$savedXRotO;
    @Unique
    private boolean pulse$silentYawApplied;
    @Unique
    private float pulse$savedYRot;
    @Unique
    private float pulse$savedYRotO;
    @Unique
    private PlayerSync pulse$activeSync;

    @Inject(method = "move", at = @At("HEAD"), cancellable = true)
    private void pulse$cancelAirStuckMove(MoverType type, Vec3 movement, CallbackInfo ci) {
        AirStuckModule airStuck = ModuleManager.getInstance().getAirStuck();
        if (airStuck != null && airStuck.shouldCancelMove()) {
            LocalPlayer self = (LocalPlayer) (Object) this;
            self.setDeltaMovement(Vec3.ZERO);
            ci.cancel();
        }
    }

    @Inject(method = "sendPosition", at = @At("HEAD"), cancellable = true)
    private void pulse$applySilentPitchDown(CallbackInfo ci) {
        LocalPlayer self = (LocalPlayer) (Object) this;
        PlayerSync sync = new PlayerSync(self.position(), self.getYRot(), self.getXRot(), self.onGround());
        ModuleManager.getInstance().dispatchSyncPosition(self, sync);
        if (sync.isCancelled()) {
            pulse$activeSync = null;
            ci.cancel();
            return;
        }
        pulse$activeSync = sync;

        float[] activeRot = SilentRotationManager.resolveActiveRotation(self);
        SilentRotationManager.recordTick(self, activeRot);
        AirStuckModule airStuck = ModuleManager.getInstance().getAirStuck();
        if (airStuck != null && airStuck.shouldCancelSendPosition()) {
            pulse$activeSync = null;
            ci.cancel();
            return;
        }
        if (activeRot != null) {
            float refYaw = SilentRotationManager.hasLastPacketRotation()
                    ? SilentRotationManager.getLastPacketYaw()
                    : self.getYRot();
            float continuousYaw = SilentRotationManager.unwrapContinuousYaw(activeRot[0], refYaw);
            float safePitch = Mth.clamp(activeRot[1], -89.5f, 89.5f);
            pulse$savedXRot = self.getXRot();
            pulse$savedXRotO = self.xRotO;
            pulse$savedYRot = self.getYRot();
            pulse$savedYRotO = self.yRotO;
            self.setYRot(continuousYaw);
            self.setXRot(safePitch);
            pulse$silentYawApplied = true;
            pulse$silentPitchApplied = true;
            SilentRotationManager.recordPacketRotation(continuousYaw, safePitch);
        } else {
            SilentRotationManager.recordPacketRotation(self.getYRot(), self.getXRot());
        }
    }

    @Redirect(
            method = "sendPosition",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;position()Lnet/minecraft/world/phys/Vec3;")
    )
    private Vec3 pulse$overrideSyncPosition(LocalPlayer player) {
        PlayerSync sync = this.pulse$activeSync;
        if (sync != null && sync.hasPositionOverride()) {
            return sync.getPosition();
        }
        return player.position();
    }

    @Redirect(
            method = "sendPosition",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;getYRot()F")
    )
    private float pulse$overrideSyncYaw(LocalPlayer player) {
        PlayerSync sync = this.pulse$activeSync;
        if (sync != null && sync.hasYawOverride()) {
            return sync.getYaw();
        }
        return player.getYRot();
    }

    @Redirect(
            method = "sendPosition",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;getXRot()F")
    )
    private float pulse$overrideSyncPitch(LocalPlayer player) {
        PlayerSync sync = this.pulse$activeSync;
        if (sync != null && sync.hasPitchOverride()) {
            return sync.getPitch();
        }
        return player.getXRot();
    }

    @Inject(method = "sendPosition", at = @At("RETURN"))
    private void pulse$restoreSilentPitch(CallbackInfo ci) {
        LocalPlayer self = (LocalPlayer) (Object) this;
        if (pulse$silentPitchApplied) {
            self.setXRot(pulse$savedXRot);
            self.xRotO = pulse$savedXRotO;
            pulse$silentPitchApplied = false;
        }
        if (pulse$silentYawApplied) {
            self.setYRot(pulse$savedYRot);
            self.yRotO = pulse$savedYRotO;
            pulse$silentYawApplied = false;
        }
        PlayerSync sync = pulse$activeSync;
        if (sync != null) {
            boolean positionMatched = self.position().distanceToSqr(sync.getPosition()) < 1.0E-10;
            pulse$activeSync = null;
            ModuleManager.getInstance().dispatchSyncPositionPost(self, sync, positionMatched);
        }
    }

    @Inject(method = "itemUseSpeedMultiplier", at = @At("RETURN"), cancellable = true)
    private void pulse$noSlowItemMultiplier(CallbackInfoReturnable<Float> cir) {
        NoSlowModule noSlow = ModuleManager.getInstance().getNoSlow();
        if (noSlow != null && noSlow.isEnabled()) {
            LocalPlayer self = (LocalPlayer) (Object) this;
            float modded = noSlow.computeItemUseSpeedMultiplier(self, cir.getReturnValueF());
            if (Math.abs(modded - cir.getReturnValueF()) > 1e-4f) {
                cir.setReturnValue(modded);
            }
        }
    }

    @Inject(method = "isSlowDueToUsingItem", at = @At("HEAD"), cancellable = true)
    private void pulse$noSlowSprintFlag(CallbackInfoReturnable<Boolean> cir) {
        NoSlowModule noSlow = ModuleManager.getInstance().getNoSlow();
        if (noSlow != null && noSlow.shouldPreventSlowFlag((LocalPlayer) (Object) this)) {
            cir.setReturnValue(false);
        }
    }
}
