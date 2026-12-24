package dev.workutadlc.module.impl;

import dev.workutadlc.bind.Bind;
import dev.workutadlc.friend.FriendManager;
import dev.workutadlc.module.Category;
import dev.workutadlc.module.Module;
import dev.workutadlc.module.ModuleManager;
import dev.workutadlc.module.setting.BooleanSetting;
import dev.workutadlc.module.setting.MultiSelectSetting;
import dev.workutadlc.module.setting.NumberSetting;
import dev.workutadlc.render.EntityCache;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityEvent;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Misc module: pushes non-intrusive HUD notices for Totem pops, Visual Range players, Low Armor, and Expiring Buffs.
 */
public final class NotifierModule extends Module {
    private final MultiSelectSetting alerts = addSetting(new MultiSelectSetting(
            "Alerts", "Select which alerts to show",
            List.of("Totem Pops", "Visual Range", "Low Armor", "Expiring Buffs"),
            Set.of("Totem Pops", "Visual Range", "Low Armor")
    ));
    private final NumberSetting armorThreshold = addSetting(new NumberSetting(
            "Armor Threshold", "Armor durability % to warn below", 5.0, 50.0, 5.0, 20.0, "%"
    ), () -> alerts.isSelected("Low Armor"));
    private final BooleanSetting ignoreFriends = addSetting(new BooleanSetting(
            "Ignore Friends", "Suppress visual-range notifications for friends", false
    ));
    private final BooleanSetting chatLog = addSetting(new BooleanSetting(
            "Chat Log", "Also mirror notifications to local client chat", false
    ));

    private final Map<UUID, Integer> totemPops = new HashMap<>();
    private final Set<UUID> seenPlayers = new HashSet<>();
    private final Set<UUID> curPlayersScratch = new HashSet<>();
    private final Set<EquipmentSlot> warnedArmor = EnumSet.noneOf(EquipmentSlot.class);
    private final Set<String> warnedEffects = new HashSet<>();
    private final Set<String> curEffectsScratch = new HashSet<>();
    private ClientLevel lastLevel;
    private boolean initializedPlayers;

    public NotifierModule() {
        super("notifier", "Notifier", "Alerts on totem pops, players entering visual range, low armor & expiring buffs",
                Category.MISC, Bind.NONE, false);
    }

    public static String formatTotemPopNotice(String playerName, int pops) {
        String name = (playerName == null || playerName.isBlank()) ? "Player" : playerName;
        return name + " popped (" + Math.max(1, pops) + ")";
    }

    @Override
    protected void onDisable() {
        clearState();
    }

    private void clearState() {
        totemPops.clear();
        seenPlayers.clear();
        curPlayersScratch.clear();
        warnedArmor.clear();
        warnedEffects.clear();
        curEffectsScratch.clear();
        lastLevel = null;
        initializedPlayers = false;
    }

    private void emitNotice(Minecraft mc, String title, String badge, boolean positive) {
        InterfaceModule ui = ModuleManager.getInstance().getInterfaceModule();
        if (ui != null) {
            ui.pushInfoNotice(title, badge, positive);
        }
        if (chatLog.get() && mc != null && mc.player != null) {
            mc.player.sendSystemMessage(Component.literal("§e[WorkutaDLC] §f" + title + " §7[" + badge + "]"));
        }
    }

    public void onEntityEvent(ClientLevel level, Entity entity, byte eventId) {
        if (!isEnabled() || !alerts.isSelected("Totem Pops") || level == null
                || eventId != EntityEvent.PROTECTED_FROM_DEATH || !(entity instanceof Player player)) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        int count = totemPops.merge(player.getUUID(), 1, Integer::sum);
        NameProtectModule np = ModuleManager.getInstance().getNameProtect();
        String name = player.getName().getString();
        if (np != null) {
            name = np.protectHudText(name);
        }
        emitNotice(mc, name, "POP x" + count, false);
    }

    @Override
    public void onTick(Minecraft mc) {
        if (mc == null || mc.level == null || mc.player == null) {
            clearState();
            return;
        }
        if (lastLevel != mc.level) {
            clearState();
            lastLevel = mc.level;
        }
        LocalPlayer self = mc.player;
        NameProtectModule np = ModuleManager.getInstance().getNameProtect();

        // 1. Visual Range + Totem pop reset on player death
        boolean checkVis = alerts.isSelected("Visual Range");
        boolean checkPops = alerts.isSelected("Totem Pops");
        if (checkVis || checkPops) {
            curPlayersScratch.clear();
            EntityCache cache = EntityCache.getInstance();
            List<? extends Player> players = cache.isValidFor(mc.level) ? cache.getPlayers() : mc.level.players();
            for (int i = 0, n = players.size(); i < n; i++) {
                Player p = players.get(i);
                if (p == self) continue;
                UUID id = p.getUUID();
                if (checkPops && (!p.isAlive() || p.deathTime > 0)) {
                    totemPops.remove(id);
                }
                if (!checkVis || !p.isAlive() || p.isSpectator()) continue;
                if (ignoreFriends.get() && FriendManager.getInstance().isFriend(p)) continue;
                curPlayersScratch.add(id);
                if (initializedPlayers && seenPlayers.add(id)) {
                    String name = p.getName().getString();
                    if (np != null) {
                        name = np.protectHudText(name);
                    }
                    emitNotice(mc, name, "NEAR " + Math.round(self.distanceTo(p)) + "m", true);
                }
            }
            if (!initializedPlayers && checkVis) {
                seenPlayers.addAll(curPlayersScratch);
                initializedPlayers = true;
            } else if (checkVis) {
                seenPlayers.retainAll(curPlayersScratch);
            }
        }

        // 2. Low Armor
        if (alerts.isSelected("Low Armor")) {
            double thresh = armorThreshold.get() / 100.0;
            for (EquipmentSlot slot : new EquipmentSlot[]{
                    EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET
            }) {
                ItemStack stack = self.getItemBySlot(slot);
                if (stack.isEmpty() || !stack.isDamageableItem() || stack.getMaxDamage() <= 0) {
                    warnedArmor.remove(slot);
                    continue;
                }
                double pct = 1.0 - (stack.getDamageValue() / (double) stack.getMaxDamage());
                if (pct <= thresh) {
                    if (warnedArmor.add(slot)) {
                        emitNotice(mc, slot.getName().toUpperCase(java.util.Locale.ROOT) + " " + Math.round(pct * 100.0) + "%", "LOW", false);
                    }
                } else if (pct > thresh + 0.05) {
                    warnedArmor.remove(slot);
                }
            }
        }

        // 3. Expiring Buffs
        if (alerts.isSelected("Expiring Buffs")) {
            curEffectsScratch.clear();
            for (MobEffectInstance inst : self.getActiveEffects()) {
                String effName = inst.getEffect().value().getDisplayName().getString();
                curEffectsScratch.add(effName);
                int ticks = inst.getDuration();
                if (ticks > 0 && ticks <= 200) {
                    if (warnedEffects.add(effName)) {
                        emitNotice(mc, effName, (ticks / 20) + "s", false);
                    }
                } else if (ticks > 240) {
                    warnedEffects.remove(effName);
                }
            }
            warnedEffects.retainAll(curEffectsScratch);
        }
    }
}
