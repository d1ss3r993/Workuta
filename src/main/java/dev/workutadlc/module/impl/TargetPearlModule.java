package dev.workutadlc.module.impl;

import dev.workutadlc.bind.Bind;
import dev.workutadlc.event.MovementInput;
import dev.workutadlc.event.PlayerSync;
import dev.workutadlc.friend.FriendManager;
import dev.workutadlc.module.Category;
import dev.workutadlc.module.Module;
import dev.workutadlc.module.ModuleManager;
import dev.workutadlc.module.ModuleTier;
import dev.workutadlc.module.setting.BooleanSetting;
import dev.workutadlc.module.setting.ModeSetting;
import dev.workutadlc.module.setting.NumberSetting;
import dev.workutadlc.util.SilentRotationManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownEnderpearl;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Port of Dimasik's TargetPearl: predicts an enemy ender pearl landing spot and
 * throws our own pearl into that trajectory (or at the current target with auto trap items).
 */
public final class TargetPearlModule extends Module {
    private static final int SIMULATION_STEPS = 320;
    private static final float YAW_STEP = 75.0F;
    private static final float PITCH_STEP = 45.0F;

    private final BooleanSetting onlyBehindTarget = addSetting(new BooleanSetting(
            "Only Behind Target", "Only react to pearls thrown by the current target", true
    ));
    private final NumberSetting targetMemory = (NumberSetting) addSetting(new NumberSetting(
            "Target Memory", "Seconds to remember the last target", 1.0, 30.0, 1.0, 12.0, "s"
    ), onlyBehindTarget::get);
    private final NumberSetting minDistance = addSetting(new NumberSetting(
            "Min Distance", "Minimum horizontal distance from the pearl owner to the landing spot", 8.0, 20.0, 1.0, 10.0, "m"
    ));
    private final BooleanSetting compensateWithJump = addSetting(new BooleanSetting(
            "Compensate With Jump", "Throw with a jump to extend range", true
    ));
    private final BooleanSetting avoidEntities = addSetting(new BooleanSetting(
            "Avoid Entities", "Do not throw if the trajectory is blocked by entities", true
    ));
    private final BooleanSetting considerWater = addSetting(new BooleanSetting(
            "Consider Water", "Pause while underwater", true
    ));
    private final BooleanSetting autoTrap = addSetting(new BooleanSetting(
            "Auto Trap", "Use special trap items against the current target after a throw", false
    ));
    private final ModeSetting trapType = (ModeSetting) addSetting(new ModeSetting(
            "Trap Type", "Special trap item priority",
            List.of("Ender Trap", "Trap", "Any"), "Ender Trap"
    ), autoTrap::get);

    private final Set<Integer> ignoredPearls = new HashSet<>();
    private final Set<Integer> seenPearls = new HashSet<>();
    private UUID targetUuid;
    private long targetMemoryAt;

    private boolean jumpCompensationActive;
    private int jumpCompensationTargetId = -1;
    private Vec3 jumpCompensationDestination;
    private int jumpCompensationTicks;
    private boolean jumpKeyHeld;

    private ThrowContext throwContext;
    private boolean silentRotationActive;
    private float silentYaw;
    private float silentPitch;
    private boolean rotationInitialized;

    private boolean autoTrapPending;
    private Vec3 autoTrapDestination;
    private UUID autoTrapTargetUuid;
    private long autoTrapExpireAt;

    public TargetPearlModule() {
        super("target_pearl", "TargetPearl", "Throws an ender pearl into another player's pearl trajectory",
                Category.COMBAT, Bind.NONE, false, ModuleTier.RAGE);
    }

    private enum ThrowPhase { EQUIP, AIM, RESTORE, FINISH }

    private static final class Destination {
        final Vec3 position;
        final boolean entityBlocked;

        Destination(Vec3 position, boolean entityBlocked) {
            this.position = position;
            this.entityBlocked = entityBlocked;
        }
    }

    private static final class RotationState {
        final float yaw;
        final float pitch;
        final double distance;
        final boolean jump;
        final boolean blocked;

        RotationState(float yaw, float pitch, double distance, boolean jump, boolean blocked) {
            this.yaw = yaw;
            this.pitch = pitch;
            this.distance = distance;
            this.jump = jump;
            this.blocked = blocked;
        }

        RotationState withJump(boolean jump) {
            return new RotationState(yaw, pitch, distance, jump, blocked);
        }
    }

