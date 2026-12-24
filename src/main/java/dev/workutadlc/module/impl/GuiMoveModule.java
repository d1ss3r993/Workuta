package dev.workutadlc.module.impl;

import com.mojang.blaze3d.platform.InputConstants;
import dev.workutadlc.bind.Bind;
import dev.workutadlc.bind.BindManager;
import dev.workutadlc.bind.BindMode;
import dev.workutadlc.gui.PulseClickGuiScreen;
import dev.workutadlc.module.Category;
import dev.workutadlc.module.Module;
import dev.workutadlc.module.ModuleManager;
import dev.workutadlc.module.ModuleTier;
import dev.workutadlc.module.setting.BooleanSetting;
import dev.workutadlc.module.setting.ModeSetting;
import dev.workutadlc.module.setting.NumberSetting;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.InBedChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractCommandBlockEditScreen;
import net.minecraft.client.gui.screens.inventory.AbstractSignEditScreen;
import net.minecraft.client.gui.screens.inventory.AnvilScreen;
import net.minecraft.client.gui.screens.inventory.BookEditScreen;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ServerboundContainerClosePacket;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.world.inventory.ContainerInput;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;

/**
 * Movement module: allows walking, jumping, and sprinting while non-text GUI screens are open,
 * with Funtime/GrimAC-safe Stop -> Swap -> Resume micro-pause before ANY container click or swap.
 */
public final class GuiMoveModule extends Module {
    public record PendingClick(
            int containerId,
            int slotNum,
            int buttonNum,
            ContainerInput input,
            Runnable postAction,
            Runnable onCancel
    ) {
        public PendingClick(
                int containerId,
                int slotNum,
                int buttonNum,
                ContainerInput input,
                Runnable postAction
        ) {
            this(containerId, slotNum, buttonNum, input, postAction, null);
        }
    }

    public record ModeTiming(
            boolean pauseBeforeClick,
            int stopTicks,
            int resumeTicks,
            int clickIntervalTicks,
            boolean allowSprintInGui,
            boolean sendStopSprintPacket,
            boolean cancelCloseWhileQueued
    ) {
    }

    private final ModeSetting mode = addSetting(new ModeSetting(
            "Mode",
            "Inventory bypass profile: Universal (custom), Funtime, Grim, Matrix, SpookyTime",
            List.of("Universal", "Funtime", "Grim", "Matrix", "SpookyTime"),
            "Universal"
    ));
    private final BooleanSetting allowSneak = addSetting(new BooleanSetting(
            "Allow Sneak", "Also allow holding sneak while in GUI", false
    ));
    private final BooleanSetting stopOnClick = addSetting(new BooleanSetting(
            "Stop On Click", "Briefly stop movement before swapping items so anti-cheat allows clicks", true
    ), () -> "Universal".equals(mode.get()));
    private final NumberSetting stopTicks = addSetting(new NumberSetting(
            "Stop Ticks", "Pause duration before sending swap/click packet (0 = instant)", 0.0, 6.0, 1.0, 0.0, "t"
    ), () -> "Universal".equals(mode.get()));

    private final Deque<PendingClick> pendingClicks = new ArrayDeque<>();
    private int pauseTicksRemaining;
    private int resumeHoldTicks;
    private int clickPaceTicks;
    private boolean replayingClick;
    private boolean wasPausedLastTick;
    private boolean syncedKeysInGui;

    public GuiMoveModule() {
        super("gui_move", "GuiMove",
                "Keep moving in GUI & pause briefly before ANY item swap so anti-cheat allows it",
                Category.MOVEMENT, Bind.NONE, false, ModuleTier.RAGE);
    }

    public ModeSetting getModeSetting() {
        return mode;
    }

    public static ModeTiming resolveModeTiming(String modeName, boolean stopOnClick, int customStopTicks) {
        String m = modeName == null ? "Universal" : modeName;
        return switch (m) {
            case "Funtime" -> new ModeTiming(true, 2, 2, 1, false, true, false);
            case "Grim" -> new ModeTiming(true, 1, 1, 1, true, true, true);
            case "Matrix" -> new ModeTiming(true, 1, 1, 0, false, true, false);
            case "SpookyTime" -> new ModeTiming(true, 2, 2, 2, false, true, false);
            default -> new ModeTiming(
                    stopOnClick && customStopTicks > 0,
                    Math.max(0, customStopTicks),
                    customStopTicks > 0 ? 1 : 0,
                    0,
                    true,
                    false,
                    false
            );
        };
    }

