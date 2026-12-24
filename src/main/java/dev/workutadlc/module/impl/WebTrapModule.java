package dev.workutadlc.module.impl;

import dev.workutadlc.bind.Bind;
import dev.workutadlc.friend.FriendManager;
import dev.workutadlc.module.Category;
import dev.workutadlc.module.Module;
import dev.workutadlc.module.ModuleManager;
import dev.workutadlc.module.ModuleTier;
import dev.workutadlc.module.setting.BooleanSetting;
import dev.workutadlc.module.setting.ModeSetting;
import dev.workutadlc.util.ElytraArmorUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * Port of QuickClient WebTrap: predicts the nearest enemy's feet position and places cobwebs
 * around/above it in Solo or Multi mode with silent placement rotation.
 */
public final class WebTrapModule extends Module {
    private static final double TARGET_RANGE = 4.5;
    private static final int PREDICTION_TICKS = 7;

    private final ModeSetting mode = addSetting(new ModeSetting(
            "Mode", "Solo places one/two cobwebs; Multi covers feet, head and adjacent blocks",
            List.of("Solo", "Multi"), "Solo"
    ));
    private final BooleanSetting rageMode = addSetting(new BooleanSetting(
            "Rage Mode", "Start placing immediately without waiting for extra setup ticks", false
    ));
    private final BooleanSetting bypassMatrix = addSetting(new BooleanSetting(
            "Bypass Matrix", "Swing on successful placement and use anti-matrix placement quirks", false
    ));

    private LocalPlayer trackedPlayer;
    private Player activeTarget;
    private BlockPos lastTargetBlock;
    private int sameTargetTicks;
    private int cooldownTicks;
    private int placeCooldownTicks;
    private boolean silentActive;
    private float silentYaw;
    private float silentPitch;
    private final List<BlockPos> pendingPositions = new ArrayList<>();

    public WebTrapModule() {
        super("web_trap", "WebTrap", "Places cobwebs on a predicted enemy position with silent rotation",
                Category.COMBAT, Bind.NONE, false, ModuleTier.RAGE);
    }

    public ModeSetting getModeSetting() {
        return mode;
    }

    public boolean isSilentRotationActive() {
        return isEnabled() && silentActive;
    }

    public float getSilentYaw() {
        return silentYaw;
    }

    public float getSilentPitch() {
        return silentPitch;
    }

    public Player getActiveTarget() {
        return isEnabled() ? activeTarget : null;
    }

    @Override
    protected void onDisable() {
        resetState();
        trackedPlayer = null;
    }

    private void resetState() {
        activeTarget = null;
        lastTargetBlock = null;
        sameTargetTicks = 0;
        cooldownTicks = 0;
        placeCooldownTicks = 0;
        silentActive = false;
        pendingPositions.clear();
    }

    @Override
    public void onTick(Minecraft mc) {
        if (mc == null || mc.player == null || mc.level == null || mc.gameMode == null) {
            resetState();
            trackedPlayer = null;
            return;
        }
        LocalPlayer player = mc.player;
        if (trackedPlayer != player) {
            resetState();
            trackedPlayer = player;
        }
        if (cooldownTicks > 0) {
            cooldownTicks--;
            silentActive = false;
            return;
        }
        if (placeCooldownTicks > 0) {
            placeCooldownTicks--;
        }
        Inventory inv = player.getInventory();
        int cobwebSlot = ElytraArmorUtil.findAnyItem(inv, Blocks.COBWEB.asItem());
        if (cobwebSlot < 0 || !player.isAlive() || player.isSpectator()) {
            resetState();
            return;
        }
        activeTarget = findTarget(mc, player);
        if (activeTarget == null || activeTarget.isEyeInFluid(FluidTags.WATER)) {
            clearTargetState();
            return;
        }
        BlockPos targetBlock = predictedTargetBlock(activeTarget);
        List<BlockPos> candidates = collectTrapPositions(mc, player, targetBlock);
        if (candidates.isEmpty()) {
            clearTargetState();
            return;
        }
        sameTargetTicks = targetBlock.equals(lastTargetBlock) ? sameTargetTicks + 1 : 1;
        lastTargetBlock = targetBlock;
        if (sameTargetTicks > 8) {
            cooldownTicks = 20;
            clearTargetState();
            return;
        }
        if (placeCooldownTicks > 0) {
            keepAimOnNextPlacement(mc, player, candidates);
            return;
        }
        Placement placement = findPlacement(mc, player, candidates);
        if (placement == null) {
            keepAimOnNextPlacement(mc, player, candidates);
            return;
        }
        aimAt(player, placement.hitVec());
        place(mc, player, placement, cobwebSlot, inv);
        placeCooldownTicks = (bypassMatrix.get() || rageMode.get()) ? 0 : 1;
    }