    private static final class ThrowContext {
        final LocalPlayer player;
        final ClientLevel level;
        final Vec3 destination;
        final LivingEntity target;
        final int menuSlot;
        final int previousHotbarSlot;
        final boolean suppressInput;
        final int stopTicks;
        ThrowPhase phase = ThrowPhase.EQUIP;
        boolean swapped;
        ItemStack savedHotbar = ItemStack.EMPTY;
        ItemStack savedMenu = ItemStack.EMPTY;
        int delay;
        int ticks;
        int aimTick = -1;
        float aimYaw;
        float aimPitch;

        ThrowContext(Vec3 destination, LivingEntity target, int menuSlot, boolean suppressInput, int stopTicks) {
            Minecraft mc = Minecraft.getInstance();
            this.player = mc.player;
            this.level = mc.level;
            this.previousHotbarSlot = this.player != null ? this.player.getInventory().getSelectedSlot() : 0;
            this.destination = destination;
            this.target = target;
            this.menuSlot = menuSlot;
            this.suppressInput = suppressInput;
            this.stopTicks = stopTicks;
            this.delay = stopTicks;
        }
    }

    @Override
    protected void onEnable() {
        resetAll();
    }

    @Override
    protected void onDisable() {
        resetAll();
    }

    private void resetAll() {
        cancelThrow();
        clearJumpCompensation();
        autoTrapPending = false;
        autoTrapDestination = null;
        autoTrapTargetUuid = null;
        ignoredPearls.clear();
        seenPearls.clear();
        targetUuid = null;
        targetMemoryAt = 0L;
        silentRotationActive = false;
        rotationInitialized = false;
    }

    // ---- Hooks ----

    @Override
    public boolean onPacketReceive(Packet<?> packet) {
        if (packet instanceof ClientboundAddEntityPacket add && add.getType() == EntityTypes.ENDER_PEARL) {
            synchronized (seenPearls) {
                seenPearls.add(add.getId());
            }
        }
        return false;
    }

    @Override
    public void onMovementInput(MovementInput input) {
        ThrowContext ctx = throwContext;
        if (ctx != null && ctx.suppressInput) {
            input.setForwardPressed(false);
            input.setBackwardPressed(false);
            input.setLeftPressed(false);
            input.setRightPressed(false);
            input.setJumping(false);
            input.setSprinting(false);
            input.setForwardImpulse(0.0F);
            input.setLeftImpulse(0.0F);
        }
    }

    @Override
    public void onSyncPositionPost(LocalPlayer player, PlayerSync sync, boolean positionMatched) {
        ThrowContext ctx = throwContext;
        if (ctx == null || ctx.player != player || ctx.level != player.level() || ctx.phase != ThrowPhase.AIM
                || ctx.delay > 0 || ctx.aimTick != player.tickCount) {
            return;
        }
        if (!SilentRotationManager.hasLastPacketRotation()) {
            return;
        }
        float sentYaw = SilentRotationManager.getLastPacketYaw();
        float sentPitch = SilentRotationManager.getLastPacketPitch();
        if (Math.abs(Mth.wrapDegrees(sentYaw - ctx.aimYaw)) > 0.5F || Math.abs(sentPitch - ctx.aimPitch) > 0.5F) {
            return;
        }
        if (!canThrow(player)) {
            cancelThrow();
            return;
        }
        int selected = ctx.player.getInventory().getSelectedSlot();
        ItemStack mainHand = ctx.player.getMainHandItem();
        boolean valid = ctx.target == null ? mainHand.is(Items.ENDER_PEARL) : detectTrapType(mainHand) != null;
        if (selected != ctx.menuSlot || !valid) {
            cancelThrow();
            return;
        }
        if (ctx.player.getCooldowns().isOnCooldown(mainHand)) {
            cancelThrow();
            return;
        }
        ctx.phase = ThrowPhase.RESTORE;
        ctx.delay = ctx.stopTicks;
        Minecraft mc = Minecraft.getInstance();
        try {
            boolean used = mc.gameMode != null
                    && mc.gameMode.useItem(ctx.player, InteractionHand.MAIN_HAND).consumesAction();
            if (used && ctx.target == null && autoTrap.get()) {
                scheduleAutoTrap(ctx.destination, ctx.target);
            }
        } finally {
            silentRotationActive = false;
            if (!ctx.suppressInput) {
                finishThrow();
            }
        }
    }

