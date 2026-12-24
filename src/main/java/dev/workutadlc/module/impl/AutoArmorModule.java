package dev.workutadlc.module.impl;

import dev.workutadlc.bind.Bind;
import dev.workutadlc.module.Category;
import dev.workutadlc.module.Module;
import dev.workutadlc.module.setting.BooleanSetting;
import dev.workutadlc.module.setting.NumberSetting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.item.equipment.Equippable;

/**
 * Player module: automatically equips higher-tier and higher-enchantment armor from inventory.
 */
public final class AutoArmorModule extends Module {
    private final NumberSetting delay = addSetting(new NumberSetting(
            "Delay", "Delay between inventory equip actions", 50.0, 500.0, 25.0, 150.0, "ms"
    ));
    private final BooleanSetting keepElytra = addSetting(new BooleanSetting(
            "Keep Elytra", "Preserve an equipped Elytra instead of replacing it with a chestplate", true
    ));
    private final BooleanSetting onlyInInventory = addSetting(new BooleanSetting(
            "Only In Inventory", "Only equip armor while the player inventory screen is open", false
    ));
    private final BooleanSetting pauseInCombat = addSetting(new BooleanSetting(
            "Pause In Combat", "Pause armor swapping while taking damage or attacking", false
    ));
    private final NumberSetting minDurability = addSetting(new NumberSetting(
            "Min Durability", "Minimum durability percentage required to auto-equip", 0.0, 30.0, 5.0, 5.0, "%"
    ));

    private long nextSwapAtMs;

    public AutoArmorModule() {
        super("auto_armor", "AutoArmor", "Automatically equips better armor pieces from your inventory",
                Category.PLAYER, Bind.NONE, false);
    }

    public static double scoreArmorPiece(
            double defense,
            double toughness,
            int protLevel,
            int unbreakingLevel,
            boolean mending,
            double durRatio,
            double minDurRatio
    ) {
        if (durRatio < minDurRatio) {
            return -1.0;
        }
        return defense * 10.0 + toughness * 3.5 + protLevel * 6.0 + unbreakingLevel * 1.2 + (mending ? 4.0 : 0.0) + durRatio;
    }

    private static double evaluateStack(ItemStack stack, EquipmentSlot expectedSlot, double minDurRatio) {
        if (stack == null || stack.isEmpty()) {
            return 0.0;
        }
        Equippable eq = stack.get(DataComponents.EQUIPPABLE);
        if (eq == null || eq.slot() != expectedSlot) {
            return -1.0;
        }
        double durRatio = 1.0;
        if (stack.isDamageableItem() && stack.getMaxDamage() > 0) {
            durRatio = Math.max(0.0, (double) (stack.getMaxDamage() - stack.getDamageValue()) / stack.getMaxDamage());
        }
        final double[] armor = {0.0, 0.0};
        var attrs = stack.get(DataComponents.ATTRIBUTE_MODIFIERS);
        if (attrs != null) {
            attrs.forEach(expectedSlot, (attr, mod) -> {
                if (attr.equals(Attributes.ARMOR)) {
                    armor[0] += mod.amount();
                } else if (attr.equals(Attributes.ARMOR_TOUGHNESS)) {
                    armor[1] += mod.amount();
                }
            });
        }
        int prot = 0;
        int unbreaking = 0;
        boolean mending = false;
        ItemEnchantments enchs = stack.get(DataComponents.ENCHANTMENTS);
        if (enchs != null) {
            for (var entry : enchs.entrySet()) {
                String path = entry.getKey().unwrapKey().map(k -> k.identifier().getPath()).orElse("");
                int lvl = entry.getIntValue();
                switch (path) {
                    case "protection" -> prot += lvl * 2;
                    case "blast_protection", "fire_protection", "projectile_protection" -> prot += lvl;
                    case "unbreaking" -> unbreaking += lvl;
                    case "mending" -> mending = true;
                    default -> {
                    }
                }
            }
        }
        return scoreArmorPiece(armor[0], armor[1], prot, unbreaking, mending, durRatio, minDurRatio);
    }

    @Override
    protected void onDisable() {
        nextSwapAtMs = 0L;
    }

    @Override
    public void onTick(Minecraft mc) {
        if (mc == null || mc.player == null || mc.gameMode == null || mc.level == null) {
            return;
        }
        LocalPlayer player = mc.player;
        if (!player.isAlive() || player.isSpectator()) {
            return;
        }
        boolean invOpen = mc.gui != null && mc.gui.screen() instanceof InventoryScreen;
        if (onlyInInventory.get()) {
            if (!invOpen) {
                return;
            }
        } else if (mc.gui != null && mc.gui.screen() != null && !invOpen) {
            return;
        }
        if (pauseInCombat.get() && (player.hurtTime > 0 || (mc.options != null && mc.options.keyAttack.isDown()))) {
            return;
        }
        long now = System.currentTimeMillis();
        if (now < nextSwapAtMs) {
            return;
        }

        InventoryMenu menu = player.inventoryMenu;
        double minDurRatio = minDurability.get() / 100.0;
        EquipmentSlot[] slots = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
        int[] armorContainerSlots = {5, 6, 7, 8};

        for (int idx = 0; idx < slots.length; idx++) {
            EquipmentSlot slot = slots[idx];
            int containerArmorSlot = armorContainerSlots[idx];
            ItemStack equipped = menu.getSlot(containerArmorSlot).getItem();
            if (slot == EquipmentSlot.CHEST && keepElytra.get() && equipped.is(Items.ELYTRA)) {
                continue;
            }
            double curScore = equipped.isEmpty() ? 0.0 : evaluateStack(equipped, slot, minDurRatio);

            int bestInvSlot = -1;
            double bestScore = curScore + 0.05;
            for (int invSlot = 9; invSlot <= 44; invSlot++) {
                ItemStack candidate = menu.getSlot(invSlot).getItem();
                if (candidate.isEmpty() || candidate.is(Items.ELYTRA)) {
                    continue;
                }
                double s = evaluateStack(candidate, slot, minDurRatio);
                if (s > bestScore) {
                    bestScore = s;
                    bestInvSlot = invSlot;
                }
            }
            if (bestInvSlot != -1) {
                int syncId = menu.containerId;
                if (equipped.isEmpty()) {
                    mc.gameMode.handleContainerInput(syncId, bestInvSlot, 0, ContainerInput.QUICK_MOVE, player);
                } else {
                    mc.gameMode.handleContainerInput(syncId, bestInvSlot, 0, ContainerInput.PICKUP, player);
                    mc.gameMode.handleContainerInput(syncId, containerArmorSlot, 0, ContainerInput.PICKUP, player);
                    mc.gameMode.handleContainerInput(syncId, bestInvSlot, 0, ContainerInput.PICKUP, player);
                }
                nextSwapAtMs = now + Math.round(delay.get());
                return;
            }
        }
    }
}
