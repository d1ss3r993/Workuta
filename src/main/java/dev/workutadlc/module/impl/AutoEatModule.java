package dev.workutadlc.module.impl;

import dev.workutadlc.bind.Bind;
import dev.workutadlc.module.Category;
import dev.workutadlc.module.Module;
import dev.workutadlc.module.ModuleManager;
import dev.workutadlc.module.setting.BooleanSetting;
import dev.workutadlc.module.setting.NumberSetting;
import dev.workutadlc.util.HealthResolver;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Misc module: automatically eats best food from hotbar/offhand when hunger or HP drops low.
 */
public final class AutoEatModule extends Module {
    private final NumberSetting minHunger = addSetting(new NumberSetting(
            "Min Hunger", "Start eating when hunger is at or below this level", 1.0, 19.0, 1.0, 14.0, ""
    ));
    private final BooleanSetting gapplesOnLowHp = addSetting(new BooleanSetting(
            "Gapples On Low HP", "Prefer Golden Apples when total HP is low even if full", true
    ));
    private final NumberSetting lowHp = addSetting(new NumberSetting(
            "Low HP", "Health threshold for priority Golden Apple eating", 4.0, 16.0, 1.0, 10.0, " HP"
    ), gapplesOnLowHp::get);
    private final BooleanSetting pauseOnAttack = addSetting(new BooleanSetting(
            "Pause On Attack", "Yield eating while holding Attack (LMB) or active combat modules", true
    ));
    private final BooleanSetting avoidBadFood = addSetting(new BooleanSetting(
            "Avoid Bad Food", "Skip Rotten Flesh, Spider Eye, Pufferfish, Poisonous Potato, Chorus Fruit", true
    ));

    private int savedSlot = -1;
    private boolean eatingActive;

    public AutoEatModule() {
        super("auto_eat", "AutoEat", "Automatically selects hotbar food and eats when hungry or low HP",
                Category.MISC, Bind.NONE, false);
    }

    public static int scoreFoodCandidate(
            int nutrition,
            float saturation,
            boolean isGapple,
            boolean preferGapple,
            boolean isBadFood,
            boolean skipBadFood
    ) {
        if (skipBadFood && isBadFood) {
            return Integer.MIN_VALUE;
        }
        if (nutrition <= 0 && !isGapple) {
            return Integer.MIN_VALUE;
        }
        int base = nutrition * 20 + Math.round(saturation * 12.0f);
        if (isGapple) {
            base += preferGapple ? 1000 : -50;
        }
        return base;
    }

    private static boolean isBadFoodStack(ItemStack st) {
        return st.is(Items.ROTTEN_FLESH)
                || st.is(Items.SPIDER_EYE)
                || st.is(Items.POISONOUS_POTATO)
                || st.is(Items.PUFFERFISH)
                || st.is(Items.CHORUS_FRUIT)
                || st.is(Items.SUSPICIOUS_STEW);
    }

    public boolean isEatingActive() {
        return isEnabled() && eatingActive;
    }

    private void stopEating(Minecraft mc) {
        if (mc != null && mc.options != null && eatingActive) {
            mc.options.keyUse.setDown(false);
        }
        if (mc != null && mc.player != null && savedSlot >= 0 && savedSlot < 9) {
            mc.player.getInventory().setSelectedSlot(savedSlot);
        }
        savedSlot = -1;
        eatingActive = false;
    }

    @Override
    protected void onDisable() {
        stopEating(Minecraft.getInstance());
    }

    @Override
    public void onTick(Minecraft mc) {
        if (mc == null || mc.player == null || mc.level == null || mc.options == null) {
            stopEating(mc);
            return;
        }
        LocalPlayer player = mc.player;
        if (!player.isAlive() || player.isCreative() || player.isSpectator()
                || Module.isScreenBlocking(mc, false)
                || AutoSwapModule.isWheelActive()
                || EmotesModule.isWheelActive()) {
            stopEating(mc);
            return;
        }
        if (pauseOnAttack.get() && mc.options.keyAttack.isDown()) {
            stopEating(mc);
            return;
        }
        ModuleManager mm = ModuleManager.getInstance();
        AutoMaceModule autoMace = mm.getAutoMace();
        if (autoMace != null && autoMace.isActive()) {
            return;
        }

        double curHp = HealthResolver.resolve(player).total();
        boolean preferGapple = gapplesOnLowHp.get() && curHp <= lowHp.get();
        int hunger = player.getFoodData().getFoodLevel();
        boolean needFood = hunger <= minHunger.getInt();
        if (!needFood && !preferGapple) {
            stopEating(mc);
            return;
        }

        int bestSlot = -1; // -2 means offhand
        int bestScore = Integer.MIN_VALUE;
        ItemStack offhand = player.getOffhandItem();
        if (offhand != null && !offhand.isEmpty()) {
            FoodProperties fp = offhand.get(DataComponents.FOOD);
            if (fp != null) {
                boolean isGapple = offhand.is(Items.GOLDEN_APPLE) || offhand.is(Items.ENCHANTED_GOLDEN_APPLE);
                int s = scoreFoodCandidate(fp.nutrition(), fp.saturation(), isGapple, preferGapple,
                        isBadFoodStack(offhand), avoidBadFood.get());
                if (s > bestScore && (needFood || isGapple)) {
                    bestScore = s;
                    bestSlot = -2;
                }
            }
        }
        Inventory inv = player.getInventory();
        for (int i = 0; i < 9; i++) {
            ItemStack st = inv.getItem(i);
            if (st.isEmpty()) continue;
            FoodProperties fp = st.get(DataComponents.FOOD);
            if (fp == null) continue;
            boolean isGapple = st.is(Items.GOLDEN_APPLE) || st.is(Items.ENCHANTED_GOLDEN_APPLE);
            if (!needFood && !isGapple) continue;
            int s = scoreFoodCandidate(fp.nutrition(), fp.saturation(), isGapple, preferGapple,
                    isBadFoodStack(st), avoidBadFood.get());
            if (s > bestScore) {
                bestScore = s;
                bestSlot = i;
            }
        }

        if (bestSlot == -1) {
            stopEating(mc);
            return;
        }

        if (bestSlot >= 0) {
            if (savedSlot < 0) {
                savedSlot = inv.getSelectedSlot();
            }
            if (inv.getSelectedSlot() != bestSlot) {
                inv.setSelectedSlot(bestSlot);
            }
        }
        eatingActive = true;
        mc.options.keyUse.setDown(true);
    }
}
