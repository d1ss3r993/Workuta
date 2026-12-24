package dev.workutadlc.module.impl;

import dev.workutadlc.bind.Bind;
import dev.workutadlc.friend.FriendManager;
import dev.workutadlc.module.Category;
import dev.workutadlc.module.Module;
import dev.workutadlc.module.ModuleManager;
import dev.workutadlc.module.ModuleTier;
import dev.workutadlc.module.setting.BooleanSetting;
import dev.workutadlc.module.setting.MultiSelectSetting;
import dev.workutadlc.module.setting.NumberSetting;
import dev.workutadlc.render.EntityCache;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RespawnAnchorBlock;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;
import java.util.Set;

/**
 * Combat module: high-speed instant AutoTotem reacting on both ticks and frames for
 * low HP, Mace divers, End Crystals, charged Respawn Anchors, and predictive Fall distance.
 */
public final class AutoTotemModule extends Module {
    public static final String TRIGGER_MACE = "Mace";
    public static final String TRIGGER_CRYSTAL = "Crystal";
    public static final String TRIGGER_ANCHOR = "Anchor";
    public static final String TRIGGER_FALL = "Fall";

    private static final double MACE_DANGER_DIST_SQ = 8.5 * 8.5;
    private static final double CRYSTAL_DANGER_DIST_SQ = 6.5 * 6.5;
    private static final int ANCHOR_SEARCH_RADIUS = 5;
    private static final long SWAP_COOLDOWN_MS = 50L;

    private final NumberSetting health = addSetting(new NumberSetting(
            "Health", "HP threshold to automatically equip a totem", 1.0, 20.0, 0.5, 3.5, " HP"
    ));
    private final MultiSelectSetting triggers = addSetting(new MultiSelectSetting(
            "Triggers",
            "Auto-equip totem on specific combat or fall dangers",
            List.of(TRIGGER_MACE, TRIGGER_CRYSTAL, TRIGGER_ANCHOR, TRIGGER_FALL),
            Set.of(TRIGGER_MACE, TRIGGER_CRYSTAL, TRIGGER_ANCHOR, TRIGGER_FALL)
    ));
    private final NumberSetting fallHeight = addSetting(new NumberSetting(
            "Fall Height", "Minimum fall distance to trigger totem early", 2.0, 20.0, 0.5, 5.0, "m"
    ));
    private final BooleanSetting returnPrevious = addSetting(new BooleanSetting(
            "Return Previous", "Swap previous offhand item back when safe", true
    ));
    private final BooleanSetting workInGui = addSetting(new BooleanSetting(
            "Work In GUI", "Allow equipping totems while non-text GUI/inventory screens are open", true
    ));

    private int savedInvSlot = -1;
    private long lastSwapMs = 0L;
    private boolean anchorDangerCached = false;
    private LocalPlayer lastPlayer;
    private ClientLevel lastLevel;

    public AutoTotemModule() {
        super("auto_totem", "AutoTotem",
                "Instant AutoTotem on low HP, Mace, Crystal, Anchor & Fall triggers",
                Category.COMBAT, Bind.NONE, false, ModuleTier.RAGE);
    }

    @Override
    protected void onDisable() {
        savedInvSlot = -1;
        lastSwapMs = 0L;
        anchorDangerCached = false;
        lastPlayer = null;
        lastLevel = null;
    }

    @Override
    public void onTick(Minecraft mc) {
        if (!isEnabled() || mc == null || mc.player == null || mc.level == null) {
            savedInvSlot = -1;
            anchorDangerCached = false;
            lastPlayer = null;
            lastLevel = null;
            return;
        }
        if (Module.isScreenBlocking(mc, workInGui.get())) {
            return;
        }
        if (mc.player != lastPlayer || mc.level != lastLevel) {
            savedInvSlot = -1;
            lastSwapMs = 0L;
            anchorDangerCached = false;
            lastPlayer = mc.player;
            lastLevel = mc.level;
        }
        boolean hasTotem = mc.player.getInventory().getItem(Inventory.SLOT_OFFHAND).is(Items.TOTEM_OF_UNDYING);
        anchorDangerCached = (!hasTotem || savedInvSlot >= 0)
                && triggers.isSelected(TRIGGER_ANCHOR) && scanChargedAnchor(mc, mc.player);
        evaluateAndSwap(mc, true);
    }

    @Override
    public void onFrameUpdate(Minecraft mc, float dt) {
        if (!isEnabled() || mc == null || mc.player == null || mc.level == null
                || Module.isScreenBlocking(mc, workInGui.get())) {
            return;
        }
        evaluateAndSwap(mc, false);
    }

