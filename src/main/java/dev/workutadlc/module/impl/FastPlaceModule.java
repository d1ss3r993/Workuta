package dev.workutadlc.module.impl;

import dev.workutadlc.bind.Bind;
import dev.workutadlc.module.Category;
import dev.workutadlc.module.Module;
import dev.workutadlc.module.setting.BooleanSetting;
import dev.workutadlc.module.setting.NumberSetting;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Player module: reduces right-click item and block placement cooldown.
 */
public final class FastPlaceModule extends Module {
    private final NumberSetting delay = addSetting(new NumberSetting(
            "Delay", "Maximum right-click cooldown in ticks", 0.0, 4.0, 1.0, 0.0, "t"
    ));
    private final BooleanSetting blocksOnly = addSetting(new BooleanSetting(
            "Blocks Only", "Only apply fast placement while holding blocks", false
    ));
    private final BooleanSetting xpAndCrystals = addSetting(new BooleanSetting(
            "XP & Crystals", "Also accelerate XP bottles and End Crystals when Blocks Only is active", true
    ));

    public FastPlaceModule() {
        super("fast_place", "FastPlace", "Reduces right-click delay for fast building and item spam",
                Category.PLAYER, Bind.NONE, false);
    }

    public static int computeNextDelay(int currentDelay, int targetDelay, boolean itemMatches) {
        if (!itemMatches) {
            return currentDelay;
        }
        return Math.min(currentDelay, Math.max(0, targetDelay));
    }

    public int applyDelay(LocalPlayer player, int currentDelay) {
        if (!isEnabled() || player == null) {
            return currentDelay;
        }
        ItemStack main = player.getMainHandItem();
        ItemStack off = player.getOffhandItem();
        boolean matches = true;
        if (blocksOnly.get()) {
            boolean isBlock = main.getItem() instanceof BlockItem || off.getItem() instanceof BlockItem;
            boolean isSpecial = xpAndCrystals.get() && (
                    main.is(Items.EXPERIENCE_BOTTLE) || main.is(Items.END_CRYSTAL)
                            || off.is(Items.EXPERIENCE_BOTTLE) || off.is(Items.END_CRYSTAL)
            );
            matches = isBlock || isSpecial;
        }
        return computeNextDelay(currentDelay, delay.getInt(), matches);
    }
}