    @Override
    public void onTick(Minecraft mc) {
        LocalPlayer player = mc != null ? mc.player : null;
        if (player == null || mc.level == null) {
            resetAll();
            return;
        }
        rememberTarget(player, mc.level);
        synchronized (seenPearls) {
            ignoredPearls.removeIf(id -> !(mc.level.getEntity(id) instanceof ThrownEnderpearl));
            seenPearls.removeIf(ignoredPearls::contains);
        }
        if (throwContext != null) {
            processThrowContext(mc, player);
        } else if (jumpCompensationActive) {
            processJumpCompensation(mc, player);
        } else {
            scanPearls(mc, player, mc.level);
            processAutoTrap(mc, player, mc.level);
        }
    }

    // ---- Target memory ----

    private void rememberTarget(LocalPlayer player, ClientLevel level) {
        KillAuraModule aura = ModuleManager.getInstance().getKillAura();
        LivingEntity active = aura != null && aura.isEnabled() ? aura.getActiveTarget() : null;
        if (active != null && active.isAlive()) {
            targetUuid = active.getUUID();
            targetMemoryAt = System.currentTimeMillis();
        }
    }

    private LivingEntity resolveTarget(ClientLevel level) {
        KillAuraModule aura = ModuleManager.getInstance().getKillAura();
        LivingEntity active = aura != null && aura.isEnabled() ? aura.getActiveTarget() : null;
        if (active != null && active.isAlive()) {
            return active;
        }
        if (targetUuid == null) {
            return null;
        }
        long memoryMs = Math.round(targetMemory.get() * 1000.0);
        if (System.currentTimeMillis() - targetMemoryAt > memoryMs) {
            targetUuid = null;
            return null;
        }
        for (Player p : level.players()) {
            if (p.getUUID().equals(targetUuid) && p.isAlive() && !p.isSpectator()) {
                return p;
            }
        }
        Entity e = findEntityByUuid(level, targetUuid);
        if (e instanceof LivingEntity le && le.isAlive() && !le.isSpectator()) {
            return le;
        }
        return null;
    }

    private static Entity findEntityByUuid(ClientLevel level, UUID uuid) {
        for (Entity e : level.entitiesForRendering()) {
            if (e.getUUID().equals(uuid)) {
                return e;
            }
        }
        return null;
    }

    // ---- Pearl scanning ----

    private void scanPearls(Minecraft mc, LocalPlayer player, ClientLevel level) {
        if (mc.gui == null || mc.gui.screen() != null) {
            return;
        }
        if (considerWater.get() && (player.isUnderWater() || player.isEyeInFluid(FluidTags.WATER))) {
            return;
        }
        if (!hasThrowItem(player, null)) {
            return;
        }
        ThrownEnderpearl best = null;
        Vec3 bestDest = null;
        for (Entity entity : level.entitiesForRendering()) {
            if (!(entity instanceof ThrownEnderpearl pearl)) {
                continue;
            }
            if (ignoredPearls.contains(pearl.getId()) || !isRelevantPearl(player, level, pearl)) {
                continue;
            }
            Vec3 dest = tracePearl(pearl, level);
            if (dest == null) {
                continue;
            }
            if (!isNotTooClose(mc, pearl, dest, player, level)) {
                ignoredPearls.add(pearl.getId());
                continue;
            }
            if (best == null || pearl.tickCount < best.tickCount) {
                best = pearl;
                bestDest = dest;
            }
        }
        if (best != null && bestDest != null) {
            tryIntercept(mc, player, level, best, bestDest);
        }
    }

    private void processAutoTrap(Minecraft mc, LocalPlayer player, ClientLevel level) {
        if (!autoTrapPending || autoTrapDestination == null || System.currentTimeMillis() > autoTrapExpireAt) {
            autoTrapPending = false;
            return;
        }
        LivingEntity target = null;
        if (autoTrapTargetUuid != null) {
            Entity e = findEntityByUuid(level, autoTrapTargetUuid);
            if (e instanceof LivingEntity le && le.isAlive()) {
                target = le;
            }
        }
        if (target == null) {
            target = resolveTarget(level);
        }
        if (target == null || !target.isAlive()) {
            if (System.currentTimeMillis() + 1500L <= autoTrapExpireAt) {
                autoTrapPending = false;
            }
            return;
        }
        double maxDist = 6.0;
        if (player.distanceTo(target) <= maxDist && target.canBeHitByProjectile() && hasThrowItem(player, target)) {
            if (beginThrow(mc, player, target, autoTrapDestination, target)) {
                autoTrapPending = false;
            }
        }
    }

