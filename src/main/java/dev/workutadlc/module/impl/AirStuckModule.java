package dev.workutadlc.module.impl;

import dev.workutadlc.bind.Bind;
import dev.workutadlc.module.Category;
import dev.workutadlc.module.Module;
import dev.workutadlc.module.ModuleManager;
import dev.workutadlc.module.ModuleTier;
import dev.workutadlc.module.setting.BooleanSetting;
import dev.workutadlc.module.setting.ModeSetting;
import dev.workutadlc.module.setting.NumberSetting;
import dev.workutadlc.render.ColorUtil;
import dev.workutadlc.render.PulseDrawContext;
import dev.workutadlc.render.anim.SpringAnimation;
import dev.workutadlc.theme.M3ColorScheme;
import dev.workutadlc.theme.M3ThemeManager;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ServerboundClientTickEndPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerInputPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemPacket;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.List;
import java.util.Locale;

/**
 * Movement module: anchors position in mid-air with Freeze, Strict, and anti-kick Hover modes,
 * velocity/input filtering, flag setback handling, and Material You status pill.
 */
public final class AirStuckModule extends Module {
    private final ModeSetting mode = addSetting(new ModeSetting(
            "Mode",
            "Freeze: anchor & drop move packets; Strict: drop all move/rot/input & velocity; Hover: gentle sink without packet drop",
            List.of("Freeze", "Strict", "Hover", "ReallyWorld", "RwTest"), "Freeze"
    ));
    private final BooleanSetting reallyworld360 = (BooleanSetting) addSetting(new BooleanSetting(
            "ReallyWorld 360 (1.17.1)", "Compatibility mode for 1.17.1 ReallyWorld", true
    ), this::isReallyMode);
    private final BooleanSetting swapChestplate = (BooleanSetting) addSetting(new BooleanSetting(
            "Swap Chestplate", "Swap elytra for a chestplate while frozen", false
    ));
    private final BooleanSetting extraDistance = (BooleanSetting) addSetting(new BooleanSetting(
            "Extra Distance", "Allow extra position distance while frozen", false
    ));
    private final NumberSetting distance = (NumberSetting) addSetting(new NumberSetting(
            "Distance", "Extra distance in blocks", 1.0, 10.0, 0.1, 6.0, "b"
    ), extraDistance::get);
    private final BooleanSetting catchMoment = addSetting(new BooleanSetting(
            "Catch Moment", "Замораживать только в момент падения вниз", false
    ));
    private final BooleanSetting crits = addSetting(new BooleanSetting(
            "Crits", "Отжимать на 1 тик при ударе/кд для критов по кд", false
    ));
    private final BooleanSetting maceMoment = addSetting(new BooleanSetting(
            "Mace Moment", "Стопать в 1.5 блоках от земли до удара булавой, после удара отпускать для подлёта", false
    ));
    private final NumberSetting maceHeight = addSetting(new NumberSetting(
            "Mace Height", "Высота над землёй для остановки с булавой", 0.8, 3.5, 0.1, 1.5, "b"
    ));
    private final BooleanSetting allowLook = addSetting(new BooleanSetting(
            "Allow Look", "Allow rotation-only packets while frozen in Freeze mode", true
    ));
    private final BooleanSetting cancelVelocity = addSetting(new BooleanSetting(
            "Cancel Velocity", "Ignore incoming knockback/velocity packets while frozen", true
    ));
    private final BooleanSetting cancelInput = addSetting(new BooleanSetting(
            "Cancel Input", "Drop outgoing player input packets while frozen", true
    ));
    private final BooleanSetting disableOnFlag = addSetting(new BooleanSetting(
            "Disable On Flag", "Auto-disable on server setback/teleport (off re-anchors for pearl + AirStuck)", true
    ));
    private final NumberSetting maxDuration = addSetting(new NumberSetting(
            "Max Duration", "Auto-disable timeout in seconds (0 = unlimited)", 0.0, 15.0, 0.5, 0.0, "s"
    ));
    private final BooleanSetting showHud = addSetting(new BooleanSetting(
            "HUD Indicator", "Show compact status pill below crosshair while AirStuck is active", true
    ));
    private final BooleanSetting workInGui = addSetting(new BooleanSetting(
            "Work In GUI", "Keep mid-air freeze active while non-text GUI/inventory screens are open", true
    ));

