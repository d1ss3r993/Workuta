package dev.workutadlc.module.impl;

import dev.workutadlc.bind.Bind;
import dev.workutadlc.friend.FriendManager;
import dev.workutadlc.module.Category;
import dev.workutadlc.module.Module;
import dev.workutadlc.module.ModuleManager;
import dev.workutadlc.module.setting.BooleanSetting;
import dev.workutadlc.module.setting.ModeSetting;
import dev.workutadlc.render.EntityCache;
import dev.workutadlc.util.ElytraArmorUtil;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.MaceItem;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.enchantment.ItemEnchantments;

import java.util.List;

/**
 * Combat module: MaceHelper supporting Funtime 60ms static fall-time calculator and Other (1-tick Mace swap / StunSlam).
 */
public final class MaceHelperModule extends Module {
    public static final int FUNTIME_DELAY_MS = 60;
    public static final double FUNTIME_DELAY_SECONDS = FUNTIME_DELAY_MS / 1000.0;
    public static final double MIN_MACE_HEIGHT = 5.0;
    public static final double ELY_HELPER_MAX_HEIGHT = 3.0;
    public static final double ELY_HELPER_MAX_XZ = 1.5;
    public static final long LAST_ATTACK_TIMEOUT_MS = 8000L;
    public static final double MAX_TARGET_RANGE = 20.0;

    private final ModeSetting mode = addSetting(new ModeSetting(
            "Mode", "Funtime: equips Mace on 5+ blocks above target Y & >= 60ms fall; Other: swap for every available smash (fall > 1.5 blocks), including after an axe shield break",
            List.of("Funtime", "Other"), "Funtime"
    ));
    private final BooleanSetting swapBack = addSetting(new BooleanSetting(
            "Swap Back", "Restore previous weapon slot after Mace hit", true
    ));
    private final BooleanSetting elyHelper = addSetting(new BooleanSetting(
            "Ely Helper", "When wearing Elytra within 3 blocks above & 1.5 blocks X/Z of an enemy, swap to Chestplate, hit with Mace, and re-equip Elytra on lift-off", true
    ));
    private final BooleanSetting predictTarget = addSetting(new BooleanSetting(
            "Predict Target", "Lead vertically moving targets when timing the Funtime Mace swap", true
    ), () -> mode.is("Funtime"));

    private boolean equippedMaceForFall;
    private int savedHotbarSlot = -1;
    private int savedInvSlot = -1;
    private int groundGraceTicks;
    private long airborneStartMs;
    private double peakHeightAboveTarget;
    private double actualPeakAboveTarget;
    private int lastHeightTargetId = -1;

    private boolean inStunSlam;

    private LivingEntity lastAttackedTarget;
    private long lastAttackedMs;

    private boolean otherRestorePending;
    private int otherSwapTick;
    private int otherSavedHotbar = -1;
    private int otherSavedInv = -1;

    private boolean elySwappedToChest;
    private boolean elyStruck;
    private int elySavedSlot = -1;
    private int elySavedHotbar = -1;
    private int elySavedInv = -1;
    private int elySwapTick;
    private double elyStrikeY;
    private int elyGroundTicks;

    private LocalPlayer lastPlayer;
    private ClientLevel lastLevel;

    public MaceHelperModule() {
        super("mace_helper", "MaceHelper", "Funtime fall calculator & 1-tick Mace swap / StunSlam",
                Category.COMBAT, Bind.NONE, false);
    }

    public boolean isOtherMode() {
        return mode.is("Other");
    }

    public boolean isOtherRestorePending() {
        return otherRestorePending;
    }

    public boolean isReadyForKillAuraSmash(LocalPlayer player, LivingEntity target) {
        return isEnabled()
                && player != null
                && target != null
                && canSmashForMode(player, target)
                && ElytraArmorUtil.findAnyItem(player.getInventory(), Items.MACE) >= 0;
    }