    @Override
    protected void onDisable() {
        cancelPendingClicks();
        pauseTicksRemaining = 0;
        resumeHoldTicks = 0;
        clickPaceTicks = 0;
        replayingClick = false;
        wasPausedLastTick = false;
        if (syncedKeysInGui) {
            Minecraft mc = Minecraft.getInstance();
            if (mc != null && mc.options != null) {
                if (mc.gui != null && mc.gui.screen() != null) {
                    releaseMovementKeys(mc);
                } else {
                    syncMovementKeys(mc);
                }
            }
            syncedKeysInGui = false;
        }
    }

    private void cancelPendingClicks() {
        while (!pendingClicks.isEmpty()) {
            PendingClick click = pendingClicks.pollFirst();
            if (click.onCancel() != null) {
                click.onCancel().run();
            }
        }
    }

    public boolean isAllowedScreen(Screen screen) {
        if (screen == null) {
            return false;
        }
        if (screen instanceof ChatScreen
                || screen instanceof InBedChatScreen
                || screen instanceof AnvilScreen
                || screen instanceof AbstractSignEditScreen
                || screen instanceof BookEditScreen
                || screen instanceof AbstractCommandBlockEditScreen) {
            return false;
        }
        if (screen instanceof PulseClickGuiScreen gui && gui.isTypingOrBinding()) {
            return false;
        }
        if (screen.getFocused() instanceof EditBox) {
            return false;
        }
        return true;
    }

    public static boolean shouldPauseForClick(
            boolean moduleEnabled,
            boolean stopOnClickEnabled,
            boolean replaying,
            boolean playerMoving,
            boolean hasQueuedClicks
    ) {
        return moduleEnabled && stopOnClickEnabled && !replaying && (playerMoving || hasQueuedClicks);
    }

    public static boolean isDuplicateSwap(
            Deque<PendingClick> queue,
            int containerId,
            int slotNum,
            int buttonNum,
            ContainerInput input
    ) {
        if (input != ContainerInput.SWAP || queue == null || queue.isEmpty()) {
            return false;
        }
        for (PendingClick existing : queue) {
            if (existing.input() == ContainerInput.SWAP
                    && existing.containerId() == containerId
                    && existing.slotNum() == slotNum
                    && existing.buttonNum() == buttonNum) {
                return true;
            }
        }
        return false;
    }

    public boolean hasPendingClicks() {
        return !pendingClicks.isEmpty();
    }

    public boolean isMovementPaused() {
        return isEnabled() && (pauseTicksRemaining > 0 || resumeHoldTicks > 0 || !pendingClicks.isEmpty());
    }

    public boolean isReplayingClick() {
        return replayingClick;
    }

    public boolean isSprintAllowedInGui() {
        return !isEnabled() || resolveModeTiming(mode.get(), stopOnClick.get(), stopTicks.getInt()).allowSprintInGui();
    }

    public boolean shouldCancelPacket(Packet<?> packet) {
        return isEnabled()
                && resolveModeTiming(mode.get(), stopOnClick.get(), stopTicks.getInt()).cancelCloseWhileQueued()
                && hasPendingClicks()
                && packet instanceof ServerboundContainerClosePacket;
    }

    public boolean interceptContainerInput(
            Minecraft mc, int containerId, int slotNum, int buttonNum, ContainerInput input
    ) {
        ModeTiming timing = resolveModeTiming(mode.get(), stopOnClick.get(), stopTicks.getInt());
        if (mc == null || !timing.pauseBeforeClick() || !shouldPauseForClick(
                isEnabled(), true, replayingClick, isPlayerMoving(mc), !pendingClicks.isEmpty())) {
            return false;
        }
        enqueueClickAndPause(mc, containerId, slotNum, buttonNum, input, null, null, timing);
        return true;
    }

    public boolean enqueueWithPostAction(
            Minecraft mc, int containerId, int slotNum, int buttonNum, ContainerInput input, Runnable postAction
    ) {
        ModeTiming timing = resolveModeTiming(mode.get(), stopOnClick.get(), stopTicks.getInt());
        if (mc == null || !timing.pauseBeforeClick() || !shouldPauseForClick(
                isEnabled(), true, replayingClick, isPlayerMoving(mc), !pendingClicks.isEmpty())) {
            return false;
        }
        enqueueClickAndPause(mc, containerId, slotNum, buttonNum, input, postAction, null, timing);
        return true;
    }

