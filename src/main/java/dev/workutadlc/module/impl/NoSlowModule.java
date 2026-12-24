package dev.workutadlc.module.impl;

import dev.workutadlc.bind.Bind;
import dev.workutadlc.module.Category;
import dev.workutadlc.module.Module;
import dev.workutadlc.module.ModuleTier;
import dev.workutadlc.module.setting.ModeSetting;
import dev.workutadlc.util.SilentPacketSender;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundPingPacket;
import net.minecraft.network.protocol.common.ServerboundPongPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemPacket;
import net.minecraft.network.syncher.SynchedEntityData.DataValue;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Movement module (Rage): bypasses item-use slowdown for several anti-cheat profiles and
 * cancels cobweb / sweet berry bush slowdown.
 */
public final class NoSlowModule extends Module {
    public static final String MODE_VANILLA = "Vanilla";
    public static final String MODE_REALLY_WORLD = "ReallyWorld";
    public static final String MODE_DROP = "Drop";
    public static final String MODE_GRIM_73 = "Grim 73";
    public static final String MODE_GROUNDED_GRIM = "GroundedGrim";

    /**
     * Synched entity data id of {@code LivingEntity.DATA_LIVING_ENTITY_FLAGS} (bit 0 = using item).
     */
    private static final int LIVING_ENTITY_FLAGS_DATA_ID = 8;

    private final ModeSetting mode = addSetting(new ModeSetting(
            "Mode", "Slowdown bypass profile",
            List.of(MODE_VANILLA, MODE_REALLY_WORLD, MODE_DROP, MODE_GRIM_73, MODE_GROUNDED_GRIM),
            MODE_VANILLA
    ));

    private final Object bufferLock = new Object();
    private final CopyOnWriteArrayList<Packet<?>> bufferedPongs = new CopyOnWriteArrayList<>();
    private volatile boolean awaitingPingAfterUse;
    private volatile boolean pongBufferingArmed;
    private volatile boolean pongConfirmed;
    private volatile int pendingPingId;

    public NoSlowModule() {
        super("no_slow", "NoSlow", "Removes movement slowdown when using items or walking in cobwebs",
                Category.MOVEMENT, Bind.NONE, false, ModuleTier.RAGE);
    }

    /**
     * Legacy helper kept for existing tests/callers. Real module behavior is driven by
     * {@link #computeItemUseSpeedMultiplier(LocalPlayer, float)}.
     */
    public static float computeMultiplierForMode(String mode, float speedSetting, float vanillaMul, boolean matchedItem) {
        if (!matchedItem) {
            return vanillaMul;
        }
        float clampedSetting = Mth.clamp(speedSetting, Math.max(0.2f, vanillaMul), 1.0f);
        if ("Matrix".equalsIgnoreCase(mode)) {
            return Math.min(clampedSetting, 0.80f);
        }
        if ("Grim".equalsIgnoreCase(mode) || "Funtime".equalsIgnoreCase(mode)) {
            return Math.min(clampedSetting, 0.85f);
        }
        return clampedSetting;
    }

    @Override
    protected void onDisable() {
        reset();
    }

    @Override
    public void onTick(Minecraft mc) {
        if (!isActive()) {
            reset();
        }
    }

    /**
     * Client-thread equivalent of Dimasik's ItemUseSlowdownEvent listener.
     * Returns {@code 1.0f} when item-use slowdown is cancelled, otherwise {@code vanillaMul}.
     */
    public float computeItemUseSpeedMultiplier(LocalPlayer player, float vanillaMul) {
        if (!isEnabled() || player == null) {
            return vanillaMul;
        }
        String currentMode = mode.get();
        if (MODE_VANILLA.equals(currentMode)) {
            return 1.0f;
        }
        if (MODE_REALLY_WORLD.equals(currentMode)) {
            if (isActive()) {
                return handleGrimSlowdown(player) ? 1.0f : vanillaMul;
            }
            reset();
            return vanillaMul;
        }
        if (MODE_DROP.equals(currentMode)) {
            handleDropSlowdown(player);
            return 1.0f;
        }
        if (MODE_GRIM_73.equals(currentMode)) {
            return handleGrimSlowdown(player) ? 1.0f : vanillaMul;
        }
        if (MODE_GROUNDED_GRIM.equals(currentMode)) {
            if (isUsingBowOrCrossbow(player)) {
                return handleGrimSlowdown(player) ? 1.0f : vanillaMul;
            }
            reset();
            return vanillaMul;
        }
        return vanillaMul;
    }

    /**
     * Returns {@code true} when item-use slowdown is bypassed, so the sprint-slow flag should be skipped.
     * Side-effect free (never sends packets or mutates buffered state).
     */
    public boolean shouldPreventSlowFlag(LocalPlayer player) {
        if (!isEnabled() || player == null || !player.isUsingItem()) {
            return false;
        }
        String currentMode = mode.get();
        if (MODE_VANILLA.equals(currentMode) || MODE_DROP.equals(currentMode)) {
            return true;
        }
        if (MODE_REALLY_WORLD.equals(currentMode)) {
            return isActive() && wouldCancelGrimSlowdown(player);
        }
        if (MODE_GRIM_73.equals(currentMode)) {
            return wouldCancelGrimSlowdown(player);
        }
        if (MODE_GROUNDED_GRIM.equals(currentMode)) {
            return isUsingBowOrCrossbow(player) && wouldCancelGrimSlowdown(player);
        }
        return false;
    }

    public boolean shouldCancelStuckInBlock(BlockState state) {
        if (!isEnabled() || state == null) {
            return false;
        }
        return state.is(Blocks.COBWEB) || state.is(Blocks.SWEET_BERRY_BUSH);
    }

