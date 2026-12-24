package dev.workutadlc.module.impl.killaura;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

public final class RotationController {
    final RotationStrategy strategy;
    RotationSmoother smoother;
    Entity target;
    Rotation currentRotation;
    RotationPriority priority = RotationPriority.DEFAULT;
    boolean active = true;
    float previousYaw;
    float previousPitch;
    int elapsedTicks;
    int delayTicks;

    public RotationController(RotationStrategy strategy) {
        this.strategy = strategy;
        this.smoother = new RotationSmoother(strategy);
    }

    public RotationController create(RotationSmoother rotationSmoother) {
        this.smoother = rotationSmoother;
        return this;
    }

    public RotationController withDelay(int index) {
        this.elapsedTicks = Math.max(0, index);
        return this;
    }

    public RotationStrategy strategy() {
        return this.strategy;
    }

    public RotationSmoother smoother() {
        return this.smoother;
    }

    public Entity target() {
        return this.target;
    }

    public Rotation currentRotation() {
        return this.currentRotation;
    }

    public Rotation playerRotation(LocalPlayer player) {
        return this.currentRotation != null
                ? this.currentRotation
                : AimRotation.resolvedRotation(player);
    }

    public RotationPriority priority() {
        return this.priority;
    }

    public boolean isActive() {
        return this.active;
    }

    public void setActive(boolean active) {
        this.active = active;
    }

    public float previousYaw() {
        return this.previousYaw;
    }

    public float previousPitch() {
        return this.previousPitch;
    }

    public void trackTarget(LocalPlayer player, Entity entity, RotationPriority rotationPriority) {
        this.target = entity;
        Rotation rotation = AimRotation.playerRotation(player);
        if (entity == null) {
            Rotation preferredRotation = this.strategy.preferredRotation(player);
            if (preferredRotation != null) {
                this.requestRotation(player, rotation, rotationPriority, preferredRotation);
            }
        } else {
            AimRay aimRay = this.strategy.aimRay(player, entity, rotation);
            Vec3 vector = player.getEyePosition(1.0f);
            float angleYaw = this.strategy.angleYaw(vector, aimRay.origin());
            float anglePitch = this.strategy.anglePitch(vector, aimRay.destination());
            this.requestRotation(
                    player, rotation, rotationPriority, new Rotation(angleYaw, anglePitch));
        }
    }

    public void rotateTo(LocalPlayer player, Rotation rotation, RotationPriority rotationPriority) {
        this.target = null;
        Rotation playerRotation = AimRotation.playerRotation(player);
        this.requestRotation(player, playerRotation, rotationPriority, rotation);
    }

    public void trackEntity(Entity entity, Rotation rotation, RotationPriority rotationPriority) {
        this.updateTarget(
                entity,
                this.currentRotation == null ? rotation : this.currentRotation,
                rotation,
                rotationPriority);
    }

    public void updateTarget(
            Entity entity,
            Rotation rotation,
            Rotation targetRotation,
            RotationPriority rotationPriority) {
        AimRotation.setController(this);
        this.target = entity;
        this.priority = rotationPriority;
        this.delayTicks = 0;
        this.previousYaw = (float) Rotation.angleDistance(rotation.yaw(), targetRotation.yaw());
        this.previousPitch = (float) Rotation.distance(rotation.pitch(), targetRotation.pitch());
        this.currentRotation = targetRotation.clamped();
    }

    void requestRotation(
            LocalPlayer player,
            Rotation rotation,
            RotationPriority rotationPriority,
            Rotation targetRotation) {
        AimRotation.setController(this);
        this.priority = rotationPriority;
        this.delayTicks = 0;
        Rotation resolvedRotation = AimRotation.resolvedRotation(player);
        this.previousYaw =
                (float) Rotation.angleDistance(resolvedRotation.yaw(), targetRotation.yaw());
        this.previousPitch =
                (float) Rotation.distance(resolvedRotation.pitch(), targetRotation.pitch());
        Rotation smoothedRotation = this.smoother.smooth(player, rotation, targetRotation);
        float offset = this.currentRotation != null ? this.currentRotation.yaw() : rotation.yaw();
        float pitchDelta =
                this.currentRotation != null ? this.currentRotation.pitch() : rotation.pitch();
        if (this.strategy.acceptsRotation(smoothedRotation)) {
            offset = smoothedRotation.yaw();
        }

        if (this.strategy.allowsRotation(smoothedRotation)) {
            pitchDelta = smoothedRotation.pitch();
        }

        this.currentRotation = new Rotation(offset, Rotation.clampScore(pitchDelta));
    }

    public void finishTick(LocalPlayer player) {
        if (this.target == null && this.currentRotation != null) {
            if (this.elapsedTicks <= 0) {
                this.clearRotation(player);
            } else if (++this.delayTicks >= this.elapsedTicks) {
                this.delayTicks = 0;
                this.clearRotation(player);
            }
        }
    }

    public void clearRotation(LocalPlayer player) {
        this.currentRotation = null;
        this.target = null;
        this.priority = RotationPriority.DEFAULT;
        this.delayTicks = 0;
        AimRotation.releaseController(this);
    }
}
