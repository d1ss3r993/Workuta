package dev.workutadlc.module.impl.killaura;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public final class ShieldAwareAim extends AuraAimStrategy {
    final RotationAdjustment adjustment = new RotationAdjustment(this.controller.smoother().random());

    public ShieldAwareAim(AimEnvironment env) {
        super(env);
        this.hasTarget = true;
    }

    @Override
    public float yawSpeed() {
        return -1.0f;
    }

    @Override
    public float pitchSpeed() {
        return -1.0f;
    }

    @Override
    public boolean requiresRotation() {
        return true;
    }

    @Override
    protected void prepareAttack(Minecraft client, LocalPlayer player, LivingEntity livingEntity) {
        boolean shouldAttack = this.env.shouldAttack();
        boolean attackThroughShield = this.env.attackThroughShield();
        if (livingEntity != null
                && (!shouldAttack
                || !player.isUsingItem()
                || attackThroughShield && player.getUseItem().is(Items.SHIELD))) {
            if (this.controller.target() != livingEntity) {
                this.adjustment.reset();
            }

            Vec3 playerEyePosition = player.getEyePosition();
            AABB bounds = livingEntity.getBoundingBox();
            double attackRange = this.env.attackRange();
            boolean distanceToSqr =
                    bounds.distanceToSqr(playerEyePosition) <= attackRange * attackRange;
            if (distanceToSqr) {
                this.env.tryAttack(client, player, livingEntity);
            }

            boolean allowed = distanceToSqr && this.env.canStartAttack(client, player, livingEntity);
            boolean useShieldAim = allowed
                    || this.env.canAttack(client, player, livingEntity, 1.5f, 50, true, false, 1);
            Rotation rotation = AimRotation.playerRotation(player);
            Rotation targetRotation;
            if (useShieldAim) {
                Vec3 position = this.adjustment.aimPoint(bounds);
                Vec3 visiblePoint = distanceToSqr
                        ? Raycast.visiblePoint(
                                player,
                                playerEyePosition,
                                bounds,
                                attackRange,
                                position,
                                this.env.attackThroughWalls())
                        : position;
                targetRotation = Rotation.between(
                        playerEyePosition, visiblePoint != null ? visiblePoint : position
                );
            } else {
                targetRotation = this.adjustment.updateRotation(playerEyePosition, bounds);
            }

            Rotation smoothedRotation = this.controller.smoother().smooth(player, rotation, targetRotation);
            this.applyTarget(
                    livingEntity,
                    rotation,
                    smoothedRotation,
                    useShieldAim ? RotationPriority.FORCE : RotationPriority.DEFAULT
            );
            if (allowed) {
                this.canPerformAttack(client, player, livingEntity);
            }
        } else {
            this.controller.clearRotation(player);
            this.adjustment.reset();
        }
    }

    @Override
    protected void applyTarget(
            LivingEntity livingEntity,
            Rotation rotation,
            Rotation targetRotation,
            RotationPriority rotationPriority
    ) {
        this.controller.updateTarget(
                livingEntity,
                rotation,
                this.adjustment.adjustPitch(rotation, targetRotation),
                rotationPriority
        );
    }

    public float angleDelta(float amount, float pitchDelta) {
        return this.adjustment.angleDelta(amount, pitchDelta);
    }

    @Override
    public void startAiming() {
        this.adjustment.reset();
    }

    @Override
    public void tickAim(LocalPlayer player) {
        super.tickAim(player);
        this.adjustment.reset();
    }
}