    public void runOrEnqueueWithPostAction(
            Minecraft mc,
            int containerId,
            int slotNum,
            int buttonNum,
            ContainerInput input,
            Runnable postAction,
            Runnable onCancel
    ) {
        if (mc == null || mc.player == null || mc.gameMode == null) {
            if (onCancel != null) {
                onCancel.run();
            }
            return;
        }
        ModeTiming timing = resolveModeTiming(mode.get(), stopOnClick.get(), stopTicks.getInt());
        if (!timing.pauseBeforeClick() || !shouldPauseForClick(
                isEnabled(), true, replayingClick, isPlayerMoving(mc), !pendingClicks.isEmpty())) {
            executeImmediateClick(mc, containerId, slotNum, buttonNum, input);
            if (postAction != null) {
                postAction.run();
            }
            return;
        }
        enqueueClickAndPause(mc, containerId, slotNum, buttonNum, input, postAction, onCancel, timing);
    }

    public void executeImmediateClick(
            Minecraft mc, int containerId, int slotNum, int buttonNum, ContainerInput input
    ) {
        if (mc == null || mc.player == null || mc.gameMode == null) {
            return;
        }
        boolean prev = replayingClick;
        replayingClick = true;
        try {
            mc.gameMode.handleContainerInput(containerId, slotNum, buttonNum, input, mc.player);
        } finally {
            replayingClick = prev;
        }
    }

    private void enqueueClickAndPause(
            Minecraft mc, int containerId, int slotNum, int buttonNum, ContainerInput input,
            Runnable postAction, Runnable onCancel, ModeTiming timing
    ) {
        if (postAction == null && isDuplicateSwap(pendingClicks, containerId, slotNum, buttonNum, input)) {
            releaseMovementKeys(mc);
            if (mc.player != null) {
                if (timing.sendStopSprintPacket() && mc.player.isSprinting() && mc.player.connection != null) {
                    mc.player.connection.send(new ServerboundPlayerCommandPacket(
                            mc.player, ServerboundPlayerCommandPacket.Action.STOP_SPRINTING
                    ));
                }
                mc.player.setSprinting(false);
            }
            return;
        }
        if (pendingClicks.size() >= 64) {
            if (onCancel != null) {
                onCancel.run();
            }
            return;
        }
        boolean wasEmpty = pendingClicks.isEmpty();
        pendingClicks.addLast(new PendingClick(containerId, slotNum, buttonNum, input, postAction, onCancel));
        if (wasEmpty && timing.stopTicks() > 0) {
            pauseTicksRemaining = Math.max(pauseTicksRemaining, timing.stopTicks());
            clickPaceTicks = 0;
        }
        releaseMovementKeys(mc);
        if (mc.player != null) {
            if (timing.sendStopSprintPacket() && mc.player.isSprinting() && mc.player.connection != null) {
                mc.player.connection.send(new ServerboundPlayerCommandPacket(
                        mc.player, ServerboundPlayerCommandPacket.Action.STOP_SPRINTING
                ));
            }
            mc.player.setSprinting(false);
        }
    }

    private static boolean isPlayerMoving(Minecraft mc) {
        if (mc.options != null && (mc.options.keyUp.isDown()
                || mc.options.keyDown.isDown()
                || mc.options.keyLeft.isDown()
                || mc.options.keyRight.isDown()
                || mc.options.keyJump.isDown()
                || mc.options.keySprint.isDown())) {
            return true;
        }
        return mc.player != null && Math.hypot(mc.player.getDeltaMovement().x, mc.player.getDeltaMovement().z) > 0.015;
    }