    private static final double[] HEIGHT_OFFSETS = {-0.28, 0.28};

    private Vec3 anchorPos;
    private ClientLevel anchorLevel;
    private int activeTicks;
    private volatile boolean frozen;
    private volatile int unstickTicksRemaining;
    private volatile boolean handlingServerTeleport;
    private int critPulseCooldownTicks;
    private int maceReArmDelayTicks;
    private boolean reanchorAfterUnstick;
    private volatile boolean managedByRecast;
    private boolean recastPrevEnabled;
    private final SpringAnimation pillWidthAnim = new SpringAnimation(96.0f, SpringAnimation.SPATIAL_FAST);
    private final SpringAnimation progressAnim = new SpringAnimation(1.0f, SpringAnimation.EFFECTS_FAST);
    private int swappedChestHotbarSlot = -1;
    private float lastPacketYaw;
    private float lastPacketPitch;
    private boolean hasLastPacketRotation;
    private int serverSequenceTick = Integer.MIN_VALUE;
    private Vec3 serverSetbackPos;

    public AirStuckModule() {
        super("air_stuck", "AirStuck", "Freeze in mid-air with mode, velocity & packet control",
                Category.MOVEMENT, Bind.NONE, false, ModuleTier.RAGE);
    }

    public static boolean isFallingMoment(
            boolean onGround,
            boolean inWater,
            boolean onClimbable,
            boolean flying,
            double velY,
            float fallDistance
    ) {
        return !onGround && !inWater && !onClimbable && !flying && (velY < -0.01 || fallDistance > 0.05f);
    }

    public static boolean shouldCatchMaceMoment(
            boolean onGround,
            boolean inWater,
            boolean onClimbable,
            boolean flying,
            double velY,
            float fallDistance,
            double heightAboveGround,
            double targetHeight
    ) {
        if (onGround || inWater || onClimbable || flying) {
            return false;
        }
        if (velY >= -0.01 || fallDistance < 1.5f) {
            return false;
        }
        if (!Double.isFinite(heightAboveGround) || heightAboveGround <= 0.05) {
            return false;
        }
        double catchRange = targetHeight + Math.min(0.60, Math.max(0.0, -velY) * 0.5);
        return heightAboveGround <= catchRange;
    }

    private static double measureHeightAboveGround(Minecraft mc, LocalPlayer player) {
        if (mc == null || mc.level == null || player == null) {
            return Double.POSITIVE_INFINITY;
        }
        double px = player.getX();
        double py = player.getY();
        double pz = player.getZ();
        int topY = Mth.floor(py);
        int minY = Math.max(mc.level.getMinY(), topY - 8);
        double highestSurface = Double.NEGATIVE_INFINITY;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();

        for (double ox : HEIGHT_OFFSETS) {
            int bx = Mth.floor(px + ox);
            for (double oz : HEIGHT_OFFSETS) {
                int bz = Mth.floor(pz + oz);
                for (int by = topY; by >= minY; by--) {
                    pos.set(bx, by, bz);
                    VoxelShape shape = mc.level.getBlockState(pos).getCollisionShape(mc.level, pos);
                    if (shape.isEmpty()) {
                        continue;
                    }
                    double surfaceY = by + shape.max(Direction.Axis.Y);
                    if (surfaceY <= py + 0.05 && surfaceY > highestSurface) {
                        highestSurface = surfaceY;
                    }
                    break;
                }
            }
        }
        return highestSurface == Double.NEGATIVE_INFINITY
                ? Double.POSITIVE_INFINITY
                : Math.max(0.0, py - highestSurface);
    }

