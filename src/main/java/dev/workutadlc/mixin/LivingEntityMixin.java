package dev.workutadlc.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.workutadlc.module.ModuleManager;
import dev.workutadlc.module.impl.ElytraBoosterModule;
import dev.workutadlc.module.impl.NoJumpDelayModule;
import dev.workutadlc.module.impl.StepModule;
import dev.workutadlc.module.impl.ViewModelModule;
import dev.workutadlc.render.VisualStealth;
import dev.workutadlc.util.SilentRotationManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LivingEntity.class)
public final class LivingEntityMixin {
    @Shadow
    private int noJumpDelay;
    @Unique
    private boolean pulse$silentGlideApplied;
    @Unique
    private float pulse$savedGlideYaw;
    @Unique
    private float pulse$savedGlideYawO;
    @Unique
    private float pulse$savedGlidePitch;
    @Unique
    private float pulse$savedGlidePitchO;
    @Unique
    private boolean pulse$moveFixJumpApplied;
    @Unique
    private float pulse$savedJumpYaw;
    @Unique
    private float pulse$savedJumpYawO;

    @Inject(method = "aiStep", at = @At("HEAD"))
    private void pulse$clearJumpDelay(CallbackInfo ci) {
        if (!((Object) this instanceof LocalPlayer)) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && (Object) this == mc.player) {
            NoJumpDelayModule mod = ModuleManager.getInstance().getNoJumpDelay();
            if (mod != null && mod.isEnabled()) {
                int target = mod.getTargetDelay();
                if (this.noJumpDelay > target) {
                    this.noJumpDelay = target;
                }
            }
        }
    }

    @Inject(method = "getModifiedSwingDuration", at = @At("RETURN"), cancellable = true)
    private void pulse$scaleSwingDuration(SwingAnimation animation, CallbackInfoReturnable<Integer> cir) {
        if (!((Object) this instanceof LocalPlayer) || VisualStealth.isWorldVisualSuppressed()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && (Object) this == mc.player) {
            ViewModelModule vm = ModuleManager.getInstance().getViewModel();
            if (vm != null && vm.isEnabled()) {
                cir.setReturnValue(vm.computeSwingDuration(cir.getReturnValue()));
            }
        }
    }

    @Inject(method = "updateFallFlyingMovement", at = @At("HEAD"))
    private void pulse$applySilentGlideAngles(Vec3 velocity, CallbackInfoReturnable<Vec3> cir) {
        if (!((Object) this instanceof LocalPlayer self)) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player != self) {
            return;
        }
        float[] rot = SilentRotationManager.resolveActiveFlightRotation();
        if (rot == null) {
            return;
        }
        float tgtYaw = rot[0];
        float tgtPitch = rot[1];
        pulse$savedGlideYaw = self.getYRot();
        pulse$savedGlideYawO = self.yRotO;
        pulse$savedGlidePitch = self.getXRot();
        pulse$savedGlidePitchO = self.xRotO;
        self.setYRot(tgtYaw);
        self.yRotO = tgtYaw;
        self.setXRot(tgtPitch);
        self.xRotO = tgtPitch;
        pulse$silentGlideApplied = true;
    }

    @Inject(method = "updateFallFlyingMovement", at = @At("RETURN"))
    private void pulse$restoreSilentGlideAngles(Vec3 velocity, CallbackInfoReturnable<Vec3> cir) {
        if (!pulse$silentGlideApplied || !((Object) this instanceof LocalPlayer self)) {
            pulse$silentGlideApplied = false;
            return;
        }
        self.setYRot(pulse$savedGlideYaw);
        self.yRotO = pulse$savedGlideYawO;
        self.setXRot(pulse$savedGlidePitch);
        self.xRotO = pulse$savedGlidePitchO;
        pulse$silentGlideApplied = false;
    }

    @ModifyReturnValue(method = "updateFallFlyingMovement", at = @At("RETURN"))
    private Vec3 pulse$applyElytraBoosterGliding(Vec3 velocity) {
        if (!((Object) this instanceof LocalPlayer self)) {
            return velocity;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player != self || mc.level == null) {
            return velocity;
        }
        ElytraBoosterModule booster = ModuleManager.getInstance().getElytraBooster();
        if (booster != null && booster.isEnabled()) {
            return booster.handleGlidingVelocity(velocity);
        }
        return velocity;
    }

    @Inject(method = "jumpFromGround", at = @At("HEAD"))
    private void pulse$applyMoveFixJumpYaw(CallbackInfo ci) {
        if (!((Object) this instanceof LocalPlayer self)) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player != self) {
            return;
        }
        Float targetJumpYaw = SilentRotationManager.resolveMoveFixYaw(self);
        if (targetJumpYaw == null) {
            return;
        }
        pulse$savedJumpYaw = self.getYRot();
        pulse$savedJumpYawO = self.yRotO;
        self.setYRot(targetJumpYaw);
        self.yRotO = targetJumpYaw;
        pulse$moveFixJumpApplied = true;
    }

    @Inject(method = "jumpFromGround", at = @At("RETURN"))
    private void pulse$restoreMoveFixJumpYaw(CallbackInfo ci) {
        if (!pulse$moveFixJumpApplied || !((Object) this instanceof LocalPlayer self)) {
            pulse$moveFixJumpApplied = false;
            return;
        }
        self.setYRot(pulse$savedJumpYaw);
        self.yRotO = pulse$savedJumpYawO;
        pulse$moveFixJumpApplied = false;
    }

    @Inject(method = "maxUpStep", at = @At("RETURN"), cancellable = true)
    private void pulse$applyStepHeight(CallbackInfoReturnable<Float> cir) {
        if (!((Object) this instanceof LocalPlayer self) || VisualStealth.isWorldVisualSuppressed()) {
            return;
        }
        StepModule step = ModuleManager.getInstance().getStep();
        if (step != null && step.isEnabled()) {
            float vanilla = cir.getReturnValueF();
            float resolved = step.getStepHeight(self, vanilla);
            if (resolved > vanilla) {
                cir.setReturnValue(resolved);
            }
        }
    }
}