    private void keepAimOnNextPlacement(Minecraft mc, LocalPlayer player, List<BlockPos> candidates) {
        Placement placement = findPlacement(mc, player, candidates);
        if (placement != null) {
            aimAt(player, placement.hitVec());
        } else {
            silentActive = false;
        }
    }

    private void clearTargetState() {
        activeTarget = null;
        lastTargetBlock = null;
        sameTargetTicks = 0;
        silentActive = false;
        pendingPositions.clear();
    }

    private Player findTarget(Minecraft mc, LocalPlayer self) {
        Player best = null;
        double bestDist = Double.MAX_VALUE;
        Vec3 eye = self.getEyePosition();
        for (Player candidate : mc.level.players()) {
            if (candidate == self || candidate == null || candidate.isSpectator() || !candidate.isAlive()
                    || FriendManager.getInstance().isFriend(candidate)) {
                continue;
            }
            double dist = eye.distanceTo(candidate.getEyePosition());
            if (dist > TARGET_RANGE) {
                continue;
            }
            if (!hasLineOfSight(self, candidate)) {
                continue;
            }
            double dSq = candidate.position().distanceToSqr(self.position());
            if (dSq < bestDist) {
                bestDist = dSq;
                best = candidate;
            }
        }
        return best;
    }

    private static boolean hasLineOfSight(LocalPlayer self, Player target) {
        Vec3 eye = self.getEyePosition();
        Vec3 targetEye = target.getEyePosition();
        HitResult hit = self.level().clip(new ClipContext(
                eye, targetEye, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, self
        ));
        return hit.getType() == HitResult.Type.MISS
                || hit.getLocation().distanceToSqr(eye) >= targetEye.distanceToSqr(eye) - 0.01;
    }

    public static Vec3 predictPosition(Player player, int ticks, boolean onGround) {
        Vec3 pos = player.position();
        Vec3 vel = player.getDeltaMovement();
        double x = pos.x;
        double y = pos.y;
        double z = pos.z;
        double vx = vel.x;
        double vy = vel.y;
        double vz = vel.z;
        for (int i = 0; i < ticks; i++) {
            double drag = onGround ? 0.546 : 0.91;
            x += vx;
            y += vy;
            z += vz;
            vx *= drag;
            vz *= drag;
            if (!onGround) {
                vy = (vy - 0.08) * 0.98;
            } else {
                vy = 0.0;
            }
        }
        return new Vec3(x, y, z);
    }

    private static BlockPos predictedTargetBlock(Player target) {
        boolean onGround = target.onGround();
        Vec3 predicted = predictPosition(target, PREDICTION_TICKS, onGround);
        if (!onGround && predicted.y < target.getY()) {
            predicted = new Vec3(predicted.x, target.getY(), predicted.z);
        }
        return BlockPos.containing(predicted);
    }

    private List<BlockPos> collectTrapPositions(Minecraft mc, LocalPlayer player, BlockPos base) {
        List<BlockPos> result = new ArrayList<>();
        BlockPos feet = base;
        BlockPos above = base.above();
        if (mode.is("Multi")) {
            addCandidate(mc, player, result, base);
            addCandidate(mc, player, result, above);
            addCandidate(mc, player, result, base.offset(1, 0, 0));
            addCandidate(mc, player, result, base.offset(-1, 0, 0));
            addCandidate(mc, player, result, base.offset(0, 0, 1));
            addCandidate(mc, player, result, base.offset(0, 0, -1));
            addCandidate(mc, player, result, base.offset(1, 1, 0));
            addCandidate(mc, player, result, base.offset(-1, 1, 0));
            addCandidate(mc, player, result, base.offset(0, 1, 1));
            addCandidate(mc, player, result, base.offset(0, 1, -1));
            return result;
        }
        boolean aboveIsWeb = isWeb(mc, above);
        boolean feetIsWeb = isWeb(mc, feet);
        if (!aboveIsWeb && !feetIsWeb) {
            if (!hasSolidNeighbor(mc, above) || !addCandidate(mc, player, result, above)) {
                addCandidate(mc, player, result, feet);
            }
        }
        return result;
    }

    private static boolean isWeb(Minecraft mc, BlockPos pos) {
        return mc.level != null && mc.level.getBlockState(pos).is(Blocks.COBWEB);
    }

    private static boolean hasSolidNeighbor(Minecraft mc, BlockPos pos) {
        if (mc.level == null) {
            return false;
        }
        for (Direction direction : Direction.values()) {
            BlockState state = mc.level.getBlockState(pos.relative(direction));
            if (state.is(Blocks.COBWEB) || (!state.canBeReplaced() && state.isRedstoneConductor(mc.level, pos.relative(direction)))) {
                return true;
            }
        }
        return false;
    }

