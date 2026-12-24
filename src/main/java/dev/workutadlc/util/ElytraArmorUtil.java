package dev.workutadlc.util;

import dev.workutadlc.module.ModuleManager;
import dev.workutadlc.module.impl.GuiMoveModule;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.protocol.game.ServerboundContainerClosePacket;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.equipment.Equippable;

/**
 * Shared client inventory utility for fast atomic Elytra <-> Chestplate swapping
 * and ensuring critical combat items (Mace, Firework Rocket) are accessible in the hotbar.
 */
public final class ElytraArmorUtil {
    /**
     * Player InventoryMenu slot index for the chest armor slot:
     * ARMOR_SLOT_START (5) + 1 = 6 (Head=5, Chest=6, Legs=7, Feet=8).
     */
    public static final int CHEST_MENU_SLOT = InventoryMenu.ARMOR_SLOT_START + 1;

    private ElytraArmorUtil() {
    }

    public static boolean isWearingElytra(LivingEntity entity) {
        return entity != null && entity.getItemBySlot(EquipmentSlot.CHEST).is(Items.ELYTRA);
    }

    public static boolean isChestplateStack(ItemStack stack) {
        if (stack == null || stack.isEmpty() || stack.is(Items.ELYTRA)) {
            return false;
        }
        Equippable eq = stack.get(DataComponents.EQUIPPABLE);
        return eq != null && eq.slot() == EquipmentSlot.CHEST;
    }

    public static boolean hasUsableElytra(Inventory inv, LivingEntity wearer) {
        if (isWearingElytra(wearer)) {
            return true;
        }
        return findElytraSlot(inv) >= 0;
    }

    public static double chestplateScore(ItemStack stack) {
        if (!isChestplateStack(stack)) {
            return -1.0;
        }
        double tier;
        if (stack.is(Items.NETHERITE_CHESTPLATE)) {
            tier = 600.0;
        } else if (stack.is(Items.DIAMOND_CHESTPLATE)) {
            tier = 500.0;
        } else if (stack.is(Items.IRON_CHESTPLATE)) {
            tier = 400.0;
        } else if (stack.is(Items.CHAINMAIL_CHESTPLATE)) {
            tier = 300.0;
        } else if (stack.is(Items.GOLDEN_CHESTPLATE)) {
            tier = 200.0;
        } else if (stack.is(Items.LEATHER_CHESTPLATE)) {
            tier = 100.0;
        } else {
            tier = 150.0;
        }
        if (stack.isEnchanted()) {
            tier += 35.0;
        }
        int maxDmg = stack.getMaxDamage();
        if (maxDmg > 0) {
            int rem = maxDmg - stack.getDamageValue();
            if (rem <= 1) {
                tier -= 80.0;
            } else {
                tier += ((double) rem / maxDmg) * 20.0;
            }
        }
        return tier;
    }

    public static int findElytraSlot(Inventory inv) {
        if (inv == null) {
            return -1;
        }
        int brokenFallback = -1;
        for (int s = 0; s < 9; s++) {
            ItemStack st = inv.getItem(s);
            if (!st.is(Items.ELYTRA)) {
                continue;
            }
            if (!st.isDamageableItem() || st.getDamageValue() < st.getMaxDamage() - 1) {
                return s;
            }
            if (brokenFallback < 0) {
                brokenFallback = s;
            }
        }
        for (int s = 9; s < 36; s++) {
            ItemStack st = inv.getItem(s);
            if (!st.is(Items.ELYTRA)) {
                continue;
            }
            if (!st.isDamageableItem() || st.getDamageValue() < st.getMaxDamage() - 1) {
                return s;
            }
            if (brokenFallback < 0) {
                brokenFallback = s;
            }
        }
        return brokenFallback;
    }

    public static int findBestChestplateSlot(Inventory inv) {
        if (inv == null) {
            return -1;
        }
        int bestSlot = -1;
        double bestScore = -1.0;
        for (int s = 0; s < 36; s++) {
            double score = chestplateScore(inv.getItem(s));
            if (score >= 0.0 && s < 9) {
                score += 120.0;
            }
            if (score > bestScore) {
                bestScore = score;
                bestSlot = s;
            }
        }
        return bestSlot;
    }

    public static int findHotbarItem(Inventory inv, Item item) {
        if (inv == null || item == null) {
            return -1;
        }
        for (int s = 0; s < 9; s++) {
            if (inv.getItem(s).is(item)) {
                return s;
            }
        }
        return -1;
    }

