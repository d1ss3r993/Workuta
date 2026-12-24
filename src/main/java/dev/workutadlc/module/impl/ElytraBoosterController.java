package dev.workutadlc.module.impl;

import dev.workutadlc.event.FireworkBoostEvent;
import dev.workutadlc.mixin.LivingEntityGravityAccessor;
import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.entity.animal.happyghast.HappyGhast;
import net.minecraft.world.entity.monster.Shulker;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.List;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;

/**
 * Port of Dimasik's ElytraFlightController (GroundedGrim mode).
 */
public final class ElytraBoosterController {
    private static final int NONE = Integer.MIN_VALUE;

    private Object lastLevel;
    private boolean wasFallFlying;
    private int glideStartTick = NONE;
    private int pushTick = NONE;
    private int boxTick = NONE;
    private int hardBlockTick = NONE;
    private int handledTick = NONE;
    private int lastRocketTick = NONE;
    private int rocketCount;
    private Vec3 startVelocity;
    private float lastPacketPitch;
    private float lastPacketYaw;
    private boolean hasPacketRotation;

    public void onFireworkBoost(FireworkBoostEvent event) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player != null && event.getEntity() == player) {
            if (lastRocketTick != player.tickCount) {
                startVelocity = event.getCurrentVelocity();
                lastRocketTick = player.tickCount;
                rocketCount = 1;
            } else {
                rocketCount++;
            }
        }
    }

    public void onPacketReceive(Packet<?> packet) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player != null && (packet instanceof ClientboundPlayerPositionPacket
                || packet instanceof ClientboundSetEntityMotionPacket motion && motion.id() == player.getId())) {
            reset();
        }
    }

    private static boolean within(int storedTick, int currentTick, int window) {
        return storedTick != NONE && currentTick >= storedTick && (long) currentTick - (long) storedTick <= (long) window;
    }

    private boolean inWebLikeBlock(LocalPlayer player, ClientLevel level) {
        AABB box = player.getBoundingBox().deflate(1.0E-5);
        for (BlockPos pos : BlockPos.betweenClosed(
                Mth.floor(box.minX), Mth.floor(box.minY), Mth.floor(box.minZ),
                Mth.floor(box.maxX), Mth.floor(box.maxY), Mth.floor(box.maxZ))) {
            BlockState state = level.getBlockState(pos);
            if (state.is(Blocks.COBWEB) || state.is(Blocks.SWEET_BERRY_BUSH) || state.is(Blocks.POWDER_SNOW)) {
                return true;
            }
        }
        return false;
    }

    public Vec3 onGlidingVelocity(Vec3 currentVelocity) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        ClientLevel level = mc.level;
        if (player == null || level == null || !player.isFallFlying()) {
            reset();
            return currentVelocity;
        }
        int tick = player.tickCount;
        if (startVelocity == null || (long) tick - (long) lastRocketTick != 1L || rocketCount <= 0
                || handledTick == tick || player.isInWater() || player.isInLava() || player.onGround()
                || player.onClimbable() || player.isPassenger() || player.isSpectator()
                || player.getAbilities().flying || inWebLikeBlock(player, level)) {
            return currentVelocity;
        }
        handledTick = tick;
        float yaw = player.getYRot();
        float pitch = player.getXRot();
        Vec3 look = Vec3.directionFromRotation(pitch, yaw);
        Vec3 lastLook = hasPacketRotation ? Vec3.directionFromRotation(lastPacketPitch, lastPacketYaw) : look;
        double grav = ((LivingEntityGravityAccessor) player).pulse$getEffectiveGravity();
        boolean slowFalling = player.hasEffect(MobEffects.SLOW_FALLING);
        Vec3 velocity = player.getDeltaMovement();
        Vec3 vanillaPredicted = ElytraBoosterMath.advanceGlidingVelocity(
                velocity, look, pitch, velocity.y, grav, slowFalling, false, false);
        if (vanillaPredicted.distanceToSqr(currentVelocity) > 1.0E-8) {
            return currentVelocity;
        }
        AABB box = player.getBoundingBox();
        Predicate<Entity> pushable = EntitySelector.pushableBy(player);
        for (Entity entity : level.getEntities(player, box.inflate(1.0))) {
            if (entity instanceof AbstractBoat || entity instanceof Shulker || entity instanceof HappyGhast) {
                boxTick = tick;
            }
            if (pushable.test(entity) && entity.getBoundingBox().intersects(box.inflate(0.5))) {
                pushTick = tick;
            }
        }
        double horizontalExtra = within(pushTick, tick, 3) ? 0.05 : 0.0;
        double verticalExtra = 0.0;
        if (within(boxTick, tick, 2)) {
            horizontalExtra += 0.03;
            verticalExtra += 0.03;
        }
        if (within(glideStartTick, tick, 4)) {
            double factor = 1.0 - (double) (tick - glideStartTick) / 5.0;
            horizontalExtra += 0.1 * factor;
            verticalExtra += 0.2 * factor;
        }
        double range = Math.max(velocity.length(), startVelocity.length()) + 3.0;
        AABB searchBox = box.inflate(range);
        List<VoxelShape> shapes = level.getEntityCollisions(player, searchBox);
        UnaryOperator<Vec3> collision = level.noCollision(player, searchBox)
                ? UnaryOperator.identity()
                : mv -> Entity.collideBoundingBox(player, mv, box, level, shapes);
        int protocol = SharedConstants.getCurrentVersion().protocolVersion();
        ElytraBoosterMath.FlightInput input = new ElytraBoosterMath.FlightInput(
                startVelocity,
                look,
                lastLook,
                pitch,
                grav,
                slowFalling,
                rocketCount,
                0.02,
                horizontalExtra,
                verticalExtra,
                protocol < 758 ? 0.03 : 2.0E-4,
                protocol < 758,
                protocol < 766,
                protocol >= 770,
                within(boxTick, tick, 3)
        );
        ElytraBoosterMath.Candidate candidate = ElytraBoosterMath.solve(input, null, collision);
        if (candidate != null && ElytraBoosterMath.isFinite(candidate.velocity())) {
            return candidate.velocity();
        }
        return currentVelocity;
    }

    public void reset() {
        lastLevel = null;
        wasFallFlying = false;
        glideStartTick = pushTick = boxTick = hardBlockTick = handledTick = lastRocketTick = NONE;
        rocketCount = 0;
        startVelocity = null;
    }

    public void onPlayerTick() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) {
            reset();
            return;
        }
        if (lastLevel != mc.level) {
            reset();
            lastLevel = mc.level;
            wasFallFlying = player.isFallFlying();
        }
        boolean flying = player.isFallFlying();
        if (flying && !wasFallFlying) {
            glideStartTick = player.tickCount;
        }
        if (!flying) {
            lastRocketTick = NONE;
            rocketCount = 0;
            startVelocity = null;
            glideStartTick = NONE;
        }
        wasFallFlying = flying;
    }

    public void onPacketSend(Packet<?> packet) {
        if (packet instanceof ServerboundMovePlayerPacket move && move.hasRotation()) {
            lastPacketYaw = move.getYRot(lastPacketYaw);
            lastPacketPitch = move.getXRot(lastPacketPitch);
            hasPacketRotation = true;
        }
    }
}