    private void evaluateAndSwap(Minecraft mc, boolean allowRestore) {
        LocalPlayer player = mc.player;
        if (player == null || mc.gameMode == null || mc.level == null || !player.isAlive()) {
            return;
        }
        Inventory inv = player.getInventory();
        ItemStack offhand = inv.getItem(Inventory.SLOT_OFFHAND);
        if (!allowRestore && offhand.is(Items.TOTEM_OF_UNDYING)) {
            return;
        }

        long nowMs = System.currentTimeMillis();
        if (nowMs - lastSwapMs < SWAP_COOLDOWN_MS) {
            return;
        }

        boolean danger = isDangerActive(mc, player);

        if (danger) {
            if (!offhand.is(Items.TOTEM_OF_UNDYING)) {
                int slot = findTotemSlot(inv);
                if (slot >= 0) {
                    boolean hadOffhandItem = !offhand.isEmpty();
                    if (swapWithOffhand(mc, player, inv, slot)
                            && inv.getItem(Inventory.SLOT_OFFHAND).is(Items.TOTEM_OF_UNDYING)) {
                        lastSwapMs = nowMs;
                        if (hadOffhandItem) {
                            savedInvSlot = slot;
                        }
                    }
                }
            }
        } else if (allowRestore
                && returnPrevious.get()
                && savedInvSlot >= 0 && savedInvSlot < 36
                && offhand.is(Items.TOTEM_OF_UNDYING)
                && player.getHealth() > Math.min(player.getMaxHealth() - 0.5f, health.getFloat() + 4.0f)
                && player.onGround()) {
            ItemStack savedStack = inv.getItem(savedInvSlot);
            if (!savedStack.isEmpty() && !savedStack.is(Items.TOTEM_OF_UNDYING)) {
                if (swapWithOffhand(mc, player, inv, savedInvSlot)) {
                    lastSwapMs = nowMs;
                    savedInvSlot = -1;
                }
            } else {
                savedInvSlot = -1;
            }
        }
    }

    private boolean isDangerActive(Minecraft mc, LocalPlayer player) {
        boolean lowHealth = player.getHealth() <= health.getFloat();
        boolean crystalDanger = triggers.isSelected(TRIGGER_CRYSTAL) && hasNearbyCrystal(mc, player);
        boolean anchorDanger = triggers.isSelected(TRIGGER_ANCHOR) && anchorDangerCached;
        if (lowHealth || crystalDanger || anchorDanger) {
            return true;
        }
        if (triggers.isSelected(TRIGGER_FALL)
                && !player.onGround()
                && !player.isInWater()
                && !player.isFallFlying()
                && shouldTriggerFall(player.fallDistance, player.getDeltaMovement().y, fallHeight.get())) {
            return true;
        }
        ElytraTargetModule et = ModuleManager.getInstance().getElytraTarget();
        if (shouldSuppressNonFatalTotemForOffhandSpear(
                et != null && et.isHoldingOffhandSpear(), false, false, false)) {
            return false;
        }
        CrystalAuraModule ca = ModuleManager.getInstance().getCrystalAura();
        if (isForcedByCrystalAura(ca != null && ca.isEnabled())) {
            return true;
        }
        return triggers.isSelected(TRIGGER_MACE) && hasNearbyMaceDiver(mc, player);
    }

    public static boolean shouldSuppressNonFatalTotemForOffhandSpear(
            boolean holdingOffhandSpear,
            boolean lowHealth,
            boolean crystalDanger,
            boolean anchorDanger
    ) {
        return holdingOffhandSpear && !lowHealth && !crystalDanger && !anchorDanger;
    }

    public static boolean isForcedByCrystalAura(boolean crystalAuraEnabled) {
        return crystalAuraEnabled;
    }

    public static boolean shouldTriggerFall(double fallDistance, double velY, double minFallHeight) {
        if (fallDistance >= minFallHeight) {
            return true;
        }
        // Predict imminent ground impact 3-4 ticks ahead while descending fast so totem equips before landing
        return velY < -0.25 && (fallDistance + (-velY) * 3.5) >= minFallHeight;
    }