    @Override
    protected void onDisable() {
        Minecraft mc = Minecraft.getInstance();
        restoreMace(mc);
        restoreOtherMace(mc);
        resetElyHelperState();
        equippedMaceForFall = false;
        inStunSlam = false;
        airborneStartMs = 0L;
        peakHeightAboveTarget = 0.0;
        actualPeakAboveTarget = 0.0;
        lastHeightTargetId = -1;
        lastAttackedTarget = null;
        lastAttackedMs = 0L;
        lastPlayer = null;
        lastLevel = null;
    }

    private void resetTransientState() {
        equippedMaceForFall = false;
        savedHotbarSlot = -1;
        savedInvSlot = -1;
        groundGraceTicks = 0;
        airborneStartMs = 0L;
        peakHeightAboveTarget = 0.0;
        actualPeakAboveTarget = 0.0;
        lastHeightTargetId = -1;
        inStunSlam = false;
        lastAttackedTarget = null;
        lastAttackedMs = 0L;
        otherRestorePending = false;
        otherSwapTick = 0;
        otherSavedHotbar = -1;
        otherSavedInv = -1;
        resetElyHelperState();
    }

    private void resetElyHelperState() {
        elySwappedToChest = false;
        elyStruck = false;
        elySavedSlot = -1;
        elySavedHotbar = -1;
        elySavedInv = -1;
        elySwapTick = 0;
        elyStrikeY = 0.0;
        elyGroundTicks = 0;
    }

    @Override
    public void onTick(Minecraft mc) {
        if (mc == null || mc.player == null || mc.level == null) {
            if (lastPlayer != null || lastLevel != null) {
                resetTransientState();
                lastPlayer = null;
                lastLevel = null;
            }
            return;
        }
        LocalPlayer player = mc.player;
        if (player != lastPlayer || mc.level != lastLevel) {
            resetTransientState();
            lastPlayer = player;
            lastLevel = mc.level;
        }

        if (otherRestorePending && player.tickCount > otherSwapTick) {
            restoreOtherMace(mc);
        }

        // AutoMace manages both slots for its own combo. Never start a second swap.
        if (autoMaceActive()) {
            if (equippedMaceForFall) restoreMace(mc);
            if (elySwappedToChest) {
                restoreElyHelperWeapon(mc, player);
                resetElyHelperState();
            }
            airborneStartMs = 0L;
            lastHeightTargetId = -1;
            return;
        }

        if (elyHelper.get()) {
            tickElyHelper(mc, player);
        } else if (elySwappedToChest) {
            resetElyHelperState();
        }

        if (shouldResetFuntimeForState(player.onGround(), player.isInWater(), player.onClimbable(), player.isFallFlying())) {
            airborneStartMs = 0L;
            peakHeightAboveTarget = 0.0;
            actualPeakAboveTarget = 0.0;
            lastHeightTargetId = -1;
            if (equippedMaceForFall) {
                if (player.isFallFlying() || groundGraceTicks <= 0) {
                    restoreMace(mc);
                } else {
                    groundGraceTicks--;
                }
            }
            return;
        }

        long nowMs = System.currentTimeMillis();
        if (airborneStartMs == 0L) {
            airborneStartMs = nowMs;
            peakHeightAboveTarget = 0.0;
            actualPeakAboveTarget = 0.0;
            lastHeightTargetId = -1;
        }

        groundGraceTicks = 4;
        LivingEntity target = findTargetForHeight(mc, player, nowMs);
        if (target == null) {
            peakHeightAboveTarget = 0.0;
            actualPeakAboveTarget = 0.0;
            lastHeightTargetId = -1;
            if (equippedMaceForFall) {
                restoreMace(mc);
            }
            return;
        }

        if (target.getId() != lastHeightTargetId) {
            lastHeightTargetId = target.getId();
            peakHeightAboveTarget = 0.0;
            actualPeakAboveTarget = 0.0;
        }

        double actualHeightAboveEnemy = heightAboveTarget(player.getY(), target.getY());
        actualPeakAboveTarget = Math.max(actualPeakAboveTarget, actualHeightAboveEnemy);

        if (!mode.is("Funtime")) {
            if (equippedMaceForFall) {
                restoreMace(mc);
            }
            return;
        }

        double targetY = target.getY();
        if (predictTarget.get()) {
            double fallSeconds = predictFallTimeSeconds(player.getY(), player.getDeltaMovement().y, targetY);
            targetY = predictVerticalEntityY(targetY, target.getDeltaMovement().y, target.onGround(), fallSeconds * 20.0);
        }
        double heightAboveEnemy = heightAboveTarget(player.getY(), targetY);
        double apexY = predictApexY(player.getY(), player.getDeltaMovement().y);
        double effectiveHeight = Math.max(peakHeightAboveTarget, Math.max(heightAboveEnemy, heightAboveTarget(apexY, targetY)));
        peakHeightAboveTarget = effectiveHeight;

        if (equippedMaceForFall) {
            // Fell past the opponent (e.g. into a void/cliff) -> immediately restore previous slot
            if (player.getY() < target.getY() - 1.5) {
                restoreMace(mc);
            }
            return;
        }

        if (shouldPauseFuntimeSwapForItemUse(player.isUsingItem(), player.getInventory().getSelectedItem().is(Items.MACE))) {
            return;
        }

        ElytraTargetModule et = ModuleManager.getInstance().getElytraTarget();
        if (et != null && (et.isTotemPopControlling() || et.isAutoHoldingSpear())) {
            return;
        }
        double elapsedAirSec = Math.max(0.0, (nowMs - airborneStartMs) / 1000.0);
        double totalLoopSec = computeTotalLoopSeconds(elapsedAirSec, player.getY(), player.getDeltaMovement().y, targetY);
        if (actualPeakAboveTarget >= MIN_MACE_HEIGHT
                && player.getY() >= targetY - 0.5
                && totalLoopSec >= FUNTIME_DELAY_SECONDS) {
            equipMace(mc);
        }
    }

