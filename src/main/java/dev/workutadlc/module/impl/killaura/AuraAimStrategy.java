package dev.workutadlc.module.impl.killaura;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

public abstract class AuraAimStrategy implements RotationStrategy {
    protected final AimEnvironment env;
    protected final RotationController controller;
    protected boolean hasTarget;

    protected AuraAimStrategy(AimEnvironment env) {
        this.env = env;
        this.controller = new RotationController(this);
    }

    public RotationController rotationController() {
        return this.controller;
    }

    public boolean hasTarget() {
        return this.hasTarget;
    }

    public boolean requiresRotation() {
        return false;
    }

    boolean shouldInterpolate() {
        return this.requiresRotation();
    }

    boolean shouldTrack() {
        return true;
    }

    public EntityHitResult hitResult(LocalPlayer player, LivingEntity livingEntity, Rotation rotation) {
        Vec3 playerEyePosition = player.getEyePosition();
        AABB bounds = livingEntity.getBoundingBox();
        if (bounds.contains(playerEyePosition)) {
            return new EntityHitResult(livingEntity, playerEyePosition);
        } else if (livingEntity.getRootVehicle() == player.getRootVehicle()) {
            return null;
        } else {
            Vec3 position = playerEyePosition.add(
                    Vec3.directionFromRotation(rotation.pitch(), rotation.yaw()).scale(this.env.attackRange())
            );
            Vec3 rayEnd = bounds.clip(playerEyePosition, position).orElse(null);
            return rayEnd != null
                    && (this.env.attackThroughWalls()
                    || Raycast.unobstructed(player, playerEyePosition, rayEnd, this::ignoresBlock))
                    ? new EntityHitResult(livingEntity, rayEnd)
                    : null;
        }
    }

    public void updateAim() {
    }

    public void tickAim(LocalPlayer player) {
        this.controller.clearRotation(player);
    }

    public void startAiming() {
    }

    public final void updateTarget(Minecraft client, LocalPlayer player, LivingEntity livingEntity) {
        if (livingEntity != null
                && this.shouldTrack()
                && this.env.hasSword(player)
                && this.env.canRun()) {
            boolean canStartAttack = this.env.canStartAttack(client, player, livingEntity);
            Rotation rotation = this.env.isAvailable()
                    ? AimRotation.playerRotation(player)
                    : new Rotation(player.getYRot(), player.getXRot());
            Rotation predictedRotation = MovementPrediction.predictRotation(
                    rotation,
                    player.getEyePosition(),
                    player.getDeltaMovement(),
                    livingEntity.getBoundingBox(),
                    livingEntity.position().subtract(livingEntity.xo, livingEntity.yo, livingEntity.zo),
                    canStartAttack,
                    this.env.attackRange(),
                    this.controller.smoother().sensitivityStep()
            );
            this.applyTarget(
                    livingEntity,
                    rotation,
                    predictedRotation,
                    canStartAttack ? RotationPriority.FORCE : RotationPriority.DEFAULT
            );
            if (canStartAttack) {
                this.canPerformAttack(client, player, livingEntity);
            }
        } else {
            this.prepareAttack(client, player, livingEntity);
        }
    }

    protected void applyTarget(
            LivingEntity livingEntity,
            Rotation rotation,
            Rotation targetRotation,
            RotationPriority rotationPriority
    ) {
        this.controller.updateTarget(livingEntity, rotation, targetRotation, rotationPriority);
    }

    protected abstract void prepareAttack(Minecraft client, LocalPlayer player, LivingEntity livingEntity);

    protected void updateRotations(LocalPlayer player, Entity entity, RotationPriority rotationPriority) {
        if (this.env.canRun()) {
            this.controller.trackTarget(player, entity, rotationPriority);
        }
    }

    protected boolean canPerformAttack(Minecraft client, LocalPlayer player, LivingEntity livingEntity) {
        return this.env.canPerformAttack(client, player, livingEntity, this.controller, this);
    }

    @Override
    public RotationMode rotationMode() {
        return this.env.rotationMode();
    }

    @Override
    public boolean smoothRotation() {
        return this.env.smoothRotation();
    }

    @Override
    public float speedFactor() {
        return this.env.speedFactor();
    }

    @Override
    public boolean canRotate() {
        return !this.env.attackThroughWalls();
    }

    protected int smoothingSteps() {
        return 8;
    }

    @Override
    public AimRay aimRay(LocalPlayer player, Entity entity, Rotation rotation) {
        var positions = Raycast.samplePoints(
                player,
                entity,
                entity.getBoundingBox(),
                this.smoothingSteps(),
                this.env.attackRange(),
                true,
                this::ignoresBlock
        );
        Vec3 vector = player.getEyePosition(1.0f);
        Rotation rotationNormalized = rotation.normalized();
        Vec3 position = entity.getEyePosition(1.0f);
        double value = Double.MAX_VALUE;

        for (Vec3 aimPoint : positions) {
            Rotation aimRotation = Rotation.between(vector, aimPoint);
            double angleDistance = this.angleDistance(aimPoint, rotationNormalized, aimRotation);
            if (angleDistance < value) {
                value = angleDistance;
                position = aimPoint;
            }
        }

        return AimRay.at(position);
    }

    protected double angleDistance(Vec3 vector, Rotation rotation, Rotation targetRotation) {
        return Rotation.angleDistance(rotation.yaw(), targetRotation.yaw())
                + Rotation.distance(rotation.pitch(), targetRotation.pitch());
    }

    protected static Rotation playerRotation(LocalPlayer player) {
        return AimRotation.playerRotation(player);
    }

    public Rotation currentRotation(LocalPlayer player) {
        return AimRotation.controller() == this.controller
                ? this.controller.currentRotation()
                : null;
    }
}
