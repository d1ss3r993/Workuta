package dev.workutadlc.module.impl;

import com.mojang.blaze3d.platform.InputConstants;
import dev.workutadlc.bind.Bind;
import dev.workutadlc.bind.BindMode;
import dev.workutadlc.friend.FriendManager;
import dev.workutadlc.module.Category;
import dev.workutadlc.module.Module;
import dev.workutadlc.module.ModuleManager;
import dev.workutadlc.module.PanicManager;
import dev.workutadlc.module.setting.BooleanSetting;
import dev.workutadlc.module.setting.KeybindSetting;
import dev.workutadlc.module.setting.MultiSelectSetting;
import dev.workutadlc.module.setting.NumberSetting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;

import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Player module: context-aware Middle Click handler:
 * XP bottle on ground, friend toggle on non-hostile player, firework with Elytra, Ender Pearl at sky.
 */
public final class MiddleClickFunctionModule extends Module {
    public enum Action {
        NONE,
        FRIEND,
        EXPERIENCE,
        FIREWORK,
        PEARL
    }

    private final KeybindSetting triggerKey = addSetting(new KeybindSetting(
            "Trigger Key", "Button or key triggering MiddleClick actions",
            Bind.ofMouse(InputConstants.MOUSE_BUTTON_MIDDLE, BindMode.TOGGLE)
    ));
    private final MultiSelectSetting actions = addSetting(new MultiSelectSetting(
            "Actions", "Select enabled context actions for MiddleClick",
            List.of("Опыт", "Друзья", "Фейерверк", "Перка"),
            Set.of("Опыт", "Друзья", "Фейерверк", "Перка")
    ));
    private final BooleanSetting spamExp = addSetting(new BooleanSetting(
            "Спам опытом", "Continuously throw XP bottles while holding button on ground", true
    ), () -> actions.isSelected("Опыт"));
    private final BooleanSetting returnSlot = addSetting(new BooleanSetting(
            "Возврат слота", "Restore previous hotbar slot after using an item", true
    ));
    private final NumberSetting returnDelay = addSetting(new NumberSetting(
            "Задержка возврата", "Ticks before restoring slot / item after use (0 = instant)", 0.0, 5.0, 1.0, 0.0, "t"
    ), returnSlot::get);

    private boolean queuedPress;
    private boolean holdingTrigger;
    private int restoreHotbarSlot = -1;
    private int pendingInvSlot = -1;
    private int pendingHotbarSlot = -1;
    private int restoreTicks;
    private boolean pendingSwapInFlight;
    private final AtomicInteger actionEpoch = new AtomicInteger();
    private LocalPlayer lastPlayer;

    public MiddleClickFunctionModule() {
        super("middle_click_function", "MiddleClickFunction",
                "Smart MMB: XP on ground, Friend on peaceful player, Firework on Elytra, Pearl at sky",
                Category.PLAYER, Bind.NONE, false);
    }

    public static boolean isTargetAttackingPlayer(
            boolean isLastAttacker,
            int ticksSinceHurt,
            boolean targetSwinging,
            double distance
    ) {
        if (isLastAttacker && ticksSinceHurt >= 0 && ticksSinceHurt <= 120) {
            return true;
        }
        return targetSwinging && distance <= 5.0;
    }

    public static Action resolveAction(
            boolean wearingElytra,
            boolean fallFlying,
            boolean aimingAtPlayer,
            boolean playerAttackingYou,
            boolean aimingAtGround,
            boolean aimingAtSky,
            boolean allowFriend,
            boolean allowXp,
            boolean allowFirework,
            boolean allowPearl,
            boolean hasXp,
            boolean hasFirework,
            boolean hasPearl
    ) {
        if (wearingElytra && fallFlying && allowFirework && hasFirework) {
            return Action.FIREWORK;
        }
        if (allowFriend && aimingAtPlayer && !playerAttackingYou) {
            return Action.FRIEND;
        }
        if (allowXp && aimingAtGround && hasXp) {
            return Action.EXPERIENCE;
        }
        if (allowFirework && wearingElytra && hasFirework) {
            return Action.FIREWORK;
        }
        if (allowPearl && aimingAtSky && hasPearl) {
            return Action.PEARL;
        }
        if (allowPearl && hasPearl && !aimingAtPlayer && aimingAtGround && !(allowXp && hasXp)) {
            return Action.PEARL;
        }
        return Action.NONE;
    }