    /**
     * Predicts a target's Y position after {@code ticks} of vertical player-like gravity.
     */
    public static double predictVerticalEntityY(double startY, double vy, boolean onGround, double ticks) {
        if (onGround || ticks <= 0.0) {
            return startY;
        }
        double y = startY;
        double velY = vy;
        int steps = (int) Math.ceil(ticks);
        for (int i = 0; i < steps && i < 240; i++) {
            velY = (velY - 0.08) * 0.98;
            y += velY;
        }
        return y;
    }

    /**
     * Pure vertical height difference above the opponent's Y coordinate (ignoring X and Z).
     */
    public static double heightAboveTarget(double playerY, double targetY) {
        return Math.max(0.0, playerY - targetY);
    }

    /**
     * Checks whether the player is positioned inside the Ely Helper strike zone:
     * strictly above target Y up to 3.0 blocks vertically, and within 1.5 blocks on X and Z.
     */
    public static boolean isInElyHelperZone(
            double px, double py, double pz,
            double tx, double ty, double tz
    ) {
        double dy = py - ty;
        return dy > 0.0
                && dy <= ELY_HELPER_MAX_HEIGHT
                && Math.abs(px - tx) <= ELY_HELPER_MAX_XZ
                && Math.abs(pz - tz) <= ELY_HELPER_MAX_XZ;
    }

    /**
     * Returns true when Chestplate should be swapped back to Elytra after launching upward from the strike.
     */
    public static boolean shouldReEquipElytra(
            boolean swappedToChest,
            boolean struck,
            double vy,
            double currentY,
            double strikeY,
            boolean onGround,
            int ticksSinceSwap
    ) {
        if (!swappedToChest || onGround) {
            return false;
        }
        if (struck && ticksSinceSwap >= 2 && (vy > 0.20 || currentY >= strikeY + 0.85)) {
            return true;
        }
        return ticksSinceSwap >= 12 && vy > 0.25;
    }

