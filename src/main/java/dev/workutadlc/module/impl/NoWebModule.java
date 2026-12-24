package dev.workutadlc.module.impl;

import dev.workutadlc.bind.Bind;
import dev.workutadlc.event.MovementInput;
import dev.workutadlc.module.Category;
import dev.workutadlc.module.Module;
import dev.workutadlc.module.ModuleTier;
import dev.workutadlc.module.setting.BooleanSetting;
import dev.workutadlc.module.setting.ModeSetting;
import dev.workutadlc.module.setting.NumberSetting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundPingPacket;
import net.minecraft.network.protocol.common.ServerboundPongPacket;
import net.minecraft.network.protocol.game.ClientboundBlockChangedAckPacket;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Port of Dimasik's NoWeb: free movement in cobwebs.
 * Modes: ReallyWorld, Break, Grim 75, GrimLast, Custom, Lony Grief.
 */
public final class NoWebModule extends Module {
    private static final String MODE_REALLY_WORLD = "ReallyWorld";
    private static final String MODE_BREAK = "Break";
    private static final String MODE_GRIM75 = "Grim 75";
    private static final String MODE_GRIM_LAST = "GrimLast";
    private static final String MODE_CUSTOM = "Custom";
    private static final String MODE_LONY = "Lony Grief";

    private final ModeSetting mode = addSetting(new ModeSetting(
            "Mode", "Cobweb bypass mode",
            List.of(MODE_REALLY_WORLD, MODE_BREAK, MODE_GRIM75, MODE_GRIM_LAST, MODE_CUSTOM, MODE_LONY), MODE_REALLY_WORLD
    ));
    private final NumberSetting speed = (NumberSetting) addSetting(new NumberSetting(
            "Speed", "Horizontal web speed", 0.1, 1.0, 0.01, 0.21, ""
    ), () -> mode.is(MODE_CUSTOM) || mode.is(MODE_LONY));
    private final NumberSetting verticalSpeed = (NumberSetting) addSetting(new NumberSetting(
            "Vertical Speed", "Vertical speed in Custom mode", 0.1, 2.0, 0.01, 0.9, ""
    ), () -> mode.is(MODE_CUSTOM));
    private final NumberSetting horizontalSpeed = (NumberSetting) addSetting(new NumberSetting(
            "Horizontal Speed", "Lony Grief horizontal speed", 0.005, 0.5, 0.005, 0.11, ""
    ), () -> mode.is(MODE_LONY));
    private final NumberSetting ascentSpeed = (NumberSetting) addSetting(new NumberSetting(
            "Ascent Speed", "Lony Grief ascent speed", 0.005, 0.5, 0.005, 0.01, ""
    ), () -> mode.is(MODE_LONY));
    private final NumberSetting descentSpeed = (NumberSetting) addSetting(new NumberSetting(
            "Descent Speed", "Lony Grief descent speed", 0.005, 0.5, 0.005, 0.125, ""
    ), () -> mode.is(MODE_LONY));
    private final BooleanSetting jumpBypass = addSetting(new BooleanSetting(
            "Jump bypass", "Stop sprinting while jumping in webs", false
    ), this::isGrimMode);
    private final BooleanSetting diagnostics = addSetting(new BooleanSetting(
            "Diagnostics", "Log web bypass diagnostics", false
    ), () -> mode.is(MODE_GRIM_LAST));

    private final Object lock = new Object();
    private int lastBlockAckSequence = -1;
    private int lastPongSequence = -1;
    private final LinkedHashMap<Integer, Integer> pongSequences = new LinkedHashMap<>();
    private final Set<BlockPos> restoredWebs = new HashSet<>();
    private final Map<BlockPos, PositionState> states = new HashMap<>();
    private final Set<BlockPos> processedThisTick = new HashSet<>();