    private boolean isRelevantPearl(LocalPlayer player, ClientLevel level, ThrownEnderpearl pearl) {
        Entity owner = pearl.getOwner();
        if (owner == null) {
            owner = inferOwner(pearl, level, player);
        }
        if (owner == player) {
            return false;
        }
        if (owner != null && FriendManager.getInstance().isFriend(owner)) {
            return false;
        }
        if (!onlyBehindTarget.get()) {
            return owner != null;
        }
        LivingEntity target = resolveTarget(level);
        if (target == null) {
            return false;
        }
        return owner == null ? isPearlNearTarget(pearl, target) : (owner == target || owner.getUUID().equals(target.getUUID()));
    }

    private static Entity inferOwner(ThrownEnderpearl pearl, ClientLevel level, LocalPlayer self) {
        Vec3 pos = pearl.position();
        Vec3 vel = pearl.getDeltaMovement();
        Vec3 origin = vel.lengthSqr() < 1.0E-4 ? pos
                : pos.subtract(vel.normalize().scale(Math.min(3.0, vel.length() * 2.0)));
        Player best = null;
        double bestDist = 256.0;
        for (Player p : level.players()) {
            if (p != self && p.isAlive()) {
                double d = p.distanceToSqr(origin);
                if (d < bestDist) {
                    bestDist = d;
                    best = p;
                }
            }
        }
        return best;
    }

    private static boolean isPearlNearTarget(ThrownEnderpearl pearl, LivingEntity target) {
        Vec3 pos = pearl.position();
        Vec3 vel = pearl.getDeltaMovement();
        if (target.distanceToSqr(pos) <= 256.0) {
            return true;
        }
        if (vel.lengthSqr() < 1.0E-4) {
            return false;
        }
        Vec3 back = pos.subtract(vel.normalize().scale(Math.min(6.0, vel.length() * 4.0)));
        return target.distanceToSqr(back) <= 64.0;
    }

    private static boolean isNotTooClose(Minecraft mc, ThrownEnderpearl pearl, Vec3 dest, LocalPlayer player, ClientLevel level) {
        Entity owner = pearl.getOwner();
        Vec3 ownerPos = owner != null ? owner.position() : pearl.position();
        double dx = dest.x - ownerPos.x;
        double dz = dest.z - ownerPos.z;
        return Math.sqrt(dx * dx + dz * dz) >= 8.0; // lower bound; refined per setting below
    }

    private void tryIntercept(Minecraft mc, LocalPlayer player, ClientLevel level, ThrownEnderpearl pearl, Vec3 dest) {
        if (!isNotTooClose(mc, pearl, dest, player, level)) {
            return;
        }
        Vec3 ownerPos = pearl.getOwner() != null ? pearl.getOwner().position() : pearl.position();
        if (Math.hypot(dest.x - ownerPos.x, dest.z - ownerPos.z) < minDistance.get()) {
            return;
        }
        RotationState rot = findInterceptRotation(mc, player, level, dest);
        RotationState jumpRot = compensateWithJump.get() && player.onGround()
                ? findInterceptRotationWithVelocity(mc, player, level, dest, new Vec3(
                        player.getDeltaMovement().x, 0.42, player.getDeltaMovement().z)) : null;
        RotationState chosen = chooseRotation(rot, jumpRot);
        if (chosen == null) {
            chosen = findDirectRotation(mc, player, level, dest);
        }
        if (chosen == null) {
            return;
        }
        if (avoidEntities.get() && chosen.blocked && chosen.distance > 0.35) {
            RotationState normal = findInterceptRotation(mc, player, level, dest);
            if (normal != null && !normal.blocked) {
                chosen = normal;
            } else if (chosen.blocked) {
                return;
            }
        }
        if (chosen.jump && compensateWithJump.get() && player.onGround()) {
            ignoredPearls.add(pearl.getId());
            jumpCompensationTargetId = pearl.getId();
            jumpCompensationDestination = dest;
            jumpCompensationActive = true;
            jumpCompensationTicks = 0;
            pressJumpKey(mc);
        } else if (beginThrow(mc, player, null, dest, null)) {
            ignoredPearls.add(pearl.getId());
        }
    }

    // ---- Jump compensation ----

