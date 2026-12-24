package dev.workutadlc.module.impl;

import dev.workutadlc.bind.Bind;
import dev.workutadlc.module.Category;
import dev.workutadlc.module.Module;
import dev.workutadlc.module.setting.BooleanSetting;
import dev.workutadlc.module.setting.NumberSetting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.Locale;

/**
 * Misc module: automatically reels in caught fish and recasts your fishing rod.
 */
public final class AutoFishModule extends Module {
    private final NumberSetting reelDelay = addSetting(new NumberSetting(
            "Reel Delay", "Delay before reeling in after detecting a bite", 0.05, 0.50, 0.05, 0.15, "s"
    ));
    private final NumberSetting recastDelay = addSetting(new NumberSetting(
            "Recast Delay", "Delay before recasting rod after reeling in", 0.2, 1.5, 0.05, 0.55, "s"
    ));
    private final BooleanSetting autoReplaceRod = addSetting(new BooleanSetting(
            "Auto Replace Rod", "Switch to a healthier hotbar rod when current rod durability gets low", true
    ));
    private final BooleanSetting soundDetect = addSetting(new BooleanSetting(
            "Sound Detect", "Use fishing splash audio detection in addition to bobber dip velocity", true
    ));

    private long reelAtMs;
    private long recastAtMs;
    private InteractionHand pendingHand = InteractionHand.MAIN_HAND;
    private int castGraceTicks;

    public AutoFishModule() {
        super("auto_fish", "AutoFish", "Automatically reels in and recasts fishing rods on splash or bobber dip",
                Category.MISC, Bind.NONE, false);
    }

    public static boolean isSplashSoundPath(String path) {
        if (path == null || path.isEmpty()) {
            return false;
        }
        String lower = path.toLowerCase(Locale.ROOT);
        return lower.contains("fishing_bobber.splash");
    }

    @Override
    protected void onDisable() {
        reelAtMs = 0L;
        recastAtMs = 0L;
        castGraceTicks = 0;
    }

    public void onSoundPlayed(SoundInstance sound) {
        if (!isEnabled() || !soundDetect.get() || sound == null || reelAtMs > 0L) {
            return;
        }
        String path = sound.getIdentifier() != null ? sound.getIdentifier().getPath() : "";
        if (!isSplashSoundPath(path)) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null || mc.player.fishing == null) {
            return;
        }
        FishingHook hook = mc.player.fishing;
        double dx = hook.getX() - sound.getX();
        double dy = hook.getY() - sound.getY();
        double dz = hook.getZ() - sound.getZ();
        if (dx * dx + dy * dy + dz * dz <= 4.5 * 4.5) {
            long delayMs = Math.round(reelDelay.get() * 1000.0);
            reelAtMs = System.currentTimeMillis() + delayMs;
        }
    }

    @Override
    public void onTick(Minecraft mc) {
        if (castGraceTicks > 0) {
            castGraceTicks--;
        }
        if (mc == null || mc.player == null || mc.level == null || mc.gameMode == null) {
            reelAtMs = 0L;
            recastAtMs = 0L;
            return;
        }
        LocalPlayer player = mc.player;
        if (!player.isAlive() || Module.isScreenBlocking(mc, false)) {
            return;
        }

        InteractionHand rodHand = resolveRodHand(player);
        if (rodHand == null) {
            if (autoReplaceRod.get() && recastAtMs > 0L) {
                selectHealthyRod(player.getInventory());
                rodHand = resolveRodHand(player);
            }
            if (rodHand == null) {
                reelAtMs = 0L;
                recastAtMs = 0L;
                return;
            }
        }
        pendingHand = rodHand;

        ItemStack heldRod = player.getItemInHand(rodHand);
        if (autoReplaceRod.get() && heldRod.isDamageableItem() && heldRod.getMaxDamage() > 0
                && (heldRod.getMaxDamage() - heldRod.getDamageValue()) <= 2) {
            selectHealthyRod(player.getInventory());
        }

        long now = System.currentTimeMillis();
        FishingHook bobber = player.fishing;

        // Fallback physics detection if sound cue was muted or missed
        if (bobber != null && reelAtMs == 0L && castGraceTicks == 0 && bobber.isInWater()) {
            if (bobber.getDeltaMovement().y < -0.08) {
                reelAtMs = now + Math.round(reelDelay.get() * 1000.0);
            }
        }

        if (reelAtMs > 0L && now >= reelAtMs) {
            reelAtMs = 0L;
            if (bobber != null) {
                mc.gameMode.useItem(player, pendingHand);
                player.swing(pendingHand, player.getItemInHand(pendingHand).getAttackAnimation(), false);
                recastAtMs = now + Math.round(recastDelay.get() * 1000.0);
            }
            return;
        }

        if (recastAtMs > 0L && now >= recastAtMs) {
            recastAtMs = 0L;
            if (player.fishing == null) {
                if (autoReplaceRod.get()) {
                    selectHealthyRod(player.getInventory());
                }
                InteractionHand hand = resolveRodHand(player);
                if (hand != null) {
                    mc.gameMode.useItem(player, hand);
                    player.swing(hand, player.getItemInHand(hand).getAttackAnimation(), false);
                    castGraceTicks = 25;
                }
            }
        }
    }

    private static InteractionHand resolveRodHand(LocalPlayer player) {
        if (player.getMainHandItem().is(Items.FISHING_ROD)) {
            return InteractionHand.MAIN_HAND;
        }
        if (player.getOffhandItem().is(Items.FISHING_ROD)) {
            return InteractionHand.OFF_HAND;
        }
        return null;
    }

    private static void selectHealthyRod(Inventory inv) {
        int bestSlot = -1;
        int bestRem = 2;
        for (int i = 0; i < 9; i++) {
            ItemStack st = inv.getItem(i);
            if (!st.is(Items.FISHING_ROD)) continue;
            int rem = st.getMaxDamage() > 0 ? st.getMaxDamage() - st.getDamageValue() : Integer.MAX_VALUE;
            if (rem > bestRem) {
                bestRem = rem;
                bestSlot = i;
            }
        }
        if (bestSlot >= 0) {
            inv.setSelectedSlot(bestSlot);
        }
    }
}