    public static boolean resolveQueuedPressAfterHoldCheck(
            boolean queuedPress, boolean windowActive, boolean screenOpen, boolean bindHeld
    ) {
        return windowActive && !screenOpen && queuedPress;
    }

    public static boolean resolveHoldingAfterHoldCheck(
            boolean holdingTrigger, boolean windowActive, boolean screenOpen, boolean bindHeld
    ) {
        return windowActive && !screenOpen && bindHeld && holdingTrigger;
    }

    public static int nextRestoreTicks(int currentTicks, boolean usedItemThisTick, int delayTicks) {
        if (usedItemThisTick) {
            return Math.max(0, delayTicks);
        }
        return currentTicks > 0 ? currentTicks - 1 : 0;
    }

    public boolean shouldConsumeMouseButton(int button, int action) {
        return shouldConsumeMouseButton(button, action, 0);
    }

    public boolean shouldConsumeMouseButton(int button, int action, int modifiers) {
        if (!isEnabled() || PanicManager.isPanicked()
                || (action != InputConstants.PRESS && action != InputConstants.RELEASE)) {
            return false;
        }
        Bind bind = triggerKey.get();
        if (!bind.isBound() || bind.type() != Bind.InputType.MOUSE || bind.code() != button) {
            return false;
        }
        if (action == InputConstants.PRESS && !bind.matchesPress(
                Bind.InputType.MOUSE, button, modifiers,
                dev.workutadlc.bind.BindManager.getInstance().hasMatchingChord(Bind.InputType.MOUSE, button, modifiers))) {
            return false;
        }
        Minecraft mc = Minecraft.getInstance();
        return mc != null && mc.player != null && (mc.gui == null || mc.gui.screen() == null);
    }

    @Override
    protected void onDisable() {
        actionEpoch.incrementAndGet();
        pendingSwapInFlight = false;
        executePendingRestore(Minecraft.getInstance());
        queuedPress = false;
        holdingTrigger = false;
    }

