package dev.workutadlc.module.impl.killaura;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

public final class InterpolatedAim extends AuraAimStrategy {
    final AimPointTracker tracker = new AimPointTracker();
    LocalPlayer trackedPlayer;
    float progress;
    int elapsedTicks = -1;

    public InterpolatedAim(AimEnvironment env) {
        super(env);
    }

    @Override
    public float yawSpeed() {
        return 55.0f;
    }

    @Override
    public float pitchSpeed() {
        return 90.0f;
    }

    @Override
    boolean shouldInterpolate() {
        return true;
    }

    @Override
    boolean shouldTrack() {
        return false;
    }

    @Override
    protected void prepareAttack(Minecraft client, LocalPlayer player, LivingEntity livingEntity) {
        if (this.trackedPlayer != player) {
            if (this.trackedPlayer != null) {
                this.tickAim(this.trackedPlayer);
            }

            this.trackedPlayer = player;
            this.progress = player.yBodyRot;
        }

        if (livingEntity == null || !this.env.canRun()) {
            this.controller.clearRotation(player);
            this.resetInterpolation(player);
        } else if (this.elapsedTicks != player.tickCount) {
            this.elapsedTicks = player.tickCount;
            Vec3 playerEyePosition = player.getEyePosition();
            Vec3 position = AimPointTracker.aimPoint(
                    playerEyePosition,
                    livingEntity.getBoundingBox(),
                    (float) this.env.attackRange()
            );
            Rotation rotation = new Rotation(
                    Rotation.yawTo(playerEyePosition, position),
                    Rotation.pitchTo(playerEyePosition, position)
            );
            Rotation targetRotation = this.env.isAvailable() ? this.currentRotation(player) : null;
            if (targetRotation == null) {
                targetRotation = playerRotation(player);
            }

            Rotation trackedRotation = this.tracker.step(
                    targetRotation,
                    rotation,
                    player.getAttackStrengthScale(0.5f),
                    client.options.sensitivity().get().floatValue(),
                    Math.random(),
                    Math.random()
            );
            this.controller.updateTarget(
                    livingEntity, targetRotation, trackedRotation, RotationPriority.DEFAULT
            );
            this.resetInterpolation(player);
            this.env.tryAttack(client, player, livingEntity);
            if (this.env.canStartAttack(client, player, livingEntity)) {
                this.canPerformAttack(client, player, livingEntity);
            }
        }
    }

    public void resetInterpolation(LocalPlayer player) {
        if (this.trackedPlayer == player) {
            Rotation rotation = this.currentRotation(player);
            if (rotation != null) {
                player.yHeadRot = rotation.yaw();
            }

            player.yBodyRot = player.yBodyRotO = this.progress;
        }
    }

    @Override
    public EntityHitResult hitResult(LocalPlayer player, LivingEntity livingEntity, Rotation rotation) {
        if (!this.tracker.aligned()) {
            return null;
        }

        Vec3 playerEyePosition = player.getEyePosition();
        AABB bounds = livingEntity.getBoundingBox();
        double attackRange = this.env.attackRange();
        if (bounds.distanceToSqr(playerEyePosition) > attackRange * attackRange) {
            return null;
        }

        Vec3 position = AimPointTracker.aimPoint(playerEyePosition, bounds, (float) attackRange);
        return !this.env.attackThroughWalls()
                && !Raycast.unobstructed(player, playerEyePosition, position, this::ignoresBlock)
                ? null
                : new EntityHitResult(livingEntity, position);
    }

    @Override
    public void tickAim(LocalPlayer player) {
        super.tickAim(player);
        this.tracker.reset();
        this.trackedPlayer = null;
        this.progress = 0.0f;
        this.elapsedTicks = -1;
    }
}
