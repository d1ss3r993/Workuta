package dev.workutadlc.module.impl.killaura;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * Custom KillAura rotation: curve-driven yaw/pitch gain, distance-driven speed and phase noise,
 * targeting a rotating multi-point cloud sampled across the selected hitbox zones.
 */
public final class CustomAim extends AuraAimStrategy {
    public CustomAim(AimEnvironment env) {
        super(env);
        this.hasTarget = true;
    }

    @Override
    boolean shouldTrack() { return false; }

    @Override
    public float yawSpeed() {
        return -1.0f;
    }

    @Override
    public float pitchSpeed() {
        return -1.0f;
    }

    @Override
    protected void prepareAttack(Minecraft client, LocalPlayer player, LivingEntity livingEntity) {
        this.env.tryAttack(client, player, livingEntity);
        if (livingEntity == null || !this.env.canRun()) {
            this.controller.clearRotation(player);
            return;
        }

        Rotation rotation = AimRotation.playerRotation(player);
        Vec3 eye = player.getEyePosition();
        AABB box = livingEntity.getBoundingBox();
        CustomRotationProfile profile = this.env.customProfile();
        List<Vec3> points = profile.multiPoints(box);
        int hold = profile.pointHoldInt();
        int index = CustomRotationProfile.multiPointIndex(points.size(), player.tickCount, hold);
        Vec3 aimPoint = points.get(index);
        Rotation desired = Rotation.between(eye, aimPoint);
        float distanceNorm = Mth.clamp((float) (eye.distanceTo(aimPoint) / Math.max(0.5, this.env.attackRange())), 0.0f, 1.0f);
        boolean canStart = this.env.canStartAttack(client, player, livingEntity);

        CustomRotationProfile.StepResult step = profile.step(
                rotation.yaw(),
                rotation.pitch(),
                desired.yaw(),
                desired.pitch(),
                distanceNorm,
                this.controller.smoother().sensitivity(),
                player.tickCount
        );
        this.controller.updateTarget(
                livingEntity,
                rotation,
                step.rotation(),
                canStart ? RotationPriority.FORCE : RotationPriority.DEFAULT
        );
        if (canStart) {
            this.canPerformAttack(client, player, livingEntity);
        }
    }
}