    @Override
    public void onInputEvent(Bind.InputType type, int code, int action, int modifiers) {
        if (!isEnabled()) {
            return;
        }
        Bind bind = triggerKey.get();
        if (!bind.isBound()) {
            return;
        }
        if (action == InputConstants.RELEASE) {
            if (bind.matchesRelease(type, code)) {
                holdingTrigger = false;
            }
            return;
        }
        if (action != InputConstants.PRESS || !bind.matchesPress(
                type, code, modifiers, dev.workutadlc.bind.BindManager.getInstance().hasMatchingChord(type, code, modifiers))) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null || (mc.gui != null && mc.gui.screen() != null)) {
            return;
        }
        queuedPress = true;
        holdingTrigger = true;
    }

    @Override
    public void onTick(Minecraft mc) {
        if (!isEnabled() || mc == null || mc.player == null || mc.gameMode == null) {
            holdingTrigger = false;
            queuedPress = false;
            if (lastPlayer != null) {
                actionEpoch.incrementAndGet();
                lastPlayer = null;
                pendingInvSlot = -1;
                pendingHotbarSlot = -1;
                restoreHotbarSlot = -1;
                restoreTicks = 0;
                pendingSwapInFlight = false;
            }
            return;
        }
        LocalPlayer player = mc.player;
        if (lastPlayer != player) {
            actionEpoch.incrementAndGet();
            lastPlayer = player;
            pendingInvSlot = -1;
            pendingHotbarSlot = -1;
            restoreHotbarSlot = -1;
            restoreTicks = 0;
            pendingSwapInFlight = false;
            holdingTrigger = false;
            queuedPress = false;
        }

        boolean windowActive = mc.isWindowActive();
        boolean screenOpen = mc.gui != null && mc.gui.screen() != null;
        boolean bindHeld = dev.workutadlc.bind.BindManager.getInstance().isBindHeld(mc, triggerKey.get());
        holdingTrigger = resolveHoldingAfterHoldCheck(holdingTrigger, windowActive, screenOpen, bindHeld);
        queuedPress = resolveQueuedPressAfterHoldCheck(queuedPress, windowActive, screenOpen, bindHeld);

        boolean usedItemThisTick = false;

        if (queuedPress || (holdingTrigger && spamExp.get())) {
            boolean singlePress = queuedPress;
            queuedPress = false;

            boolean wearingElytra = player.getItemBySlot(EquipmentSlot.CHEST).is(Items.ELYTRA);
            boolean fallFlying = player.isFallFlying();

            Avatar targetPlayer = resolveTargetPlayer(mc, player);
            boolean aimingAtPlayer = targetPlayer != null;
            boolean playerAttackingYou = false;
            if (targetPlayer != null) {
                LivingEntity lastAttacker = player.getLastHurtByMob();
                boolean isLast = lastAttacker == targetPlayer;
                int ticksSinceHurt = player.tickCount - player.getLastHurtByMobTimestamp();
                double dist = player.distanceTo(targetPlayer);
                playerAttackingYou = isTargetAttackingPlayer(isLast, ticksSinceHurt, targetPlayer.isSwinging(), dist);
            }

            boolean aimingAtGround = isAimingAtGround(mc, player);
            boolean aimingAtSky = isAimingAtSky(mc, player);

            Inventory inv = player.getInventory();
            int xpSlot = findItemSlot(player, inv, Items.EXPERIENCE_BOTTLE);
            int fwSlot = findItemSlot(player, inv, Items.FIREWORK_ROCKET);
            int pearlSlot = findItemSlot(player, inv, Items.ENDER_PEARL);
            ItemStack pearlStack = getStackAtSlot(player, inv, pearlSlot);
            boolean pearlReady = !pearlStack.isEmpty() && !player.getCooldowns().isOnCooldown(pearlStack);

            Action chosen = resolveAction(
                    wearingElytra,
                    fallFlying,
                    aimingAtPlayer,
                    playerAttackingYou,
                    aimingAtGround,
                    aimingAtSky,
                    actions.isSelected("Друзья"),
                    actions.isSelected("Опыт"),
                    actions.isSelected("Фейерверк"),
                    actions.isSelected("Перка"),
                    xpSlot != -1,
                    fwSlot != -1,
                    pearlReady
            );

            if (singlePress || chosen == Action.EXPERIENCE) {
                switch (chosen) {
                    case FRIEND -> {
                        if (targetPlayer != null) {
                            FriendManager.getInstance().toggleWithFeedback(targetPlayer.getName().getString());
                        }
                    }
                    case EXPERIENCE -> usedItemThisTick = useItemFromSlot(mc, player, inv, xpSlot);
                    case FIREWORK -> usedItemThisTick = useItemFromSlot(mc, player, inv, fwSlot);
                    case PEARL -> usedItemThisTick = useItemFromSlot(mc, player, inv, pearlSlot);
                    case NONE -> {
                    }
                }
            }
        }

        if (!usedItemThisTick && restoreTicks > 0) {
            restoreTicks = nextRestoreTicks(restoreTicks, false, returnDelay.getInt());
            if (restoreTicks == 0) {
                executePendingRestore(mc);
            }
        }
    }

    private boolean useItemFromSlot(Minecraft mc, LocalPlayer player, Inventory inv, int targetSlot) {
        if (targetSlot == -1 || mc.gameMode == null) {
            return false;
        }
        int delay = returnDelay.getInt();
        if (targetSlot == -2) {
            if (player.getOffhandItem().isEmpty()) {
                return false;
            }
            useHand(mc, player, InteractionHand.OFF_HAND);
            if (restoreHotbarSlot >= 0 || pendingInvSlot >= 0) {
                if (delay <= 0) {
                    executePendingRestore(mc);
                } else {
                    restoreTicks = nextRestoreTicks(restoreTicks, true, delay);
                }
            }
            return true;
        }

        ItemStack stack = inv.getItem(targetSlot);
        if (stack.isEmpty()) {
            return false;
        }

        int cur = inv.getSelectedSlot();
        if (targetSlot == cur) {
            useHand(mc, player, InteractionHand.MAIN_HAND);
            boolean keepForSpam = holdingTrigger && spamExp.get() && stack.is(Items.EXPERIENCE_BOTTLE);
            if (restoreHotbarSlot >= 0 || pendingInvSlot >= 0) {
                if (delay <= 0 && !keepForSpam) {
                    executePendingRestore(mc);
                } else {
                    restoreTicks = nextRestoreTicks(restoreTicks, true, Math.max(1, delay));
                }
            }
            return true;
        }

        if (targetSlot >= 0 && targetSlot < 9) {
            if (pendingInvSlot >= 0) {
                executePendingRestore(mc);
                cur = inv.getSelectedSlot();
            }
            if (returnSlot.get() && restoreHotbarSlot < 0) {
                restoreHotbarSlot = cur;
            }
            inv.setSelectedSlot(targetSlot);
            useHand(mc, player, InteractionHand.MAIN_HAND);
            boolean keepForSpam = holdingTrigger && spamExp.get() && stack.is(Items.EXPERIENCE_BOTTLE);
            if (returnSlot.get()) {
                if (delay <= 0 && !keepForSpam) {
                    executePendingRestore(mc);
                } else {
                    restoreTicks = nextRestoreTicks(restoreTicks, true, Math.max(1, delay));
                }
            }
            return true;
        }

        if (targetSlot >= 9 && targetSlot < 36) {
            if (pendingSwapInFlight) {
                return true;
            }
            if (player.containerMenu != player.inventoryMenu) {
                return false;
            }
            if (restoreHotbarSlot >= 0 || pendingInvSlot >= 0) {
                executePendingRestore(mc);
            }
            final int swapSlot = targetSlot;
            final int hotbarSlot = inv.getSelectedSlot();
            final boolean keepForSpam = holdingTrigger && spamExp.get() && stack.is(Items.EXPERIENCE_BOTTLE);
            final Item expectedItem = stack.getItem();
            final int expectedEpoch = actionEpoch.get();
            GuiMoveModule guiMove = ModuleManager.getInstance().getGuiMove();
            pendingSwapInFlight = true;
            Runnable postAction = () -> {
                pendingSwapInFlight = false;
                if (!isEnabled() || actionEpoch.get() != expectedEpoch || mc.player != player
                        || mc.gameMode == null) {
                    return;
                }
                int curSel = inv.getSelectedSlot();
                if (curSel != hotbarSlot && inv.getItem(hotbarSlot).is(expectedItem)) {
                    if (returnSlot.get() && restoreHotbarSlot < 0) {
                        restoreHotbarSlot = curSel;
                    }
                    inv.setSelectedSlot(hotbarSlot);
                }
                if (returnSlot.get()) {
                    pendingInvSlot = swapSlot;
                    pendingHotbarSlot = hotbarSlot;
                }
                if (!player.getMainHandItem().is(expectedItem)) {
                    if (returnSlot.get()) {
                        restoreTicks = nextRestoreTicks(restoreTicks, true, 1);
                    }
                    return;
                }
                useHand(mc, player, InteractionHand.MAIN_HAND);
                int d = returnDelay.getInt();
                if (returnSlot.get()) {
                    // Wait at least 1 tick after inventory swap + useItem so the server processes
                    // the item use before the swap-back packet arrives.
                    restoreTicks = nextRestoreTicks(restoreTicks, true, Math.max(1, d));
                }
            };
            Runnable onCancel = () -> pendingSwapInFlight = false;
            if (guiMove != null) {
                guiMove.runOrEnqueueWithPostAction(
                        mc, player.inventoryMenu.containerId, swapSlot, hotbarSlot,
                        ContainerInput.SWAP, postAction, onCancel
                );
            } else {
                mc.gameMode.handleContainerInput(
                        player.inventoryMenu.containerId,
                        swapSlot,
                        hotbarSlot,
                        ContainerInput.SWAP,
                        player
                );
                postAction.run();
            }
            return true;
        }

        return false;
    }

    private static void useHand(Minecraft mc, LocalPlayer player, InteractionHand hand) {
        if (player.isUsingItem()) {
            mc.gameMode.releaseUsingItem(player);
        }
        ItemStack stack = player.getItemInHand(hand);
        InteractionResult result = mc.gameMode.useItem(player, hand);
        if (result instanceof InteractionResult.Success success
                && success.swingSource() == InteractionResult.SwingSource.PREDICTED) {
            player.swing(hand, stack.getInteractAnimation(), false);
        }
    }

    private void executePendingRestore(Minecraft mc) {
        restoreTicks = 0;
        pendingSwapInFlight = false;
        if (mc == null || mc.player == null || mc.gameMode == null) {
            pendingInvSlot = -1;
            pendingHotbarSlot = -1;
            restoreHotbarSlot = -1;
            return;
        }
        LocalPlayer player = mc.player;
        if (pendingInvSlot >= 0 && pendingHotbarSlot >= 0) {
            if (player.containerMenu != player.inventoryMenu) {
                pendingInvSlot = -1;
                pendingHotbarSlot = -1;
                restoreHotbarSlot = -1;
                return;
            }
            int invSlot = pendingInvSlot;
            int hotSlot = pendingHotbarSlot;
            pendingInvSlot = -1;
            pendingHotbarSlot = -1;
            if (returnSlot.get()) {
                GuiMoveModule guiMove = ModuleManager.getInstance().getGuiMove();
                if (guiMove != null) {
                    guiMove.runOrEnqueueWithPostAction(
                            mc, player.inventoryMenu.containerId, invSlot, hotSlot, ContainerInput.SWAP, null, null
                    );
                } else {
                    mc.gameMode.handleContainerInput(
                            player.inventoryMenu.containerId,
                            invSlot,
                            hotSlot,
                            ContainerInput.SWAP,
                            player
                    );
                }
            }
        }
        if (restoreHotbarSlot >= 0 && restoreHotbarSlot < 9) {
            if (returnSlot.get()) {
                player.getInventory().setSelectedSlot(restoreHotbarSlot);
            }
            restoreHotbarSlot = -1;
        }
    }

    private static Avatar resolveTargetPlayer(Minecraft mc, LocalPlayer self) {
        if (mc.crosshairPickEntity instanceof Avatar a && a != self) {
            return a;
        }
        if (mc.hitResult instanceof EntityHitResult ehr && ehr.getEntity() instanceof Avatar a && a != self) {
            return a;
        }
        return null;
    }

    private static boolean isAimingAtGround(Minecraft mc, LocalPlayer player) {
        if (mc.hitResult instanceof BlockHitResult bhr && mc.level != null
                && !mc.level.getBlockState(bhr.getBlockPos()).isAir()) {
            return bhr.getDirection() == Direction.UP || player.getXRot() > 15.0f;
        }
        return player.getXRot() >= 55.0f;
    }

    private static boolean isAimingAtSky(Minecraft mc, LocalPlayer player) {
        if (mc.crosshairPickEntity != null) {
            return false;
        }
        if (mc.hitResult == null || mc.hitResult.getType() == HitResult.Type.MISS) {
            return true;
        }
        if (mc.hitResult instanceof BlockHitResult) {
            return !isAimingAtGround(mc, player);
        }
        return player.getXRot() <= -15.0f;
    }

    private static int findItemSlot(LocalPlayer player, Inventory inv, Item item) {
        ItemStack offhand = player.getOffhandItem();
        if (!offhand.isEmpty() && offhand.is(item)) {
            return -2;
        }
        if (inv.getSelectedItem().is(item)) {
            return inv.getSelectedSlot();
        }
        for (int i = 0; i < 36; i++) {
            ItemStack st = inv.getItem(i);
            if (!st.isEmpty() && st.is(item)) {
                return i;
            }
        }
        return -1;
    }

    private static ItemStack getStackAtSlot(LocalPlayer player, Inventory inv, int slot) {
        if (slot == -2) {
            return player.getOffhandItem();
        }
        if (slot >= 0 && slot < 36) {
            return inv.getItem(slot);
        }
        return ItemStack.EMPTY;
    }
}