    private void tickElyHelper(Minecraft mc, LocalPlayer player) {
        if (mc.gameMode == null || player.isUsingItem() || (mc.gui != null && mc.gui.screen() != null)) {
            return;
        }
        ElytraTargetModule et = ModuleManager.getInstance().getElytraTarget();
        if (et != null && (et.isRecastEngaged() || et.isTotemPopControlling() || et.isActiveCombat())) {
            return;
        }

        if (!elySwappedToChest) {
            if (!ElytraArmorUtil.isWearingElytra(player) || player.fallDistance <= 1.5) {
                return;
            }
            LivingEntity target = findElyHelperTarget(mc, player);
            if (target == null) {
                return;
            }
            int swappedSlot = ElytraArmorUtil.equipChestplate(mc, player);
            if (swappedSlot < 0) {
                return;
            }
            if (player.isFallFlying()) {
                player.stopFallFlying();
            }
            elySwappedToChest = true;
            elyStruck = false;
            elySavedSlot = swappedSlot;
            elySavedHotbar = -1;
            elySavedInv = -1;
            elySwapTick = player.tickCount;
            elyStrikeY = player.getY();
            elyGroundTicks = 0;

            equipElyHelperMace(mc, player);
            return;
        }

        if (ElytraArmorUtil.isWearingElytra(player)) {
            restoreElyHelperWeapon(mc, player);
            resetElyHelperState();
            return;
        }

        int ticksSinceSwap = player.tickCount - elySwapTick;
        if (!elyStruck && ticksSinceSwap >= 1 && !player.isFallFlying() && player.fallDistance > 1.5) {
            LivingEntity strikeTarget = findElyHelperStrikeTarget(mc, player);
            if (strikeTarget != null) {
                equipElyHelperMace(mc, player);
                mc.gameMode.attack(player, strikeTarget);
                ItemStack held = player.getInventory().getSelectedItem();
                player.swing(InteractionHand.MAIN_HAND, held.getAttackAnimation(), false);
                elyStruck = true;
            }
        }
        if (!elyStruck && ticksSinceSwap >= 6) {
            restoreElyHelperWeapon(mc, player);
            resetElyHelperState();
            return;
        }

        if (player.onGround()) {
            elyGroundTicks++;
            if (elyGroundTicks >= 25) {
                restoreElyHelperWeapon(mc, player);
                resetElyHelperState();
                return;
            }
        } else {
            elyGroundTicks = 0;
        }

        if (shouldReEquipElytra(
                true, elyStruck, player.getDeltaMovement().y,
                player.getY(), elyStrikeY, player.onGround(), ticksSinceSwap
        )) {
            ElytraArmorUtil.equipElytra(mc, player, elySavedSlot);
            restoreElyHelperWeapon(mc, player);
            resetElyHelperState();
        }
    }

    private LivingEntity findElyHelperStrikeTarget(Minecraft mc, LocalPlayer player) {
        if (mc.level == null) {
            return null;
        }
        LivingEntity best = null;
        double bestDist = Double.MAX_VALUE;
        EntityCache cache = EntityCache.getInstance();
        Iterable<? extends Entity> livingEntities = cache.isValidFor(mc.level)
                ? cache.getLiving()
                : mc.level.entitiesForRendering();
        for (Entity e : livingEntities) {
            if (!(e instanceof LivingEntity living) || living.isFallFlying() || !isValidEnemy(player, living)) {
                continue;
            }
            double boxDist = TriggerBotModule.distanceToBox(player.getEyePosition(), living.getBoundingBox());
            if (boxDist <= 3.05 && boxDist < bestDist) {
                bestDist = boxDist;
                best = living;
            }
        }
        return best;
    }

    private LivingEntity findElyHelperTarget(Minecraft mc, LocalPlayer player) {
        if (mc.level == null) {
            return null;
        }
        double px = player.getX();
        double py = player.getY();
        double pz = player.getZ();
        double vy = player.getDeltaMovement().y;
        double leadY = vy < -0.25 ? py + Math.max(-0.75, vy) : py;

        LivingEntity best = null;
        double bestDistSq = Double.MAX_VALUE;
        EntityCache cache = EntityCache.getInstance();
        Iterable<? extends Entity> livingEntities = cache.isValidFor(mc.level)
                ? cache.getLiving()
                : mc.level.entitiesForRendering();
        for (Entity e : livingEntities) {
            if (!(e instanceof LivingEntity living) || living.isFallFlying() || !isValidEnemy(player, living)) {
                continue;
            }
            double tx = living.getX();
            double ty = living.getY();
            double tz = living.getZ();
            boolean inNow = isInElyHelperZone(px, py, pz, tx, ty, tz);
            boolean inLead = !inNow && isInElyHelperZone(px, leadY, pz, tx, ty, tz);
            if (!inNow && !inLead) {
                continue;
            }
            double dSq = player.distanceToSqr(living);
            if (dSq < bestDistSq) {
                bestDistSq = dSq;
                best = living;
            }
        }
        return best;
    }