    @Override
    public void onTick(Minecraft mc) {
        if (mc.player == null || mc.options == null) {
            cancelPendingClicks();
            pauseTicksRemaining = 0;
            resumeHoldTicks = 0;
            clickPaceTicks = 0;
            wasPausedLastTick = false;
            return;
        }

        ModeTiming timing = resolveModeTiming(mode.get(), stopOnClick.get(), stopTicks.getInt());
        if (!pendingClicks.isEmpty()) {
            releaseMovementKeys(mc);
            if (timing.sendStopSprintPacket() && mc.player.isSprinting() && mc.player.connection != null) {
                mc.player.connection.send(new ServerboundPlayerCommandPacket(
                        mc.player, ServerboundPlayerCommandPacket.Action.STOP_SPRINTING
                ));
            }
            mc.player.setSprinting(false);
            if (pauseTicksRemaining > 0) {
                pauseTicksRemaining--;
            } else if (timing.clickIntervalTicks() > 0) {
                if (clickPaceTicks > 0) {
                    clickPaceTicks--;
                } else {
                    int activeContainerId = mc.player.containerMenu != null
                            ? mc.player.containerMenu.containerId
                            : mc.player.inventoryMenu.containerId;
                    PendingClick click = pendingClicks.pollFirst();
                    if (click != null) {
                        executeQueuedClick(mc, activeContainerId, click);
                    }
                    if (pendingClicks.isEmpty()) {
                        resumeHoldTicks = timing.resumeTicks();
                        clickPaceTicks = 0;
                    } else {
                        clickPaceTicks = Math.max(0, timing.clickIntervalTicks() - 1);
                    }
                }
            } else {
                int activeContainerId = mc.player.containerMenu != null
                        ? mc.player.containerMenu.containerId
                        : mc.player.inventoryMenu.containerId;
                while (!pendingClicks.isEmpty()) {
                    PendingClick click = pendingClicks.pollFirst();
                    executeQueuedClick(mc, activeContainerId, click);
                }
                resumeHoldTicks = timing.resumeTicks();
                clickPaceTicks = 0;
            }
            wasPausedLastTick = true;
            return;
        }

        if (resumeHoldTicks > 0) {
            resumeHoldTicks--;
            releaseMovementKeys(mc);
            mc.player.setSprinting(false);
            wasPausedLastTick = true;
            return;
        }

        Screen screen = mc.gui != null ? mc.gui.screen() : null;
        if (!isAllowedScreen(screen)) {
            if (wasPausedLastTick || syncedKeysInGui) {
                wasPausedLastTick = false;
                syncedKeysInGui = false;
                if (screen != null) {
                    releaseMovementKeys(mc);
                } else {
                    syncMovementKeys(mc);
                }
            }
            return;
        }
        wasPausedLastTick = false;
        syncedKeysInGui = true;
        syncMovementKeys(mc);
    }

    private void executeQueuedClick(Minecraft mc, int activeContainerId, PendingClick click) {
        replayingClick = true;
        try {
            if (mc.gameMode != null && click.containerId() == activeContainerId) {
                mc.gameMode.handleContainerInput(
                        click.containerId(), click.slotNum(), click.buttonNum(), click.input(), mc.player
                );
                if (click.postAction() != null) {
                    try {
                        click.postAction().run();
                    } catch (Throwable t) {
                        dev.workutadlc.WorkutaDLCClient.LOGGER.warn("GuiMove postAction failed", t);
                    }
                }
            } else if (click.onCancel() != null) {
                click.onCancel().run();
            }
        } finally {
            replayingClick = false;
        }
    }

    private void syncMovementKeys(Minecraft mc) {
        syncKey(mc, mc.options.keyUp);
        syncKey(mc, mc.options.keyDown);
        syncKey(mc, mc.options.keyLeft);
        syncKey(mc, mc.options.keyRight);
        syncKey(mc, mc.options.keyJump);
        if (resolveModeTiming(mode.get(), stopOnClick.get(), stopTicks.getInt()).allowSprintInGui()) {
            AutoSprintModule autoSprint = ModuleManager.getInstance().getAutoSprint();
            if (autoSprint != null && autoSprint.isForcingSprint()) {
                mc.options.keySprint.setDown(true);
            } else {
                syncKey(mc, mc.options.keySprint);
            }
        } else {
            mc.options.keySprint.setDown(false);
            if (mc.player != null) {
                mc.player.setSprinting(false);
            }
        }
        if (allowSneak.get()) {
            syncKey(mc, mc.options.keyShift);
        }
    }

    private static void releaseMovementKeys(Minecraft mc) {
        if (mc.options == null) {
            return;
        }
        mc.options.keyUp.setDown(false);
        mc.options.keyDown.setDown(false);
        mc.options.keyLeft.setDown(false);
        mc.options.keyRight.setDown(false);
        mc.options.keyJump.setDown(false);
        mc.options.keySprint.setDown(false);
        mc.options.keyShift.setDown(false);
    }

    private static void syncKey(Minecraft mc, KeyMapping mapping) {
        InputConstants.Key bound = KeyMappingHelper.getBoundKeyOf(mapping);
        if (bound.getType() == InputConstants.Type.KEYBOARD && bound.getValue() >= 0) {
            mapping.setDown(InputConstants.isKeyDown(bound.getValue()));
        } else if (bound.getType() == InputConstants.Type.MOUSE && bound.getValue() >= 0) {
            mapping.setDown(BindManager.getInstance().isBindHeld(
                    mc, new Bind(Bind.InputType.MOUSE, bound.getValue(), BindMode.HOLD)));
        }
    }
}