    private LocalPlayer trackedPlayer;
    private ClientLevel trackedLevel;
    private BlockPos pendingWebPos;
    private ServerboundPlayerActionPacket pendingAction;
    private int pendingSequence = -1;
    private int lastProcessedTick = Integer.MIN_VALUE;
    private int lastScanTick = Integer.MIN_VALUE;
    private int activeStateTick = Integer.MIN_VALUE;
    private boolean sprintWasDisabled;
    private boolean inWeb;
    private boolean wasInWebPreviousMove;
    private boolean inputJump;
    private boolean inputSneak;

    public NoWebModule() {
        super("no_web", "NoWeb", "Free movement in cobwebs", Category.MOVEMENT, Bind.NONE, false, ModuleTier.RAGE);
    }

    private boolean isGrimMode() {
        return mode.is(MODE_GRIM75) || mode.is(MODE_GRIM_LAST);
    }

    private static final class PositionState {
        private int lastTouchedTick = Integer.MIN_VALUE;
        private int sequenceTick = Integer.MIN_VALUE;
        private int lastPong = -1;
    }

    @Override
    protected void onDisable() {
        states.clear();
        processedThisTick.clear();
        synchronized (lock) {
            trackedPlayer = null;
            trackedLevel = null;
            lastBlockAckSequence = -1;
            lastPongSequence = -1;
            pongSequences.clear();
            restoredWebs.clear();
        }
        pendingWebPos = null;
        pendingAction = null;
        pendingSequence = -1;
        lastProcessedTick = Integer.MIN_VALUE;
        activeStateTick = Integer.MIN_VALUE;
        sprintWasDisabled = false;
        inWeb = false;
    }

    // ---- Packet hooks (netty thread) ----