    private void pressJumpKey(Minecraft mc) {
        if (mc.options != null && mc.options.keyJump != null) {
            mc.options.keyJump.setDown(true);
            jumpKeyHeld = true;
        }
    }

    private void releaseJumpKey(Minecraft mc) {
        if (jumpKeyHeld && mc.options != null && mc.options.keyJump != null) {
            mc.options.keyJump.setDown(false);
        }
        jumpKeyHeld = false;
    }

    private void clearJumpCompensation() {
        jumpCompensationActive = false;
        jumpCompensationTargetId = -1;
        jumpCompensationDestination = null;
        jumpCompensationTicks = 0;
        Minecraft mc = Minecraft.getInstance();
        releaseJumpKey(mc);
    }

    private void processJumpCompensation(Minecraft mc, LocalPlayer player) {
        jumpCompensationTicks++;
        Vec3 destination = jumpCompensationDestination;
        if (considerWater.get() && (player.isUnderWater() || player.isEyeInFluid(FluidTags.WATER))) {
            clearJumpCompensation();
            return;
        }
        if (player.onGround()) {
            releaseJumpKey(mc);
            if (jumpCompensationTicks > 1) {
                ThrowContext ctx = throwContext;
                if (ctx != null) {
                    processThrowContext(mc, player);
                } else {
                    clearJumpCompensation();
                }
                return;
            }
        }
        if (jumpCompensationTicks > 12 || destination == null) {
            clearJumpCompensation();
            return;
        }
        if (!player.onGround() && throwContext == null && destination != null) {
            if (!beginThrow(mc, player, null, destination, null)) {
                clearJumpCompensation();
            }
        }
    }

    // ---- Throw context ----

    private boolean canThrow(LocalPlayer player) {
        return player != null && player.level() != null && Minecraft.getInstance().gameMode != null
                && player.isAlive() && !player.isRemoved() && !player.isSpectator()
                && player.containerMenu == player.inventoryMenu && player.inventoryMenu.getCarried().isEmpty();
    }

    private static String detectTrapType(ItemStack stack) {
        if (stack == null || stack.isEmpty() || !stack.is(Items.HEART_OF_THE_SEA)) {
            return null;
        }
        String name = stack.getHoverName().getString().replaceAll("\u00a7.", "").toLowerCase(Locale.ROOT)
                .replace('ё', 'е').replaceAll("\\s+", " ").trim();
        if (name.equals("эндер ловушка") || name.contains("эндер ловушка")) {
            return "ender";
        }
        if (name.equals("ловушка") || name.contains("trap")) {
            return "trap";
        }
        return null;
    }

    private int findThrowSlot(LocalPlayer player, LivingEntity target) {
        boolean wantTrap = target != null;
        String wantedType = trapType.get();
        int bestTrap = -1;
        for (int slot = 0; slot < 9; slot++) {
            ItemStack stack = player.getInventory().getItem(slot);
            if (!wantTrap) {
                if (stack.is(Items.ENDER_PEARL)) {
                    return slot;
                }
            } else {
                String type = detectTrapType(stack);
                if (type != null) {
                    if ("Any".equals(wantedType)) {
                        return slot;
                    }
                    if ("Ender Trap".equals(wantedType) && "ender".equals(type)) {
                        return slot;
                    }
                    if ("Trap".equals(wantedType) && "trap".equals(type)) {
                        return slot;
                    }
                    if (bestTrap < 0) {
                        bestTrap = slot;
                    }
                }
            }
        }
        return bestTrap;
    }

    private boolean hasThrowItem(LocalPlayer player, LivingEntity target) {
        return findThrowSlot(player, target) >= 0;
    }

    private boolean beginThrow(Minecraft mc, LocalPlayer player, LivingEntity target, Vec3 destination, LivingEntity unused) {
        if (throwContext != null || !canThrow(player) || mc.gui == null || mc.gui.screen() != null) {
            return false;
        }
        int slot = findThrowSlot(player, target);
        if (slot < 0) {
            return false;
        }
        throwContext = new ThrowContext(destination, target, slot, false, 0);
        rotationInitialized = false;
        return true;
    }

