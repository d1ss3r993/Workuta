package dev.workutadlc.module.impl;

import dev.workutadlc.bind.Bind;
import dev.workutadlc.module.Category;
import dev.workutadlc.module.Module;
import dev.workutadlc.module.ModuleManager;
import dev.workutadlc.module.ModuleTier;
import dev.workutadlc.module.setting.BooleanSetting;
import dev.workutadlc.module.setting.ModeSetting;
import dev.workutadlc.module.setting.MultiSelectSetting;
import dev.workutadlc.module.setting.NumberSetting;
import dev.workutadlc.render.ColorUtil;
import dev.workutadlc.render.Draw3D;
import dev.workutadlc.render.WorldRender3D;
import dev.workutadlc.theme.M3ColorScheme;
import dev.workutadlc.theme.M3ThemeManager;
import dev.workutadlc.util.SilentRotationManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ServerboundContainerClosePacket;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.TntBlock;
import net.minecraft.world.level.block.WebBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.List;
import java.util.Set;

/**
 * Movement module: automatic bridging Scaffold with one-click Legit and Rage presets,
 * GCD-quantized silent rotation, MoveFix, Edge Sneak, Keep Y, Tower, and 3D placement highlight.
 */
public final class ScaffoldModule extends Module {
    private static final int[][] BOX_EDGES = {
            {0, 1}, {1, 3}, {3, 2}, {2, 0},
            {4, 5}, {5, 7}, {7, 6}, {6, 4},
            {0, 4}, {1, 5}, {2, 6}, {3, 7}
    };

    private static final Direction[] HORIZONTAL_DIRS = {
            Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST
    };

    private static final Direction[] SUPPORT_SEARCH_ORDER = {
            Direction.DOWN, Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST, Direction.UP
    };

    private final ModeSetting preset = addSetting(new ModeSetting(
            "Preset", "Quickly switch between AC-safe Legit and fast Rage Scaffold profiles",
            List.of("Legit", "Rage"), "Legit"
    ));
    private final ModeSetting rotation = addSetting(new ModeSetting(
            "Rotation", "Silent rotation style when placing blocks",
            List.of("Smooth", "Snap", "Off"), "Smooth"
    ));
    private final NumberSetting rotationSpeed = addSetting(new NumberSetting(
            "Rotation Speed", "Maximum turn speed per tick", 15.0, 180.0, 5.0, 50.0, "°"
    ), () -> !rotation.is("Off"));
    private final NumberSetting smoothness = addSetting(new NumberSetting(
            "Smoothness", "Silent rotation damping", 0.05, 0.85, 0.05, 0.45, ""
    ), () -> !rotation.is("Off"));
    private final BooleanSetting moveFix = addSetting(new BooleanSetting(
            "Move Fix", "Align WASD movement with silent Scaffold yaw to prevent AC flags", true
    ), () -> !rotation.is("Off"));
    private final ModeSetting sprint = addSetting(new ModeSetting(
            "Sprint", "Sprint control while bridging",
            List.of("Off", "Legit", "Always"), "Off"
    ));
    private final NumberSetting placeDelay = addSetting(new NumberSetting(
            "Place Delay", "Minimum ticks between block placements", 0.0, 6.0, 1.0, 1.0, "t"
    ));
    private final BooleanSetting edgeSneak = addSetting(new BooleanSetting(
            "Edge Sneak", "Auto-sneak near block edges (Eagle bridge)", true
    ));
    private final NumberSetting sneakEdge = addSetting(new NumberSetting(
            "Sneak Edge", "Distance from block center to trigger edge sneak", 0.05, 0.40, 0.01, 0.22, ""
    ), edgeSneak::get);
    private final NumberSetting expand = addSetting(new NumberSetting(
            "Expand", "Forward block extension ahead of feet while moving", 0.0, 2.0, 0.25, 0.0, "m"
    ));
    private final ModeSetting tower = addSetting(new ModeSetting(
            "Tower", "Vertical tower behavior when holding Space",
            List.of("Off", "Legit", "Fast"), "Off"
    ));
    private final MultiSelectSetting options = addSetting(new MultiSelectSetting(
            "Options", "Configure block switching, safety & visual overlay",
            List.of("Auto Switch", "Silent Switch", "Use Inventory", "Safe Walk", "Keep Y", "Swing", "Render"),
            Set.of("Auto Switch", "Silent Switch", "Safe Walk", "Swing", "Render")
    ));
    private final BooleanSetting workInGui = addSetting(new BooleanSetting(
            "Work In GUI", "Allow Scaffold while non-text GUI screens are open", false
    ));