    private void equipElyHelperMace(Minecraft mc, LocalPlayer player) {
        Inventory inv = player.getInventory();
        int best = findBestMaceSlot(inv);
        if (best < 0) {
            return;
        }
        int cur = inv.getSelectedSlot();
        if (best == cur && inv.getSelectedItem().is(Items.MACE)) {
            return;
        }
        if (best < 9) {
            elySavedHotbar = cur;
            elySavedInv = -1;
            inv.setSelectedSlot(best);
            return;
        }
        if (mc.gameMode != null && player.containerMenu == player.inventoryMenu) {
            performImmediateSwap(mc, player, best, cur);
            elySavedHotbar = cur;
            elySavedInv = best;
        }
    }

    private void restoreElyHelperWeapon(Minecraft mc, LocalPlayer player) {
        if (!swapBack.get() || mc == null || player == null) {
            return;
        }
        if (elySavedInv >= 0 && elySavedHotbar >= 0 && mc.gameMode != null
                && player.containerMenu == player.inventoryMenu
                && player.getInventory().getItem(elySavedHotbar).is(Items.MACE)) {
            performImmediateSwap(mc, player, elySavedInv, elySavedHotbar);
        } else if (elySavedHotbar >= 0 && elySavedHotbar < 9
                && player.getInventory().getSelectedItem().is(Items.MACE)) {
            player.getInventory().setSelectedSlot(elySavedHotbar);
        }
    }

    public static boolean shouldResetFuntimeForState(
            boolean onGround, boolean inWater, boolean onClimbable, boolean fallFlying
    ) {
        return onGround || inWater || onClimbable || fallFlying;
    }

    public static boolean hasRequiredMaceHeight(
            boolean onGround, boolean inWater, boolean onClimbable, boolean fallFlying,
            double fallDistance, double heightAboveTarget
    ) {
        if (fallFlying) {
            return false;
        }
        return hasRequiredMaceHeight(onGround, inWater, onClimbable, fallDistance, heightAboveTarget);
    }

    public static boolean hasRequiredMaceHeight(
            boolean onGround, boolean inWater, boolean onClimbable, double fallDistance, double heightAboveTarget
    ) {
        if (onGround || inWater || onClimbable) {
            return false;
        }
        return heightAboveTarget >= MIN_MACE_HEIGHT;
    }

    private boolean canSmashForMode(LocalPlayer player, LivingEntity target) {
        // Other depends on the actual fall, even if the target was just acquired.
        if (isOtherMode()) {
            return MaceItem.canSmashAttack(player);
        }
        if (target == null || player.onGround() || player.isInWater() || player.onClimbable() || player.isFallFlying()) {
            return false;
        }
        double actualHeight = heightAboveTarget(player.getY(), target.getY());
        double effectiveHeight = target.getId() == lastHeightTargetId
                ? Math.max(actualHeight, actualPeakAboveTarget)
                : actualHeight;
        if (player.fallDistance <= 1.5 && player.getDeltaMovement().y >= -0.08) {
            return false;
        }
        return hasRequiredMaceHeight(false, false, false, false, player.fallDistance, effectiveHeight);
    }

    private static boolean isValidEnemy(LocalPlayer self, LivingEntity living) {
        return living != null
                && living != self
                && living.isAlive()
                && !living.isRemoved()
                && living.level() == self.level()
                && !living.isSpectator()
                && living.isAttackable()
                && !FriendManager.getInstance().isFriend(living);
    }

    private static boolean isValidFuntimeTarget(LocalPlayer self, LivingEntity living) {
        return isValidEnemy(self, living)
                && self.distanceToSqr(living) <= MAX_TARGET_RANGE * MAX_TARGET_RANGE;
    }

    public static <T> T selectFuntimeTarget(T targetEspTarget, T lastAttackedTarget, T crosshairTarget) {
        return selectFuntimeTarget(targetEspTarget, null, lastAttackedTarget, crosshairTarget);
    }

