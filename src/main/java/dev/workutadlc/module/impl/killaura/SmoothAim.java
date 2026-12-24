package dev.workutadlc.module.impl.killaura;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.game.ServerboundPunchPacket;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

public final class SmoothAim extends AuraAimStrategy {
    boolean tracking;
    float yawDelta;
    int steps;
    boolean rotating;
    boolean aligned;
    boolean adjusting;
    float pitchDelta = 1.4E-45f;
    int tick;
    final RotationTransform transform = (currentRotation, targetRotation) -> {
        float yaw = targetRotation.yaw();
        float pitch = targetRotation.pitch();
        LocalPlayer localPlayer = Minecraft.getInstance().player;
        if (this.tracking
                && !this.hasAdjustment()
                && this.env.target() != null
                && localPlayer != null) {
            RotationRandom rotationRandom = this.controller.smoother().random();
            yaw += rotationRandom.sampleFloat(-0.5f, 0.5f);
            pitch += rotationRandom.sampleFloat(-0.5f, 0.5f);
            yaw += Mth.sin(localPlayer.tickCount) * 16.0f;
            pitch += Mth.sin(localPlayer.tickCount * 0.8f) * 4.0f;
        }
        return new Rotation(yaw, pitch);
    };

    public SmoothAim(AimEnvironment env) {
        super(env);
        this.hasTarget = true;
    }

    @Override
    public float yawSpeed() {
        return -1.0f;
    }

    @Override
    public float pitchSpeed() {
        if (this.hasAdjustment()) {
            return -1.0f;
        }

        LocalPlayer player = Minecraft.getInstance().player;
        LivingEntity livingEntity = this.env.target();
        if (livingEntity == null && this.aligned && player != null) {
            return 8.0f + player.getRandom().nextFloat() * 2.0f;
        }
        if (player == null) {
            return 1.0f;
        }

        Rotation rotation = this.controller.playerRotation(player);
        if (this.controller.priority() == RotationPriority.FORCE
                && livingEntity != null
                && rotation != null) {
            EntityHitResult entityHit = Raycast.findHit(
                    player,
                    livingEntity,
                    player.getEyePosition(1.0f),
                    new Rotation(this.yawDelta, rotation.pitch()),
                    this.env.attackRange(),
                    this.env.attackThroughWalls(),
                    this::ignoresBlock
            );
            if (entityHit == null) {
                return -1.0f;
            }
        }

        return 1.0f;
    }

    @Override
    public AngleStep yawStep() {
        return (amount, targetYaw, turnSpeed) -> {
            float wrapDegrees = Mth.wrapDegrees(targetYaw - amount);
            float offset = Math.max(1.0f, turnSpeed * Math.abs(wrapDegrees) / 180.0f);
            return wrapDegrees > 0.0f ? amount + offset : amount - offset;
        };
    }

    @Override
    public AngleStep pitchStep() {
        return AngleStep.DEFAULT;
    }

    @Override
    public RotationTransform rotationTransform() {
        return this.transform;
    }

    @Override
    public Rotation preferredRotation(LocalPlayer player) {
        return this.aligned ? playerRotation(player) : null;
    }

    @Override
    public float angleYaw(Vec3 vector, Vec3 position) {
        float baseYaw = super.angleYaw(vector, position);
        this.yawDelta = baseYaw;
        LocalPlayer player = Minecraft.getInstance().player;
        if (!this.tracking || player == null) {
            return baseYaw;
        }

        return this.rotating
                ? AimRotation.resolvedRotation(player).yaw()
                : playerRotation(player).yaw();
    }

    @Override
    public float anglePitch(Vec3 vector, Vec3 position) {
        if (this.hasAdjustment()) {
            return this.pitchDelta;
        }

        LocalPlayer player = Minecraft.getInstance().player;
        return this.tracking && this.rotating && player != null
                ? AimRotation.resolvedRotation(player).pitch()
                : super.anglePitch(vector, position);
    }

    @Override
    protected int smoothingSteps() {
        return 2;
    }

    @Override
    protected double angleDistance(Vec3 vector, Rotation rotation, Rotation targetRotation) {
        return Rotation.distance(rotation.pitch(), targetRotation.pitch());
    }

    @Override
    protected void prepareAttack(Minecraft client, LocalPlayer player, LivingEntity livingEntity) {
        this.env.tryAttack(client, player, livingEntity);
        this.rotating = player.hurtTime > 0 && player.hurtTime < 10;
        if (this.adjusting) {
            this.pitchDelta = this.yawDistance(player);
        }

        this.updateRotations(player, livingEntity, RotationPriority.DEFAULT);
        boolean adjustmentActive = this.hasAdjustment();
        if (adjustmentActive && this.ready(player)) {
            this.adjusting = false;
            this.tick = 2;
        }

        if (this.tick > 0) {
            this.tick--;
        }

        Rotation rotation = AimRotation.resolvedRotation(player);
        if (livingEntity != null
                || Math.abs(rotation.pitch() - playerRotation(player).pitch()) < 0.1f) {
            this.aligned = false;
        }

        if (livingEntity != null
                && this.env.canStartAttack(client, player, livingEntity)) {
            this.tracking = false;
            if (!adjustmentActive && this.tick <= 0) {
                this.updateRotations(player, livingEntity, RotationPriority.FORCE);
                if (this.canPerformAttack(client, player, livingEntity)
                        && this.env.isFuntimeServer()) {
                    this.steps++;
                    if (this.steps >= 50) {
                        this.steps = 0;
                        this.adjusting = true;
                    }
                }
            }
        } else {
            this.tracking = true;
        }
    }

    @Override
    public void startAiming() {
        this.tracking = true;
        this.aligned = true;
    }

    @Override
    public void tickAim(LocalPlayer player) {
        super.tickAim(player);
        this.aligned = false;
        this.adjusting = false;
        this.tick = 0;
        this.steps = 0;
    }

    public boolean hasAdjustment() {
        return this.adjusting && this.pitchDelta != 1.4E-45f;
    }

    float yawDistance(LocalPlayer player) {
        float resolvedRotation = AimRotation.resolvedRotation(player).yaw();

        for (int index = -90; index <= 90; index += 20) {
            Entity entity = Raycast.pickEntity(
                    player, new Rotation(resolvedRotation, index), 3.0, false, null
            );
            if (entity == null) {
                return index;
            }
        }

        return 1.4E-45f;
    }

    boolean ready(LocalPlayer player) {
        Rotation rotation = this.controller.playerRotation(player);
        Entity entity = Raycast.pickEntity(player, rotation, 3.0, true, null);
        if (entity == null) {
            if (player.connection != null) {
                player.connection.send(ServerboundPunchPacket.INSTANCE);
            }
            return true;
        }

        return false;
    }
}