    private boolean silentActive;
    private float silentYaw;
    private float silentPitch;
    private int holdRotTicks;

    private boolean holdingSneak;
    private boolean suppressSprint;
    private int placeCdTicks;
    private int lockedY = Integer.MIN_VALUE;

    private BlockPos lastPlacedPos;
    private long lastPlacedMs;
    private LocalPlayer lastPlayer;
    private ClientLevel lastLevel;

    private record PlacementTarget(BlockPos targetPos, BlockPos neighbor, Direction face, Vec3 hitVec) {
    }

    public ScaffoldModule() {
        super("scaffold", "Scaffold",
                "Auto bridging with Legit & Rage presets",
                Category.MOVEMENT, Bind.NONE, false, ModuleTier.RAGE);
        preset.setOnChanged(this::applyPreset);
    }

    public void applyPreset(String mode) {
        if ("Rage".equalsIgnoreCase(mode)) {
            rotation.setValueQuiet("Snap");
            rotationSpeed.setValueQuiet(135.0);
            smoothness.setValueQuiet(0.10);
            moveFix.setValueQuiet(true);
            sprint.setValueQuiet("Always");
            placeDelay.setValueQuiet(0.0);
            edgeSneak.setValueQuiet(false);
            sneakEdge.setValueQuiet(0.15);
            expand.setValueQuiet(1.0);
            tower.setValueQuiet("Fast");
            options.setSelectedValuesQuiet(Set.of(
                    "Auto Switch", "Silent Switch", "Use Inventory", "Safe Walk", "Keep Y", "Swing", "Render"
            ));
        } else {
            rotation.setValueQuiet("Smooth");
            rotationSpeed.setValueQuiet(50.0);
            smoothness.setValueQuiet(0.45);
            moveFix.setValueQuiet(true);
            sprint.setValueQuiet("Off");
            placeDelay.setValueQuiet(1.0);
            edgeSneak.setValueQuiet(true);
            sneakEdge.setValueQuiet(0.22);
            expand.setValueQuiet(0.0);
            tower.setValueQuiet("Off");
            options.setSelectedValuesQuiet(Set.of(
                    "Auto Switch", "Silent Switch", "Safe Walk", "Swing", "Render"
            ));
        }
    }

    public ModeSetting getPresetSetting() {
        return preset;
    }

    public ModeSetting getRotationSetting() {
        return rotation;
    }

    public NumberSetting getRotationSpeedSetting() {
        return rotationSpeed;
    }

    public NumberSetting getSmoothnessSetting() {
        return smoothness;
    }

    public BooleanSetting getMoveFixSetting() {
        return moveFix;
    }

    public ModeSetting getSprintSetting() {
        return sprint;
    }

    public NumberSetting getPlaceDelaySetting() {
        return placeDelay;
    }

    public BooleanSetting getEdgeSneakSetting() {
        return edgeSneak;
    }

    public NumberSetting getSneakEdgeSetting() {
        return sneakEdge;
    }

    public NumberSetting getExpandSetting() {
        return expand;
    }

    public ModeSetting getTowerSetting() {
        return tower;
    }

    public MultiSelectSetting getOptionsSetting() {
        return options;
    }

    public boolean isSilentRotationActive() {
        return isEnabled() && silentActive && !rotation.is("Off");
    }

    public float getSilentYaw() {
        return silentYaw;
    }

    public float getSilentPitch() {
        return silentPitch;
    }

    public boolean isMoveFixActive() {
        return isSilentRotationActive() && moveFix.get();
    }

    public boolean shouldHoldSneak() {
        return isEnabled() && holdingSneak;
    }

    public boolean shouldSuppressSprint() {
        return isEnabled() && suppressSprint;
    }

    // ---- Pure testable Scaffold helpers ----

