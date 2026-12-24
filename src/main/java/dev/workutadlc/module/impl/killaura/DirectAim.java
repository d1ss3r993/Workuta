package dev.workutadlc.module.impl.killaura;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.EntityHitResult;

public final class DirectAim extends AuraAimStrategy {
    boolean active;
    final RotationTransform transform = (currentRotation, targetRotation) -> {
        float yaw = targetRotation.yaw();
        float pitch = targetRotation.pitch();
        LocalPlayer localPlayer = Minecraft.getInstance().player;
        if (!this.active && localPlayer != null) {
            RotationRandom rotationRandom = this.controller.smoother().random();
            yaw += (float) (Math.sin(localPlayer.tickCount) * 3.0);
            pitch += (float) Math.cos(localPlayer.tickCount) * 0.5f;
            yaw += rotationRandom.sampleFloat(-0.5f, 0.5f);
            pitch += rotationRandom.sampleFloat(-0.5f, 0.5f);
        }

        return new Rotation(yaw, pitch);
    };

    public DirectAim(AimEnvironment env) {
        super(env);
        this.hasTarget = false;
    }

    @Override
    public float yawSpeed() {
        return 52.0f;
    }

    @Override
    public float pitchSpeed() {
        if (this.controller.priority() == RotationPriority.FORCE) {
            LivingEntity livingEntity = this.env.target();
            Rotation controllerCurrentRotation = this.controller.currentRotation();
            LocalPlayer player = Minecraft.getInstance().player;
            if (livingEntity != null && controllerCurrentRotation != null && player != null) {
                EntityHitResult entityHit = Raycast.findHit(
                        player,
                        livingEntity,
                        player.getEyePosition(1.0f),
                        controllerCurrentRotation,
                        this.env.attackRange(),
                        this.env.attackThroughWalls(),
                        this::ignoresBlock
                );
                if (entityHit == null) {
                    return -1.0f;
                }
            }
        }

        return 5.0f;
    }

    @Override
    public RotationTransform rotationTransform() {
        return this.transform;
    }

    @Override
    protected void prepareAttack(Minecraft client, LocalPlayer player, LivingEntity livingEntity) {
        this.env.tryAttack(client, player, livingEntity);
        this.updateRotations(player, livingEntity, RotationPriority.DEFAULT);
        if (livingEntity != null && this.env.canStartAttack(client, player, livingEntity)) {
            this.active = true;
            this.updateRotations(player, livingEntity, RotationPriority.FORCE);
            this.canPerformAttack(client, player, livingEntity);
        } else {
            this.active = false;
        }
    }

    @Override
    public void startAiming() {
        this.active = false;
    }
}