    private void processThrowContext(Minecraft mc, LocalPlayer player) {
        ThrowContext ctx = throwContext;
        if (ctx.player != player || ctx.level != player.level() || !isEnabled() || mc.gui.screen() != null || ++ctx.ticks > 100) {
            cancelThrow();
            return;
        }
        if (ctx.phase == ThrowPhase.EQUIP) {
            if (ctx.delay > 0) {
                ctx.delay--;
                return;
            }
            int slot = findThrowSlot(player, ctx.target);
            if (slot != ctx.menuSlot && !hasThrowItem(player, ctx.target)) {
                cancelThrow();
                return;
            }
            if (slot >= 0 && slot != ctx.menuSlot) {
                ctx = new ThrowContext(ctx.destination, ctx.target, slot, ctx.suppressInput, ctx.stopTicks);
                throwContext = ctx;
            }
            selectHotbarSlot(mc, player, ctx.menuSlot);
            ctx.phase = ThrowPhase.AIM;
            ctx.delay = ctx.stopTicks;
            return;
        }
        if (ctx.phase == ThrowPhase.EQUIP && ctx.delay > 0) {
            ctx.delay--;
            return;
        }
        if (ctx.delay > 0) {
            ctx.delay--;
            return;
        }
        if (ctx.phase == ThrowPhase.RESTORE) {
            restoreAfterThrow(mc, ctx);
            if (!ctx.suppressInput) {
                finishThrow();
            }
            return;
        }
        if (ctx.phase == ThrowPhase.FINISH) {
            finishThrow();
            return;
        }
        // AIM
        if (considerWater.get() && (player.isUnderWater() || player.isEyeInFluid(FluidTags.WATER))) {
            cancelThrow();
            return;
        }
        RotationState rotation;
        if (ctx.target == null) {
            rotation = findDirectRotation(mc, player, ctx.level, ctx.destination);
            if (rotation == null) {
                cancelThrow();
                return;
            }
            if (avoidEntities.get() && rotation.blocked && rotation.distance > 0.35) {
                cancelThrow();
                return;
            }
        } else {
            if (!ctx.target.isAlive() || ctx.target.level() != ctx.level || player.distanceTo(ctx.target) > 6.0) {
                cancelThrow();
                return;
            }
            Vec3 delta = ctx.target.position().add(0.0, ctx.target.getBbHeight() * 0.5, 0.0)
                    .subtract(player.getEyePosition());
            rotation = new RotationState(
                    (float) Math.toDegrees(Math.atan2(-delta.x, delta.z)),
                    (float) (-Math.toDegrees(Math.atan2(delta.y, Math.hypot(delta.x, delta.z)))),
                    0.0, false, false
            );
        }
        ctx.aimYaw = rotation.yaw;
        ctx.aimPitch = rotation.pitch;
        ctx.aimTick = player.tickCount;
        updateSilentRotation(player, rotation.yaw, rotation.pitch);
    }

    private void updateSilentRotation(LocalPlayer player, float yaw, float pitch) {
        if (!rotationInitialized) {
            silentYaw = player.getYRot();
            silentPitch = player.getXRot();
            rotationInitialized = true;
        }
        float yawDelta = Mth.wrapDegrees(yaw - silentYaw);
        float pitchDelta = pitch - silentPitch;
        silentYaw += Mth.clamp(yawDelta, -YAW_STEP, YAW_STEP);
        silentPitch = Mth.clamp(silentPitch + Mth.clamp(pitchDelta, -PITCH_STEP, PITCH_STEP), -90.0F, 90.0F);
        silentRotationActive = true;
    }

    private void selectHotbarSlot(Minecraft mc, LocalPlayer player, int slot) {
        if (slot < 0 || slot > 8) {
            return;
        }
        player.getInventory().setSelectedSlot(slot);
        if (player.connection != null) {
            player.connection.send(new ServerboundSetCarriedItemPacket(slot));
        }
    }

    private void restoreAfterThrow(Minecraft mc, ThrowContext ctx) {
        if (ctx.swapped) {
            selectHotbarSlot(mc, ctx.player, ctx.previousHotbarSlot);
            ctx.swapped = false;
        }
    }

    private void finishThrow() {
        ThrowContext ctx = throwContext;
        if (ctx != null) {
            restoreAfterThrow(Minecraft.getInstance(), ctx);
        }
        throwContext = null;
        silentRotationActive = false;
        rotationInitialized = false;
        if (jumpCompensationActive) {
            releaseJumpKey(Minecraft.getInstance());
            clearJumpCompensation();
        }
    }

    private void cancelThrow() {
        ThrowContext ctx = throwContext;
        if (ctx != null) {
            restoreAfterThrow(Minecraft.getInstance(), ctx);
        }
        throwContext = null;
        silentRotationActive = false;
        rotationInitialized = false;
    }