    public static boolean shouldSneakAtBlockEdge(
            boolean edgeSneakEnabled,
            boolean safeWalkEnabled,
            boolean onGround,
            boolean airBelowCenter,
            boolean airAhead,
            double distFromCenter,
            double sneakEdgeThreshold
    ) {
        if (!onGround) {
            return false;
        }
        if (airBelowCenter) {
            return edgeSneakEnabled || safeWalkEnabled;
        }
        return airAhead && distFromCenter >= sneakEdgeThreshold && (edgeSneakEnabled || safeWalkEnabled);
    }

    public static int computeTargetBlockY(
            double playerY,
            boolean keepYEnabled,
            int lockedY,
            boolean onGround,
            boolean towering,
            double horizSpeed
    ) {
        if (keepYEnabled && !towering && lockedY != Integer.MIN_VALUE && horizSpeed > 0.08 && playerY >= lockedY) {
            return lockedY - 1;
        }
        return Mth.floor(playerY - 0.5);
    }

    public static boolean isRotationReadyForPlace(
            String rotMode,
            float sentYaw,
            float sentPitch,
            float curYaw,
            float curPitch,
            float desiredYaw,
            float desiredPitch
    ) {
        if ("Off".equalsIgnoreCase(rotMode)) {
            return true;
        }
        if ("Snap".equalsIgnoreCase(rotMode)) {
            return SilentRotationManager.computeAngle3D(curYaw, curPitch, desiredYaw, desiredPitch) <= 18.0f;
        }
        return CrystalAuraModule.isRotationSyncedForAction(
                sentYaw, sentPitch, curYaw, curPitch, desiredYaw, desiredPitch, 10.0f
        );
    }

    public static int scoreBlockCandidate(int stackCount, boolean currentlyHeld, boolean inHotbar) {
        if (stackCount <= 0) {
            return Integer.MIN_VALUE;
        }
        return stackCount + (currentlyHeld ? 200 : 0) + (inHotbar ? 100 : 0);
    }

    @Override
    protected void onEnable() {
        Minecraft mc = Minecraft.getInstance();
        resetRuntimeState();
        if (mc != null && mc.player != null) {
            lockedY = Mth.floor(mc.player.getY());
        }
    }

    @Override
    protected void onDisable() {
        resetRuntimeState();
        lastPlayer = null;
        lastLevel = null;
    }

    private void resetRuntimeState() {
        silentActive = false;
        holdRotTicks = 0;
        holdingSneak = false;
        suppressSprint = false;
        placeCdTicks = 0;
        lockedY = Integer.MIN_VALUE;
        lastPlacedPos = null;
        lastPlacedMs = 0L;
    }

