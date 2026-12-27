package dev.workutadlc.mixin;

import dev.workutadlc.event.FireworkBoostEvent;
import dev.workutadlc.module.ModuleManager;
import dev.workutadlc.module.impl.ElytraBoosterModule;
import dev.workutadlc.util.SilentRotationManager;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.FireworkRocketEntity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Steers firework acceleration along active silent rotations (ElytraTarget)
 * and applies ElytraBooster's FireworkBoostEvent (ReallyWorld/GroundedGrim/BravoHvH/Custom).
 */
@Mixin(FireworkRocketEntity.class)
public final class FireworkRocketEntityMixin {
    @Shadow
    private LivingEntity attachedToEntity;

    @Unique
    private boolean pulse$silentAngleApplied;
    @Unique
    private float pulse$savedYRot;
    @Unique
    private float pulse$savedXRot;
    @Unique
    private Vec3 pulse$boostRotation;

    @Inject(
            method = "tick()V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/entity/LivingEntity;getLookAngle()Lnet/minecraft/world/phys/Vec3;",
                    shift = At.Shift.BEFORE
            )
    )
    private void pulse$applySilentRocketAngle(CallbackInfo ci) {
        pulse$boostRotation = null;
        if (!(this.attachedToEntity instanceof LocalPlayer player)) {
            return;
        }
        SilentRotationManager.recordOwnFireworkBoost(player.getId(), player.tickCount);
        float[] rot = SilentRotationManager.resolveActiveFlightRotation();
        if (rot == null) {
            return;
        }
        pulse$savedYRot = player.getYRot();
        pulse$savedXRot = player.getXRot();
        player.setYRot(rot[0]);
        player.setXRot(rot[1]);
        pulse$silentAngleApplied = true;
    }

    @Inject(
            method = "tick()V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/entity/LivingEntity;getLookAngle()Lnet/minecraft/world/phys/Vec3;",
                    shift = At.Shift.AFTER
            )
    )
    private void pulse$captureRocketAngle(CallbackInfo ci) {
        if (!(this.attachedToEntity instanceof LocalPlayer player)) {
            return;
        }
        // The entity riding the rocket supplies its direction. The rocket's own
        // rotation can still point at its initial heading for several frames.
        pulse$boostRotation = player.getLookAngle();
        if (pulse$silentAngleApplied) {
            player.setYRot(pulse$savedYRot);
            player.setXRot(pulse$savedXRot);
            pulse$silentAngleApplied = false;
        }
    }

    @Redirect(
            method = "tick()V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/phys/Vec3;add(DDD)Lnet/minecraft/world/phys/Vec3;",
                    ordinal = 0
            )
    )
    private Vec3 pulse$applyElytraBoosterBoost(Vec3 velocity, double dx, double dy, double dz) {
        LivingEntity attached = this.attachedToEntity;
        // Keep vanilla physics on the integrated server and when no boost override is enabled.
        if (!(attached instanceof LocalPlayer)) return velocity.add(dx,dy,dz);
        ElytraBoosterModule booster = ModuleManager.getInstance().getElytraBooster();
        if (booster == null || !booster.isEnabled()) return velocity.add(dx,dy,dz);
        Vec3 rotation = this.pulse$boostRotation;
        if (rotation == null) {
            rotation = new Vec3(dx, dy, dz);
        }
        FireworkBoostEvent event = new FireworkBoostEvent(attached, 1.5F, 1.5F, 1.5F);
        event.setLookVector(rotation);
        event.setCurrentVelocity(velocity);
        booster.handleFireworkBoost(event);
        Vec3 replaced = event.getReplacementVelocity();
        if (replaced != null) {
            return replaced;
        }
        Vec3 look = event.getLookVector() != null ? event.getLookVector() : rotation;
        return velocity.add(
                look.x * 0.1 + (look.x * (double) event.getBoostX() - velocity.x) * 0.5,
                look.y * 0.1 + (look.y * (double) event.getBoostY() - velocity.y) * 0.5,
                look.z * 0.1 + (look.z * (double) event.getBoostZ() - velocity.z) * 0.5
        );
    }
}
