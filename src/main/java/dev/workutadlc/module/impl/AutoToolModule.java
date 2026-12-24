package dev.workutadlc.module.impl;

import dev.workutadlc.bind.Bind;
import dev.workutadlc.module.Category;
import dev.workutadlc.module.Module;
import dev.workutadlc.module.setting.BooleanSetting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Player module: automatically switches to the fastest hotbar tool when mining a block.
 */
public final class AutoToolModule extends Module {
    public static final int LOW_DURABILITY_LIMIT = 5;

    private final BooleanSetting returnSlot = addSetting(new BooleanSetting(
            "Return Slot", "Restore previous hotbar slot after breaking", true
    ));
    private final BooleanSetting protectLowDur = addSetting(new BooleanSetting(
            "Protect Low Dur", "Skip damageable tools with 5 or fewer uses left", true
    ));

    private int savedSlot = -1;
    private boolean switched;
    private LocalPlayer lastPlayer;
    private ClientLevel lastLevel;
    private final float[] speedsBuf = new float[9];
    private final int[] remDurBuf = new int[9];

    public AutoToolModule() {
        super("auto_tool", "AutoTool", "Selects the fastest hotbar tool while mining",
                Category.PLAYER, Bind.NONE, false);
    }

    public static float computeEffectiveSpeed(float baseSpeed, int efficiencyLevel, boolean correctForDrops, boolean requiresCorrect) {
        float speed = baseSpeed;
        if (speed > 1.0f && efficiencyLevel > 0) {
            speed += efficiencyLevel * efficiencyLevel + 1;
        }
        if (requiresCorrect) {
            if (correctForDrops) {
                speed += 1000.0f;
            } else {
                speed *= 0.1f;
            }
        }
        return speed;
    }

    public static int pickBestToolSlot(
            float[] speeds,
            int[] remainingDurability,
            int currentSlot,
            boolean protectLowDurability
    ) {
        if (speeds == null || speeds.length == 0) {
            return currentSlot;
        }
        int safeCurrent = (currentSlot >= 0 && currentSlot < speeds.length) ? currentSlot : 0;
        boolean currentSafe = !protectLowDurability
                || remainingDurability == null
                || safeCurrent >= remainingDurability.length
                || remainingDurability[safeCurrent] < 0
                || remainingDurability[safeCurrent] > LOW_DURABILITY_LIMIT;
        float bestSpeed = currentSafe ? speeds[safeCurrent] : 0.0f;
        int bestSlot = currentSafe ? safeCurrent : -1;

        for (int i = 0; i < speeds.length; i++) {
            if (protectLowDurability
                    && remainingDurability != null
                    && i < remainingDurability.length
                    && remainingDurability[i] >= 0
                    && remainingDurability[i] <= LOW_DURABILITY_LIMIT) {
                continue;
            }
            if (speeds[i] > bestSpeed + 1e-4f) {
                bestSpeed = speeds[i];
                bestSlot = i;
            }
        }
        return bestSlot >= 0 ? bestSlot : safeCurrent;
    }

    @Override
    protected void onDisable() {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null) {
            restoreSlot(mc);
        } else {
            savedSlot = -1;
            switched = false;
        }
        lastPlayer = null;
        lastLevel = null;
    }

    public void onBlockBreakStart(Minecraft mc, BlockPos pos) {
        if (!isEnabled() || mc == null || mc.player == null || mc.level == null || pos == null) {
            return;
        }
        if (mc.player.isCreative()) {
            return;
        }
        BlockState state = mc.level.getBlockState(pos);
        if (state.isAir() || state.getDestroySpeed(mc.level, pos) < 0.0f) {
            return;
        }

        LocalPlayer player = mc.player;
        Inventory inv = player.getInventory();
        int current = inv.getSelectedSlot();
        boolean requiresCorrect = state.requiresCorrectToolForDrops();

        for (int i = 0; i < 9; i++) {
            ItemStack stack = inv.getItem(i);
            if (stack.isEmpty()) {
                speedsBuf[i] = 1.0f;
                remDurBuf[i] = -1;
            } else {
                int eff = 0;
                ItemEnchantments ench = stack.getOrDefault(DataComponents.ENCHANTMENTS, ItemEnchantments.EMPTY);
                for (var entry : ench.entrySet()) {
                    Holder<Enchantment> holder = entry.getKey();
                    if (holder.is(Enchantments.EFFICIENCY)) {
                        eff = entry.getIntValue();
                        break;
                    }
                }
                speedsBuf[i] = computeEffectiveSpeed(
                        stack.getDestroySpeed(state), eff, stack.isCorrectToolForDrops(state), requiresCorrect);
                remDurBuf[i] = stack.isDamageableItem() && stack.getMaxDamage() > 0
                        ? Math.max(0, stack.getMaxDamage() - stack.getDamageValue())
                        : -1;
            }
        }

        int best = pickBestToolSlot(speedsBuf, remDurBuf, current, protectLowDur.get());
        if (best != current) {
            if (!switched) {
                savedSlot = current;
                switched = true;
            }
            inv.setSelectedSlot(best);
        }
    }

    public void onBlockBreakStop(Minecraft mc) {
        if (!isEnabled()) {
            return;
        }
        restoreSlot(mc);
    }

    @Override
    public void onTick(Minecraft mc) {
        if (mc == null || mc.player == null || mc.level == null) {
            savedSlot = -1;
            switched = false;
            lastPlayer = null;
            lastLevel = null;
            return;
        }
        if (mc.player != lastPlayer || mc.level != lastLevel) {
            savedSlot = -1;
            switched = false;
            lastPlayer = mc.player;
            lastLevel = mc.level;
        }
        if (!isEnabled()) {
            return;
        }
        if (switched && (mc.gameMode == null || !mc.gameMode.isDestroying())) {
            restoreSlot(mc);
        }
    }

    private void restoreSlot(Minecraft mc) {
        if (!switched) {
            savedSlot = -1;
            return;
        }
        if (returnSlot.get() && mc != null && mc.player != null && savedSlot >= 0 && savedSlot < 9) {
            mc.player.getInventory().setSelectedSlot(savedSlot);
        }
        savedSlot = -1;
        switched = false;
    }
}