    private boolean addCandidate(Minecraft mc, LocalPlayer player, List<BlockPos> out, BlockPos pos) {
        if (pos == null || mc.level == null) {
            return false;
        }
        BlockPos own = player.blockPosition();
        if (pos.equals(own) || pos.equals(own.above()) || player.getBoundingBox().intersects(new AABB(pos))) {
            return false;
        }
        if (!mc.level.getFluidState(pos).isEmpty()) {
            return false;
        }
        BlockState state = mc.level.getBlockState(pos);
        if (!state.canBeReplaced() || state.is(Blocks.COBWEB)) {
            return false;
        }
        out.add(pos.immutable());
        return true;
    }

    private record Placement(BlockPos targetPos, BlockPos neighbor, Direction face, Vec3 hitVec) {
    }

    private Placement findPlacement(Minecraft mc, LocalPlayer player, List<BlockPos> candidates) {
        Vec3 eye = player.getEyePosition();
        double reach = Math.max(3.0, player.blockInteractionRange());
        Placement best = null;
        double bestDist = Double.MAX_VALUE;
        for (BlockPos pos : candidates) {
            if (mc.level == null) {
                continue;
            }
            BlockState current = mc.level.getBlockState(pos);
            if (!current.canBeReplaced()) {
                continue;
            }
            for (Direction direction : Direction.values()) {
                BlockPos neighbor = pos.relative(direction);
                BlockState neighborState = mc.level.getBlockState(neighbor);
                if (neighborState.canBeReplaced() || neighborState.isAir()) {
                    continue;
                }
                Direction face = direction.getOpposite();
                Vec3 hitVec = Vec3.atCenterOf(neighbor).add(
                        face.getStepX() * 0.5, face.getStepY() * 0.5, face.getStepZ() * 0.5
                );
                double dist = eye.distanceTo(hitVec);
                if (dist > reach) {
                    continue;
                }
                if (dist < bestDist) {
                    bestDist = dist;
                    best = new Placement(pos, neighbor.immutable(), face, hitVec);
                }
            }
        }
        return best;
    }

    private void aimAt(LocalPlayer player, Vec3 hitVec) {
        Vec3 eye = player.getEyePosition();
        Vec3 delta = hitVec.subtract(eye);
        double horiz = Math.hypot(delta.x, delta.z);
        silentYaw = Mth.wrapDegrees((float) (Math.toDegrees(Math.atan2(delta.z, delta.x)) - 90.0));
        silentPitch = Mth.clamp((float) (-Math.toDegrees(Math.atan2(delta.y, horiz))), -89.5f, 89.5f);
        silentActive = true;
    }

    private void place(Minecraft mc, LocalPlayer player, Placement placement, int cobwebSlot, Inventory inv) {
        int prevSlot = inv.getSelectedSlot();
        BlockPos own = player.blockPosition();
        if (placement.targetPos().equals(own) || placement.targetPos().equals(own.above())) {
            return;
        }
        if (cobwebSlot >= 9) {
            cobwebSlot = ElytraArmorUtil.ensureHotbarItem(mc, player, Blocks.COBWEB.asItem(), prevSlot);
            if (cobwebSlot < 0) {
                return;
            }
        }
        boolean swapped = inv.getSelectedSlot() != cobwebSlot;
        if (swapped) {
            inv.setSelectedSlot(cobwebSlot);
        }
        boolean[] placed = {false};
        try {
            withSilentRotation(player, () -> {
                BlockHitResult hit = new BlockHitResult(
                        placement.hitVec(), placement.face(), placement.neighbor(), false
                );
                InteractionResult result = mc.gameMode.useItemOn(player, InteractionHand.MAIN_HAND, hit);
                if (result.consumesAction()) {
                    placed[0] = true;
                }
            });
        } finally {
            if (swapped && inv.getSelectedSlot() != prevSlot) {
                inv.setSelectedSlot(prevSlot);
            }
        }
        if (placed[0] && bypassMatrix.get()) {
            ItemStack held = inv.getSelectedItem();
            player.swing(InteractionHand.MAIN_HAND, held.getAttackAnimation(), false);
        }
    }

    private void withSilentRotation(LocalPlayer player, Runnable action) {
        float savedYaw = player.getYRot();
        float savedYawO = player.yRotO;
        float savedPitch = player.getXRot();
        float savedPitchO = player.xRotO;
        try {
            player.setYRot(silentYaw);
            player.yRotO = silentYaw;
            player.setXRot(silentPitch);
            player.xRotO = silentPitch;
            action.run();
        } finally {
            player.setYRot(savedYaw);
            player.yRotO = savedYawO;
            player.setXRot(savedPitch);
            player.xRotO = savedPitchO;
        }
    }
}