    public static int findBestHotbarSword(Inventory inv) {
        if (inv == null) {
            return -1;
        }
        int bestSlot = -1;
        int bestScore = -1;
        for (int s = 0; s < 9; s++) {
            ItemStack st = inv.getItem(s);
            if (!st.is(ItemTags.SWORDS)) {
                continue;
            }
            int score;
            if (st.is(Items.NETHERITE_SWORD)) {
                score = 60;
            } else if (st.is(Items.DIAMOND_SWORD)) {
                score = 50;
            } else if (st.is(Items.IRON_SWORD)) {
                score = 40;
            } else if (st.is(Items.STONE_SWORD)) {
                score = 30;
            } else if (st.is(Items.GOLDEN_SWORD)) {
                score = 20;
            } else if (st.is(Items.WOODEN_SWORD)) {
                score = 10;
            } else {
                score = 15;
            }
            if (st.isEnchanted()) {
                score += 5;
            }
            if (score > bestScore) {
                bestScore = score;
                bestSlot = s;
            }
        }
        return bestSlot;
    }

    private static void stopSprintBeforeClick(LocalPlayer player) {
        if (player != null && player.isSprinting()) {
            if (player.connection != null) {
                player.connection.send(new ServerboundPlayerCommandPacket(
                        player, ServerboundPlayerCommandPacket.Action.STOP_SPRINTING
                ));
            }
            player.setSprinting(false);
        }
    }

    public static int findAnyItem(Inventory inv, Item item) {
        if (inv == null || item == null) {
            return -1;
        }
        int hotbar = findHotbarItem(inv, item);
        if (hotbar >= 0) {
            return hotbar;
        }
        for (int s = 9; s < 36; s++) {
            if (inv.getItem(s).is(item)) {
                return s;
            }
        }
        return -1;
    }

    /**
     * Swaps an inventory slot (0..8 hotbar, 9..35 main inventory) with the chest armor slot (6).
     */
    public static boolean swapWithChestSlot(Minecraft mc, LocalPlayer player, int invSlot) {
        if (mc == null || mc.gameMode == null || player == null
                || player.containerMenu != player.inventoryMenu
                || invSlot < 0 || invSlot >= 36) {
            return false;
        }
        if (invSlot < 9 && !player.isUsingItem()) {
            Inventory inv = player.getInventory();
            int prevSlot = inv.getSelectedSlot();
            inv.setSelectedSlot(invSlot);
            InteractionResult res;
            float savedYaw = player.getYRot();
            float savedYawO = player.yRotO;
            float savedPitch = player.getXRot();
            float savedPitchO = player.xRotO;
            boolean appliedRot = SilentRotationManager.hasLastPacketRotation();
            if (appliedRot) {
                float pYaw = SilentRotationManager.getLastPacketYaw();
                float pPitch = SilentRotationManager.getLastPacketPitch();
                player.setYRot(pYaw);
                player.yRotO = pYaw;
                player.setXRot(pPitch);
                player.xRotO = pPitch;
            }
            try {
                res = mc.gameMode.useItem(player, InteractionHand.MAIN_HAND);
            } finally {
                if (appliedRot) {
                    player.setYRot(savedYaw);
                    player.yRotO = savedYawO;
                    player.setXRot(savedPitch);
                    player.xRotO = savedPitchO;
                }
                if (inv.getSelectedSlot() != prevSlot) {
                    inv.setSelectedSlot(prevSlot);
                }
            }
            if (res.consumesAction()) {
                return true;
            }
        }
        stopSprintBeforeClick(player);
        int cid = player.inventoryMenu.containerId;
        if (invSlot < 9) {
            click(mc, player, cid, CHEST_MENU_SLOT, invSlot, ContainerInput.SWAP);
            return true;
        }
        if (!player.inventoryMenu.getCarried().isEmpty()) {
            return false;
        }
        click(mc, player, cid, invSlot, 0, ContainerInput.PICKUP);
        click(mc, player, cid, CHEST_MENU_SLOT, 0, ContainerInput.PICKUP);
        if (!player.inventoryMenu.getCarried().isEmpty()) {
            click(mc, player, cid, invSlot, 0, ContainerInput.PICKUP);
        }
        if (player.connection != null && (mc.gui == null || mc.gui.screen() == null)) {
            player.connection.send(new ServerboundContainerClosePacket(cid));
        }
        return true;
    }

    /**
     * Atomically swaps an inventory slot (0..8 hotbar, 9..35 main inventory) with the Offhand slot (40).
     */
    public static boolean swapWithOffhand(Minecraft mc, LocalPlayer player, int invSlot) {
        if (mc == null || mc.gameMode == null || player == null
                || player.containerMenu != player.inventoryMenu
                || invSlot < 0 || invSlot >= 36) {
            return false;
        }
        stopSprintBeforeClick(player);
        int cid = player.inventoryMenu.containerId;
        int menuSlot = invSlot < 9 ? 36 + invSlot : invSlot;
        click(mc, player, cid, menuSlot, Inventory.SLOT_OFFHAND, ContainerInput.SWAP);
        if (player.connection != null && (mc.gui == null || mc.gui.screen() == null)) {
            player.connection.send(new ServerboundContainerClosePacket(cid));
        }
        return true;
    }

