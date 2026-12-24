package dev.workutadlc.module.impl.killaura;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

public final class AdaptiveAim extends AuraAimStrategy {
    boolean active = true;
    final RotationTransform transform = (rotation, targetRotation) -> {
        float yaw = targetRotation.yaw();
        float pitch = targetRotation.pitch();
        LocalPlayer localPlayer = Minecraft.getInstance().player;
        if (!this.active && localPlayer != null) {
            if (localPlayer.hurtTime == 1) {
                yaw = rotation.yaw() + 0.1f;
                pitch = rotation.pitch() + 0.1f;
            } else if (localPlayer.hurtTime > 1) {
                RotationRandom rotationRandom = this.controller.smoother().random();
                yaw += rotationRandom.sampleFloat(-0.5f, 0.5f);
                pitch += rotationRandom.sampleFloat(-0.5f, 0.5f);
            }
        }

        return new Rotation(yaw, pitch);
    };

    public AdaptiveAim(AimEnvironment env) {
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
    public RotationTransform rotationTransform() {
        return this.transform;
    }

    @Override
    public float angleYaw(Vec3 vector, Vec3 position) {
        LocalPlayer player = Minecraft.getInstance().player;
        return this.active && player != null
                ? playerRotation(player).yaw()
                : super.angleYaw(vector, position);
    }

    @Override
    public float anglePitch(Vec3 vector, Vec3 position) {
        LocalPlayer player = Minecraft.getInstance().player;
        return this.active && player != null
                ? playerRotation(player).pitch()
                : super.anglePitch(vector, position);
    }

    @Override
    protected void prepareAttack(Minecraft client, LocalPlayer player, LivingEntity livingEntity) {
        this.env.tryAttack(client, player, livingEntity);
        this.updateRotations(player, livingEntity, RotationPriority.DEFAULT);
        if (livingEntity != null && this.env.canStartAttack(client, player, livingEntity)) {
            this.active = false;
            this.updateRotations(player, livingEntity, RotationPriority.FORCE);
            this.canPerformAttack(client, player, livingEntity);
        } else {
            this.active = true;
        }
    }

    @Override
    public void tickAim(LocalPlayer player) {
        super.tickAim(player);
        this.active = true;
    }

    @Override
    public void startAiming() {
        this.active = true;
    }
}
