package dev.workutadlc.module.impl;

import dev.workutadlc.bind.Bind;
import dev.workutadlc.module.Category;
import dev.workutadlc.module.Module;
import dev.workutadlc.module.ModuleManager;
import dev.workutadlc.module.setting.MultiSelectSetting;
import dev.workutadlc.module.setting.NumberSetting;
import dev.workutadlc.util.HealthResolver;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.ShulkerBoxMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Player module: gradually loots items from opened chests and shulker boxes.
 */
public final class ChestStealerModule extends Module {
    private final NumberSetting minDelay = addSetting(new NumberSetting(
            "Min Delay", "Minimum ticks between looting items", 1.0, 10.0, 1.0, 2.0, "t"
    ));
    private final NumberSetting maxDelay = addSetting(new NumberSetting(
            "Max Delay", "Maximum ticks between looting items", 1.0, 15.0, 1.0, 4.0, "t"
    ));
    private final NumberSetting startDelay = addSetting(new NumberSetting(
            "Start Delay", "Initial wait ticks after opening a chest", 0.0, 10.0, 1.0, 2.0, "t"
    ));
    private final MultiSelectSetting options = addSetting(new MultiSelectSetting(
            "Options", "Configure chest looting order, filters & closing",
            List.of("Random Order", "Auto Close", "Skip Junk", "Shulkers", "Check Title"),
            Set.of("Random Order", "Auto Close", "Shulkers", "Check Title")
    ));

    private int lastContainerId = -1;
    private int delayTicks = 0;
    private int openTicks = 0;
    private boolean sawAnyItem = false;

    public ChestStealerModule() {
        super("chest_stealer", "ChestStealer", "Gradually take items from chests with randomized timing",
                Category.PLAYER, Bind.NONE, false);
    }

    @Override
    protected void onDisable() {
        lastContainerId = -1;
        delayTicks = 0;
        openTicks = 0;
        sawAnyItem = false;
    }

    @Override
    public void onTick(Minecraft mc) {
        if (mc == null || mc.player == null || mc.gameMode == null) {
            lastContainerId = -1;
            delayTicks = 0;
            openTicks = 0;
            sawAnyItem = false;
            return;
        }

        AbstractContainerMenu menu = mc.player.containerMenu;
        int containerSlots;
        if (menu instanceof ChestMenu chestMenu) {
            containerSlots = chestMenu.getRowCount() * 9;
        } else if (options.isSelected("Shulkers") && menu instanceof ShulkerBoxMenu) {
            containerSlots = 27;
        } else {
            lastContainerId = -1;
            delayTicks = 0;
            openTicks = 0;
            sawAnyItem = false;
            return;
        }

        if (options.isSelected("Check Title") && mc.gui != null && !isStorageScreenTitle(mc.gui.screen())) {
            lastContainerId = -1;
            delayTicks = 0;
            openTicks = 0;
            sawAnyItem = false;
            return;
        }

        if (menu.containerId != lastContainerId) {
            lastContainerId = menu.containerId;
            delayTicks = startDelay.getInt();
            openTicks = 0;
            sawAnyItem = false;
            if (delayTicks > 0) {
                return;
            }
        }
        openTicks++;

        if (delayTicks > 0) {
            delayTicks--;
            return;
        }

        GuiMoveModule guiMove = ModuleManager.getInstance().getGuiMove();
        if (guiMove != null && guiMove.hasPendingClicks()) {
            return;
        }

        Inventory inv = mc.player.getInventory();
        int limit = Math.min(containerSlots, menu.slots.size());
        List<Integer> candidates = new ArrayList<>();
        for (int s = 0; s < limit; s++) {
            ItemStack stack = menu.slots.get(s).getItem();
            if (stack.isEmpty()) {
                continue;
            }
            sawAnyItem = true;
            if (options.isSelected("Skip Junk") && isJunkItem(stack)) {
                continue;
            }
            if (!canPlayerAccept(inv, stack)) {
                continue;
            }
            candidates.add(s);
        }

        if (candidates.isEmpty()) {
            if (options.isSelected("Auto Close") && (sawAnyItem || openTicks >= 3)) {
                mc.player.closeContainer();
                lastContainerId = -1;
                openTicks = 0;
                sawAnyItem = false;
            }
            return;
        }

        int slotToLoot = options.isSelected("Random Order")
                ? candidates.get(ThreadLocalRandom.current().nextInt(candidates.size()))
                : candidates.getFirst();

        mc.gameMode.handleContainerInput(
                menu.containerId,
                slotToLoot,
                0,
                ContainerInput.QUICK_MOVE,
                mc.player
        );

        int lo = Math.min(minDelay.getInt(), maxDelay.getInt());
        int hi = Math.max(minDelay.getInt(), maxDelay.getInt());
        delayTicks = (lo == hi) ? lo : ThreadLocalRandom.current().nextInt(lo, hi + 1);
    }

    private static boolean isStorageScreenTitle(Screen screen) {
        if (screen == null || screen.getTitle() == null) {
            return false;
        }
        String raw = screen.getTitle().getString();
        if (FuntimeHelperModule.isAuctionTitle(raw)) {
            return false;
        }
        String lower = HealthResolver.stripFormatting(raw).toLowerCase(java.util.Locale.ROOT).trim();
        return lower.equals("chest")
                || lower.equals("large chest")
                || lower.equals("barrel")
                || lower.equals("shulker box")
                || lower.equals("ender chest")
                || lower.equals("сундук")
                || lower.equals("большой сундук")
                || lower.equals("бочка")
                || lower.equals("шалкеровый ящик")
                || lower.equals("эндер-сундук")
                || lower.contains("chest")
                || lower.contains("shulker")
                || lower.contains("barrel")
                || lower.contains("сундук")
                || lower.contains("шалкер")
                || lower.contains("бочк");
    }

    private static boolean canPlayerAccept(Inventory inv, ItemStack incoming) {
        for (int i = 0; i < 36; i++) {
            ItemStack existing = inv.getItem(i);
            if (existing.isEmpty()) {
                return true;
            }
            if (existing.getCount() < existing.getMaxStackSize()
                    && ItemStack.isSameItemSameComponents(existing, incoming)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isJunkItem(ItemStack stack) {
        Item item = stack.getItem();
        return item == Items.DIRT
                || item == Items.COARSE_DIRT
                || item == Items.COBBLESTONE
                || item == Items.COBBLED_DEEPSLATE
                || item == Items.NETHERRACK
                || item == Items.ROTTEN_FLESH
                || item == Items.STRING
                || item == Items.SPIDER_EYE
                || item == Items.POISONOUS_POTATO
                || item == Items.WHEAT_SEEDS
                || item == Items.STICK
                || item == Items.GRAVEL
                || item == Items.SAND;
    }
}
