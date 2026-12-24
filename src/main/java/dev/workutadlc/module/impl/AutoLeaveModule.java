package dev.workutadlc.module.impl;

import dev.workutadlc.bind.Bind;
import dev.workutadlc.friend.FriendManager;
import dev.workutadlc.module.Category;
import dev.workutadlc.module.Module;
import dev.workutadlc.module.setting.BooleanSetting;
import dev.workutadlc.module.setting.ModeSetting;
import dev.workutadlc.module.setting.MultiSelectSetting;
import dev.workutadlc.module.setting.NumberSetting;
import dev.workutadlc.render.EntityCache;
import dev.workutadlc.util.HealthResolver;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.List;
import java.util.Set;

/**
 * Misc module: automatically disconnects or runs /hub when critical danger triggers fire.
 */
public final class AutoLeaveModule extends Module {
    private final ModeSetting action = addSetting(new ModeSetting(
            "Action", "Escape action when triggered",
            List.of("Disconnect", "/hub", "/spawn", "/home"), "Disconnect"
    ));
    private final MultiSelectSetting triggers = addSetting(new MultiSelectSetting(
            "Triggers", "Conditions that trigger AutoLeave",
            List.of("Low HP", "Player Near", "No Totems", "Low Armor"),
            Set.of("Low HP", "Player Near")
    ));
    private final NumberSetting minHp = addSetting(new NumberSetting(
            "Min HP", "Minimum total health before leaving", 1.0, 16.0, 0.5, 6.0, " HP"
    ), () -> triggers.isSelected("Low HP"));
    private final NumberSetting playerRange = addSetting(new NumberSetting(
            "Player Range", "Trigger radius for nearby non-friend players", 4.0, 48.0, 1.0, 16.0, "m"
    ), () -> triggers.isSelected("Player Near"));
    private final BooleanSetting ignoreFriends = addSetting(new BooleanSetting(
            "Ignore Friends", "Do not trigger Player Near on added friends", true
    ));
    private final BooleanSetting disableAfter = addSetting(new BooleanSetting(
            "Disable After", "Automatically disable AutoLeave after triggering", true
    ));

    private long cooldownUntilMs;

    public AutoLeaveModule() {
        super("auto_leave", "AutoLeave", "Automatically leaves or runs /hub on low HP, low armor, no totems, or nearby threats",
                Category.MISC, Bind.NONE, false);
    }

    public static String evaluateTriggerReason(
            boolean checkLowHp, double curHp, double minHpThreshold,
            boolean checkPlayerNear, boolean enemyNear,
            boolean checkNoTotems, int totemCount,
            boolean checkLowArmor, boolean hasLowArmor
    ) {
        if (checkLowHp && curHp <= minHpThreshold) {
            return String.format(java.util.Locale.ROOT, "Low HP (%.1f)", curHp);
        }
        if (checkNoTotems && totemCount <= 0) {
            return "No Totems";
        }
        if (checkLowArmor && hasLowArmor) {
            return "Low Armor";
        }
        if (checkPlayerNear && enemyNear) {
            return "Player Nearby";
        }
        return null;
    }

    @Override
    protected void onDisable() {
        cooldownUntilMs = 0L;
    }

    @Override
    public void onTick(Minecraft mc) {
        if (mc == null || mc.player == null || mc.level == null || !mc.player.isAlive()) {
            return;
        }
        long now = System.currentTimeMillis();
        if (now < cooldownUntilMs) {
            return;
        }
        LocalPlayer self = mc.player;
        if (self.isCreative() || self.isSpectator()) {
            return;
        }

        boolean checkHp = triggers.isSelected("Low HP");
        double totalHp = HealthResolver.resolve(self).total();

        boolean checkNear = triggers.isSelected("Player Near");
        boolean enemyNear = false;
        if (checkNear) {
            double maxSq = playerRange.get() * playerRange.get();
            EntityCache cache = EntityCache.getInstance();
            List<? extends Player> players = cache.isValidFor(mc.level) ? cache.getPlayers() : mc.level.players();
            for (int i = 0, n = players.size(); i < n; i++) {
                Player p = players.get(i);
                if (p == self || !p.isAlive() || p.isSpectator()) continue;
                if (ignoreFriends.get() && FriendManager.getInstance().isFriend(p)) continue;
                if (self.distanceToSqr(p) <= maxSq) {
                    enemyNear = true;
                    break;
                }
            }
        }

        boolean checkTotems = triggers.isSelected("No Totems");
        int totems = checkTotems ? countTotems(self) : 1;

        boolean checkArmor = triggers.isSelected("Low Armor");
        boolean lowArmor = checkArmor && hasCriticalArmor(self);

        String reason = evaluateTriggerReason(
                checkHp, totalHp, minHp.get(),
                checkNear, enemyNear,
                checkTotems, totems,
                checkArmor, lowArmor
        );
        if (reason == null) {
            return;
        }

        cooldownUntilMs = now + 3000L;
        String act = action.get();
        if (mc.getConnection() != null) {
            if ("Disconnect".equals(act)) {
                mc.getConnection().getConnection().disconnect(
                        Component.literal("§c[WorkutaDLC AutoLeave] §f" + reason)
                );
            } else {
                String cmd = act.startsWith("/") ? act.substring(1) : act;
                mc.getConnection().sendCommand(cmd);
            }
        }
        if (disableAfter.get()) {
            setEnabledQuiet(false);
        }
    }

    private static int countTotems(LocalPlayer player) {
        int count = 0;
        if (player.getOffhandItem().is(Items.TOTEM_OF_UNDYING)) {
            count += player.getOffhandItem().getCount();
        }
        Inventory inv = player.getInventory();
        for (int i = 0; i < 36; i++) {
            ItemStack st = inv.getItem(i);
            if (st.is(Items.TOTEM_OF_UNDYING)) {
                count += st.getCount();
            }
        }
        return count;
    }

    private static boolean hasCriticalArmor(LocalPlayer player) {
        for (EquipmentSlot slot : new EquipmentSlot[]{
                EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET
        }) {
            ItemStack armor = player.getItemBySlot(slot);
            if (!armor.isEmpty() && armor.isDamageableItem() && armor.getMaxDamage() > 0) {
                float pct = 1.0f - (armor.getDamageValue() / (float) armor.getMaxDamage());
                if (pct <= 0.15f) {
                    return true;
                }
            }
        }
        return false;
    }
}