    public static boolean isFreezeEffectivelyActive(
            boolean enabled,
            boolean catchMomentEnabled,
            boolean frozenState,
            int unstickTicks
    ) {
        return enabled && (!catchMomentEnabled || frozenState) && unstickTicks <= 0;
    }

    public boolean isManagedByRecast() {
        return managedByRecast && isEnabled();
    }

    public void engageRecastFreeze(Minecraft mc) {
        if (!managedByRecast) {
            recastPrevEnabled = isEnabled();
            managedByRecast = true;
        }
        if (!isEnabled()) {
            setEnabledQuiet(true);
        }
        if (mc == null || mc.player == null) {
            return;
        }
        frozen = true;
        unstickTicksRemaining = 0;
        reanchorAfterUnstick = false;
        anchorLevel = mc.level;
        anchorPos = mc.player.position();
        activeTicks = 0;
        mc.player.setDeltaMovement(Vec3.ZERO);
        mc.player.setNoGravity(true);
    }

    public void releaseRecastFreeze(Minecraft mc) {
        if (!managedByRecast) {
            return;
        }
        managedByRecast = false;
        boolean prev = recastPrevEnabled;
        recastPrevEnabled = false;
        if (!prev) {
            setEnabledQuiet(false);
        } else if (mc != null && mc.player != null) {
            mc.player.setNoGravity(false);
            frozen = !catchMoment.get() && !maceMoment.get();
            anchorPos = null;
        }
    }

    public boolean isActivelyFrozen() {
        if (!isEnabled()) {
            return false;
        }
        if (!managedByRecast && Module.isScreenBlocking(Minecraft.getInstance(), workInGui.get())) {
            return false;
        }
        if (managedByRecast) {
            return frozen && unstickTicksRemaining <= 0;
        }
        return isFreezeEffectivelyActive(isEnabled(), catchMoment.get() || maceMoment.get(), frozen, unstickTicksRemaining);
    }

    public ModeSetting getModeSetting() {
        return mode;
    }

    @Override
    protected void onEnable() {
        Minecraft mc = Minecraft.getInstance();
        activeTicks = 0;
        unstickTicksRemaining = 0;
        critPulseCooldownTicks = 0;
        maceReArmDelayTicks = 0;
        reanchorAfterUnstick = false;
        if (mc != null && mc.player != null) {
            LocalPlayer player = mc.player;
            anchorLevel = mc.level;
            if (maceMoment.get()) {
                frozen = shouldCatchMaceMoment(
                        player.onGround(),
                        player.isInWater(),
                        player.onClimbable(),
                        player.getAbilities().flying,
                        player.getDeltaMovement().y,
                        (float) player.fallDistance,
                        measureHeightAboveGround(mc, player),
                        maceHeight.get()
                );
            } else {
                frozen = !catchMoment.get() || isFallingMoment(
                        player.onGround(),
                        player.isInWater(),
                        player.onClimbable(),
                        player.getAbilities().flying,
                        player.getDeltaMovement().y,
                        (float) player.fallDistance
                );
            }
            if (frozen) {
                anchorPos = player.position();
                player.setDeltaMovement(Vec3.ZERO);
                player.setNoGravity(!mode.is("Hover"));
                if (!crits.get() && !maceMoment.get()) {
                    player.resetFallDistance();
                }
            } else {
                anchorPos = null;
                player.setNoGravity(false);
            }
        } else {
            frozen = !catchMoment.get() && !maceMoment.get();
            anchorPos = null;
        }
    }