    private void scheduleAutoTrap(Vec3 destination, LivingEntity target) {
        if (!autoTrap.get() || target != null || destination == null) {
            return;
        }
        autoTrapPending = true;
        autoTrapDestination = destination;
        autoTrapTargetUuid = targetUuid;
        autoTrapExpireAt = System.currentTimeMillis() + 4000L;
    }

    // ---- Trajectory math ----

    private static Vec3 eyePos(LocalPlayer player) {
        return new Vec3(player.getX(), player.getEyeY() - 0.1, player.getZ());
    }

    private static Vec3 playerVelocity(LocalPlayer player, boolean jump) {
        Vec3 vel = player.getDeltaMovement();
        if (jump) {
            return new Vec3(vel.x, 0.42, vel.z);
        }
        return player.onGround() ? new Vec3(vel.x, 0.0, vel.z) : vel;
    }

    private static boolean isWater(ClientLevel level, Vec3 pos) {
        BlockPos bp = BlockPos.containing(pos);
        FluidState fluid = level.getFluidState(bp);
        return fluid.is(FluidTags.WATER) && fluid.getHeight(level, bp) > 0.0;
    }

    private Vec3 tracePearl(ThrownEnderpearl pearl, ClientLevel level) {
        Vec3 pos = pearl.position();
        Vec3 vel = pearl.getDeltaMovement();
        for (int i = 0; i < SIMULATION_STEPS; i++) {
            Vec3 prev = pos;
            pos = pos.add(vel);
            vel = vel.scale(pearl.isInWater() ? 0.8 : 0.99).add(0.0, -0.03, 0.0);
            BlockHitResult hit = level.clip(new ClipContext(
                    prev.add(0.0, 0.1, 0.0), pos, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, pearl));
            if (hit.getType() == HitResult.Type.BLOCK) {
                return hit.getLocation();
            }
        }
        return pos;
    }

    private static boolean isThrowableEntity(Entity entity, LocalPlayer player) {
        if (entity == null || entity == player || !entity.isAlive() || entity.isSpectator()) {
            return false;
        }
        if (entity instanceof ThrownEnderpearl) {
            return false;
        }
        return entity.canBeHitByProjectile();
    }