    @Override
    public void onTick(Minecraft mc) {
        if (mc == null || mc.player == null || mc.level == null || mc.gameMode == null || mc.options == null) {
            resetRuntimeState();
            lastPlayer = null;
            lastLevel = null;
            return;
        }
        LocalPlayer player = mc.player;
        ClientLevel level = mc.level;
        if (player != lastPlayer || level != lastLevel) {
            resetRuntimeState();
            lastPlayer = player;
            lastLevel = level;
            lockedY = Mth.floor(player.getY());
        }

        if (placeCdTicks > 0) {
            placeCdTicks--;
        }
        if (holdRotTicks > 0) {
            holdRotTicks--;
        }

        FreecamModule freecam = ModuleManager.getInstance().getFreecam();
        if (!player.isAlive() || player.isSpectator()
                || player.isFallFlying() || player.isPassenger() || player.getAbilities().flying
                || Module.isScreenBlocking(mc, workInGui.get())
                || AutoSwapModule.isWheelActive()
                || EmotesModule.isWheelActive()
                || (freecam != null && freecam.isEnabled())
                || SilentRotationManager.hasHigherPriorityRotationThanScaffold()) {
            holdingSneak = false;
            suppressSprint = false;
            relaxSilentRotation(player, mc);
            return;
        }

        Vec3 vel = player.getDeltaMovement();
        double horizSpeed = Math.hypot(vel.x, vel.z);
        boolean jumpDown = mc.options.keyJump.isDown();
        boolean towering = !tower.is("Off") && jumpDown && horizSpeed < 0.14;

        if (player.onGround() && (horizSpeed <= 0.08 || lockedY == Integer.MIN_VALUE || player.getY() < lockedY)) {
            lockedY = Mth.floor(player.getY());
        }

        // Determine movement look/stride direction
        double dirX = horizSpeed > 0.04 ? vel.x / horizSpeed : -Math.sin(Math.toRadians(player.getYRot()));
        double dirZ = horizSpeed > 0.04 ? vel.z / horizSpeed : Math.cos(Math.toRadians(player.getYRot()));

        BlockPos belowCenter = BlockPos.containing(player.getX(), player.getY() - 0.5, player.getZ());
        BlockPos belowAhead = BlockPos.containing(
                player.getX() + dirX * 0.45,
                player.getY() - 0.5,
                player.getZ() + dirZ * 0.45
        );
        boolean airBelowCenter = level.getBlockState(belowCenter).canBeReplaced();
        boolean airAhead = level.getBlockState(belowAhead).canBeReplaced();
        double fracX = player.getX() - (Math.floor(player.getX()) + 0.5);
        double fracZ = player.getZ() - (Math.floor(player.getZ()) + 0.5);
        double distFromCenter = Math.max(Math.abs(fracX), Math.abs(fracZ));

        holdingSneak = shouldSneakAtBlockEdge(
                edgeSneak.get(), options.isSelected("Safe Walk"), player.onGround(),
                airBelowCenter, airAhead, distFromCenter, sneakEdge.get()
        );

        boolean movingForward = player.input != null && player.input.hasForwardImpulse();
        suppressSprint = sprint.is("Off")
                || (sprint.is("Legit") && (holdingSneak || !movingForward));
        if (suppressSprint && player.isSprinting()) {
            player.setSprinting(false);
        }

        int targetY = computeTargetBlockY(
                player.getY(), options.isSelected("Keep Y"), lockedY, player.onGround(), towering, horizSpeed
        );
        BlockPos primaryPos = BlockPos.containing(player.getX(), targetY + 0.5, player.getZ());

        if (towering && tower.is("Legit") && player.onGround() && mc.options.keyJump.isDown()) {
            // Let vanilla jump lift us off the ground smoothly before placing underneath
        }

        BlockPos chosenPos = null;
        if (isPlaceable(level, primaryPos, player, towering)) {
            chosenPos = primaryPos;
        } else if (expand.get() > 0.01 && !towering && horizSpeed > 0.04) {
            double ext = expand.get();
            for (double step = 0.5; step <= ext + 1e-4; step += 0.5) {
                BlockPos cand = BlockPos.containing(
                        player.getX() + dirX * step,
                        targetY + 0.5,
                        player.getZ() + dirZ * step
                );
                if (isPlaceable(level, cand, player, false)) {
                    chosenPos = cand;
                    break;
                }
            }
        }

        Inventory inv = player.getInventory();
        int blockSlot = findOrPrepareHotbarBlock(mc, player, inv, level);
        if (blockSlot < 0 || chosenPos == null) {
            if (holdRotTicks == 0) {
                relaxSilentRotation(player, mc);
            }
            return;
        }

        boolean requireVisibleFace = preset.is("Legit");
        PlacementTarget placement = findPlacementTarget(level, player, chosenPos, requireVisibleFace);
        if (placement == null) {
            if (holdRotTicks == 0) {
                relaxSilentRotation(player, mc);
            }
            return;
        }

        Vec3 eye = player.getEyePosition();
        float[] desired = CrystalAuraModule.computeLookAngles(eye, placement.hitVec());
        float desYaw = desired[0];
        float desPitch = Mth.clamp(desired[1], -89.5f, 89.5f);

        if (!rotation.is("Off")) {
            double sens = mc.options.sensitivity().get();
            float curY = silentActive ? silentYaw : player.getYRot();
            float curP = silentActive ? silentPitch : player.getXRot();
            float stepSpeed = rotation.is("Snap") ? Math.max(rotationSpeed.getFloat(), 135.0f) : rotationSpeed.getFloat();
            float stepSmooth = rotation.is("Snap") ? Math.min(smoothness.getFloat(), 0.10f) : smoothness.getFloat();
            float[] next = CrystalAuraModule.stepSmoothRotation(curY, curP, desYaw, desPitch, stepSpeed, stepSmooth, sens);
            silentActive = true;
            silentYaw = next[0];
            silentPitch = next[1];
            holdRotTicks = 4;
        } else {
            silentActive = false;
        }

        if (placeCdTicks > 0) {
            return;
        }

        float sentYaw = SilentRotationManager.hasLastPacketRotation()
                ? SilentRotationManager.getLastPacketYaw()
                : player.getYRot();
        float sentPitch = SilentRotationManager.hasLastPacketRotation()
                ? SilentRotationManager.getLastPacketPitch()
                : player.getXRot();
        float checkYaw = silentActive ? silentYaw : player.getYRot();
        float checkPitch = silentActive ? silentPitch : player.getXRot();

        if (!isRotationReadyForPlace(rotation.get(), sentYaw, sentPitch, checkYaw, checkPitch, desYaw, desPitch)) {
            return;
        }

        if (towering && tower.is("Legit")) {
            double fracY = player.getY() - Math.floor(player.getY());
            if (player.onGround() || (vel.y > 0.0 && fracY < 0.16)) {
                return;
            }
        }

        int prevSlot = inv.getSelectedSlot();
        if (blockSlot != prevSlot) {
            inv.setSelectedSlot(blockSlot);
        }

        boolean[] placed = {false};
        BlockHitResult hit = new BlockHitResult(
                placement.hitVec(), placement.face(), placement.neighbor(), false
        );
        try {
            withSilentPacketRotation(player, () -> {
                InteractionResult res = mc.gameMode.useItemOn(player, InteractionHand.MAIN_HAND, hit);
                if (res.consumesAction()) {
                    placed[0] = true;
                    if (options.isSelected("Swing")) {
                        ItemStack held = player.getMainHandItem();
                        player.swing(InteractionHand.MAIN_HAND, held.getAttackAnimation(), false);
                    }
                }
            });
        } finally {
            if (options.isSelected("Silent Switch") && inv.getSelectedSlot() != prevSlot) {
                inv.setSelectedSlot(prevSlot);
            }
        }

        if (placed[0]) {
            lastPlacedPos = placement.targetPos().immutable();
            lastPlacedMs = System.currentTimeMillis();
            placeCdTicks = placeDelay.getInt();
            if (towering) {
                lockedY = Mth.floor(player.getY());
                if (tower.is("Fast") && (player.onGround() || vel.y < 0.25)) {
                    player.setDeltaMovement(vel.x, 0.42, vel.z);
                }
            }
        }
    }