    @Override
    protected void onDisable() {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.player != null) {
            mc.player.setNoGravity(false);
        }
        anchorPos = null;
        anchorLevel = null;
        activeTicks = 0;
        frozen = false;
        unstickTicksRemaining = 0;
        handlingServerTeleport = false;
        critPulseCooldownTicks = 0;
        maceReArmDelayTicks = 0;
        reanchorAfterUnstick = false;
        managedByRecast = false;
        recastPrevEnabled = false;
    }

    public static boolean shouldPulseRecastKeepAlive(int activeTicks, int unstickTicksRemaining) {
        return activeTicks > 0 && activeTicks % 18 == 0 && unstickTicksRemaining == 0;
    }

    public void pulseRecastAttack(LocalPlayer player) {
        if (managedByRecast && isEnabled() && unstickTicksRemaining == 0) {
            unstickTicksRemaining = 2;
            reanchorAfterUnstick = true;
            if (player != null) {
                player.setNoGravity(false);
            }
        }
    }

    public void onPreAttack(Player player, Entity target) {
        if (managedByRecast) {
            pulseRecastAttack(player instanceof LocalPlayer lp ? lp : null);
            return;
        }
        if (isEnabled() && maceMoment.get() && frozen && player != null && player.getMainHandItem().is(Items.MACE)) {
            frozen = false;
            anchorPos = null;
            unstickTicksRemaining = 0;
            reanchorAfterUnstick = false;
            maceReArmDelayTicks = 6;
            player.setNoGravity(false);
            return;
        }
        if (!isEnabled() || !crits.get() || mode.is("Hover") || player == null || !isActivelyFrozen()) {
            return;
        }
        unstickTicksRemaining = 1;
        reanchorAfterUnstick = true;
        critPulseCooldownTicks = 6;
        player.setNoGravity(false);
    }

    @Override
    public void onTick(Minecraft mc) {
        if (!isEnabled()) {
            return;
        }
        if (mc == null || mc.player == null || mc.level == null) {
            anchorPos = null;
            anchorLevel = null;
            activeTicks = 0;
            frozen = false;
            unstickTicksRemaining = 0;
            handlingServerTeleport = false;
            critPulseCooldownTicks = 0;
            maceReArmDelayTicks = 0;
            reanchorAfterUnstick = false;
            managedByRecast = false;
            recastPrevEnabled = false;
            setEnabledQuiet(false);
            return;
        }
        if (anchorLevel != null && anchorLevel != mc.level) {
            anchorLevel = mc.level;
            anchorPos = null;
            activeTicks = 0;
            frozen = false;
            unstickTicksRemaining = 0;
            managedByRecast = false;
            recastPrevEnabled = false;
            mc.player.setNoGravity(false);
            setEnabledQuiet(false);
            return;
        }
        anchorLevel = mc.level;
        LocalPlayer player = mc.player;
        if (critPulseCooldownTicks > 0) {
            critPulseCooldownTicks--;
        }
        if (maceReArmDelayTicks > 0) {
            maceReArmDelayTicks--;
        }

        if (managedByRecast) {
            if (unstickTicksRemaining > 0) {
                unstickTicksRemaining--;
                if (unstickTicksRemaining > 0) {
                    frozen = false;
                    player.setNoGravity(false);
                    return;
                }
                if (reanchorAfterUnstick) {
                    reanchorAfterUnstick = false;
                    anchorPos = player.position();
                    player.setDeltaMovement(Vec3.ZERO);
                }
            }
            if (shouldPulseRecastKeepAlive(activeTicks, unstickTicksRemaining)) {
                unstickTicksRemaining = 1;
                reanchorAfterUnstick = true;
                frozen = false;
                player.setNoGravity(false);
                activeTicks++;
                return;
            }
            frozen = true;
            activeTicks++;
            if (anchorPos == null) {
                anchorPos = player.position();
            }
            player.setNoGravity(true);
            player.setDeltaMovement(Vec3.ZERO);
            if (player.fallDistance >= 2.5) {
                player.resetFallDistance();
            }
            player.setPos(anchorPos.x, anchorPos.y, anchorPos.z);
            player.xo = anchorPos.x;
            player.yo = anchorPos.y;
            player.zo = anchorPos.z;
            return;
        }
        if (Module.isScreenBlocking(mc, workInGui.get())) {
            player.setNoGravity(false);
            return;
        }

        if (unstickTicksRemaining > 0) {
            unstickTicksRemaining--;
            if (unstickTicksRemaining > 0) {
                player.setNoGravity(false);
                return;
            }
            if (reanchorAfterUnstick) {
                reanchorAfterUnstick = false;
                if (player.onGround() && (catchMoment.get() || maceMoment.get())) {
                    frozen = false;
                    anchorPos = null;
                    player.setNoGravity(false);
                    return;
                }
                anchorPos = player.position();
            }
        }

        if (maceMoment.get()) {
            if (!frozen) {
                if (maceReArmDelayTicks == 0 && shouldCatchMaceMoment(
                        player.onGround(),
                        player.isInWater(),
                        player.onClimbable(),
                        player.getAbilities().flying,
                        player.getDeltaMovement().y,
                        (float) player.fallDistance,
                        measureHeightAboveGround(mc, player),
                        maceHeight.get()
                )) {
                    frozen = true;
                    anchorPos = player.position();
                    activeTicks = 0;
                } else {
                    player.setNoGravity(false);
                    anchorPos = null;
                    return;
                }
            } else if (player.onGround()) {
                frozen = false;
                anchorPos = null;
                player.setNoGravity(false);
                return;
            }
        } else if (catchMoment.get() && !frozen) {
            if (isFallingMoment(
                    player.onGround(),
                    player.isInWater(),
                    player.onClimbable(),
                    player.getAbilities().flying,
                    player.getDeltaMovement().y,
                    (float) player.fallDistance
            )) {
                frozen = true;
                anchorPos = player.position();
                activeTicks = 0;
            } else {
                player.setNoGravity(false);
                anchorPos = null;
                return;
            }
        } else if (catchMoment.get() && frozen && player.onGround()) {
            frozen = false;
            anchorPos = null;
            player.setNoGravity(false);
            return;
        }

        activeTicks++;
        if (hasExceededDuration(activeTicks, maxDuration.get())) {
            setEnabled(false);
            return;
        }

        if (crits.get()
                && !mode.is("Hover")
                && critPulseCooldownTicks == 0
                && !player.onGround()
                && player.fallDistance <= 0.05
                && player.getAttackStrengthScale(0.5f) >= 0.90f
                && mc.hitResult instanceof EntityHitResult entityHit
                && entityHit.getEntity() instanceof LivingEntity living
                && living.isAlive()
                && living != player
                && entityHit.getLocation().distanceTo(player.getEyePosition()) <= 3.5) {
            unstickTicksRemaining = 1;
            reanchorAfterUnstick = true;
            critPulseCooldownTicks = 8;
            player.setNoGravity(false);
            return;
        }

        if (mode.is("Hover")) {
            player.setNoGravity(true);
            player.setDeltaMovement(0.0, -0.004, 0.0);
            if (!crits.get() && !maceMoment.get()) {
                player.resetFallDistance();
            }
            anchorPos = player.position();
            return;
        }

        if (anchorPos == null) {
            anchorPos = player.position();
        }
        player.setNoGravity(true);
        player.setDeltaMovement(Vec3.ZERO);
        if (!crits.get() && !maceMoment.get()) {
            player.resetFallDistance();
        }
        player.setPos(anchorPos.x, anchorPos.y, anchorPos.z);
        player.xo = anchorPos.x;
        player.yo = anchorPos.y;
        player.zo = anchorPos.z;
    }

    public boolean shouldCancelMove() {
        return isActivelyFrozen() && (managedByRecast || !mode.is("Hover"));
    }

    private boolean isReallyMode() {
        return mode.is("ReallyWorld") || mode.is("RwTest");
    }

    public boolean shouldCancelSendPosition() {
        if (managedByRecast) {
            return false;
        }
        return isActivelyFrozen() && (mode.is("Strict") || isReallyMode() || (mode.is("Freeze") && !allowLook.get()));
    }

    @Override
    public void onMovementInput(dev.workutadlc.event.MovementInput input) {
        if (!isActivelyFrozen()) {
            return;
        }
        if (managedByRecast || !mode.is("Hover")) {
            input.setCancelled(true);
        }
    }

    @Override
    public void onSyncPosition(LocalPlayer player, dev.workutadlc.event.PlayerSync sync) {
        if (!isActivelyFrozen() || !isReallyMode() || player == null) {
            return;
        }
        sync.setCancelled(true);
        if (anchorPos != null) {
            player.setDeltaMovement(Vec3.ZERO);
            player.setPos(anchorPos.x, anchorPos.y, anchorPos.z);
        }
    }

    @Override
    public boolean onPacketReceive(Packet<?> packet) {
        if (!isReallyMode() || !isActivelyFrozen() || !(packet instanceof ClientboundPlayerPositionPacket position)) {
            return false;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null) {
            return false;
        }
        Vec3 base = anchorPos != null ? anchorPos : mc.player.position();
        var absolute = net.minecraft.world.entity.PositionMoveRotation.calculateAbsolute(
                new net.minecraft.world.entity.PositionMoveRotation(base, Vec3.ZERO, mc.player.getYRot(), mc.player.getXRot()),
                position.change(), position.relatives()
        );
        serverSetbackPos = absolute.position();
        if (mode.is("ReallyWorld")) {
            anchorPos = serverSetbackPos;
            serverSequenceTick = mc.player.tickCount;
        } else {
            anchorPos = serverSetbackPos;
        }
        return false;
    }

    @Override
    public boolean onPacketSend(Packet<?> packet) {
        if (!isReallyMode() || !isActivelyFrozen() || handlingServerTeleport) {
            return false;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null) {
            return false;
        }
        if (packet instanceof ServerboundMovePlayerPacket
                || packet instanceof ServerboundClientTickEndPacket
                || packet instanceof ServerboundPlayerInputPacket
                || packet instanceof ServerboundPlayerCommandPacket) {
            return true;
        }
        boolean useLike = packet instanceof ServerboundUseItemPacket
                || packet instanceof ServerboundUseItemOnPacket
                || (packet instanceof ServerboundPlayerActionPacket action
                && (action.getAction() == ServerboundPlayerActionPacket.Action.RELEASE_USE_ITEM
                || action.getAction() == ServerboundPlayerActionPacket.Action.DROP_ITEM
                || action.getAction() == ServerboundPlayerActionPacket.Action.DROP_ALL_ITEMS));
        if (useLike) {
            float yaw = mc.player.getYRot();
            float pitch = mc.player.getXRot();
            if (!hasLastPacketRotation || Math.abs(Mth.wrapDegrees(yaw - lastPacketYaw)) > 0.001F
                    || Math.abs(pitch - lastPacketPitch) > 0.001F) {
                dev.workutadlc.util.SilentPacketSender.sendSilently(
                        new ServerboundMovePlayerPacket.Rot(yaw, pitch, mc.player.onGround(), mc.player.horizontalCollision));
                lastPacketYaw = yaw;
                lastPacketPitch = pitch;
                hasLastPacketRotation = true;
            }
            if (reallyworld360.get() && packet instanceof ServerboundUseItemPacket) {
                try {
                    var handler = ((dev.workutadlc.mixin.ClientLevelAccessor) mc.level).pulse$predictionHandler().startPredicting();
                    try {
                        dev.workutadlc.util.SilentPacketSender.sendSilently(
                                new ServerboundUseItemPacket(mc.player.getUsedItemHand(), handler.currentSequence(), yaw, pitch));
                    } finally {
                        handler.close();
                    }
                } catch (Throwable ignored) {
                }
            }
        }
        return false;
    }

    public boolean shouldCancelVelocity(int entityId) {
        if (!isActivelyFrozen() || (!managedByRecast && mode.is("Hover"))) {
            return false;
        }
        if (!managedByRecast && !mode.is("Strict") && !cancelVelocity.get()) {
            return false;
        }
        Minecraft mc = Minecraft.getInstance();
        return mc != null && mc.player != null && mc.player.getId() == entityId;
    }

    public void setHandlingServerTeleport(boolean handling) {
        this.handlingServerTeleport = handling;
    }

    public boolean shouldCancelPacket(Packet<?> packet) {
        if (!isActivelyFrozen() || handlingServerTeleport) {
            return false;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null) {
            return false;
        }
        if (managedByRecast) {
            return shouldCancelOutgoing(
                    "Freeze",
                    true,
                    true,
                    packet instanceof ServerboundMovePlayerPacket,
                    packet instanceof ServerboundMovePlayerPacket.Rot,
                    packet instanceof ServerboundPlayerInputPacket
            );
        }
        return shouldCancelOutgoing(
                mode.get(),
                allowLook.get(),
                cancelInput.get(),
                packet instanceof ServerboundMovePlayerPacket,
                packet instanceof ServerboundMovePlayerPacket.Rot,
                packet instanceof ServerboundPlayerInputPacket
        );
    }

    public static boolean shouldCancelOutgoing(String modeName, boolean allowLookRot, boolean cancelInputPkt,
                                               boolean isMovePacket, boolean isRotPacket, boolean isInputPacket) {
        if ("Hover".equals(modeName)) {
            return false;
        }
        if ("Strict".equals(modeName)) {
            return isMovePacket || isInputPacket;
        }
        if (isMovePacket) {
            return !(allowLookRot && isRotPacket);
        }
        if (isInputPacket) {
            return cancelInputPkt;
        }
        return false;
    }

    public static boolean hasExceededDuration(int ticks, double maxDurationSeconds) {
        if (maxDurationSeconds <= 0.01) {
            return false;
        }
        int limitTicks = Math.max(1, (int) Math.round(maxDurationSeconds * 20.0));
        return ticks >= limitTicks;
    }

    public void onServerTeleport(Vec3 newPos) {
        if (!isEnabled() || !isActivelyFrozen()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.player != null) {
            mc.player.setDeltaMovement(Vec3.ZERO);
        }
        if (managedByRecast) {
            releaseRecastFreeze(mc);
            ElytraTargetModule et = ModuleManager.getInstance().getElytraTarget();
            if (et != null) {
                et.onAirStuckSetback();
            }
            return;
        }
        if (disableOnFlag.get()) {
            setEnabled(false);
        } else {
            anchorPos = newPos;
            activeTicks = 0;
        }
    }

    @Override
    public void onHudRender(PulseDrawContext ctx, DeltaTracker deltaTracker, float dt) {
        if (!showHud.get()) {
            return;
        }
        float anim = Math.max(0.0f, Math.min(1.0f, getToggleAnim().getValue()));
        if (anim <= 0.02f) {
            return;
        }

        M3ColorScheme scheme = M3ThemeManager.getInstance().getScheme();
        InterfaceModule ui = ModuleManager.getInstance().getInterfaceModule();
        float sc = ui != null ? ui.getHudScale() : 1.0f;

        String title = "AIR STUCK";
        String modeLabel;
        String timerLabel;
        if (maceMoment.get()) {
            modeLabel = frozen ? "MACE" : "MACE WAIT";
            timerLabel = frozen ? String.format(Locale.ROOT, "%.1fs", activeTicks / 20.0f) : "...";
        } else {
            modeLabel = (catchMoment.get() && !frozen)
                    ? "WAIT"
                    : (unstickTicksRemaining > 0 ? "CRIT" : mode.get().toUpperCase(Locale.ROOT));
            timerLabel = (catchMoment.get() && !frozen)
                    ? "..."
                    : String.format(Locale.ROOT, "%.1fs", activeTicks / 20.0f);
        }

        float titleSize = 7.0f;
        float subSize = 6.2f;
        float dotSize = 5.0f;
        float padX = 7.0f;
        float gap = 5.0f;

        float titleW = ctx.measureBoldText(title, titleSize);
        float modeW = ctx.measureText(modeLabel, subSize);
        float timerW = ctx.measureBoldText(timerLabel, subSize);

        float targetPillW = padX + dotSize + gap + titleW + gap + modeW + gap + timerW + padX;
        pillWidthAnim.setTarget(targetPillW);
        float pillW = Math.max(40.0f, pillWidthAnim.update(dt));
        boolean hasLimit = maxDuration.get() > 0.01;
        float pillH = hasLimit ? 19.0f : 16.5f;
        float radius = pillH * 0.5f;

        float anchorCenterX = ctx.getLogicalWidth() * 0.5f;
        float anchorTopY = ctx.getLogicalHeight() * 0.5f + 22.0f;
        float x = anchorCenterX - pillW * 0.5f;

        ctx.pushTransform();
        ctx.scaleAround(anchorCenterX, anchorTopY, sc, sc);
        ctx.scaleAround(anchorCenterX, anchorTopY + pillH * 0.5f,
                0.92f + 0.08f * anim, 0.92f + 0.08f * anim);
        boolean clipW = pillW < targetPillW - 0.5f;
        if (clipW) {
            ctx.pushScissor(x - 1.0f, anchorTopY - 1.0f, pillW + 2.0f, pillH + 2.0f);
        }

        ctx.drawElevationShadow(x, anchorTopY, pillW, pillH, radius, 1,
                ColorUtil.scaleAlpha(scheme.shadow(), 0.95f * anim));
        ctx.fillRoundedRect(x, anchorTopY, pillW, pillH, radius,
                ColorUtil.scaleAlpha(scheme.surfaceContainer(), 0.90f * anim));
        ctx.drawGlassSheen(x, anchorTopY, pillW, pillH, radius, anim);
        ctx.strokeRoundedRect(x, anchorTopY, pillW, pillH, radius, 0.85f,
                ColorUtil.scaleAlpha(scheme.primary(), 0.55f * anim));

        float pulse = 0.65f + 0.35f * (float) Math.sin(activeTicks * 0.28);
        float contentCenterY = anchorTopY + (hasLimit ? (pillH - 3.0f) * 0.5f : pillH * 0.5f);

        float curX = x + padX;
        ctx.fillRoundedRect(curX, contentCenterY - dotSize * 0.5f, dotSize, dotSize, dotSize * 0.5f,
                ColorUtil.scaleAlpha(scheme.primary(), pulse * anim));
        curX += dotSize + gap;

        ctx.drawBoldText(title, curX, contentCenterY - ctx.lineHeight(titleSize) * 0.5f, titleSize,
                ColorUtil.scaleAlpha(scheme.onSurface(), anim));
        curX += titleW + gap;

        ctx.drawText(modeLabel, curX, contentCenterY - ctx.lineHeight(subSize) * 0.5f + 0.2f, subSize,
                ColorUtil.scaleAlpha(scheme.onSurfaceVariant(), 0.90f * anim));
        curX += modeW + gap;

        ctx.drawBoldText(timerLabel, curX, contentCenterY - ctx.lineHeight(subSize) * 0.5f + 0.1f, subSize,
                ColorUtil.scaleAlpha(scheme.primary(), anim));

        if (hasLimit) {
            int maxTicks = Math.max(1, (int) Math.round(maxDuration.get() * 20.0));
            float targetProgress = Math.max(0.0f, Math.min(1.0f, 1.0f - (float) activeTicks / maxTicks));
            progressAnim.setTarget(targetProgress);
            float progress = Math.max(0.0f, Math.min(1.0f, progressAnim.update(dt)));
            float barX = x + radius * 0.85f;
            float barW = Math.max(8.0f, pillW - radius * 1.7f);
            float barY = anchorTopY + pillH - 3.6f;
            ctx.fillRoundedRect(barX, barY, barW, 1.8f, 0.9f,
                    ColorUtil.scaleAlpha(scheme.surfaceContainerHighest(), 0.70f * anim));
            if (progress > 0.01f) {
                ctx.fillRoundedRectGradientH(barX, barY, barW * progress, 1.8f, 0.9f,
                        ColorUtil.scaleAlpha(scheme.primary(), 0.95f * anim),
                        ColorUtil.scaleAlpha(scheme.tertiary(), 0.95f * anim));
            }
        }

        if (clipW) {
            ctx.popScissor();
        }
        ctx.popTransform();
    }
}