    private Destination simulateThrow(ClientLevel level, LocalPlayer player, Vec3 from, Vec3 velocity, float yaw, float pitch, boolean checkEntities) {
        float yawRad = yaw * (float) (Math.PI / 180.0);
        float pitchRad = pitch * (float) (Math.PI / 180.0);
        Vec3 look = new Vec3(
                -Mth.sin(yawRad) * Mth.cos(pitchRad),
                -Mth.sin(pitchRad),
                Mth.cos(yawRad) * Mth.cos(pitchRad)
        ).normalize();
        Vec3 pos = from;
        Vec3 vel = look.scale(1.5).add(velocity);
        for (int i = 0; i < SIMULATION_STEPS; i++) {
            Vec3 prev = pos;
            pos = pos.add(vel);
            if (checkEntities) {
                Vec3 entityHit = firstEntityHit(level, player, prev, pos);
                if (entityHit != null) {
                    return new Destination(entityHit, true);
                }
            }
            BlockHitResult blockHit = level.clip(new ClipContext(
                    prev.add(0.0, 0.1, 0.0), pos, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
            if (blockHit.getType() != HitResult.Type.MISS) {
                return new Destination(blockHit.getLocation(), false);
            }
            double drag = isWater(level, pos) ? 0.8 : 0.99;
            vel = vel.scale(drag).add(0.0, -0.03, 0.0);
        }
        return new Destination(pos, false);
    }

    private static Vec3 firstEntityHit(ClientLevel level, LocalPlayer player, Vec3 from, Vec3 to) {
        AABB sweep = new AABB(from, to).inflate(1.3);
        List<Entity> entities = level.getEntities(player, sweep, e -> isThrowableEntity(e, player));
        if (entities.isEmpty()) {
            return null;
        }
        Vec3 best = null;
        double bestDist = Double.MAX_VALUE;
        for (Entity entity : entities) {
            Optional<Vec3> hit = entity.getBoundingBox().inflate(0.3).clip(from, to);
            if (hit.isPresent()) {
                double dist = from.distanceToSqr(hit.get());
                if (dist < bestDist) {
                    best = hit.get();
                    bestDist = dist;
                }
            }
        }
        return best;
    }

    private RotationState relaxRotation(ClientLevel level, LocalPlayer player, Vec3 from, Vec3 velocity, Vec3 dest, float yaw, float pitch) {
        Destination destination = simulateThrow(level, player, from, velocity, yaw, pitch, true);
        return new RotationState(yaw, Mth.clamp(pitch, -90.0F, 90.0F),
                destination.position.distanceTo(dest), false, destination.entityBlocked);
    }

    private RotationState findInterceptRotation(Minecraft mc, LocalPlayer player, ClientLevel level, Vec3 dest) {
        return findInterceptRotationWithVelocity(mc, player, level, dest, playerVelocity(player, false));
    }

    private RotationState findInterceptRotationWithVelocity(
            Minecraft mc, LocalPlayer player, ClientLevel level, Vec3 dest, Vec3 velocity
    ) {
        Vec3 from = eyePos(player);
        Vec3 delta = dest.subtract(from);
        float baseYaw = (float) Math.toDegrees(Math.atan2(-delta.x, delta.z));
        float basePitch = (float) (-Math.toDegrees(Math.atan2(delta.y, Math.sqrt(delta.x * delta.x + delta.z * delta.z))));
        RotationState best = null;
        for (float p = basePitch - 25.0F; p <= basePitch + 25.0F; p += 0.35F) {
            RotationState state = relaxRotation(level, player, from, velocity, dest, baseYaw, p);
            if (state != null && (!avoidEntities.get() || !state.blocked) && (best == null || state.distance < best.distance)) {
                best = state;
            }
        }
        if (best == null) {
            for (float p = basePitch - 25.0F; p <= basePitch + 25.0F; p += 0.35F) {
                RotationState state = relaxRotation(level, player, from, velocity, dest, baseYaw, p);
                if (state != null && (best == null || state.distance < best.distance)) {
                    best = state;
                }
            }
        }
        return best;
    }

    private RotationState findDirectRotation(Minecraft mc, LocalPlayer player, ClientLevel level, Vec3 dest) {
        Vec3 from = eyePos(player);
        Vec3 velocity = playerVelocity(player, false);
        Vec3 delta = dest.subtract(from);
        float baseYaw = (float) Math.toDegrees(Math.atan2(-delta.x, delta.z));
        RotationState best = null;
        for (float pitch = -70.0F; pitch <= 70.0F; pitch++) {
            RotationState state = relaxRotation(level, player, from, velocity, dest, baseYaw, pitch);
            if (state != null && (!avoidEntities.get() || !state.blocked) && (best == null || state.distance < best.distance)) {
                best = state;
            }
        }
        if (best == null) {
            for (float pitch = -70.0F; pitch <= 70.0F; pitch++) {
                RotationState state = relaxRotation(level, player, from, velocity, dest, baseYaw, pitch);
                if (state != null && (best == null || state.distance < best.distance)) {
                    best = state;
                }
            }
        }
        if (best == null) {
            return null;
        }
        float pitchLo = Mth.clamp(best.pitch - 1.0F, -90.0F, 90.0F);
        float pitchHi = Mth.clamp(best.pitch + 1.0F, -90.0F, 90.0F);
        for (float p = pitchLo; p <= pitchHi; p += 0.05F) {
            for (float yawOff = -0.6F; yawOff <= 0.6F; yawOff += 0.1F) {
                RotationState state = relaxRotation(level, player, from, velocity, dest, baseYaw + yawOff, p);
                if (state != null && (!avoidEntities.get() || !state.blocked) && (best == null || state.distance < best.distance)) {
                    best = state;
                }
            }
        }
        if (best.distance > 1.75) {
            return best.distance < 3.5 ? best : null;
        }
        return best;
    }

    private static RotationState chooseRotation(RotationState normal, RotationState jump) {
        if (normal != null && jump != null) {
            return jump.distance + 0.25 < normal.distance ? jump.withJump(true) : normal.withJump(false);
        }
        if (jump != null) {
            return jump.withJump(true);
        }
        return normal == null ? null : normal.withJump(false);
    }

    public boolean isSilentRotationActive() {
        return isEnabled() && silentRotationActive;
    }

    public float getSilentYaw() {
        return silentYaw;
    }

    public float getSilentPitch() {
        return silentPitch;
    }

    public NumberSetting getMinDistanceSetting() {
        return minDistance;
    }
}