    private boolean isPlaceable(ClientLevel level, BlockPos pos, LocalPlayer self, boolean towering) {
        if (!level.getBlockState(pos).canBeReplaced()) {
            return false;
        }
        AABB box = new AABB(pos);
        for (Entity e : level.getEntities(null, box)) {
            if (!e.isAlive() || e.isSpectator()) {
                continue;
            }
            if (e == self && towering) {
                continue;
            }
            if (e instanceof net.minecraft.world.entity.LivingEntity || e instanceof EndCrystal || e == self) {
                return false;
            }
        }
        return true;
    }

    private PlacementTarget findPlacementTarget(
            ClientLevel level, LocalPlayer player, BlockPos targetPos, boolean requireVisible
    ) {
        Vec3 eye = player.getEyePosition();
        PlacementTarget best = findDirectNeighbor(level, eye, targetPos, requireVisible);
        if (best != null) {
            return best;
        }
        // Check 1-block horizontal bridge offsets to support placing on edges without an adjacent face
        for (Direction offsetDir : HORIZONTAL_DIRS) {
            BlockPos helperPos = targetPos.relative(offsetDir);
            if (!level.getBlockState(helperPos).canBeReplaced()) {
                continue;
            }
            PlacementTarget helperHit = findDirectNeighbor(level, eye, helperPos, requireVisible);
            if (helperHit != null) {
                return helperHit;
            }
        }
        return null;
    }