    private static boolean hasNearbyCrystal(Minecraft mc, LocalPlayer self) {
        if (mc.level == null) {
            return false;
        }
        EntityCache cache = EntityCache.getInstance();
        Iterable<? extends Entity> crystals = cache.isValidFor(mc.level)
                ? cache.getEndCrystals()
                : mc.level.entitiesForRendering();
        for (Entity e : crystals) {
            if (e instanceof EndCrystal && self.distanceToSqr(e) <= CRYSTAL_DANGER_DIST_SQ) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasNearbyMaceDiver(Minecraft mc, LocalPlayer self) {
        if (mc.level == null) {
            return false;
        }
        EntityCache cache = EntityCache.getInstance();
        List<? extends Player> players = cache.isValidFor(mc.level)
                ? cache.getPlayers()
                : mc.level.players();
        for (int i = 0, n = players.size(); i < n; i++) {
            Player p = players.get(i);
            if (p == self || !p.isAlive() || p.isSpectator() || FriendManager.getInstance().isFriend(p)) {
                continue;
            }
            if (!p.getMainHandItem().is(Items.MACE)) {
                continue;
            }
            if (self.distanceToSqr(p) <= MACE_DANGER_DIST_SQ
                    && p.getY() > self.getY() + 1.2
                    && (p.getDeltaMovement().y < -0.12 || p.fallDistance >= 1.5f)) {
                return true;
            }
        }
        return false;
    }

    private static boolean scanChargedAnchor(Minecraft mc, LocalPlayer self) {
        if (mc.level == null || mc.level.dimension().equals(Level.NETHER)) {
            return false;
        }
        BlockPos center = self.blockPosition();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int dx = -ANCHOR_SEARCH_RADIUS; dx <= ANCHOR_SEARCH_RADIUS; dx++) {
            for (int dy = -3; dy <= 4; dy++) {
                for (int dz = -ANCHOR_SEARCH_RADIUS; dz <= ANCHOR_SEARCH_RADIUS; dz++) {
                    if (dx * dx + dy * dy + dz * dz > ANCHOR_SEARCH_RADIUS * ANCHOR_SEARCH_RADIUS) {
                        continue;
                    }
                    pos.set(center.getX() + dx, center.getY() + dy, center.getZ() + dz);
                    BlockState state = mc.level.getBlockState(pos);
                    if (state.is(Blocks.RESPAWN_ANCHOR)
                            && state.hasProperty(RespawnAnchorBlock.CHARGE)
                            && state.getValue(RespawnAnchorBlock.CHARGE) > 0) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private static int findTotemSlot(Inventory inv) {
        int enchantedFallback = -1;
        for (int s = 0; s < 36; s++) {
            ItemStack st = inv.getItem(s);
            if (!st.is(Items.TOTEM_OF_UNDYING)) {
                continue;
            }
            if (!st.isEnchanted()) {
                return s;
            }
            if (enchantedFallback == -1) {
                enchantedFallback = s;
            }
        }
        return enchantedFallback;
    }

    private static int resolveMenuSlotIndex(LocalPlayer player, Inventory inv, int invSlot) {
        if (player.containerMenu == player.inventoryMenu) {
            return invSlot < 9 ? 36 + invSlot : invSlot;
        }
        for (Slot slot : player.containerMenu.slots) {
            if (slot.container == inv && slot.getContainerSlot() == invSlot) {
                return slot.index;
            }
        }
        return -1;
    }

    private static boolean swapWithOffhand(Minecraft mc, LocalPlayer player, Inventory inv, int invSlot) {
        int menuSlot = resolveMenuSlotIndex(player, inv, invSlot);
        if (menuSlot < 0) {
            return false;
        }
        int cid = player.containerMenu.containerId;
        GuiMoveModule guiMove = ModuleManager.getInstance().getGuiMove();
        if (guiMove != null) {
            guiMove.executeImmediateClick(mc, cid, menuSlot, Inventory.SLOT_OFFHAND, ContainerInput.SWAP);
        } else {
            mc.gameMode.handleContainerInput(cid, menuSlot, Inventory.SLOT_OFFHAND, ContainerInput.SWAP, player);
        }
        return true;
    }

    public static boolean isTotemPopped(
            boolean wasHoldingTotemInOffhand, boolean offhandEmptyNow, int prevTotalTotems, int curTotalTotems
    ) {
        return wasHoldingTotemInOffhand && offhandEmptyNow && prevTotalTotems >= 0 && curTotalTotems < prevTotalTotems;
    }

    public static int selectBestTotemSlot(List<Boolean> isTotem, List<Boolean> isEnchanted, boolean preferPlain) {
        int enchantedFallback = -1;
        for (int i = 0; i < isTotem.size(); i++) {
            if (!Boolean.TRUE.equals(isTotem.get(i))) {
                continue;
            }
            boolean ench = Boolean.TRUE.equals(isEnchanted.get(i));
            if (!preferPlain || !ench) {
                return i;
            }
            if (enchantedFallback == -1) {
                enchantedFallback = i;
            }
        }
        return enchantedFallback;
    }
}