    @Override
    public boolean onPacketReceive(Packet<?> packet) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        ClientLevel level = mc.level;
        if (packet instanceof ClientboundPlayerPositionPacket) {
            log("position correction received tick={}", player == null ? -1 : player.tickCount);
        }
        if (packet instanceof ClientboundBlockChangedAckPacket || packet instanceof ClientboundPingPacket
                || packet instanceof ClientboundBlockUpdatePacket) {
            synchronized (lock) {
                if (trackedPlayer != null && trackedPlayer == mc.player && trackedLevel == level) {
                    if (packet instanceof ClientboundBlockChangedAckPacket ack) {
                        lastBlockAckSequence = Math.max(lastBlockAckSequence, ack.sequence());
                    } else if (packet instanceof ClientboundBlockUpdatePacket update
                            && update.getBlockState().is(Blocks.COBWEB)) {
                        log("web restored tick={} pos={}", player == null ? -1 : player.tickCount, update.getPos());
                        restoredWebs.add(update.getPos().immutable());
                    } else if (packet instanceof ClientboundPingPacket ping
                            && ping.getId() <= 0 && ping.getId() >= -32767 && lastBlockAckSequence > lastPongSequence) {
                        pongSequences.put(ping.getId(), lastBlockAckSequence);
                        if (pongSequences.size() > 8) {
                            pongSequences.remove(pongSequences.keySet().iterator().next());
                        }
                    }
                }
            }
        }
        return false;
    }

    @Override
    public boolean onPacketSend(Packet<?> packet) {
        synchronized (lock) {
            if (packet instanceof ServerboundPongPacket pong) {
                if (trackedPlayer == Minecraft.getInstance().player && trackedLevel == Minecraft.getInstance().level) {
                    Integer seq = pongSequences.remove(pong.getId());
                    if (seq != null) {
                        lastPongSequence = Math.max(lastPongSequence, seq);
                        int cutoff = lastPongSequence;
                        pongSequences.values().removeIf(v -> v <= cutoff);
                    }
                }
            } else if (packet instanceof ServerboundPlayerActionPacket action) {
                if (action.getAction() == ServerboundPlayerActionPacket.Action.START_DESTROY_BLOCK) {
                    pendingWebPos = null;
                } else if (action.getAction() == ServerboundPlayerActionPacket.Action.ABORT_DESTROY_BLOCK) {
                    pendingWebPos = action.getPos().immutable();
                } else if (packet == pendingAction) {
                    pendingSequence = action.getSequence();
                }
            }
        }
        return false;
    }

    // ---- Input ----

    @Override
    public void onMovementInput(MovementInput input) {
        inputJump = input.isJumping();
        inputSneak = input.isSneaking();
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) {
            return;
        }
        if (!isGrimMode() || !isNearWeb(player, 2.0)) {
            if (mode.is(MODE_LONY) && wasInWebPreviousMove) {
                input.setSneaking(false);
            }
            return;
        }
        if (mode.is(MODE_GRIM_LAST)) {
            input.setSneaking(true);
        } else if ((player.tickCount & 1) == 0) {
            input.setSneaking(true);
        }
    }

    // ---- Tick ----

    @Override
    public void onTick(Minecraft mc) {
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) {
            inputJump = false;
            inputSneak = false;
            wasInWebPreviousMove = false;
            inWeb = false;
            sprintWasDisabled = false;
            return;
        }
        handleJumpBypass(mc, player);
        inWeb = isIntersectingWeb(mc.level, player.getBoundingBox().deflate(1.0E-5));
        if (isGrimMode()) {
            trackGrim(mc, player, mc.level);
        } else if (inWeb) {
            if (mode.is(MODE_REALLY_WORLD)) {
                Vec3 vel = player.getDeltaMovement();
                double y = 0.0;
                if (mc.options.keyJump.isDown()) {
                    y = 0.9;
                }
                if (mc.options.keyShift.isDown()) {
                    y = -0.9;
                }
                player.setDeltaMovement(vel.x, y, vel.z);
                applyHorizontalInput(mc, player, 0.21);
            } else if (mode.is(MODE_CUSTOM)) {
                Vec3 vel = player.getDeltaMovement();
                double y = 0.0;
                if (mc.options.keyJump.isDown()) {
                    y = verticalSpeed.get();
                }
                if (mc.options.keyShift.isDown()) {
                    y = -verticalSpeed.get();
                }
                player.setDeltaMovement(vel.x, y, vel.z);
                applyHorizontalInput(mc, player, speed.get());
            } else if (mode.is(MODE_LONY)) {
                Vec3 vel = player.getDeltaMovement();
                double y = inputJump ? ascentSpeed.get() : (inputSneak ? -descentSpeed.get() : 0.0);
                double[] dir = inputDirection(player, horizontalSpeed.get());
                player.setDeltaMovement(dir[0], y, dir[1]);
            }
        }
        wasInWebPreviousMove = inWeb;
    }

    private void handleJumpBypass(Minecraft mc, LocalPlayer player) {
        boolean near = isGrimMode() && jumpBypass.get() && isNearWeb(player, 2.0);
        if (near && mc.options.keyJump.isDown()) {
            if (player.isSprinting()) {
                player.setSprinting(false);
                sprintWasDisabled = true;
            }
        } else if (sprintWasDisabled && player.onGround()) {
            player.setSprinting(true);
            sprintWasDisabled = false;
        }
    }

    private static double[] inputDirection(LocalPlayer player, double speed) {
        if (player.input == null) {
            return new double[]{0.0, 0.0};
        }
        var mv = player.input.getMoveVector();
        double len = Math.hypot(mv.x, mv.y);
        if (len < 1.0E-4) {
            return new double[]{0.0, 0.0};
        }
        double forward = mv.y / len;
        double left = mv.x / len;
        double yaw = Math.toRadians(player.getYRot());
        // forward = (sin(-yaw), cos(-yaw)) => (-sin(yaw)*forward + cos(yaw)*left, cos(yaw)*forward + sin(yaw)*left)
        double dx = (-Math.sin(yaw) * forward + Math.cos(yaw) * left) * speed;
        double dz = (Math.cos(yaw) * forward + Math.sin(yaw) * left) * speed;
        return new double[]{dx, dz};
    }

    private static void applyHorizontalInput(Minecraft mc, LocalPlayer player, double speed) {
        double[] dir = inputDirection(player, speed);
        if (player.input == null) {
            return;
        }
        var mv = player.input.getMoveVector();
        if (Math.hypot(mv.x, mv.y) < 1.0E-4) {
            player.setDeltaMovement(0.0, player.getDeltaMovement().y, 0.0);
        } else {
            player.setDeltaMovement(dir[0], player.getDeltaMovement().y, dir[1]);
        }
    }

    private boolean isNearWeb(LocalPlayer player, double radius) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return false;
        }
        double r2 = radius * radius;
        BlockPos center = player.blockPosition();
        for (BlockPos pos : BlockPos.betweenClosed(center.offset(-2, -2, -2), center.offset(2, 2, 2))) {
            if (mc.level.getBlockState(pos).is(Blocks.COBWEB)) {
                double dx = player.getX() - (pos.getX() + 0.5);
                double dy = player.getY() - (pos.getY() + 0.5);
                double dz = player.getZ() - (pos.getZ() + 0.5);
                if (dx * dx + dy * dy + dz * dz <= r2) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean isIntersectingWeb(ClientLevel level, AABB box) {
        BlockPos min = BlockPos.containing(box.minX, box.minY, box.minZ);
        BlockPos max = BlockPos.containing(box.maxX, box.maxY, box.maxZ);
        for (BlockPos pos : BlockPos.betweenClosed(min, max)) {
            if (box.intersects(new AABB(pos)) && level.getBlockState(pos).is(Blocks.COBWEB)) {
                return true;
            }
        }
        return false;
    }

    // ---- Grim web breaking state machine ----

    private void ensureTracked(LocalPlayer player, ClientLevel level) {
        if (trackedPlayer != player || trackedLevel != level) {
            synchronized (lock) {
                trackedPlayer = player;
                trackedLevel = level;
                lastBlockAckSequence = -1;
                lastPongSequence = -1;
                pongSequences.clear();
                restoredWebs.clear();
            }
            pendingWebPos = null;
            lastScanTick = Integer.MIN_VALUE;
            activeStateTick = Integer.MIN_VALUE;
            states.clear();
            processedThisTick.clear();
        }
    }

    private int drainRestored(LocalPlayer player, int tick) {
        synchronized (lock) {
            for (BlockPos pos : restoredWebs) {
                PositionState state = states.remove(pos);
                if (state != null && state.lastPong >= 0) {
                    log("web restored tick={} pos={} sequence={} synchronized={}", tick, pos, state.lastPong, lastPongSequence);
                }
                if (mode.is(MODE_GRIM75) && state != null && state.lastPong > lastPongSequence) {
                    activeStateTick = tick;
                }
            }
            restoredWebs.clear();
            return lastPongSequence;
        }
    }

    private void scanWebsMovement(AABB box, int tick) {
        double[] dir = inputDirection(Minecraft.getInstance().player, 0.35);
        Vec3 vel = Minecraft.getInstance().player.getDeltaMovement();
        double y = Minecraft.getInstance().options.keyJump.isDown() ? Math.max(vel.y, 0.42) : vel.y;
        AABB swept = box.expandTowards(vel).minmax(box.expandTowards(dir[0], y, dir[1]));
        BlockPos min = BlockPos.containing(swept.minX, swept.minY, swept.minZ);
        BlockPos max = BlockPos.containing(swept.maxX, swept.maxY, swept.maxZ);
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            return;
        }
        for (BlockPos pos : BlockPos.betweenClosed(min, max)) {
            if (swept.intersects(new AABB(pos)) && !box.intersects(new AABB(pos))
                    && level.getBlockState(pos).is(Blocks.COBWEB)) {
                BlockPos immutable = pos.immutable();
                PositionState state = states.computeIfAbsent(immutable, k -> new PositionState());
                state.lastTouchedTick = tick;
                if (state.lastPong <= lastPongSequence) {
                    tryBreakWeb(immutable, state, tick);
                }
            }
        }
    }

    private void scanWebsInBox(AABB box, int tick) {
        BlockPos min = BlockPos.containing(box.minX, box.minY, box.minZ);
        BlockPos max = BlockPos.containing(box.maxX, box.maxY, box.maxZ);
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            return;
        }
        ArrayList<BlockPos> candidates = new ArrayList<>();
        for (BlockPos pos : BlockPos.betweenClosed(min, max)) {
            if (box.intersects(new AABB(pos)) && level.getBlockState(pos).is(Blocks.COBWEB)) {
                PositionState state = states.computeIfAbsent(pos.immutable(), k -> new PositionState());
                state.lastTouchedTick = tick;
                if (state.lastPong <= lastPongSequence) {
                    candidates.add(pos.immutable());
                }
            }
        }
        candidates.sort(Comparator.comparingInt(p -> states.get(p).sequenceTick));
        for (BlockPos pos : candidates) {
            tryBreakWeb(pos, states.get(pos), tick);
        }
    }

    private void trackGrim(Minecraft mc, LocalPlayer player, ClientLevel level) {
        if (mc.gameMode == null || player.connection == null) {
            return;
        }
        ensureTracked(player, level);
        int tick = player.tickCount;
        int lastPong = drainRestored(player, tick);
        AABB box = player.getBoundingBox().deflate(1.0E-5);
        if (mode.is(MODE_GRIM_LAST)) {
            scanWebsInBox(box, tick);
            scanWebsMovement(box, tick);
        }
        PositionState found = null;
        BlockPos foundPos = null;
        for (Map.Entry<BlockPos, PositionState> entry : states.entrySet()) {
            BlockPos pos = entry.getKey();
            PositionState state = entry.getValue();
            if (state.lastTouchedTick == tick - 1 && state.lastPong <= lastPong
                    && (!mode.is(MODE_GRIM75) || box.intersects(new AABB(pos)))
                    && level.getBlockState(pos).is(Blocks.COBWEB)) {
                found = state;
                foundPos = pos;
                if (!mode.is(MODE_GRIM_LAST)) {
                    break;
                }
            }
        }
        if (found != null && foundPos != null) {
            tryBreakWeb(foundPos, found, tick);
        }
    }

    private Direction computeWebDirection(LocalPlayer player, BlockPos pos) {
        double stand = player.getDimensions(Pose.STANDING).eyeHeight();
        double crouch = player.getDimensions(Pose.CROUCHING).eyeHeight();
        double swim = player.getDimensions(Pose.SWIMMING).eyeHeight();
        AABB blockBox = new AABB(pos);
        Vec3 look = Vec3.directionFromRotation(player.getXRot(), player.getYRot());
        Vec3 eye = new Vec3(player.getX(), player.getY() + stand, player.getZ());
        if (eye.x > blockBox.minX && eye.x < blockBox.maxX
                && eye.z > blockBox.minZ && eye.z < blockBox.maxZ
                && player.getY() + swim < blockBox.maxY && player.getY() + stand > blockBox.minY) {
            return Direction.getApproximateNearest(look).getOpposite();
        }
        double range = player.blockInteractionRange();
        VoxelShape shape = Shapes.block();
        Vec3 to = look.scale(range);
        for (double eyeHeight : new double[]{stand, crouch, swim}) {
            Vec3 from = new Vec3(player.getX(), player.getY() + eyeHeight, player.getZ());
            BlockHitResult hit = shape.clip(from, from.add(to), pos);
            if (hit != null) {
                return hit.getDirection();
            }
        }
        return null;
    }

    private boolean tryBreakWeb(BlockPos pos, PositionState state, int tick) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null || mc.gameMode == null || mc.gameMode.isDestroying()) {
            return false;
        }
        if (mode.is(MODE_GRIM_LAST)) {
            if (activeStateTick != tick) {
                processedThisTick.clear();
            }
            if (processedThisTick.contains(pos)) {
                return false;
            }
        } else if (activeStateTick == tick) {
            return false;
        }
        Direction direction = computeWebDirection(player, pos);
        if (direction == null) {
            return false;
        }
        activeStateTick = tick;
        if (mode.is(MODE_GRIM_LAST)) {
            processedThisTick.add(pos.immutable());
        }
        if (!pos.equals(pendingWebPos)) {
            player.connection.send(new ServerboundPlayerActionPacket(
                    ServerboundPlayerActionPacket.Action.ABORT_DESTROY_BLOCK, pos, Direction.DOWN, 0));
            if (!pos.equals(pendingWebPos)) {
                return false;
            }
        }
        int sequence;
        var prediction = ((dev.workutadlc.mixin.ClientLevelAccessor) mc.level).pulse$predictionHandler().startPredicting();
        try {
            sequence = prediction.currentSequence();
            pendingWebPos = pos;
            if (player.connection != null) {
                player.connection.send(new ServerboundPlayerActionPacket(
                        ServerboundPlayerActionPacket.Action.STOP_DESTROY_BLOCK, pos, direction, sequence));
            }
        } finally {
            prediction.close();
        }
        state.lastPong = sequence;
        state.sequenceTick = tick;
        log("finish sent tick={} pos={} sequence={}", tick, pos, sequence);
        return true;
    }

    /** Called from WebBlock mixin when a local player is inside a cobweb block. */
    public boolean onStuckInWeb(LocalPlayer player, BlockPos pos) {
        Minecraft mc = Minecraft.getInstance();
        if (!isEnabled() || mc.level == null || mc.gameMode == null || player.connection == null) {
            return false;
        }
        ensureTracked(player, mc.level);
        if (isGrimMode()) {
            int tick = player.tickCount;
            int lastPong = drainRestored(player, tick);
            if (activeStateTick != tick) {
                states.values().removeIf(s -> s.lastTouchedTick < tick - 1
                        && (s.lastPong <= lastPong || s.lastTouchedTick < tick - 200));
                activeStateTick = tick;
            }
            BlockPos immutable = pos.immutable();
            PositionState state = states.computeIfAbsent(immutable, k -> new PositionState());
            state.lastTouchedTick = tick;
            if (state.lastPong > lastPong || tryBreakWeb(immutable, state, tick)) {
                return true; // cancel vanilla slowdown
            }
            return false;
        }
        if (mode.is(MODE_BREAK)) {
            var prediction = ((dev.workutadlc.mixin.ClientLevelAccessor) mc.level).pulse$predictionHandler().startPredicting();
            try {
                if (player.connection != null) {
                    player.connection.send(new ServerboundPlayerActionPacket(
                            ServerboundPlayerActionPacket.Action.STOP_DESTROY_BLOCK, pos, Direction.UP, prediction.currentSequence()));
                }
            } finally {
                prediction.close();
            }
            return true;
        }
        return false;
    }

    /** Hook for EntityMixin.makeStuckInBlock fallback (state only). */
    public boolean shouldCancelSlowInBlock(LocalPlayer player, net.minecraft.world.level.block.state.BlockState state) {
        if (!isEnabled() || !state.is(Blocks.COBWEB)) {
            return false;
        }
        if (mode.is(MODE_REALLY_WORLD) || mode.is(MODE_CUSTOM) || mode.is(MODE_LONY)) {
            inWeb = true;
            return false;
        }
        return false;
    }

    private void log(String pattern, Object... args) {
        if (diagnostics.get() && mode.is(MODE_GRIM_LAST)) {
            org.slf4j.LoggerFactory.getLogger("WorkutaDLC/NoWeb").info(pattern, args);
        }
    }

    public ModeSetting getModeSetting() {
        return mode;
    }
}