    private PlacementTarget findDirectNeighbor(
            ClientLevel level, Vec3 eye, BlockPos targetPos, boolean requireVisible
    ) {
        PlacementTarget best = null;
        double bestScore = Double.NEGATIVE_INFINITY;
        for (Direction offset : SUPPORT_SEARCH_ORDER) {
            BlockPos neighbor = targetPos.relative(offset);
            if (level.getBlockState(neighbor).getCollisionShape(level, neighbor).isEmpty()) {
                continue;
            }
            Direction face = offset.getOpposite();
            if (requireVisible && !CrystalAuraModule.isFaceVisibleFromEye(eye, neighbor, face)) {
                continue;
            }
            Vec3 hitVec = Vec3.atCenterOf(neighbor).add(Vec3.atLowerCornerOf(face.getUnitVec3i()).scale(0.5));
            double distSq = eye.distanceToSqr(hitVec);
            if (distSq > 22.0) {
                continue;
            }
            double dot = eye.subtract(hitVec).dot(Vec3.atLowerCornerOf(face.getUnitVec3i()));
            if (dot <= -0.05) {
                continue;
            }
            double score = (face == Direction.UP ? 0.8 : 1.2) + Math.min(2.0, dot) - distSq * 0.08;
            if (score > bestScore) {
                bestScore = score;
                best = new PlacementTarget(targetPos, neighbor, face, hitVec);
            }
        }
        return best;
    }

    private int findOrPrepareHotbarBlock(Minecraft mc, LocalPlayer player, Inventory inv, ClientLevel level) {
        int cur = inv.getSelectedSlot();
        if (!options.isSelected("Auto Switch")) {
            return isValidScaffoldBlock(inv.getSelectedItem(), level) ? cur : -1;
        }

        int bestHotbar = -1;
        int bestHotbarScore = Integer.MIN_VALUE;
        for (int s = 0; s < 9; s++) {
            ItemStack st = inv.getItem(s);
            if (!isValidScaffoldBlock(st, level)) {
                continue;
            }
            int score = scoreBlockCandidate(st.getCount(), s == cur, true);
            if (score > bestHotbarScore) {
                bestHotbarScore = score;
                bestHotbar = s;
            }
        }
        if (bestHotbar >= 0) {
            return bestHotbar;
        }
        if (!options.isSelected("Use Inventory") || player.containerMenu != player.inventoryMenu) {
            return -1;
        }

        int bestInv = -1;
        int bestInvScore = Integer.MIN_VALUE;
        for (int s = 9; s < 36; s++) {
            ItemStack st = inv.getItem(s);
            if (!isValidScaffoldBlock(st, level)) {
                continue;
            }
            int score = scoreBlockCandidate(st.getCount(), false, false);
            if (score > bestInvScore) {
                bestInvScore = score;
                bestInv = s;
            }
        }
        if (bestInv < 0) {
            return -1;
        }

        int destHotbar = chooseSafeHotbarForBlock(inv, cur);
        if (player.isSprinting()) {
            if (player.connection != null) {
                player.connection.send(new ServerboundPlayerCommandPacket(
                        player, ServerboundPlayerCommandPacket.Action.STOP_SPRINTING
                ));
            }
            player.setSprinting(false);
        }
        GuiMoveModule guiMove = ModuleManager.getInstance().getGuiMove();
        int cid = player.inventoryMenu.containerId;
        if (guiMove != null) {
            guiMove.executeImmediateClick(mc, cid, bestInv, destHotbar, ContainerInput.SWAP);
        } else {
            mc.gameMode.handleContainerInput(cid, bestInv, destHotbar, ContainerInput.SWAP, player);
        }
        if (player.connection != null && (mc.gui == null || mc.gui.screen() == null)) {
            player.connection.send(new ServerboundContainerClosePacket(cid));
        }
        return destHotbar;
    }

    private static int chooseSafeHotbarForBlock(Inventory inv, int fallback) {
        for (int s = 0; s < 9; s++) {
            if (inv.getItem(s).isEmpty()) {
                return s;
            }
        }
        return Math.max(0, Math.min(8, fallback));
    }

