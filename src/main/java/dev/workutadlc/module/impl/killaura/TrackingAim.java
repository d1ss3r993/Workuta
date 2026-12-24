package dev.workutadlc.module.impl.killaura;

import dev.workutadlc.module.ModuleManager;
import dev.workutadlc.module.impl.AutoMaceModule;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.ClipContext.Block;
import net.minecraft.world.level.ClipContext.Fluid;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult.Type;
import net.minecraft.world.phys.Vec3;

public final class TrackingAim extends AuraAimStrategy {
    final AimPointSampler sampler = new AimPointSampler();
    int targetTicks = -1;

    public TrackingAim(AimEnvironment env) {
        super(env);
    }

    @Override
    public float yawSpeed() {
        return 25.0f;
    }

    @Override
    public float pitchSpeed() {
        return 25.0f;
    }

    @Override
    boolean shouldInterpolate() {
        return true;
    }

    @Override
    protected void prepareAttack(Minecraft client, LocalPlayer player, LivingEntity livingEntity) {
        if (livingEntity == null || !this.env.canRun()) {
            this.controller.clearRotation(player);
        } else if (this.targetTicks != player.tickCount) {
            this.targetTicks = player.tickCount;
            this.updateTracking(client, livingEntity, player);
            this.env.tryAttack(client, player, livingEntity);
            if (this.env.canStartAttack(client, player, livingEntity)) {
                this.canPerformAttack(client, player, livingEntity);
            }
        }
    }

    @Override
    protected boolean canPerformAttack(Minecraft client, LocalPlayer player, LivingEntity livingEntity) {
        if (!super.canPerformAttack(client, player, livingEntity)) {
            return false;
        }

        this.sampler.resetSampling(System::currentTimeMillis);
        return true;
    }

    void updateTracking(Minecraft client, LivingEntity livingEntity, LocalPlayer player) {
        Rotation rotation = this.env.isAvailable() ? this.currentRotation(player) : null;
        if (rotation == null) {
            rotation = playerRotation(player);
        }

        long nowMillis = System.currentTimeMillis();
        float deltaTracker = client.getDeltaTracker().getGameTimeDeltaPartialTick(false);
        AimSample aimSample = new AimSample(
                rotation,
                player.getEyePosition(deltaTracker),
                player.getEyePosition(),
                player.getBoundingBox(),
                player.getY(),
                livingEntity.position(),
                livingEntity.getBbHeight(),
                livingEntity.yo,
                livingEntity.getBoundingBox(),
                (float) this.env.attackRange(),
                isAirborne(player),
                attackDelay(player),
                this.controller.smoother().sensitivity()
        );
        AimStep aimStep = this.sampler.sample(aimSample, nowMillis);
        this.controller.updateTarget(
                livingEntity, rotation, aimStep.targetRotation(), RotationPriority.DEFAULT
        );
    }

    static boolean isAirborne(LocalPlayer player) {
        if (player.onGround()) {
            return false;
        }
        if (player.getMainHandItem().is(Items.MACE)) {
            return true;
        }
        AutoMaceModule autoMace = ModuleManager.getInstance().getAutoMace();
        return autoMace != null && autoMace.isActive();
    }

    static int attackDelay(LocalPlayer player) {
        float swingAnimation = player.getSwingAnimation(1.0f);
        return player.isSwinging() && swingAnimation > 0.0f && swingAnimation < 1.0f ? 1 : 0;
    }

    @Override
    public EntityHitResult hitResult(LocalPlayer player, LivingEntity livingEntity, Rotation rotation) {
        Vec3 playerEyePosition = player.getEyePosition();
        AABB bounds = livingEntity.getBoundingBox();
        double attackRange = this.env.attackRange();
        if (bounds.distanceToSqr(playerEyePosition) > attackRange * attackRange) {
            return null;
        }

        double value = (this.sampler.sampleRadius() - 1.0) * 0.5;
        bounds = bounds.inflate(
                bounds.getXsize() * value,
                bounds.getYsize() * value,
                bounds.getZsize() * value
        );
        Vec3 position = playerEyePosition.add(
                Vec3.directionFromRotation(rotation.pitch(), rotation.yaw()).scale(attackRange)
        );
        Vec3 clippedPoint = bounds.contains(playerEyePosition)
                ? playerEyePosition
                : bounds.clip(playerEyePosition, position).orElse(null);
        if (clippedPoint == null) {
            return null;
        }

        return !this.env.attackThroughWalls()
                && player.level().clip(
                        new ClipContext(
                                playerEyePosition,
                                clippedPoint,
                                Block.OUTLINE,
                                Fluid.NONE,
                                player
                        )
                ).getType() != Type.MISS
                ? null
                : new EntityHitResult(livingEntity, clippedPoint);
    }

    @Override
    public void tickAim(LocalPlayer player) {
        super.tickAim(player);
        this.startAiming();
    }

    @Override
    public void startAiming() {
        this.targetTicks = -1;
        this.sampler.reset();
    }
}