    /**
     * Equips Elytra into the chest slot, checking {@code preferredSlot} first.
     *
     * @return the inventory slot that received the previous chest item (or -1 if already wearing / failed)
     */
    public static int equipElytra(Minecraft mc, LocalPlayer player, int preferredSlot) {
        if (mc == null || player == null || isWearingElytra(player)) {
            return -1;
        }
        Inventory inv = player.getInventory();
        int slot = -1;
        if (preferredSlot >= 0 && preferredSlot < 36 && inv.getItem(preferredSlot).is(Items.ELYTRA)) {
            slot = preferredSlot;
        } else {
            slot = findElytraSlot(inv);
        }
        if (slot < 0) {
            return -1;
        }
        return swapWithChestSlot(mc, player, slot) ? slot : -1;
    }

    /**
     * Equips the best chestplate from hotbar or inventory into the chest slot (replacing worn Elytra).
     *
     * @return the inventory slot where the old Elytra now resides, or -1 if already wearing chestplate / none found
     */
    public static int equipChestplate(Minecraft mc, LocalPlayer player) {
        if (mc == null || player == null) {
            return -1;
        }
        ItemStack currentChest = player.getItemBySlot(EquipmentSlot.CHEST);
        if (!currentChest.is(Items.ELYTRA) && isChestplateStack(currentChest)) {
            return -1;
        }
        int chestSlot = findBestChestplateSlot(player.getInventory());
        if (chestSlot < 0) {
            return -1;
        }
        return swapWithChestSlot(mc, player, chestSlot) ? chestSlot : -1;
    }

    /**
     * Finds an empty main-inventory or hotbar slot (preferring hotbar 0..8 for 1-packet atomic SWAP).
     */
    public static int findEmptySlot(Inventory inv) {
        if (inv == null) {
            return -1;
        }
        for (int s = 0; s < 9; s++) {
            if (inv.getItem(s).isEmpty()) {
                return s;
            }
        }
        for (int s = 9; s < 36; s++) {
            if (inv.getItem(s).isEmpty()) {
                return s;
            }
        }
        return -1;
    }

    /**
     * Moves worn Elytra out of the chest slot into an empty inventory slot when no Chestplate is available.
     *
     * @return the slot index that received the Elytra, or -1 if no empty slot or cannot swap
     */
    public static int unequipElytra(Minecraft mc, LocalPlayer player) {
        if (mc == null || mc.gameMode == null || player == null
                || !isWearingElytra(player)
                || player.containerMenu != player.inventoryMenu) {
            return -1;
        }
        int emptySlot = findEmptySlot(player.getInventory());
        if (emptySlot < 0) {
            return -1;
        }
        stopSprintBeforeClick(player);
        int cid = player.inventoryMenu.containerId;
        if (emptySlot < 9) {
            click(mc, player, cid, CHEST_MENU_SLOT, emptySlot, ContainerInput.SWAP);
        } else {
            if (!player.inventoryMenu.getCarried().isEmpty()) {
                return -1;
            }
            click(mc, player, cid, CHEST_MENU_SLOT, 0, ContainerInput.PICKUP);
            click(mc, player, cid, emptySlot, 0, ContainerInput.PICKUP);
        }
        if (player.connection != null && (mc.gui == null || mc.gui.screen() == null)) {
            player.connection.send(new ServerboundContainerClosePacket(cid));
        }
        return emptySlot;
    }

    /**
     * Exits the worn Elytra chest slot by swapping to the best Chestplate, or unequipping Elytra into
     * an empty inventory slot if the player carries no Chestplate.
     *
     * @return the slot index holding the unequipped Elytra, or -1 if already not wearing / failed
     */
    public static int exitElytraChestSlot(Minecraft mc, LocalPlayer player) {
        int slot = equipChestplate(mc, player);
        if (slot >= 0) {
            return slot;
        }
        if (isWearingElytra(player)) {
            return unequipElytra(mc, player);
        }
        return -1;
    }

    public static boolean canExitElytraChestSlot(Inventory inv, LivingEntity wearer) {
        return !isWearingElytra(wearer) || findBestChestplateSlot(inv) >= 0 || findEmptySlot(inv) >= 0;
    }

