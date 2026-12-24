package dev.workutadlc.module.impl.killaura;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

public interface RotationStrategy {
    float yawSpeed();

    float pitchSpeed();

    default AngleStep yawStep() {
        return AngleStep.DEFAULT;
    }

    default AngleStep pitchStep() {
        return this.yawStep();
    }

    default RotationTransform rotationTransform() {
        return null;
    }

    RotationMode rotationMode();

    default boolean lockMovement() {
        return false;
    }

    default boolean smoothRotation() {
        return false;
    }

    default float speedFactor() {
        return 1.0f;
    }

    default boolean canRotate() {
        return true;
    }

    default boolean ignoresBlock(BlockState blockState) {
        return false;
    }

    default boolean acceptsRotation(Rotation rotation) {
        return true;
    }

    default boolean allowsRotation(Rotation rotation) {
        return true;
    }

    default float angleYaw(Vec3 vector, Vec3 position) {
        return Rotation.yawTo(vector, position);
    }

    default float anglePitch(Vec3 vector, Vec3 position) {
        return Rotation.pitchTo(vector, position);
    }

    default Rotation preferredRotation(LocalPlayer player) {
        return null;
    }

    AimRay aimRay(LocalPlayer player, Entity entity, Rotation rotation);
}