    public static <T> T selectFuntimeTarget(
            T targetEspTarget, T killAuraTarget, T lastAttackedTarget, T crosshairTarget
    ) {
        if (targetEspTarget != null) {
            return targetEspTarget;
        }
        if (killAuraTarget != null) {
            return killAuraTarget;
        }
        if (lastAttackedTarget != null) {
            return lastAttackedTarget;
        }
        return crosshairTarget;
    }

    public static boolean shouldPauseFuntimeSwapForItemUse(boolean isUsingItem, boolean holdingMace) {
        return isUsingItem && !holdingMace;
    }

    public void recordAttackTarget(Player attacker, Entity target) {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.player != null && attacker == mc.player
                && target instanceof LivingEntity living && isValidEnemy(mc.player, living)) {
            this.lastAttackedTarget = living;
            this.lastAttackedMs = System.currentTimeMillis();
        }
    }

    private LivingEntity findTargetForHeight(Minecraft mc, LocalPlayer player, long nowMs) {
        LivingEntity espTarget = null;
        ModuleManager mm = ModuleManager.getInstance();
        TargetEspModule targetEsp = mm != null ? mm.getTargetEsp() : null;
        if (targetEsp != null) {
            LivingEntity t = targetEsp.getActiveTarget();
            if (isValidFuntimeTarget(player, t)) {
                espTarget = t;
            }
        }

        LivingEntity recentTarget = null;
        if (lastAttackedTarget != null) {
            if ((nowMs - lastAttackedMs) <= LAST_ATTACK_TIMEOUT_MS
                    && isValidFuntimeTarget(player, lastAttackedTarget)) {
                recentTarget = lastAttackedTarget;
            } else {
                lastAttackedTarget = null;
                lastAttackedMs = 0L;
            }
        }

        LivingEntity kaTarget = null;
        KillAuraModule ka = mm != null ? mm.getKillAura() : null;
        if (ka != null && ka.isEnabled()) {
            LivingEntity active = ka.getActiveTarget();
            if (isValidFuntimeTarget(player, active)) {
                kaTarget = active;
            }
        }

        LivingEntity crosshairTarget = null;
        if (mc.crosshairPickEntity instanceof LivingEntity picked && isValidFuntimeTarget(player, picked)) {
            crosshairTarget = picked;
        }

        return selectFuntimeTarget(espTarget, kaTarget, recentTarget, crosshairTarget);
    }

    public static boolean shouldSwapBeforeAttack(
            boolean enabled, boolean isOtherMode, boolean holdingMace,
            boolean holdingAxe, boolean targetBlocking, boolean smashReady
    ) {
        if (!enabled || !isOtherMode || holdingMace || !smashReady) {
            return false;
        }
        return !(holdingAxe && targetBlocking);
    }

    private static boolean autoMaceActive() {
        AutoMaceModule am = ModuleManager.getInstance().getAutoMace();
        return am != null && am.isActive();
    }

    public void onPreAttack(Player attacker, Entity target) {
        recordAttackTarget(attacker, target);
        if (!isEnabled() || inStunSlam || !mode.is("Other") || autoMaceActive()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || attacker != mc.player || mc.gameMode == null || !(target instanceof LivingEntity living)) {
            return;
        }
        if (!living.isAlive() || FriendManager.getInstance().isFriend(living)) {
            return;
        }
        LocalPlayer player = mc.player;
        Inventory inv = player.getInventory();
        ItemStack held = inv.getSelectedItem();
        if (held.is(Items.MACE)) {
            if (otherRestorePending) {
                otherSwapTick = player.tickCount;
            }
            return;
        }
        boolean holdingAxe = held.is(ItemTags.AXES);
        boolean targetBlocking = isTargetBlocking(living);
        if (!shouldSwapBeforeAttack(true, true, false, holdingAxe, targetBlocking, canSmashForMode(player, living))) {
            return;
        }
        equipMaceForOtherTick(mc, player);
    }

    public void onPostAttack(Player attacker, Entity target) {
        if (!isEnabled() || inStunSlam || !mode.is("Other") || autoMaceActive()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || attacker != mc.player || mc.gameMode == null || !(target instanceof LivingEntity living)) {
            return;
        }
        if (!living.isAlive() || FriendManager.getInstance().isFriend(living)) {
            return;
        }

        LocalPlayer player = mc.player;
        Inventory inv = player.getInventory();
        ItemStack held = inv.getSelectedItem();
        if (held.is(Items.MACE) || !held.is(ItemTags.AXES) || !isTargetBlocking(living)) {
            return;
        }
        if (!canSmashForMode(player, living)) {
            return;
        }

        if (!equipMaceForOtherTick(mc, player)) {
            return;
        }

        inStunSlam = true;
        try {
            mc.gameMode.attack(player, living);
            ItemStack maceStack = inv.getSelectedItem();
            player.swing(InteractionHand.MAIN_HAND, maceStack.getAttackAnimation(), false);
        } finally {
            inStunSlam = false;
        }
    }

    private static boolean isTargetBlocking(LivingEntity living) {
        return living.isBlocking() || (living.isUsingItem() && living.getUseItem().is(Items.SHIELD));
    }

    private boolean equipMaceForOtherTick(Minecraft mc, LocalPlayer player) {
        Inventory inv = player.getInventory();
        int best = findBestMaceSlot(inv);
        if (best < 0) {
            return false;
        }
        int cur = inv.getSelectedSlot();
        if (best == cur && inv.getSelectedItem().is(Items.MACE)) {
            if (otherRestorePending) {
                otherSwapTick = player.tickCount;
            }
            return true;
        }
        if (best < 9) {
            if (!otherRestorePending) {
                otherSavedHotbar = cur;
                otherSavedInv = -1;
            }
            inv.setSelectedSlot(best);
            otherRestorePending = true;
            otherSwapTick = player.tickCount;
            return true;
        }
        if (mc.gameMode != null && player.containerMenu == player.inventoryMenu) {
            if (!otherRestorePending) {
                otherSavedHotbar = cur;
                otherSavedInv = best;
            }
            performImmediateSwap(mc, player, best, cur);
            otherRestorePending = true;
            otherSwapTick = player.tickCount;
            return true;
        }
        return false;
    }

    private void restoreOtherMace(Minecraft mc) {
        if (!swapBack.get() || mc == null || mc.player == null) {
            otherRestorePending = false;
            otherSavedHotbar = -1;
            otherSavedInv = -1;
            return;
        }
        LocalPlayer player = mc.player;
        if (otherSavedInv >= 0 && otherSavedHotbar >= 0 && mc.gameMode != null) {
            if (player.containerMenu != player.inventoryMenu) {
                return;
            }
            if (player.getInventory().getItem(otherSavedHotbar).is(Items.MACE)) {
                performImmediateSwap(mc, player, otherSavedInv, otherSavedHotbar);
            }
        } else if (otherSavedHotbar >= 0 && otherSavedHotbar < 9
                && player.getInventory().getSelectedItem().is(Items.MACE)) {
            player.getInventory().setSelectedSlot(otherSavedHotbar);
        }
        otherRestorePending = false;
        otherSavedHotbar = -1;
        otherSavedInv = -1;
    }

    private void equipMace(Minecraft mc) {
        LocalPlayer player = mc.player;
        if (player == null) {
            return;
        }
        Inventory inv = player.getInventory();
        int best = findBestMaceSlot(inv);
        if (best < 0) {
            return;
        }
        int cur = inv.getSelectedSlot();
        if (best == cur && inv.getSelectedItem().is(Items.MACE)) {
            equippedMaceForFall = true;
            return;
        }
        if (best < 9) {
            savedHotbarSlot = cur;
            savedInvSlot = -1;
            inv.setSelectedSlot(best);
            equippedMaceForFall = true;
            return;
        }
        if (mc.gameMode != null && player.containerMenu == player.inventoryMenu) {
            performImmediateSwap(mc, player, best, cur);
            savedHotbarSlot = cur;
            savedInvSlot = best;
            equippedMaceForFall = true;
        }
    }

    /**
     * Selects the strongest Mace by Density/Breach enchantments, preferring the hotbar on ties.
     */
    private static int findBestMaceSlot(Inventory inv) {
        if (inv == null) {
            return -1;
        }
        int bestSlot = -1;
        int bestScore = Integer.MIN_VALUE;
        for (int slot = 0; slot < 36; slot++) {
            ItemStack stack = inv.getItem(slot);
            if (!stack.is(Items.MACE)) {
                continue;
            }
            int score = (slot < 9 ? 40 : 0);
            ItemEnchantments enchants = stack.getOrDefault(DataComponents.ENCHANTMENTS, ItemEnchantments.EMPTY);
            for (Object2IntMap.Entry<Holder<Enchantment>> entry : enchants.entrySet()) {
                if (entry.getKey().is(Enchantments.DENSITY)) {
                    score += entry.getIntValue() * 100;
                } else if (entry.getKey().is(Enchantments.BREACH)) {
                    score += entry.getIntValue() * 60;
                }
            }
            if (score > bestScore) {
                bestScore = score;
                bestSlot = slot;
            }
        }
        return bestSlot;
    }

    private void restoreMace(Minecraft mc) {
        if (!swapBack.get() || mc == null || mc.player == null) {
            equippedMaceForFall = false;
            savedHotbarSlot = -1;
            savedInvSlot = -1;
            return;
        }
        LocalPlayer player = mc.player;
        if (savedInvSlot >= 0 && savedHotbarSlot >= 0 && mc.gameMode != null) {
            if (player.containerMenu != player.inventoryMenu) {
                return;
            }
            if (player.getInventory().getItem(savedHotbarSlot).is(Items.MACE)) {
                performImmediateSwap(mc, player, savedInvSlot, savedHotbarSlot);
            }
        } else if (savedHotbarSlot >= 0 && savedHotbarSlot < 9 && player.getInventory().getSelectedItem().is(Items.MACE)) {
            player.getInventory().setSelectedSlot(savedHotbarSlot);
        }
        equippedMaceForFall = false;
        savedHotbarSlot = -1;
        savedInvSlot = -1;
    }

    private static void performImmediateSwap(Minecraft mc, LocalPlayer player, int invSlot, int hotbarSlot) {
        GuiMoveModule guiMove = ModuleManager.getInstance().getGuiMove();
        if (guiMove != null) {
            guiMove.executeImmediateClick(
                    mc, player.inventoryMenu.containerId, invSlot, hotbarSlot, ContainerInput.SWAP
            );
        } else {
            mc.gameMode.handleContainerInput(
                    player.inventoryMenu.containerId, invSlot, hotbarSlot, ContainerInput.SWAP, player
            );
        }
    }

    /**
     * Simulates Minecraft vertical gravity to estimate time until reaching targetY (in seconds).
     */
    public static double predictFallTimeSeconds(double startY, double vy, double targetY) {
        if (startY <= targetY && vy <= 0.0) {
            return 0.0;
        }
        double y = startY;
        double velY = vy;
        int ticks = 0;
        while ((velY > 0.0 || y > targetY) && ticks < 240) {
            velY = (velY - 0.08) * 0.98;
            y += velY;
            ticks++;
        }
        return ticks / 20.0;
    }

    /**
     * Predicts the apex (highest Y) of the current jump / wind-charge launch arc.
     */
    public static double predictApexY(double startY, double vy) {
        double y = startY;
        double velY = vy;
        int ticks = 0;
        while (velY > 0.0 && ticks < 160) {
            velY = (velY - 0.08) * 0.98;
            if (velY > 0.0) {
                y += velY;
            }
            ticks++;
        }
        return y;
    }

    /**
     * Full airtime duration of the mace loop from takeoff through apex and impact at targetY.
     */
    public static double computeTotalLoopSeconds(double elapsedAirSec, double currentY, double vy, double targetY) {
        return Math.max(0.0, elapsedAirSec) + predictFallTimeSeconds(currentY, vy, targetY);
    }

    private static int findHotbarItem(Inventory inv, net.minecraft.world.item.Item item) {
        for (int s = 0; s < 9; s++) {
            if (inv.getItem(s).is(item)) {
                return s;
            }
        }
        return -1;
    }
}
