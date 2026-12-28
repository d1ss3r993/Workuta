package dev.workutadlc.module.impl.killaura;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.LivingEntity;

/**
 * Bridge between the ported Celestial aim strategies and WorkutaDLC's KillAura module.
 */
public interface AimEnvironment {
    double attackRange();

    double searchRange();

    int reactionTicks();

    NeuroSettings neuroSettings();

    MatrixSettings matrixSettings();

    Rotation visibleRotation(LocalPlayer player, LivingEntity target, Rotation desired);

    boolean attackThroughWalls();

    boolean canRun();

    boolean isAvailable();

    boolean usesRaycast();

    boolean requiresLineOfSight();

    boolean onlyCriticalHits();

    boolean criticalJumpOnly();

    boolean shouldAttack();

    boolean attackThroughShield();

    boolean breakShields();

    boolean pauseInContainers();

    boolean usesCustomAim();

    boolean smoothRotation();

    float speedFactor();

    RotationMode rotationMode();

    LivingEntity target();

    boolean hasSword(LocalPlayer player);

    CustomRotationProfile customProfile();


    boolean canStartAttack(Minecraft client, LocalPlayer player, LivingEntity target);

    boolean canAttack(
            Minecraft client,
            LocalPlayer player,
            LivingEntity target,
            float amount,
            int index,
            boolean allowNormalHit,
            boolean trackJump,
            int predictionTicks
    );

    boolean canPerformAttack(
            Minecraft client,
            LocalPlayer player,
            LivingEntity target,
            RotationController controller,
            AuraAimStrategy strategy
    );

    void tryAttack(Minecraft client, LocalPlayer player, LivingEntity target);
}
