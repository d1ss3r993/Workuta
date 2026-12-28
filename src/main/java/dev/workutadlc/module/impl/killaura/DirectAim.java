package dev.workutadlc.module.impl.killaura;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.LivingEntity;

public final class DirectAim extends AuraAimStrategy {
    public DirectAim(AimEnvironment env) {
        super(env);
    }

    @Override public float yawSpeed() { return env.matrixSettings().yaw.getFloat(); }
    @Override public float pitchSpeed() { return env.matrixSettings().pitch.getFloat(); }

    @Override protected void prepareAttack(Minecraft client, LocalPlayer player, LivingEntity target) {
        if (target == null || !env.canRun()) {
            tickAim(player);
            return;
        }
        Rotation from = AimRotation.resolvedRotation(player);
        Rotation desired = env.matrixSettings().desired(player.getEyePosition(),target.getBoundingBox(),from);
        boolean ready = env.canStartAttack(client,player,target);
        applyTurn(player,target,from,desired,ready);
    }

    // The mace branch supplies a predicted bearing instead of a sampled point.
    @Override protected void applyTarget(LivingEntity target, Rotation from, Rotation desired, RotationPriority priority) {
        applyTurn(Minecraft.getInstance().player,target,from,desired,priority == RotationPriority.FORCE);
    }

    private void applyTurn(LocalPlayer player, LivingEntity target, Rotation from, Rotation desired, boolean ready) {
        Rotation visible = env.visibleRotation(player,target,desired);
        if (visible == null) {
            tickAim(player);
            return;
        }
        Rotation next = env.matrixSettings().step(from,visible,ready,player.tickCount,
                controller.smoother().random(),controller.smoother().sensitivityStep());
        controller.updateTarget(target,from,next,ready ? RotationPriority.FORCE : RotationPriority.DEFAULT);
    }
}