    private static boolean isValidScaffoldBlock(ItemStack stack, ClientLevel level) {
        if (stack == null || stack.isEmpty() || !(stack.getItem() instanceof BlockItem bi)) {
            return false;
        }
        Block b = bi.getBlock();
        if (b instanceof FallingBlock || b instanceof TntBlock || b instanceof WebBlock || b instanceof EntityBlock) {
            return false;
        }
        BlockState state = b.defaultBlockState();
        if (level != null && state.isCollisionShapeFullBlock(level, BlockPos.ZERO)) {
            return true;
        }
        VoxelShape shape = level != null ? state.getCollisionShape(level, BlockPos.ZERO) : null;
        if (shape == null || shape.isEmpty()) {
            return false;
        }
        AABB bounds = shape.bounds();
        return (bounds.maxX - bounds.minX) >= 0.99
                && (bounds.maxY - bounds.minY) >= 0.99
                && (bounds.maxZ - bounds.minZ) >= 0.99;
    }

    private void relaxSilentRotation(LocalPlayer player, Minecraft mc) {
        if (!silentActive || player == null || mc == null || rotation.is("Off")) {
            silentActive = false;
            return;
        }
        double sens = mc.options != null ? mc.options.sensitivity().get() : 0.5;
        float[] next = CrystalAuraModule.stepSmoothRotation(
                silentYaw, silentPitch, player.getYRot(), player.getXRot(),
                Math.max(rotationSpeed.getFloat(), 45.0f), smoothness.getFloat(), sens
        );
        silentYaw = next[0];
        silentPitch = next[1];
        if (Math.abs(Mth.wrapDegrees(player.getYRot() - silentYaw)) < 1.5f
                && Math.abs(player.getXRot() - silentPitch) < 1.5f) {
            silentActive = false;
        }
    }

    private void withSilentPacketRotation(LocalPlayer player, Runnable action) {
        if (!silentActive) {
            action.run();
            return;
        }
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

    @Override
    public void onWorldRender(WorldRender3D.Context ctx) {
        if (!isEnabled() || !options.isSelected("Render") || lastPlacedPos == null) {
            return;
        }
        long ageMs = System.currentTimeMillis() - lastPlacedMs;
        if (ageMs < 0L || ageMs > 650L) {
            return;
        }
        float fade = 1.0f - (ageMs / 650.0f);
        float alpha = Mth.clamp(getToggleAnim().getValue(), 0.0f, 1.0f) * fade;
        if (alpha <= 0.02f) {
            return;
        }

        M3ColorScheme scheme = M3ThemeManager.getInstance().getScheme();
        double cx = ctx.camX();
        double cy = ctx.camY();
        double cz = ctx.camZ();
        AABB box = new AABB(lastPlacedPos).inflate(0.004);
        float[][] c = {
                {(float) (box.minX - cx), (float) (box.minY - cy), (float) (box.minZ - cz)},
                {(float) (box.maxX - cx), (float) (box.minY - cy), (float) (box.minZ - cz)},
                {(float) (box.minX - cx), (float) (box.maxY - cy), (float) (box.minZ - cz)},
                {(float) (box.maxX - cx), (float) (box.maxY - cy), (float) (box.minZ - cz)},
                {(float) (box.minX - cx), (float) (box.minY - cy), (float) (box.maxZ - cz)},
                {(float) (box.maxX - cx), (float) (box.minY - cy), (float) (box.maxZ - cz)},
                {(float) (box.minX - cx), (float) (box.maxY - cy), (float) (box.maxZ - cz)},
                {(float) (box.maxX - cx), (float) (box.maxY - cy), (float) (box.maxZ - cz)}
        };
        int colA = ColorUtil.scaleAlpha(scheme.primary(), 0.85f * alpha);
        int colB = ColorUtil.scaleAlpha(scheme.tertiary(), 0.90f * alpha);
        ctx.collector().submitCustomGeometry(ctx.poseStack(), Draw3D.worldAdditive(), (pose, vc) -> {
            for (int[] edge : BOX_EDGES) {
                float[] a = c[edge[0]];
                float[] b = c[edge[1]];
                Draw3D.emitBeamRibbon(pose, vc, a[0], a[1], a[2], b[0], b[1], b[2], 0.018f, 0.018f, colA, colB);
            }
        });
    }
}
