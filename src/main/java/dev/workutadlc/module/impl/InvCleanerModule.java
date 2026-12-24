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
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;

import java.util.Set;

/**
 * Player module: automatically throws out junk items and strictly worse duplicate gear.
 */
public final class InvCleanerModule extends Module {
    private static final Set<String> JUNK_PATHS = Set.of(
            "dirt", "coarse_dirt", "rooted_dirt", "cobblestone", "cobbled_deepslate",
            "gravel", "sand", "red_sand", "diorite", "granite", "andesite", "tuff",
            "netherrack", "basalt", "rotten_flesh", "spider_eye", "poisonous_potato",
            "wheat_seeds", "beetroot_seeds", "pumpkin_seeds", "melon_seeds",
            "stick", "feather", "string", "flint", "bowl", "glass_bottle", "snowball", "egg"
    );

    private final NumberSetting delay = addSetting(new NumberSetting(
            "Delay", "Delay between dropping items", 50.0, 400.0, 25.0, 120.0, "ms"
    ));
    private final BooleanSetting onlyInInventory = addSetting(new BooleanSetting(
            "Only In Inventory", "Only clean items when your inventory screen is open", true
    ));
    private final BooleanSetting dropJunk = addSetting(new BooleanSetting(
            "Drop Junk", "Drop common junk blocks and low-value monster drops", true
    ));
    private final BooleanSetting dropWorseGear = addSetting(new BooleanSetting(
            "Drop Worse Gear", "Drop weaker duplicate swords and armor pieces", true
    ));
    private final NumberSetting keepBlocks = addSetting(new NumberSetting(
            "Keep Blocks", "Keep at least this many building blocks before throwing extras", 64.0, 256.0, 64.0, 128.0, ""
    ));

    private long nextDropAtMs;

    public InvCleanerModule() {
        super("inv_cleaner", "InvCleaner", "Drops junk items and strictly worse duplicate weapons or armor",
                Category.PLAYER, Bind.NONE, false);
    }

    public static boolean isJunkItemPath(String itemPath) {
        if (itemPath == null || itemPath.isEmpty()) {
            return false;
        }
        return JUNK_PATHS.contains(itemPath);
    }

    private static double swordScore(ItemStack stack) {
        if (stack.isEmpty()) {
            return -1.0;
        }
        String p = BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
        if (!p.endsWith("_sword")) {
            return -1.0;
        }
        final double[] dmg = {0.0};
        var attrs = stack.get(DataComponents.ATTRIBUTE_MODIFIERS);
        if (attrs != null) {
            attrs.forEach(EquipmentSlot.MAINHAND, (attr, mod) -> {
                if (attr.equals(Attributes.ATTACK_DAMAGE)) {
                    dmg[0] += mod.amount();
                }
            });
        }
        var enchs = stack.get(DataComponents.ENCHANTMENTS);
        if (enchs != null) {
            for (var e : enchs.entrySet()) {
                String ep = e.getKey().unwrapKey().map(k -> k.identifier().getPath()).orElse("");
                if ("sharpness".equals(ep)) {
                    dmg[0] += e.getIntValue() * 0.6;
                } else if ("fire_aspect".equals(ep)) {
                    dmg[0] += e.getIntValue() * 0.5;
                }
            }
        }
        return dmg[0];
    }

    @Override
    protected void onDisable() {
        nextDropAtMs = 0L;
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
        long now = System.currentTimeMillis();
        if (now < nextDropAtMs) {
            return;
        }

        InventoryMenu menu = player.inventoryMenu;
        int syncId = menu.containerId;

        if (dropJunk.get()) {
            int totalBlocks = 0;
            for (int slot = 9; slot <= 44; slot++) {
                ItemStack st = menu.getSlot(slot).getItem();
                if (!st.isEmpty() && st.getItem() instanceof BlockItem) {
                    totalBlocks += st.getCount();
                }
            }
            for (int slot = 9; slot <= 35; slot++) {
                ItemStack st = menu.getSlot(slot).getItem();
                if (st.isEmpty()) {
                    continue;
                }
                String path = BuiltInRegistries.ITEM.getKey(st.getItem()).getPath();
                if (!isJunkItemPath(path)) {
                    continue;
                }
                if (st.getItem() instanceof BlockItem && totalBlocks - st.getCount() < keepBlocks.getInt()) {
                    continue;
                }
                mc.gameMode.handleContainerInput(syncId, slot, 1, ContainerInput.THROW, player);
                nextDropAtMs = now + Math.round(delay.get());
                return;
            }
        }

        if (dropWorseGear.get()) {
            double bestSword = -1.0;
            int bestSwordSlot = -1;
            for (int slot = 9; slot <= 44; slot++) {
                double sc = swordScore(menu.getSlot(slot).getItem());
                if (sc > bestSword) {
                    bestSword = sc;
                    bestSwordSlot = slot;
                }
            }
            if (bestSwordSlot != -1) {
                for (int slot = 9; slot <= 35; slot++) {
                    if (slot == bestSwordSlot) {
                        continue;
                    }
                    double sc = swordScore(menu.getSlot(slot).getItem());
                    if (sc >= 0.0 && sc < bestSword) {
                        mc.gameMode.handleContainerInput(syncId, slot, 1, ContainerInput.THROW, player);
                        nextDropAtMs = now + Math.round(delay.get());
                        return;
                    }
                }
            }
        }
    }
}