    @Override
    public boolean onPacketSend(Packet<?> packet) {
        if (packet == null) {
            return false;
        }
        if (!isActive()) {
            reset();
            return false;
        }
        if (!pongBufferingArmed) {
            return false;
        }
        if (packet instanceof ServerboundPongPacket pong) {
            if (!pongConfirmed && pong.getId() != pendingPingId) {
                return false;
            }
            synchronized (bufferLock) {
                pongConfirmed = true;
                bufferedPongs.add(pong);
            }
            return true;
        }
        if (isResetTrigger(packet)) {
            reset();
        }
        return false;
    }

    @Override
    public boolean onPacketReceive(Packet<?> packet) {
        if (packet == null) {
            return false;
        }
        if (!isActive()) {
            reset();
            return false;
        }
        if (packet instanceof ClientboundPlayerPositionPacket) {
            reset();
            return false;
        }
        Minecraft mc = Minecraft.getInstance();
        if (packet instanceof ClientboundSetEntityMotionPacket motionPacket) {
            if (mc.level != null && mc.level.getEntity(motionPacket.id()) instanceof LocalPlayer) {
                reset();
                return false;
            }
        }
        if (packet instanceof ClientboundSetEntityDataPacket dataPacket) {
            if (mc.level != null && mc.level.getEntity(dataPacket.id()) instanceof LocalPlayer) {
                Byte flags = extractLivingFlagsByte(dataPacket);
                if (flags != null) {
                    reset();
                    awaitingPingAfterUse = (flags & 1) != 0;
                }
            }
            return false;
        }
        if (awaitingPingAfterUse && packet instanceof ClientboundPingPacket pingPacket) {
            awaitingPingAfterUse = false;
            pongBufferingArmed = true;
            pendingPingId = pingPacket.getId();
        }
        return false;
    }

    private boolean handleGrimSlowdown(LocalPlayer player) {
        if (!pongConfirmed) {
            return false;
        }
        if (player.getUsedItemHand() == InteractionHand.OFF_HAND) {
            int selectedSlot = player.getInventory().getSelectedSlot();
            SilentPacketSender.sendSilently(new ServerboundSetCarriedItemPacket((selectedSlot + 1) % 9));
            SilentPacketSender.sendSilently(new ServerboundSetCarriedItemPacket(selectedSlot));
            return true;
        }
        if (player.isInWater()) {
            return true;
        }
        return mode.is(MODE_GRIM_73);
    }

    /**
     * Side-effect-free mirror of {@link #handleGrimSlowdown(LocalPlayer)} for sprint-flag checks.
     */
    private boolean wouldCancelGrimSlowdown(LocalPlayer player) {
        if (!pongConfirmed) {
            return false;
        }
        if (player.getUsedItemHand() == InteractionHand.OFF_HAND) {
            return true;
        }
        if (player.isInWater()) {
            return true;
        }
        return mode.is(MODE_GRIM_73);
    }

    private void handleDropSlowdown(LocalPlayer player) {
        if (player.isUsingItem()
                && player.getUsedItemHand() == InteractionHand.MAIN_HAND
                && player.getTicksUsingItem() == 0) {
            SilentPacketSender.sendSilently(new ServerboundPlayerActionPacket(
                    ServerboundPlayerActionPacket.Action.DROP_ALL_ITEMS,
                    BlockPos.ZERO,
                    player.getDirection()
            ));
        }
    }

    private void reset() {
        List<Packet<?>> toReplay;
        synchronized (bufferLock) {
            if (bufferedPongs.isEmpty()) {
                toReplay = List.of();
            } else {
                toReplay = List.copyOf(bufferedPongs);
                bufferedPongs.clear();
            }
            awaitingPingAfterUse = false;
            pongBufferingArmed = false;
            pongConfirmed = false;
            pendingPingId = 0;
        }
        if (!toReplay.isEmpty() && Minecraft.getInstance().getConnection() != null) {
            for (Packet<?> packet : toReplay) {
                SilentPacketSender.sendSilently(packet);
            }
        }
    }

    private boolean isActive() {
        return isActive(Minecraft.getInstance());
    }

    private boolean isActive(Minecraft mc) {
        if (mc == null || mc.player == null || mc.level == null) {
            return false;
        }
        return mode.is(MODE_GRIM_73)
                || mode.is(MODE_REALLY_WORLD)
                || (mode.is(MODE_GROUNDED_GRIM) && isUsingBowOrCrossbow(mc.player));
    }

    private static boolean isUsingBowOrCrossbow(LocalPlayer player) {
        if (player == null || !player.isUsingItem()) {
            return false;
        }
        ItemStack useItem = player.getUseItem();
        return useItem.is(Items.BOW) || useItem.is(Items.CROSSBOW);
    }

    private static boolean isResetTrigger(Packet<?> packet) {
        if (packet instanceof ServerboundSetCarriedItemPacket
                || packet instanceof ServerboundUseItemPacket
                || packet instanceof ServerboundUseItemOnPacket) {
            return true;
        }
        return packet instanceof ServerboundPlayerActionPacket actionPacket
                && actionPacket.getAction() == ServerboundPlayerActionPacket.Action.RELEASE_USE_ITEM;
    }

    private static Byte extractLivingFlagsByte(ClientboundSetEntityDataPacket packet) {
        for (DataValue<?> value : packet.packedItems()) {
            if (value.id() == LIVING_ENTITY_FLAGS_DATA_ID) {
                Object raw = value.value();
                if (raw instanceof Byte b) {
                    return b;
                }
            }
        }
        return null;
    }
}