    /**
     * Finds {@code item} in the hotbar, or swaps it from main inventory into a safe hotbar slot.
     */
    public static int ensureHotbarItem(Minecraft mc, LocalPlayer player, Item item, int fallbackHotbarSlot) {
        if (mc == null || player == null || item == null) {
            return -1;
        }
        Inventory inv = player.getInventory();
        int hotbar = findHotbarItem(inv, item);
        if (hotbar >= 0) {
            return hotbar;
        }
        if (mc.gameMode == null || player.containerMenu != player.inventoryMenu) {
            return -1;
        }
        int invSlot = -1;
        for (int s = 9; s < 36; s++) {
            if (inv.getItem(s).is(item)) {
                invSlot = s;
                break;
            }
        }
        if (invSlot < 0) {
            return -1;
        }
        int targetHotbar = chooseSafeHotbarSlot(inv, fallbackHotbarSlot);
        stopSprintBeforeClick(player);
        click(mc, player, player.inventoryMenu.containerId, invSlot, targetHotbar, ContainerInput.SWAP);
        return targetHotbar;
    }

    private static int chooseSafeHotbarSlot(Inventory inv, int fallbackHotbarSlot) {
        for (int s = 0; s < 9; s++) {
            if (inv.getItem(s).isEmpty()) {
                return s;
            }
        }
        int fallback = Math.max(0, Math.min(8, fallbackHotbarSlot));
        ItemStack fbStack = inv.getItem(fallback);
        if (!fbStack.is(Items.MACE) && !fbStack.is(Items.FIREWORK_ROCKET) && !fbStack.is(Items.ELYTRA)) {
            return fallback;
        }
        for (int s = 0; s < 9; s++) {
            ItemStack st = inv.getItem(s);
            if (!st.is(Items.MACE) && !st.is(Items.FIREWORK_ROCKET) && !st.is(Items.ELYTRA)) {
                return s;
            }
        }
        return fallback;
    }

    public record AxeSwapState(int prevHotbarSlot, int swappedHotbarSlot, int swappedInvSlot) {
    }

    public static boolean isBlockingWithShield(LivingEntity target) {
        return target != null && (target.isBlocking() || (target.isUsingItem() && target.getUseItem().is(Items.SHIELD)));
    }

    /**
     * Equips any Axe from the player's hotbar or main inventory into the active hand for shield breaking.
     *
     * @return swap state to pass to {@link #restoreAfterAxeSwap}, or {@code null} if no Axe was found
     */
    public static AxeSwapState swapToAxe(Minecraft mc, LocalPlayer player) {
        if (mc == null || player == null) {
            return null;
        }
        Inventory inv = player.getInventory();
        int cur = inv.getSelectedSlot();
        if (inv.getSelectedItem().is(ItemTags.AXES)) {
            return new AxeSwapState(cur, -1, -1);
        }
        for (int s = 0; s < 9; s++) {
            if (inv.getItem(s).is(ItemTags.AXES)) {
                inv.setSelectedSlot(s);
                return new AxeSwapState(cur, s, -1);
            }
        }
        if (mc.gameMode != null && player.containerMenu == player.inventoryMenu) {
            for (int s = 9; s < 36; s++) {
                if (inv.getItem(s).is(ItemTags.AXES)) {
                    click(mc, player, player.inventoryMenu.containerId, s, cur, ContainerInput.SWAP);
                    return new AxeSwapState(cur, -1, s);
                }
            }
        }
        return null;
    }

    public static void restoreAfterAxeSwap(Minecraft mc, LocalPlayer player, AxeSwapState state) {
        if (state == null || mc == null || player == null) {
            return;
        }
        if (state.swappedInvSlot() >= 0 && mc.gameMode != null && player.containerMenu == player.inventoryMenu) {
            click(mc, player, player.inventoryMenu.containerId, state.swappedInvSlot(), state.prevHotbarSlot(), ContainerInput.SWAP);
        } else if (state.swappedHotbarSlot() >= 0 && state.prevHotbarSlot() >= 0 && state.prevHotbarSlot() < 9) {
            Inventory inv = player.getInventory();
            if (inv.getSelectedSlot() != state.prevHotbarSlot()) {
                inv.setSelectedSlot(state.prevHotbarSlot());
            }
        }
    }

    private static void click(
            Minecraft mc, LocalPlayer player, int containerId, int slotId, int buttonNum, ContainerInput inputType
    ) {
        GuiMoveModule guiMove = ModuleManager.getInstance().getGuiMove();
        if (guiMove != null) {
            guiMove.executeImmediateClick(mc, containerId, slotId, buttonNum, inputType);
        } else {
            mc.gameMode.handleContainerInput(containerId, slotId, buttonNum, inputType, player);
        }
    }
}
