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
import dev.workutadlc.render.ColorUtil;
import dev.workutadlc.render.EntityCache;
import dev.workutadlc.render.PulseDrawContext;
import dev.workutadlc.render.WorldProjection;
import dev.workutadlc.theme.M3ColorScheme;
import dev.workutadlc.theme.M3ThemeManager;
import dev.workutadlc.util.SilentRotationManager;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.Mth;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.CombatRules;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RespawnAnchorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

/**
 * Combat module: automated CPvP CrystalAura with smooth GCD silent rotation,
 * elevation & Hit-Pop knockup Crystal spam, Anchors, Low-Ground positioning,
 * Pearl-Down escape, Rapid-Crystal Shield / Obsidian blocking, and proactive Obsidian foot cover.
 */
public final class CrystalAuraModule extends Module {
    public static final String FEAT_CRYSTALS = "Crystals";
    public static final String FEAT_ANCHORS = "Anchors";
    public static final String FEAT_HIT_POP = "Hit Pop";
    public static final String FEAT_LOW_GROUND = "Low Ground";
    public static final String FEAT_PEARL_DOWN = "Pearl Down";
    public static final String FEAT_RAPID_SHIELD = "Rapid Shield";
    public static final String FEAT_OBBY_COVER = "Obby Cover";
    public static final String FEAT_EXTINGUISH = "Extinguish Fire";
    public static final String FEAT_ANTI_SUICIDE = "Anti-Suicide";
    public static final String FEAT_RENDER = "Render";

    private enum ActionStatus {
        NONE,
        ROTATING,
        REJECTED,
        ACTED
    }

    private static final float CRYSTAL_POWER = 6.0f;
    private static final float ANCHOR_POWER = 5.0f;
    private static final double RAPID_THREAT_RANGE_SQ = 7.5 * 7.5;
    private static final long RAPID_WINDOW_MS = 1200L;
    private static final long OWN_CRYSTAL_WINDOW_MS = 1500L;
    private static final long KNOCKUP_WINDOW_MS = 1400L;
    private static final long POST_KILL_EXTINGUISH_MS = 4500L;
    private static final long POST_KILL_MIN_SCAN_MS = 1300L;
    private static final double EXTINGUISH_RADIUS = 5.0;
    private static final double LOOT_URGENT_RADIUS_SQ = 2.25 * 2.25;
    private static final double FACEPLACE_HP = 6.0;

    private record TrackedEnemy(Vec3 lastPos, long lastSeenMs) {
    }

    private record PlacementCandidate(
            BlockPos pos,
            double enemyDamage,
            double selfDamage,
            double score,
            boolean needsSupportBlock
    ) {
    }

    private final NumberSetting minDamage = addSetting(new NumberSetting(
            "Min Damage", "Minimum crystal/anchor damage dealt to enemy", 1.0, 18.0, 0.5, 6.0, " HP"
    ));
    private final NumberSetting maxSelfDamage = addSetting(new NumberSetting(
            "Max Self Damage", "Maximum self-damage tolerated from own explosions", 1.0, 16.0, 0.5, 6.5, " HP"
    ));
    private final NumberSetting placeRange = addSetting(new NumberSetting(
            "Place Range", "Maximum block interaction range for placing", 2.5, 6.0, 0.1, 4.2, "m"
    ));
    private final NumberSetting breakRange = addSetting(new NumberSetting(
            "Break Range", "Maximum entity attack range for crystals", 2.5, 6.0, 0.1, 3.0, "m"
    ));
    private final NumberSetting crystalDelay = addSetting(new NumberSetting(
            "Crystal Delay", "Tick cooldown between crystal place/break steps", 0.0, 8.0, 1.0, 1.0, "t"
    ));
    private final NumberSetting anchorDelay = addSetting(new NumberSetting(
            "Anchor Delay", "Tick cooldown between anchor charge/detonate steps", 0.0, 8.0, 1.0, 2.0, "t"
    ));
    private final NumberSetting rotationSpeed = addSetting(new NumberSetting(
            "Rotation Speed", "Maximum silent turn speed per tick", 15.0, 180.0, 5.0, 55.0, "°"
    ));
    private final NumberSetting smoothness = addSetting(new NumberSetting(
            "Smoothness", "Silent rotation damping (higher = smoother)", 0.10, 0.95, 0.05, 0.45, ""
    ));
    private final NumberSetting pearlDropHeight = addSetting(new NumberSetting(
            "Pearl Drop Height", "Drop height above ground to auto-pearl straight down", 3.5, 14.0, 0.5, 6.0, "m"
    ));
    private final MultiSelectSetting features = addSetting(new MultiSelectSetting(
            "Features",
            "Toggle CrystalAura tactical CPvP behaviors",
            List.of(FEAT_CRYSTALS, FEAT_ANCHORS, FEAT_HIT_POP, FEAT_LOW_GROUND, FEAT_PEARL_DOWN,
                    FEAT_RAPID_SHIELD, FEAT_OBBY_COVER, FEAT_EXTINGUISH, FEAT_ANTI_SUICIDE, FEAT_RENDER),
            Set.of(FEAT_CRYSTALS, FEAT_ANCHORS, FEAT_HIT_POP, FEAT_LOW_GROUND, FEAT_PEARL_DOWN,
                    FEAT_RAPID_SHIELD, FEAT_OBBY_COVER, FEAT_EXTINGUISH, FEAT_ANTI_SUICIDE, FEAT_RENDER)
    ));
    private final BooleanSetting workInGui = addSetting(new BooleanSetting(
            "Work In GUI", "Keep CrystalAura active while non-text GUI/inventory screens are open", true
    ));

    private boolean silentActive;
    private float silentYaw;
    private float silentPitch;

    private int crystalCdTicks;
    private int anchorCdTicks;
    private int coverCdTicks;
    private int pearlCdTicks;
    private int hitPopCdTicks;
    private long lastKnockupHitMs;

    private final Set<Integer> seenThreatCrystalIds = new HashSet<>();
    private final Deque<Long> threatSpawnTimestamps = new ArrayDeque<>();
    private final Map<BlockPos, Long> recentOwnCrystalBases = new HashMap<>();
    private final Map<Integer, TrackedEnemy> trackedEnemies = new HashMap<>();
    private Vec3 lastThreatPos;
    private Vec3 extinguishCenter;
    private long extinguishStartMs;
    private long extinguishUntilMs;
    private long shieldHoldUntilMs;
    private boolean blockingWithShield;
    private int savedShieldHotbar = -1;

    private float lowGroundMoveX;
    private float lowGroundMoveZ;
    private boolean lowGroundMoveActive;

    private static final EquipmentSlot[] ARMOR_SLOTS = {
            EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET
    };
    private static final int[][] HUD_EDGES = {
            {0, 1}, {1, 3}, {3, 2}, {2, 0},
            {4, 5}, {5, 7}, {7, 6}, {6, 4},
            {0, 4}, {1, 5}, {2, 6}, {3, 7}
    };

    private BlockPos highlightPos;
    private String highlightTag = "";
    private long highlightUntilMs;
    private ClientLevel lastLevel;
    private LocalPlayer lastPlayer;

    public CrystalAuraModule() {
        super("crystal_aura", "CrystalAura",
                "Smart CPvP: elevation Crystals, Hit-Pop spam, Anchors, Low-Ground, Pearl-Down, Rapid Shield & Obby Cover",
                Category.COMBAT, Bind.NONE, false, ModuleTier.RAGE);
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

    public boolean hasLowGroundStep() {
        return isEnabled() && lowGroundMoveActive;
    }

    public float getLowGroundMoveX() {
        return lowGroundMoveX;
    }

    public float getLowGroundMoveZ() {
        return lowGroundMoveZ;
    }

    public MultiSelectSetting getFeaturesSetting() {
        return features;
    }

    @Override
    protected void onDisable() {
        Minecraft mc = Minecraft.getInstance();
        releaseShield(mc);
        silentActive = false;
        crystalCdTicks = 0;
        anchorCdTicks = 0;
        coverCdTicks = 0;
        pearlCdTicks = 0;
        hitPopCdTicks = 0;
        lastKnockupHitMs = 0L;
        seenThreatCrystalIds.clear();
        threatSpawnTimestamps.clear();
        recentOwnCrystalBases.clear();
        trackedEnemies.clear();
        lastThreatPos = null;
        extinguishCenter = null;
        extinguishStartMs = 0L;
        extinguishUntilMs = 0L;
        shieldHoldUntilMs = 0L;
        lowGroundMoveActive = false;
        highlightPos = null;
        lastLevel = null;
        lastPlayer = null;
    }

    private void resetWorldState() {
        silentActive = false;
        crystalCdTicks = 0;
        anchorCdTicks = 0;
        coverCdTicks = 0;
        pearlCdTicks = 0;
        hitPopCdTicks = 0;
        lastKnockupHitMs = 0L;
        seenThreatCrystalIds.clear();
        threatSpawnTimestamps.clear();
        recentOwnCrystalBases.clear();
        trackedEnemies.clear();
        lastThreatPos = null;
        extinguishCenter = null;
        extinguishStartMs = 0L;
        extinguishUntilMs = 0L;
        shieldHoldUntilMs = 0L;
        lowGroundMoveActive = false;
        highlightPos = null;
    }

    // ---- Pure testable CPvP decision rules ----

    public static boolean isEnemyAboveObsidian(double enemyY, int obsidianY) {
        return enemyY >= obsidianY + 1.0;
    }

    public static boolean isCrystalHeightValid(
            double enemyY, double enemyVy, boolean enemyOnGround, int obsidianY, boolean recentKnockup
    ) {
        if (enemyY >= obsidianY + 1.0) {
            return true;
        }
        return !enemyOnGround && (enemyY >= obsidianY + 0.45
                || (recentKnockup && (enemyY >= obsidianY + 0.25 || enemyVy > 0.08)));
    }

    public static boolean shouldUseAnchor(
            double selfY, double enemyY, boolean enemyInBlocks, boolean needTerrainDig
    ) {
        return enemyY < selfY - 0.5 || enemyInBlocks || needTerrainDig;
    }

    public static boolean shouldPrioritizeAnchor(
            double selfY, double enemyY, boolean enemyInBlocks, boolean needTerrainDig
    ) {
        return shouldUseAnchor(selfY, enemyY, enemyInBlocks, needTerrainDig);
    }

    public static boolean isOwnCrystalPlacement(
            Map<BlockPos, Long> recentBases, BlockPos crystalFeetPos, long nowMs
    ) {
        if (recentBases == null || recentBases.isEmpty() || crystalFeetPos == null) {
            return false;
        }
        recentBases.entrySet().removeIf(e -> nowMs - e.getValue() > OWN_CRYSTAL_WINDOW_MS);
        return recentBases.containsKey(crystalFeetPos.below()) || recentBases.containsKey(crystalFeetPos);
    }

    public static boolean shouldPearlDown(
            int dropBlocksBelow, double heightAboveEnemy, double minDropHeight, boolean onGround
    ) {
        return !onGround && dropBlocksBelow >= minDropHeight && heightAboveEnemy >= minDropHeight * 0.75;
    }

    public static boolean isRapidCrystalSpam(Deque<Long> spawnTimesMs, long nowMs) {
        if (spawnTimesMs == null) {
            return false;
        }
        while (!spawnTimesMs.isEmpty() && nowMs - spawnTimesMs.peekFirst() > RAPID_WINDOW_MS) {
            spawnTimesMs.pollFirst();
        }
        return spawnTimesMs.size() >= 2;
    }

    /**
     * Checks whether a candidate placement volume overlaps an entity bounding box,
     * including a small desync margin and velocity-predicted future envelope.
     */
    public static boolean doesBoxOverlapEntity(AABB placementBox, AABB entityBox, Vec3 entityVel) {
        if (placementBox == null || entityBox == null) {
            return false;
        }
        if (placementBox.intersects(entityBox.inflate(0.06, 0.02, 0.06))) {
            return true;
        }
        if (entityVel != null && entityVel.lengthSqr() > 1e-6) {
            AABB predicted = entityBox.expandTowards(entityVel.scale(1.5)).inflate(0.06, 0.02, 0.06);
            return placementBox.intersects(predicted);
        }
        return false;
    }

    private static List<AABB> collectNearbyEntityBoxes(ClientLevel level, BlockPos center, double radius) {
        List<AABB> boxes = new ArrayList<>(16);
        double maxSq = (radius + 3.0) * (radius + 3.0);
        double cx = center.getX() + 0.5;
        double cy = center.getY() + 0.5;
        double cz = center.getZ() + 0.5;
        EntityCache cache = EntityCache.getInstance();
        if (cache.isValidFor(level)) {
            List<LivingEntity> living = cache.getLiving();
            for (int i = 0, n = living.size(); i < n; i++) {
                addBoxIfNearby(living.get(i), cx, cy, cz, maxSq, boxes);
            }
            List<EndCrystal> crystals = cache.getEndCrystals();
            for (int i = 0, n = crystals.size(); i < n; i++) {
                addBoxIfNearby(crystals.get(i), cx, cy, cz, maxSq, boxes);
            }
            return boxes;
        }
        for (Entity e : level.entitiesForRendering()) {
            if (e instanceof LivingEntity || e instanceof EndCrystal) {
                addBoxIfNearby(e, cx, cy, cz, maxSq, boxes);
            }
        }
        return boxes;
    }

    private static void addBoxIfNearby(Entity e, double cx, double cy, double cz, double maxSq, List<AABB> boxes) {
        if (!e.isAlive() || e.isSpectator() || e.distanceToSqr(cx, cy, cz) > maxSq) {
            return;
        }
        Vec3 vel = e.getDeltaMovement();
        AABB box = e.getBoundingBox();
        boxes.add(box);
        if (vel.lengthSqr() > 1e-4) {
            boxes.add(box.move(vel));
        }
    }

    private static boolean isBoxBlockedByCachedEntities(AABB box, List<AABB> cachedBoxes) {
        AABB inflated = box.inflate(0.06, 0.02, 0.06);
        for (int i = 0, n = cachedBoxes.size(); i < n; i++) {
            if (cachedBoxes.get(i).intersects(inflated)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isCrystalColumnBlocked(
            ClientLevel level, BlockPos above, LivingEntity target, LocalPlayer self
    ) {
        if (!level.isEmptyBlock(above)) {
            return true;
        }
        AABB crystalBox = new AABB(
                above.getX(), above.getY(), above.getZ(),
                above.getX() + 1.0, above.getY() + 2.0, above.getZ() + 1.0
        );
        if (!level.getEntities(null, crystalBox.inflate(0.06, 0.02, 0.06)).isEmpty()) {
            return true;
        }
        if (target != null && doesBoxOverlapEntity(crystalBox, target.getBoundingBox(), target.getDeltaMovement())) {
            return true;
        }
        if (self != null && doesBoxOverlapEntity(crystalBox, self.getBoundingBox(), self.getDeltaMovement())) {
            return true;
        }
        EntityCache cache = EntityCache.getInstance();
        if (cache.isValidFor(level)) {
            List<LivingEntity> living = cache.getLiving();
            for (int i = 0, n = living.size(); i < n; i++) {
                Entity e = living.get(i);
                if (e.isAlive() && !e.isSpectator()
                        && doesBoxOverlapEntity(crystalBox, e.getBoundingBox(), e.getDeltaMovement())) {
                    return true;
                }
            }
            List<EndCrystal> crystals = cache.getEndCrystals();
            for (int i = 0, n = crystals.size(); i < n; i++) {
                Entity e = crystals.get(i);
                if (e.isAlive() && doesBoxOverlapEntity(crystalBox, e.getBoundingBox(), e.getDeltaMovement())) {
                    return true;
                }
            }
            return false;
        }
        for (Entity e : level.entitiesForRendering()) {
            if (e.isAlive() && !e.isSpectator()
                    && doesBoxOverlapEntity(crystalBox, e.getBoundingBox(), e.getDeltaMovement())) {
                return true;
            }
        }
        return false;
    }

    private static boolean isBlockPosBlockedByEntities(
            ClientLevel level, BlockPos pos, LivingEntity target, LocalPlayer self
    ) {
        AABB blockBox = new AABB(pos);
        if (target != null && doesBoxOverlapEntity(blockBox, target.getBoundingBox(), target.getDeltaMovement())) {
            return true;
        }
        if (self != null && doesBoxOverlapEntity(blockBox, self.getBoundingBox(), self.getDeltaMovement())) {
            return true;
        }
        for (Entity e : level.getEntities(null, blockBox.inflate(0.5))) {
            if (e.isAlive() && !e.isSpectator() && (e instanceof LivingEntity || e instanceof EndCrystal)
                    && doesBoxOverlapEntity(blockBox, e.getBoundingBox(), e.getDeltaMovement())) {
                return true;
            }
        }
        return false;
    }

    private static double estimateSelfDamage(
            ClientLevel level, LocalPlayer player, Vec3 expPos, float power, BlockPos ignoredPos
    ) {
        if (player.isCreative() || player.getAbilities().invulnerable || player.isInvulnerable()) {
            return 0.0;
        }
        return estimateDamage(level, player, expPos, power, ignoredPos);
    }

    public static boolean shouldTriggerKillExtinguish(
            boolean wasTracked, boolean isAlive, float health, int deathTime, boolean vanishedNearbyWithFireOrLoot
    ) {
        if (!wasTracked) {
            return false;
        }
        return !isAlive || health <= 0.0f || deathTime > 0 || vanishedNearbyWithFireOrLoot;
    }

    public static double scoreFireExtinguishTarget(
            double distToClosestItemSq, double distToDeathCenterSq, double distToPlayerEyeSq
    ) {
        double itemUrgency = distToClosestItemSq <= LOOT_URGENT_RADIUS_SQ
                ? (120.0 - distToClosestItemSq * 15.0)
                : (Double.isFinite(distToClosestItemSq) ? Math.max(0.0, 20.0 - distToClosestItemSq) : 0.0);
        return itemUrgency - distToDeathCenterSq * 0.65 - distToPlayerEyeSq * 0.25;
    }

    // ---- Smooth Silent Rotation Math ----

    public static float[] computeLookAngles(Vec3 from, Vec3 to) {
        double dx = to.x - from.x;
        double dy = to.y - from.y;
        double dz = to.z - from.z;
        double horiz = Math.hypot(dx, dz);
        float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
        float pitch = (float) Math.toDegrees(-Math.atan2(dy, Math.max(1e-5, horiz)));
        return new float[]{Mth.wrapDegrees(yaw), Mth.clamp(pitch, -90.0f, 90.0f)};
    }

    public static float[] stepSmoothRotation(
            float curYaw, float curPitch, float tgtYaw, float tgtPitch,
            float maxDegPerTick, float smoothnessValue, double mouseSens
    ) {
        float dYaw = Mth.wrapDegrees(tgtYaw - curYaw);
        float dPitch = Mth.clamp(tgtPitch, -90.0f, 90.0f) - curPitch;
        float damp = Mth.clamp(1.0f - smoothnessValue * 0.72f, 0.16f, 1.0f);
        float stepYaw = dYaw * damp;
        float stepPitch = dPitch * damp;

        float stepMag = (float) Math.hypot(stepYaw, stepPitch);
        float cap = Math.max(5.0f, maxDegPerTick);
        if (stepMag > cap && stepMag > 1e-4f) {
            float k = cap / stepMag;
            stepYaw *= k;
            stepPitch *= k;
        }

        double s = Mth.clamp(mouseSens, 0.05, 2.0) * 0.6 + 0.2;
        double gcd = s * s * s * 1.2;
        if (gcd > 1e-5) {
            stepYaw = (float) (Math.round(stepYaw / gcd) * gcd);
            stepPitch = (float) (Math.round(stepPitch / gcd) * gcd);
        }

        float nextYaw = curYaw + stepYaw;
        float nextPitch = Mth.clamp(curPitch + stepPitch, -90.0f, 90.0f);
        return new float[]{nextYaw, nextPitch};
    }

    public static boolean isRotationSyncedForAction(
            float sentYaw,
            float sentPitch,
            float nextYaw,
            float nextPitch,
            float desiredYaw,
            float desiredPitch,
            float maxErrorDeg
    ) {
        float curErrYaw = Math.abs(Mth.wrapDegrees(desiredYaw - nextYaw));
        float curErrPitch = Math.abs(desiredPitch - nextPitch);
        float sentErrYaw = Math.abs(Mth.wrapDegrees(desiredYaw - sentYaw));
        float sentErrPitch = Math.abs(desiredPitch - sentPitch);
        return curErrYaw <= maxErrorDeg
                && curErrPitch <= maxErrorDeg
                && sentErrYaw <= maxErrorDeg + 4.0f
                && sentErrPitch <= maxErrorDeg + 4.0f;
    }

    public static boolean isFaceVisibleFromEye(Vec3 eye, BlockPos blockPos, Direction face) {
        if (eye == null || blockPos == null || face == null) {
            return false;
        }
        Vec3 faceCenter = Vec3.atCenterOf(blockPos)
                .add(Vec3.atLowerCornerOf(face.getUnitVec3i()).scale(0.5));
        Vec3 toEye = eye.subtract(faceCenter);
        Vec3 normal = Vec3.atLowerCornerOf(face.getUnitVec3i());
        return toEye.dot(normal) > 0.02;
    }

    private double blockReach(LocalPlayer player) {
        return Math.min(placeRange.get(), player.blockInteractionRange());
    }

    static boolean matchesBlockHit(HitResult result, Vec3 eye, double reach, BlockPos pos, Direction face) {
        return result instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK
                && !hit.isInside() && hit.getBlockPos().equals(pos) && hit.getDirection() == face
                && eye.distanceToSqr(hit.getLocation()) <= reach * reach;
    }

    // Intersect the outline itself. A face pointing toward the eye can still be hidden behind a block.
    private static BlockHitResult traceFace(LocalPlayer player, Vec3 eye, BlockPos pos, Direction face, double reach) {
        if (!isFaceVisibleFromEye(eye, pos, face)) return null;
        Vec3 normal = Vec3.atLowerCornerOf(face.getUnitVec3i());
        Vec3 aim = Vec3.atCenterOf(pos).add(normal.scale(0.5));
        Vec3 end = aim.add(aim.subtract(eye).normalize().scale(0.501));
        BlockHitResult hit = player.level().clip(new ClipContext(
                eye, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
        return matchesBlockHit(hit, eye, reach, pos, face) ? hit : null;
    }

    static BlockHitResult findVisibleHit(LocalPlayer player, BlockPos pos, double reach, boolean support) {
        Vec3 eye = player.getEyePosition();
        if (support) {
            BlockState state = player.level().getBlockState(pos);
            if (!state.isAir() && state.canBeReplaced()) {
                // Short grass is itself the first outline hit. A block item replaces it in place.
                BlockHitResult direct = player.level().clip(new ClipContext(eye, Vec3.atCenterOf(pos),
                        ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
                if (matchesBlockHit(direct, eye, reach, pos, direct.getDirection())) return direct;
            }
        }
        BlockHitResult best = null;
        double bestDistance = Double.POSITIVE_INFINITY;
        for (Direction face : Direction.values()) {
            BlockPos clicked = support ? pos.relative(face.getOpposite()) : pos;
            if (support) {
                BlockState state = player.level().getBlockState(clicked);
                if (state.canBeReplaced() || state.getCollisionShape(player.level(), clicked).isEmpty()) continue;
            }
            BlockHitResult hit = traceFace(player, eye, clicked, face, reach);
            if (hit == null) continue;
            if (!support && face == Direction.UP) return hit;
            double distance = eye.distanceToSqr(hit.getLocation());
            if (distance < bestDistance) {
                best = hit;
                bestDistance = distance;
            }
        }
        return best;
    }

    // ---- Vanilla Explosion Damage Math ----

    public static double calculateRawExplosionDamage(double dist, float power, double exposure) {
        double doubleRadius = power * 2.0;
        if (dist >= doubleRadius || exposure <= 0.0) {
            return 0.0;
        }
        double impact = (1.0 - (dist / doubleRadius)) * exposure;
        return (impact * impact + impact) * 7.0 * power + 1.0;
    }

    public static double applyArmorAndProtection(double rawDamage, double armor, double toughness, int epf) {
        if (rawDamage <= 0.0) {
            return 0.0;
        }
        double f = Math.max(armor / 5.0, armor - (4.0 * rawDamage) / (toughness + 8.0));
        double clampedArmor = Mth.clamp((float) f, 0.0f, 20.0f);
        double afterArmor = rawDamage * (1.0 - clampedArmor / 25.0);
        int cappedEpf = Math.min(20, Math.max(0, epf));
        return CombatRules.getDamageAfterMagicAbsorb((float) afterArmor, (float) cappedEpf);
    }

    // ---- Main Tick Loop ----

    @Override
    public void onTick(Minecraft mc) {
        lowGroundMoveActive = false;
        if (mc == null || mc.player == null || mc.level == null || mc.gameMode == null || !mc.player.isAlive()) {
            releaseShield(mc);
            resetWorldState();
            lastLevel = null;
            lastPlayer = null;
            return;
        }
        LocalPlayer player = mc.player;
        ClientLevel level = mc.level;
        if (player != lastPlayer || level != lastLevel) {
            releaseShield(mc);
            resetWorldState();
            lastPlayer = player;
            lastLevel = level;
        }

        FreecamModule freecam = ModuleManager.getInstance().getFreecam();
        if (player.isSpectator() || mc.gameMode.isDestroying()
                || Module.isScreenBlocking(mc, workInGui.get())
                || AutoSwapModule.isWheelActive()
                || EmotesModule.isWheelActive()
                || (freecam != null && freecam.isEnabled())
                || (player.isUsingItem() && !blockingWithShield)) {
            releaseShield(mc);
            relaxSilentRotation(player, mc);
            return;
        }
        if (crystalCdTicks > 0) crystalCdTicks--;
        if (anchorCdTicks > 0) anchorCdTicks--;
        if (coverCdTicks > 0) coverCdTicks--;
        if (pearlCdTicks > 0) pearlCdTicks--;
        if (hitPopCdTicks > 0) hitPopCdTicks--;

        long now = System.currentTimeMillis();

        trackNearbyCrystalThreat(player, level, now);
        trackEnemyDeaths(player, level, now);
        LivingEntity target = findBestTarget(player, level);

        if (features.isSelected(FEAT_LOW_GROUND)) {
            updateLowGroundNudge(player, level, target);
        }

        // Rule 5: Rapid crystal spam -> Shield toward threat or Obsidian feet cover
        if (features.isSelected(FEAT_RAPID_SHIELD) && handleRapidCrystalDefense(mc, player, level, now)) {
            return;
        }
        releaseShield(mc);

        if (target == null) {
            if (features.isSelected(FEAT_EXTINGUISH)
                    && tryExtinguishPostKillFire(mc, player, level, now, false) != ActionStatus.NONE) {
                return;
            }
            relaxSilentRotation(player, mc);
            return;
        }

        // Rule 4: Too high above drop/enemy -> silently look straight down and throw pearl
        if (features.isSelected(FEAT_PEARL_DOWN) && handlePearlDown(mc, player, level, target)) {
            return;
        }

        // Post-Kill Loot Protection: Urgent fire extinguish right under dropped items even if another target is near
        if (features.isSelected(FEAT_EXTINGUISH)
                && tryExtinguishPostKillFire(mc, player, level, now, true) != ActionStatus.NONE) {
            return;
        }

        // Rule 6: Proactive Obsidian feet cover when close enemy poses explosion threat
        if (features.isSelected(FEAT_OBBY_COVER) && coverCdTicks == 0) {
            ActionStatus coverStatus = tryPlaceProactiveObbyCover(mc, player, level, target, now);
            if (coverStatus != ActionStatus.NONE) {
                if (coverStatus == ActionStatus.ACTED) {
                    coverCdTicks = 10;
                }
                return;
            }
        }

        // Rule 1 + Break: Always detonate any safe/effective End Crystal immediately
        if (features.isSelected(FEAT_CRYSTALS) && crystalCdTicks == 0) {
            ActionStatus brk = tryBreakBestCrystal(mc, player, level, target);
            if (brk != ActionStatus.NONE) {
                if (brk == ActionStatus.ACTED) {
                    crystalCdTicks = crystalDelay.getInt();
                }
                return;
            }
        }

        // Rule 2: Prioritize Respawn Anchor when enemy is lower, boxed in blocks, or terrain dig is needed
        boolean enemyInBlocks = isEnemyInBlocks(level, target);
        boolean needDig = isStuckHighAboveTarget(level, player, target);
        boolean anchorReady = features.isSelected(FEAT_ANCHORS)
                && !level.dimension().equals(Level.NETHER)
                && anchorCdTicks == 0;
        if (anchorReady && shouldPrioritizeAnchor(player.getY(), target.getY(), enemyInBlocks, needDig)) {
            ActionStatus anc = tryExecuteAnchorCombat(mc, player, level, target, enemyInBlocks || needDig);
            if (anc != ActionStatus.NONE) {
                if (anc == ActionStatus.ACTED) {
                    anchorCdTicks = anchorDelay.getInt();
                }
                return;
            }
        }

        // Rule 1 + Knockup Combo: Place Crystal on obsidian >=1 block below enemy (or airborne from Hit-Pop)
        if (features.isSelected(FEAT_CRYSTALS) && crystalCdTicks == 0) {
            ActionStatus plc = tryPlaceBestCrystal(mc, player, level, target, now);
            if (plc != ActionStatus.NONE) {
                if (plc == ActionStatus.ACTED) {
                    crystalCdTicks = crystalDelay.getInt();
                }
                return;
            }
        }

        // Periodic Hit-Pop: Strike enemy upward so crystals can be spammed while target is airborne
        if (features.isSelected(FEAT_HIT_POP)) {
            ActionStatus pop = tryHitPopEnemy(mc, player, level, target, now);
            if (pop != ActionStatus.NONE) {
                if (pop == ActionStatus.ACTED) {
                    hitPopCdTicks = 14;
                }
                return;
            }
        }

        // Anchor Fallback: dig/blast grounded enemy even if no crystals or obsidian are available
        if (anchorReady) {
            ActionStatus anc = tryExecuteAnchorCombat(mc, player, level, target, true);
            if (anc != ActionStatus.NONE) {
                if (anc == ActionStatus.ACTED) {
                    anchorCdTicks = anchorDelay.getInt();
                }
                return;
            }
        }

        relaxSilentRotation(player, mc);
    }

    // ---- Post-Kill Fire Extinguish (Save Dropped Loot) ----

    public void onExternalKillConfirmed(Vec3 deathPos) {
        if (!isEnabled() || !features.isSelected(FEAT_EXTINGUISH) || deathPos == null) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null || mc.level == null) {
            return;
        }
        if (deathPos.distanceToSqr(mc.player.position()) <= 11.0 * 11.0
                && (hasNearbyDroppedItem(mc.level, deathPos, 4.5) || hasNearbyFireBlock(mc.level, deathPos, 4))) {
            triggerPostKillExtinguish(deathPos, System.currentTimeMillis());
        }
    }

    // The singleplayer practice bot is a Mannequin (Avatar), not a Player.
    private static Iterable<? extends Entity> targetCandidates(ClientLevel level) {
        EntityCache cache = EntityCache.getInstance();
        return cache.isValidFor(level) ? cache.getLiving() : level.entitiesForRendering();
    }

    private static boolean isTargetAvatar(Avatar avatar) {
        return avatar instanceof Player || FakePlayerModule.isFakePlayer(avatar);
    }

    private void trackEnemyDeaths(LocalPlayer player, ClientLevel level, long now) {
        for (Entity e : targetCandidates(level)) {
            if (!(e instanceof Avatar living) || !isTargetAvatar(living) || living == player
                    || FriendManager.getInstance().isFriend(living)) {
                continue;
            }
            int id = living.getId();
            TrackedEnemy prev = trackedEnemies.get(id);
            if (living.isSpectator()) {
                if (prev != null) {
                    boolean nearby = prev.lastPos().distanceToSqr(player.position()) <= 11.0 * 11.0;
                    boolean hasFireOrLoot = nearby && (hasNearbyDroppedItem(level, prev.lastPos(), 4.5)
                            || hasNearbyFireBlock(level, prev.lastPos(), 4));
                    if (hasFireOrLoot) {
                        triggerPostKillExtinguish(prev.lastPos(), now);
                    }
                    trackedEnemies.remove(id);
                }
                continue;
            }
            boolean wasTracked = prev != null;
            if (wasTracked && prev.lastPos().distanceToSqr(living.position()) >= 14.0 * 14.0) {
                boolean nearby = prev.lastPos().distanceToSqr(player.position()) <= 11.0 * 11.0;
                boolean hasFireOrLoot = nearby && (hasNearbyDroppedItem(level, prev.lastPos(), 4.5)
                        || hasNearbyFireBlock(level, prev.lastPos(), 4));
                if (shouldTriggerKillExtinguish(true, true, 1.0f, 0, hasFireOrLoot)) {
                    triggerPostKillExtinguish(prev.lastPos(), now);
                    trackedEnemies.remove(id);
                    continue;
                }
            }
            if (shouldTriggerKillExtinguish(wasTracked, living.isAlive(), living.getHealth(), living.deathTime, false)) {
                trackedEnemies.remove(id);
                triggerPostKillExtinguish(living.position(), now);
                continue;
            }
            if (living.isAlive() && living.getHealth() > 0.0f && living.deathTime == 0
                    && player.distanceToSqr(living) <= 14.0 * 14.0) {
                trackedEnemies.put(id, new TrackedEnemy(living.position(), now));
            }
        }

        Iterator<Map.Entry<Integer, TrackedEnemy>> it = trackedEnemies.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<Integer, TrackedEnemy> entry = it.next();
            TrackedEnemy prev = entry.getValue();
            if (prev.lastSeenMs() == now) {
                continue;
            }
            if (now - prev.lastSeenMs() > 2500L) {
                it.remove();
                continue;
            }
            if (level.getEntity(entry.getKey()) == null) {
                boolean nearby = prev.lastPos().distanceToSqr(player.position()) <= 11.0 * 11.0;
                boolean hasFireOrLoot = nearby && (hasNearbyDroppedItem(level, prev.lastPos(), 4.5)
                        || hasNearbyFireBlock(level, prev.lastPos(), 4));
                if (shouldTriggerKillExtinguish(true, true, 1.0f, 0, hasFireOrLoot)) {
                    triggerPostKillExtinguish(prev.lastPos(), now);
                }
                it.remove();
            }
        }
    }

    private void triggerPostKillExtinguish(Vec3 deathPos, long now) {
        extinguishCenter = deathPos;
        extinguishStartMs = now;
        extinguishUntilMs = now + POST_KILL_EXTINGUISH_MS;
    }

    private ActionStatus tryExtinguishPostKillFire(
            Minecraft mc, LocalPlayer player, ClientLevel level, long now, boolean urgentLootOnly
    ) {
        if (extinguishCenter == null || now > extinguishUntilMs) {
            extinguishCenter = null;
            return ActionStatus.NONE;
        }
        if (player.position().distanceToSqr(extinguishCenter) > 10.0 * 10.0) {
            extinguishCenter = null;
            return ActionStatus.NONE;
        }

        List<Vec3> itemPositions = new ArrayList<>();
        EntityCache cache = EntityCache.getInstance();
        Iterable<? extends Entity> items = cache.isValidFor(level)
                ? cache.getItems()
                : level.entitiesForRendering();
        for (Entity e : items) {
            if (e instanceof ItemEntity item && item.isAlive()
                    && item.position().distanceToSqr(extinguishCenter) <= 6.5 * 6.5) {
                itemPositions.add(item.position());
            }
        }

        BlockPos origin = BlockPos.containing(extinguishCenter);
        int radius = (int) Math.ceil(EXTINGUISH_RADIUS);
        double range = blockReach(player);
        double rangeSq = range * range;
        Vec3 eye = player.getEyePosition();

        BlockPos bestFire = null;
        double bestScore = Double.NEGATIVE_INFINITY;
        BlockPos.MutableBlockPos mutPos = new BlockPos.MutableBlockPos();

        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                for (int dy = -3; dy <= 3; dy++) {
                    mutPos.set(origin.getX() + dx, origin.getY() + dy, origin.getZ() + dz);
                    BlockState st = level.getBlockState(mutPos);
                    if (!st.is(Blocks.FIRE) && !st.is(Blocks.SOUL_FIRE)) {
                        continue;
                    }
                    BlockPos pos = mutPos.immutable();
                    Vec3 aim = new Vec3(pos.getX() + 0.5, pos.getY() + 0.18, pos.getZ() + 0.5);
                    double eyeDistSq = eye.distanceToSqr(aim);
                    if (eyeDistSq > rangeSq) {
                        continue;
                    }
                    double closestItemSq = Double.POSITIVE_INFINITY;
                    for (Vec3 itemPos : itemPositions) {
                        double dSq = aim.distanceToSqr(itemPos);
                        if (dSq < closestItemSq) {
                            closestItemSq = dSq;
                        }
                    }
                    if (urgentLootOnly && closestItemSq > LOOT_URGENT_RADIUS_SQ) {
                        continue;
                    }
                    double score = scoreFireExtinguishTarget(
                            closestItemSq, aim.distanceToSqr(extinguishCenter), eyeDistSq);
                    if (score > bestScore) {
                        bestScore = score;
                        bestFire = pos;
                    }
                }
            }
        }

        if (bestFire == null) {
            if (!urgentLootOnly && now - extinguishStartMs >= POST_KILL_MIN_SCAN_MS) {
                extinguishCenter = null;
            }
            return ActionStatus.NONE;
        }

        Vec3 aimPoint = new Vec3(bestFire.getX() + 0.5, bestFire.getY() + 0.18, bestFire.getZ() + 0.5);
        setHighlight(bestFire, "FIRE");
        if (!stepSilentToward(mc, player, eye, aimPoint)) {
            return ActionStatus.ROTATING;
        }

        Direction hitFace = Direction.UP;
        BlockPos below = bestFire.below();
        if (level.getBlockState(below).getCollisionShape(level, below).isEmpty()) {
            for (Direction d : Direction.Plane.HORIZONTAL) {
                BlockPos side = bestFire.relative(d);
                if (!level.getBlockState(side).getCollisionShape(level, side).isEmpty()) {
                    hitFace = d.getOpposite();
                    break;
                }
            }
        }

        BlockPos finalFire = bestFire;
        Direction finalFace = hitFace;
        int prevSlot = player.getInventory().getSelectedSlot();
        int altSlot = (player.isCreative() && player.getMainHandItem().is(ItemTags.SWORDS))
                ? findNonSwordSlot(player.getInventory()) : -1;
        if (altSlot >= 0) {
            player.getInventory().setSelectedSlot(altSlot);
        }
        try {
            return withSilentPacketRotation(player, () -> {
                if (!mc.gameMode.startDestroyBlock(finalFire, finalFace)) return ActionStatus.NONE;
                swingMainHand(player);
                return ActionStatus.ACTED;
            });
        } finally {
            if (altSlot >= 0) {
                player.getInventory().setSelectedSlot(prevSlot);
            }
        }
    }

    private static boolean hasNearbyDroppedItem(ClientLevel level, Vec3 center, double radius) {
        double rSq = radius * radius;
        EntityCache cache = EntityCache.getInstance();
        Iterable<? extends Entity> items = cache.isValidFor(level)
                ? cache.getItems()
                : level.entitiesForRendering();
        for (Entity e : items) {
            if (e instanceof ItemEntity item && item.isAlive() && item.position().distanceToSqr(center) <= rSq) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasNearbyFireBlock(ClientLevel level, Vec3 center, int radius) {
        BlockPos origin = BlockPos.containing(center);
        BlockPos.MutableBlockPos mutPos = new BlockPos.MutableBlockPos();
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                for (int dy = -2; dy <= 2; dy++) {
                    mutPos.set(origin.getX() + dx, origin.getY() + dy, origin.getZ() + dz);
                    BlockState st = level.getBlockState(mutPos);
                    if (st.is(Blocks.FIRE) || st.is(Blocks.SOUL_FIRE)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private static int findNonSwordSlot(Inventory inv) {
        for (int s = 0; s < 9; s++) {
            if (!inv.getItem(s).is(ItemTags.SWORDS)) {
                return s;
            }
        }
        return -1;
    }

    // ---- Rule 5: Rapid Spam Shield / Obsidian Fallback ----

    private void trackNearbyCrystalThreat(LocalPlayer player, ClientLevel level, long now) {
        EntityCache cache = EntityCache.getInstance();
        Iterable<? extends Entity> crystals = cache.isValidFor(level)
                ? cache.getEndCrystals()
                : level.entitiesForRendering();
        for (Entity e : crystals) {
            if (!(e instanceof EndCrystal crystal) || !crystal.isAlive()) {
                continue;
            }
            if (isOwnCrystalPlacement(recentOwnCrystalBases, crystal.blockPosition(), now)) {
                continue;
            }
            if (player.distanceToSqr(crystal) <= RAPID_THREAT_RANGE_SQ && seenThreatCrystalIds.add(crystal.getId())) {
                threatSpawnTimestamps.addLast(now);
                lastThreatPos = crystal.position();
            }
        }
        if (!seenThreatCrystalIds.isEmpty()) {
            seenThreatCrystalIds.removeIf(id -> level.getEntity(id) == null);
        }
        if (isRapidCrystalSpam(threatSpawnTimestamps, now)) {
            shieldHoldUntilMs = now + 950L;
        } else if (now > shieldHoldUntilMs && threatSpawnTimestamps.isEmpty()) {
            lastThreatPos = null;
        }
    }

    private boolean handleRapidCrystalDefense(Minecraft mc, LocalPlayer player, ClientLevel level, long now) {
        if (now > shieldHoldUntilMs || lastThreatPos == null) {
            return false;
        }
        if (player.getHealth() + player.getAbsorptionAmount() <= 4.0f) {
            return false;
        }

        int shieldSlot = findAvailableItemSlot(player, Items.SHIELD);
        boolean offhandShield = player.getOffhandItem().is(Items.SHIELD)
                && !player.getCooldowns().isOnCooldown(player.getOffhandItem());
        if (offhandShield || shieldSlot >= 0) {
            Vec3 eye = player.getEyePosition();
            if (stepSilentToward(mc, player, eye, lastThreatPos.add(0.0, 0.5, 0.0))) {
                InteractionHand hand = offhandShield ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
                if (!offhandShield && player.getInventory().getSelectedSlot() != shieldSlot) {
                    if (savedShieldHotbar < 0) {
                        savedShieldHotbar = player.getInventory().getSelectedSlot();
                    }
                    player.getInventory().setSelectedSlot(shieldSlot);
                }
                if (mc.options != null) {
                    mc.options.keyUse.setDown(true);
                }
                if (!blockingWithShield) {
                    withSilentPacketRotation(player, () -> mc.gameMode.useItem(player, hand));
                    blockingWithShield = true;
                }
                setHighlight(BlockPos.containing(lastThreatPos), "SHIELD");
                return true;
            }
            return true;
        }

        if (coverCdTicks == 0) {
            BlockPos coverPos = findCoverBlockToward(player, level, lastThreatPos);
            if (coverPos != null && findHotbarItem(player.getInventory(), Items.OBSIDIAN) >= 0) {
                ActionStatus st = silentPlaceBlock(mc, player, level, coverPos, Items.OBSIDIAN);
                if (st != ActionStatus.NONE) {
                    if (st == ActionStatus.ACTED) {
                        coverCdTicks = 4;
                    }
                    setHighlight(coverPos, "COVER");
                    return true;
                }
            }
        }
        return false;
    }

    private void releaseShield(Minecraft mc) {
        if (!blockingWithShield) {
            savedShieldHotbar = -1;
            return;
        }
        blockingWithShield = false;
        if (mc != null && mc.options != null) {
            mc.options.keyUse.setDown(false);
        }
        if (mc != null && mc.player != null && mc.gameMode != null) {
            if (mc.player.isUsingItem() && mc.player.getUseItem().is(Items.SHIELD)) {
                mc.gameMode.releaseUsingItem(mc.player);
            }
            if (savedShieldHotbar >= 0 && savedShieldHotbar < 9) {
                mc.player.getInventory().setSelectedSlot(savedShieldHotbar);
            }
        }
        savedShieldHotbar = -1;
    }

    // ---- Rule 4: Pearl Straight Down ----

    private boolean handlePearlDown(Minecraft mc, LocalPlayer player, ClientLevel level, LivingEntity target) {
        if (pearlCdTicks > 0 || player.onGround() || player.isInWater() || player.isFallFlying()) {
            return false;
        }
        int pearlSlot = findAvailableItemSlot(player, Items.ENDER_PEARL);
        if (pearlSlot < 0) {
            return false;
        }
        int dropBelow = measureDropBelow(level, player.blockPosition());
        double heightAboveEnemy = player.getY() - target.getY();
        if (!shouldPearlDown(dropBelow, heightAboveEnemy, pearlDropHeight.get(), false)) {
            return false;
        }

        float targetPitch = 89.5f;
        float[] next = stepSmooth(mc, player, player.getYRot(), targetPitch);
        silentActive = true;
        silentYaw = next[0];
        silentPitch = next[1];
        setHighlight(player.blockPosition().below(Math.min(dropBelow, 6)), "PEARL");

        if (Math.abs(targetPitch - silentPitch) <= 3.0f
                && (!SilentRotationManager.hasLastPacketRotation()
                || Math.abs(targetPitch - SilentRotationManager.getLastPacketPitch()) <= 6.0f)) {
            int prev = player.getInventory().getSelectedSlot();
            player.getInventory().setSelectedSlot(pearlSlot);
            try {
                withSilentPacketRotation(player, () -> mc.gameMode.useItem(player, InteractionHand.MAIN_HAND));
                pearlCdTicks = 25;
            } finally {
                player.getInventory().setSelectedSlot(prev);
            }
        }
        return true;
    }

    private static int measureDropBelow(ClientLevel level, BlockPos start) {
        int drop = 0;
        BlockPos.MutableBlockPos p = start.mutable();
        for (int i = 1; i <= 24; i++) {
            p.setY(start.getY() - i);
            if (!level.getBlockState(p).getCollisionShape(level, p).isEmpty() || !level.getFluidState(p).isEmpty()) {
                break;
            }
            drop++;
        }
        return drop;
    }

    // ---- Rule 6: Proactive Obsidian Cover ----

    private ActionStatus tryPlaceProactiveObbyCover(
            Minecraft mc, LocalPlayer player, ClientLevel level, LivingEntity target, long now
    ) {
        boolean enemyThreat = now <= shieldHoldUntilMs
                || target.getMainHandItem().is(Items.END_CRYSTAL)
                || target.getOffhandItem().is(Items.END_CRYSTAL)
                || target.getMainHandItem().is(Items.RESPAWN_ANCHOR)
                || target.getMainHandItem().is(Items.OBSIDIAN);
        if (!enemyThreat || player.distanceToSqr(target) > 7.5 * 7.5) {
            return ActionStatus.NONE;
        }
        if (findHotbarItem(player.getInventory(), Items.OBSIDIAN) < 0) {
            return ActionStatus.NONE;
        }
        BlockPos coverPos = findCoverBlockToward(player, level, target.position());
        if (coverPos == null) {
            return ActionStatus.NONE;
        }
        ActionStatus st = silentPlaceBlock(mc, player, level, coverPos, Items.OBSIDIAN);
        if (st != ActionStatus.NONE) {
            setHighlight(coverPos, "COVER");
        }
        return st;
    }

    private static BlockPos findCoverBlockToward(LocalPlayer player, ClientLevel level, Vec3 threatPos) {
        Vec3 diff = threatPos.subtract(player.position());
        Direction dir = Direction.getApproximateNearest(diff.x, 0.0, diff.z);
        BlockPos footPos = player.blockPosition().relative(dir);
        if (!level.getBlockState(footPos).canBeReplaced()) {
            return null;
        }
        if (isBlockPosBlockedByEntities(level, footPos, null, player)) {
            return null;
        }
        if (player.position().distanceToSqr(Vec3.atCenterOf(footPos)) > 4.5 * 4.5) {
            return null;
        }
        return footPos;
    }

    // ---- Rule 1: Break & Place Crystals (Enemy 1+ above Obsidian OR airborne from Hit-Pop) ----

    private ActionStatus tryBreakBestCrystal(
            Minecraft mc, LocalPlayer player, ClientLevel level, LivingEntity target
    ) {
        double maxR = Math.min(breakRange.get(), player.entityInteractionRange());
        double minDmg = effectiveMinDamage(target);
        double maxSelf = maxSelfDamage.get();
        boolean antiSuicide = features.isSelected(FEAT_ANTI_SUICIDE);

        EndCrystal best = null;
        double bestScore = Double.NEGATIVE_INFINITY;
        double bestEnemyDmg = 0.0;

        Vec3 eye = player.getEyePosition();
        DefenseStats targetStats = DefenseStats.of(target);
        DefenseStats selfStats = DefenseStats.of(player);
        EntityCache cache = EntityCache.getInstance();
        Iterable<? extends Entity> crystals = cache.isValidFor(level)
                ? cache.getEndCrystals()
                : level.entitiesForRendering();
        for (Entity e : crystals) {
            if (!(e instanceof EndCrystal crystal) || !crystal.isAlive()) {
                continue;
            }
            if (TriggerBotModule.distanceToBox(eye, crystal.getBoundingBox()) > maxR
                    || !hasOpenAttackPath(player, crystal)) {
                continue;
            }
            double obbyY = Math.floor(crystal.getY()) - 1.0;
            Vec3 expPos = crystal.position().add(0.0, 0.12, 0.0);
            double enemyDmg = estimateDamage(level, target, expPos, CRYSTAL_POWER, null, targetStats);
            double selfDmg = player.isCreative() || player.getAbilities().invulnerable || player.isInvulnerable()
                    ? 0.0
                    : estimateDamage(level, player, expPos, CRYSTAL_POWER, null, selfStats);
            if (!isDamageSafeAndEffective(player, enemyDmg, selfDmg, minDmg, maxSelf, antiSuicide)) {
                continue;
            }
            double elevationBonus = target.getY() >= obbyY + 1.0 ? 2.5 : 0.0;
            double score = enemyDmg - selfDmg * 0.45 + elevationBonus;
            if (score > bestScore) {
                bestScore = score;
                best = crystal;
                bestEnemyDmg = enemyDmg;
            }
        }
        if (best == null) {
            return ActionStatus.NONE;
        }

        Vec3 aimPoint = SilentRotationManager.closestPointOnBox(eye, best.getBoundingBox().deflate(0.05));
        setHighlight(best.blockPosition(), String.format(Locale.ROOT, "%.1f HP", bestEnemyDmg));
        if (!stepSilentToward(mc, player, eye, aimPoint)) return ActionStatus.ROTATING;
        return attackPickedEntity(mc, player, best, maxR);
    }

    static boolean hasOpenAttackPath(LocalPlayer player, Entity target) {
        Vec3 eye = player.getEyePosition();
        AABB box = target.getBoundingBox();
        if (box.contains(eye)) return true;
        Vec3 point = target instanceof EndCrystal
                ? SilentRotationManager.closestPointOnBox(eye, box.deflate(0.05))
                : target.position().add(0, target.getBbHeight() * 0.58, 0);
        Vec3 entry = box.clip(eye, point).orElse(point);
        return player.level().clip(new ClipContext(eye, entry, ClipContext.Block.OUTLINE,
                ClipContext.Fluid.NONE, player)).getType() == HitResult.Type.MISS;
    }

    private ActionStatus attackPickedEntity(Minecraft mc, LocalPlayer player, Entity target, double reach) {
        return withSilentPacketRotation(player, () -> {
            HitResult result = player.raycastHitResult(1.0f, player);
            if (!(result instanceof EntityHitResult hit) || hit.getEntity() != target
                    || player.getEyePosition().distanceToSqr(hit.getLocation()) > reach * reach) {
                return ActionStatus.ROTATING;
            }
            mc.gameMode.attack(player, target);
            swingMainHand(player);
            return ActionStatus.ACTED;
        });
    }

    static boolean canReachCrystal(Vec3 eye, double x, double y, double z, double reach) {
        // A ray starting on the boundary of the crystal can miss it entirely.
        // Require a little room to aim inside the box without exceeding the configured reach.
        double dx = Math.abs(eye.x - x);
        double dy = Math.abs(eye.y - (y + 1));
        double dz = Math.abs(eye.z - z);
        if (Math.max(dx, Math.max(dy, dz)) <= 1.0) return false;
        dx = Math.max(0, dx - .95);
        dy = Math.max(0, dy - .95);
        dz = Math.max(0, dz - .95);
        return dx * dx + dy * dy + dz * dz <= reach * reach;
    }

    private ActionStatus tryPlaceBestCrystal(
            Minecraft mc, LocalPlayer player, ClientLevel level, LivingEntity target, long now
    ) {
        int crystalSlot = findHotbarItem(player.getInventory(), Items.END_CRYSTAL);
        if (crystalSlot < 0) {
            return ActionStatus.NONE;
        }
        boolean hasObby = findHotbarItem(player.getInventory(), Items.OBSIDIAN) >= 0;
        double attackReach = Math.min(breakRange.get(), player.entityInteractionRange());
        double range = blockReach(player);
        double rangeSq = range * range;
        double minDmg = effectiveMinDamage(target);
        double maxSelf = maxSelfDamage.get();
        boolean antiSuicide = features.isSelected(FEAT_ANTI_SUICIDE);
        boolean recentKnockup = (now - lastKnockupHitMs) <= KNOCKUP_WINDOW_MS;

        BlockPos targetCenter = target.blockPosition();
        PlacementCandidate best = null;
        BlockHitResult bestHit = null;
        int rScan = (int) Math.ceil(range);
        List<AABB> cachedBoxes = collectNearbyEntityBoxes(level, targetCenter, range + 2.0);
        DefenseStats targetStats = DefenseStats.of(target);
        DefenseStats selfStats = DefenseStats.of(player);
        BlockPos.MutableBlockPos baseMut = new BlockPos.MutableBlockPos();
        BlockPos.MutableBlockPos aboveMut = new BlockPos.MutableBlockPos();
        Vec3 eyePos = player.getEyePosition();

        for (int dx = -rScan; dx <= rScan; dx++) {
            for (int dz = -rScan; dz <= rScan; dz++) {
                for (int dy = -3; dy <= 2; dy++) {
                    baseMut.set(targetCenter.getX() + dx, targetCenter.getY() + dy, targetCenter.getZ() + dz);
                    // On flat ground a new support occupies the block at the opponent's feet.
                    // Evaluate it as a fallback, without requiring melee range or a knock-up first.
                    boolean levelBase = baseMut.getY() == targetCenter.getY();
                    if (!levelBase && !isCrystalHeightValid(target.getY(), target.getDeltaMovement().y,
                            target.onGround(), baseMut.getY(), recentKnockup)) {
                        continue;
                    }
                    double topX = baseMut.getX() + 0.5;
                    double topY = baseMut.getY() + 1.0;
                    double topZ = baseMut.getZ() + 0.5;
                    double ddx = topX - eyePos.x;
                    double ddy = topY - eyePos.y;
                    double ddz = topZ - eyePos.z;
                    if (ddx * ddx + ddy * ddy + ddz * ddz > rangeSq) {
                        continue;
                    }
                    if (levelBase) {
                        double tx = target.getX() - topX, tz = target.getZ() - topZ;
                        if (tx * tx + tz * tz > 2.25 * 2.25) continue;
                    }
                    if (!canReachCrystal(eyePos, topX, topY, topZ, attackReach)) continue;
                    BlockState baseState = level.getBlockState(baseMut);
                    boolean isBaseObby = baseState.is(Blocks.OBSIDIAN) || baseState.is(Blocks.BEDROCK);
                    boolean needsSupport = false;
                    if (!isBaseObby) {
                        if (!hasObby || !baseState.canBeReplaced()
                                || !hasSupportNeighbor(level, baseMut)
                                || isBoxBlockedByCachedEntities(new AABB(baseMut), cachedBoxes)) {
                            continue;
                        }
                        needsSupport = true;
                    }
                    aboveMut.set(baseMut.getX(), baseMut.getY() + 1, baseMut.getZ());
                    if (!level.isEmptyBlock(aboveMut)) {
                        continue;
                    }
                    AABB crystalBox = new AABB(
                            aboveMut.getX(), aboveMut.getY(), aboveMut.getZ(),
                            aboveMut.getX() + 1.0, aboveMut.getY() + 2.0, aboveMut.getZ() + 1.0
                    );
                    if (isBoxBlockedByCachedEntities(crystalBox, cachedBoxes)) {
                        continue;
                    }

                    Vec3 expPos = new Vec3(topX, topY + 0.12, topZ);
                    double enemyDmg = estimateDamage(level, target, expPos, CRYSTAL_POWER, baseMut, targetStats);
                    double selfDmg = (player.isCreative() || player.getAbilities().invulnerable || player.isInvulnerable())
                            ? 0.0
                            : estimateDamage(level, player, expPos, CRYSTAL_POWER, baseMut, selfStats);
                    if (!isDamageSafeAndEffective(player, enemyDmg, selfDmg, minDmg, maxSelf, antiSuicide)) {
                        continue;
                    }
                    double score = enemyDmg - selfDmg * 0.45 - (needsSupport ? 1.5 : 0.0) - (levelBase ? 2.5 : 0.0);
                    if (best == null || score > best.score()) {
                        // The cache omits dropped items and other non-living entities that prevent placement.
                        if (!level.getEntities(null, crystalBox).isEmpty()
                                || (needsSupport && isBlockPosBlockedByEntities(level, baseMut, target, player))) {
                            continue;
                        }
                        BlockPos pos = baseMut.immutable();
                        BlockHitResult hit = findVisibleHit(player, pos, range, needsSupport);
                        if (hit == null) continue;
                        best = new PlacementCandidate(pos, enemyDmg, selfDmg, score, needsSupport);
                        bestHit = hit;
                    }
                }
            }
        }

        if (best == null) {
            return ActionStatus.NONE;
        }
        setHighlight(best.pos(), String.format(Locale.ROOT, "%.1f HP", best.enemyDamage()));
        int slot = best.needsSupportBlock() ? findHotbarItem(player.getInventory(), Items.OBSIDIAN) : crystalSlot;
        ActionStatus status = usePickedBlock(mc, player, bestHit, slot);
        if (status == ActionStatus.ACTED && !best.needsSupportBlock()) {
            recentOwnCrystalBases.put(best.pos(), now);
        }
        return status;
    }

    // ---- Periodic Hit-Pop -> Knockup for Crystal Spam ----

    private ActionStatus tryHitPopEnemy(
            Minecraft mc, LocalPlayer player, ClientLevel level, LivingEntity target, long now
    ) {
        if (findHotbarItem(player.getInventory(), Items.END_CRYSTAL) < 0) {
            return ActionStatus.NONE;
        }
        double hitRange = Math.min(3.0, player.entityInteractionRange());
        if (TriggerBotModule.distanceToBox(player.getEyePosition(), target.getBoundingBox()) > hitRange) {
            return ActionStatus.NONE;
        }

        // First ensure there is an adjacent obsidian/bedrock base near target for post-knockup crystal spam
        BlockPos setupPos = findSetupObsidianNear(player, level, target);
        if (setupPos != null && findHotbarItem(player.getInventory(), Items.OBSIDIAN) >= 0) {
            ActionStatus st = silentPlaceBlock(mc, player, level, setupPos, Items.OBSIDIAN);
            if (st != ActionStatus.NONE) {
                setHighlight(setupPos, "SETUP");
                return st;
            }
        }

        if (!target.onGround() || hitPopCdTicks > 0 || player.getAttackStrengthScale(0.0f) < 0.72f
                || !hasOpenAttackPath(player, target)) {
            return ActionStatus.NONE;
        }

        Vec3 aimPoint = target.position().add(0.0, target.getBbHeight() * 0.58, 0.0);
        setHighlight(target.blockPosition(), "POP");
        if (!stepSilentToward(mc, player, player.getEyePosition(), aimPoint)) {
            return ActionStatus.ROTATING;
        }

        int meleeSlot = findBestMeleeSlot(player.getInventory());
        int prevSlot = player.getInventory().getSelectedSlot();
        if (meleeSlot >= 0) {
            player.getInventory().setSelectedSlot(meleeSlot);
        }
        try {
            ActionStatus status = attackPickedEntity(mc, player, target, hitRange);
            if (status == ActionStatus.ACTED) lastKnockupHitMs = now;
            return status;
        } finally {
            player.getInventory().setSelectedSlot(prevSlot);
        }
    }

    private BlockPos findSetupObsidianNear(LocalPlayer player, ClientLevel level, LivingEntity target) {
        BlockPos tc = target.blockPosition();
        double range = blockReach(player);
        double rangeSq = range * range;

        // Check floor (dy=-1) and feet level (dy=0) first so we don't spam SETUP blocks onto an existing obsidian platform
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                if (dx == 0 && dz == 0) {
                    continue;
                }
                for (int dy = -1; dy <= 0; dy++) {
                    BlockPos p = tc.offset(dx, dy, dz);
                    BlockState st = level.getBlockState(p);
                    if ((st.is(Blocks.OBSIDIAN) || st.is(Blocks.BEDROCK))
                            && player.getEyePosition().distanceToSqr(
                            new Vec3(p.getX() + 0.5, p.getY() + 1.0, p.getZ() + 0.5)) <= rangeSq
                            && !isCrystalColumnBlocked(level, p.above(), target, player)) {
                        return null;
                    }
                }
            }
        }

        BlockPos best = null;
        double bestDistSq = Double.MAX_VALUE;

        for (Direction d : Direction.Plane.HORIZONTAL) {
            BlockPos cand = tc.relative(d);
            BlockState st = level.getBlockState(cand);
            if (!st.canBeReplaced() || !hasSupportNeighbor(level, cand)) {
                continue;
            }
            if (isBlockPosBlockedByEntities(level, cand, target, player)
                    || isCrystalColumnBlocked(level, cand.above(), target, player)) {
                continue;
            }
            double distSq = player.getEyePosition().distanceToSqr(Vec3.atCenterOf(cand));
            if (distSq <= rangeSq && distSq < bestDistSq) {
                bestDistSq = distSq;
                best = cand;
            }
        }
        return best;
    }

    private static int findBestMeleeSlot(Inventory inv) {
        for (int s = 0; s < 9; s++) {
            if (inv.getItem(s).is(ItemTags.SWORDS)) {
                return s;
            }
        }
        for (int s = 0; s < 9; s++) {
            if (inv.getItem(s).is(ItemTags.AXES)) {
                return s;
            }
        }
        return -1;
    }

    // ---- Rule 2: Respawn Anchor Offense & Terrain Digging ----

    private ActionStatus tryExecuteAnchorCombat(
            Minecraft mc, LocalPlayer player, ClientLevel level, LivingEntity target, boolean relaxForTerrainDig
    ) {
        int anchorSlot = findHotbarItem(player.getInventory(), Items.RESPAWN_ANCHOR);
        int glowSlot = findHotbarItem(player.getInventory(), Items.GLOWSTONE);
        double range = blockReach(player);
        double rangeSq = range * range;
        double minDmg = relaxForTerrainDig ? Math.min(3.0, minDamage.get()) : effectiveMinDamage(target);
        double maxSelf = maxSelfDamage.get();
        boolean antiSuicide = features.isSelected(FEAT_ANTI_SUICIDE);

        BlockPos scanCenter = target.blockPosition();
        int rScan = (int) Math.ceil(range);
        BlockHitResult bestExisting = null;
        int bestExistingCharge = 0;
        double bestExistingScore = Double.NEGATIVE_INFINITY;

        for (int dx = -rScan; dx <= rScan; dx++) {
            for (int dz = -rScan; dz <= rScan; dz++) {
                for (int dy = -3; dy <= 3; dy++) {
                    BlockPos p = scanCenter.offset(dx, dy, dz);
                    if (player.getEyePosition().distanceToSqr(Vec3.atCenterOf(p)) > rangeSq) {
                        continue;
                    }
                    BlockState state = level.getBlockState(p);
                    if (!state.is(Blocks.RESPAWN_ANCHOR)) {
                        continue;
                    }
                    int charge = state.hasProperty(RespawnAnchorBlock.CHARGE)
                            ? state.getValue(RespawnAnchorBlock.CHARGE) : 0;
                    if (charge == 0 && glowSlot < 0) {
                        continue;
                    }
                    double enemyDmg = estimateDamage(level, target, Vec3.atCenterOf(p), ANCHOR_POWER, p);
                    double selfDmg = estimateSelfDamage(level, player, Vec3.atCenterOf(p), ANCHOR_POWER, p);
                    if (!isDamageSafeAndEffective(player, enemyDmg, selfDmg, minDmg, maxSelf, antiSuicide)) {
                        continue;
                    }
                    double score = enemyDmg - selfDmg * 0.45 + (charge > 0 ? 2.5 : 0.0);
                    if (score > bestExistingScore) {
                        BlockHitResult hit = findVisibleHit(player, p, range, false);
                        if (hit == null) continue;
                        bestExistingScore = score;
                        bestExisting = hit;
                        bestExistingCharge = charge;
                    }
                }
            }
        }

        if (bestExisting != null) {
            setHighlight(bestExisting.getBlockPos(), "ANCHOR");
            int useSlot = bestExistingCharge == 0 ? glowSlot : findAnchorDetonateSlot(player.getInventory());
            return usePickedBlock(mc, player, bestExisting, useSlot);
        }

        if (anchorSlot < 0 || glowSlot < 0) {
            return ActionStatus.NONE;
        }

        BlockPos searchOrigin = target.blockPosition();
        PlacementCandidate bestPlace = null;
        BlockHitResult bestSupport = null;
        for (int dx = -3; dx <= 3; dx++) {
            for (int dz = -3; dz <= 3; dz++) {
                for (int dy = -2; dy <= 2; dy++) {
                    BlockPos pos = searchOrigin.offset(dx, dy, dz);
                    Vec3 c = Vec3.atCenterOf(pos);
                    if (player.getEyePosition().distanceToSqr(c) > rangeSq) {
                        continue;
                    }
                    if (!level.getBlockState(pos).canBeReplaced() || !hasSupportNeighbor(level, pos)) {
                        continue;
                    }
                    if (isBlockPosBlockedByEntities(level, pos, target, player)) {
                        continue;
                    }
                    double enemyDmg = estimateDamage(level, target, c, ANCHOR_POWER, pos);
                    double selfDmg = estimateSelfDamage(level, player, c, ANCHOR_POWER, pos);
                    if (!isDamageSafeAndEffective(player, enemyDmg, selfDmg, minDmg, maxSelf, antiSuicide)) {
                        continue;
                    }
                    double digBonus = relaxForTerrainDig && pos.getY() < player.blockPosition().getY() ? 2.5 : 0.0;
                    double score = enemyDmg - selfDmg * 0.45 + digBonus;
                    if (bestPlace == null || score > bestPlace.score()) {
                        BlockHitResult hit = findVisibleHit(player, pos, range, true);
                        if (hit == null) continue;
                        bestSupport = hit;
                        bestPlace = new PlacementCandidate(pos, enemyDmg, selfDmg, score, false);
                    }
                }
            }
        }
        if (bestPlace == null) {
            return ActionStatus.NONE;
        }
        setHighlight(bestPlace.pos(), String.format(Locale.ROOT, "%.1f HP", bestPlace.enemyDamage()));
        return usePickedBlock(mc, player, bestSupport, anchorSlot);
    }

    // ---- Rule 3: Low Ground Positioning Nudge ----

    private void updateLowGroundNudge(LocalPlayer player, ClientLevel level, LivingEntity target) {
        if (target == null || !player.onGround() || player.getY() <= target.getY() + 0.3) {
            return;
        }
        BlockPos cur = player.blockPosition();
        BlockPos bestLower = null;
        int bestDepth = 0;
        for (Direction dir : Direction.Plane.HORIZONTAL) {
            BlockPos adj = cur.relative(dir);
            if (!level.getBlockState(adj).getCollisionShape(level, adj).isEmpty()
                    || !level.getBlockState(adj.above()).getCollisionShape(level, adj.above()).isEmpty()) {
                continue;
            }
            for (int d = 1; d <= 3; d++) {
                BlockPos below = adj.below(d);
                if (!level.getFluidState(below).isEmpty()) {
                    break;
                }
                if (!level.getBlockState(below).getCollisionShape(level, below).isEmpty()) {
                    if (d - 1 > bestDepth) {
                        bestDepth = d - 1;
                        bestLower = adj;
                    }
                    break;
                }
            }
        }
        if (bestLower != null && bestDepth >= 1) {
            double dx = (bestLower.getX() + 0.5) - player.getX();
            double dz = (bestLower.getZ() + 0.5) - player.getZ();
            float[] q = ElytraTargetModule.computeDropSteerVector(dx, dz, player.getYRot());
            if (Math.abs(q[0]) > 0.01f || Math.abs(q[1]) > 0.01f) {
                lowGroundMoveX = q[0];
                lowGroundMoveZ = q[1];
                lowGroundMoveActive = true;
            }
        }
    }

    // ---- Visual Target Preview ----

    @Override
    public void onHudRender(PulseDrawContext ctx, DeltaTracker deltaTracker, float dt) {
        if (!isEnabled() || !features.isSelected(FEAT_RENDER) || highlightPos == null) {
            return;
        }
        if (System.currentTimeMillis() > highlightUntilMs) {
            highlightPos = null;
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.gameRenderer == null || mc.gui.screen() != null) {
            return;
        }
        Vec3 camPos = ctx.getCameraPos();
        Matrix4f viewProj = ctx.getViewProjMatrix();
        float lw = ctx.getLogicalWidth();
        float lh = ctx.getLogicalHeight();
        M3ColorScheme scheme = M3ThemeManager.getInstance().getScheme();
        float alpha = Mth.clamp(getToggleAnim().getValue(), 0.0f, 1.0f);

        AABB box = new AABB(highlightPos);
        WorldProjection.Projected[] c = new WorldProjection.Projected[8];
        int idx = 0;
        for (int ix = 0; ix < 2; ix++) {
            for (int iy = 0; iy < 2; iy++) {
                for (int iz = 0; iz < 2; iz++) {
                    c[idx++] = WorldProjection.project(
                            ix == 0 ? box.minX : box.maxX,
                            iy == 0 ? box.minY : box.maxY,
                            iz == 0 ? box.minZ : box.maxZ,
                            camPos, viewProj, lw, lh);
                }
            }
        }
        ctx.beginMeshBatch();
        for (int[] e : HUD_EDGES) {
            WorldProjection.Projected a = c[e[0]];
            WorldProjection.Projected b = c[e[1]];
            if (WorldProjection.isOnScreen(a, lw, lh, 60f) && WorldProjection.isOnScreen(b, lw, lh, 60f)) {
                ctx.drawLine(a.x(), a.y(), b.x(), b.y(), 3.0f, ColorUtil.scaleAlpha(scheme.primary(), 0.25f * alpha));
                ctx.drawLine(a.x(), a.y(), b.x(), b.y(), 1.3f, ColorUtil.scaleAlpha(scheme.primary(), 0.92f * alpha));
            }
        }
        ctx.endMeshBatch();

        if (highlightTag != null && !highlightTag.isEmpty()) {
            WorldProjection.Projected cp = WorldProjection.project(
                    highlightPos.getX() + 0.5, highlightPos.getY() + 1.15, highlightPos.getZ() + 0.5,
                    camPos, viewProj, lw, lh);
            if (WorldProjection.isOnScreen(cp, lw, lh, 30f)) {
                float pw = ctx.measureBoldText(highlightTag, 7.6f) + 12.0f;
                float ph = 14.0f;
                float px = cp.x() - pw * 0.5f;
                float py = cp.y() - ph * 0.5f;
                ctx.fillPill(px, py, pw, ph, ColorUtil.scaleAlpha(scheme.surfaceContainerHigh(), 0.90f * alpha));
                ctx.strokePill(px, py, pw, ph, 0.85f, ColorUtil.scaleAlpha(scheme.primary(), 0.85f * alpha));
                ctx.drawCenteredText(highlightTag, px + pw * 0.5f, py + ph * 0.5f, 7.6f,
                        ColorUtil.scaleAlpha(scheme.onSurface(), alpha), true);
            }
        }
    }

    // ---- Helper Methods ----

    private void setHighlight(BlockPos pos, String tag) {
        this.highlightPos = pos;
        this.highlightTag = tag == null ? "" : tag;
        this.highlightUntilMs = System.currentTimeMillis() + 350L;
    }

    private float[] stepSmooth(Minecraft mc, LocalPlayer player, float tgtYaw, float tgtPitch) {
        double sens = mc.options != null ? mc.options.sensitivity().get() : 0.5;
        float curY = silentActive ? silentYaw : player.getYRot();
        float curP = silentActive ? silentPitch : player.getXRot();
        return stepSmoothRotation(curY, curP, tgtYaw, Mth.clamp(tgtPitch, -89.5f, 89.5f),
                rotationSpeed.getFloat(), smoothness.getFloat(), sens);
    }

    private boolean stepSilentToward(Minecraft mc, LocalPlayer player, Vec3 eye, Vec3 targetVec) {
        float[] desired = computeLookAngles(eye, targetVec);
        float[] next = stepSmooth(mc, player, desired[0], desired[1]);
        silentActive = true;
        silentYaw = next[0];
        silentPitch = next[1];
        float sentY = SilentRotationManager.hasLastPacketRotation()
                ? SilentRotationManager.getLastPacketYaw()
                : player.getYRot();
        float sentP = SilentRotationManager.hasLastPacketRotation()
                ? SilentRotationManager.getLastPacketPitch()
                : player.getXRot();
        return isRotationSyncedForAction(sentY, sentP, silentYaw, silentPitch, desired[0], desired[1], 8.0f);
    }

    private void relaxSilentRotation(LocalPlayer player, Minecraft mc) {
        if (!silentActive) {
            return;
        }
        float[] next = stepSmooth(mc, player, player.getYRot(), player.getXRot());
        silentYaw = next[0];
        silentPitch = next[1];
        if (Math.abs(Mth.wrapDegrees(player.getYRot() - silentYaw)) < 1.5f
                && Math.abs(player.getXRot() - silentPitch) < 1.5f) {
            silentActive = false;
        }
    }

    private <T> T withSilentPacketRotation(LocalPlayer player, Supplier<T> action) {
        float savedYaw = player.getYRot();
        float savedYawO = player.yRotO;
        float savedPitch = player.getXRot();
        float savedPitchO = player.xRotO;
        try {
            player.setYRot(silentYaw);
            player.yRotO = silentYaw;
            player.setXRot(silentPitch);
            player.xRotO = silentPitch;
            return action.get();
        } finally {
            player.setYRot(savedYaw);
            player.yRotO = savedYawO;
            player.setXRot(savedPitch);
            player.xRotO = savedPitchO;
        }
    }

    private ActionStatus silentPlaceBlock(
            Minecraft mc, LocalPlayer player, ClientLevel level, BlockPos targetPos, Item blockItem
    ) {
        int slot = findHotbarItem(player.getInventory(), blockItem);
        if (slot < 0) {
            return ActionStatus.NONE;
        }
        if (!level.getBlockState(targetPos).canBeReplaced()) {
            return ActionStatus.NONE;
        }
        if (isBlockPosBlockedByEntities(level, targetPos, null, player)) {
            return ActionStatus.NONE;
        }
        return usePickedBlock(mc, player, findVisibleHit(player, targetPos, blockReach(player), true), slot);
    }

    private ActionStatus usePickedBlock(Minecraft mc, LocalPlayer player, BlockHitResult expected, int slot) {
        if (expected == null || slot < 0 || player.getCooldowns().isOnCooldown(player.getInventory().getItem(slot))) {
            return ActionStatus.NONE;
        }
        if (!stepSilentToward(mc, player, player.getEyePosition(), expected.getLocation())) {
            return ActionStatus.ROTATING;
        }
        int prev = player.getInventory().getSelectedSlot();
        player.getInventory().setSelectedSlot(slot);
        try {
            return withSilentPacketRotation(player, () -> {
                // The selected item and intervening entities can change what Minecraft actually picks.
                HitResult result = player.raycastHitResult(1.0f, player);
                if (!matchesBlockHit(result, player.getEyePosition(), blockReach(player),
                        expected.getBlockPos(), expected.getDirection())) return ActionStatus.ROTATING;
                InteractionResult res = mc.gameMode.useItemOn(player, InteractionHand.MAIN_HAND, (BlockHitResult) result);
                if (!res.consumesAction()) return ActionStatus.REJECTED;
                swingMainHand(player);
                return ActionStatus.ACTED;
            });
        } finally {
            player.getInventory().setSelectedSlot(prev);
        }
    }

    private static void swingMainHand(LocalPlayer player) {
        ItemStack held = player.getMainHandItem();
        player.swing(InteractionHand.MAIN_HAND, held.getAttackAnimation(), false);
    }

    private static boolean hasSupportNeighbor(ClientLevel level, BlockPos pos) {
        for (Direction d : Direction.values()) {
            BlockPos n = pos.relative(d);
            if (!level.getBlockState(n).getCollisionShape(level, n).isEmpty()) {
                return true;
            }
        }
        return false;
    }

    private LivingEntity findBestTarget(LocalPlayer self, ClientLevel level) {
        LivingEntity best = null;
        double bestDistSq = 12.0 * 12.0;
        for (Entity e : targetCandidates(level)) {
            if (!(e instanceof Avatar living) || !isTargetAvatar(living) || living == self) {
                continue;
            }
            if (!living.isAlive() || living.isSpectator() || !living.isAttackable()
                    || FriendManager.getInstance().isFriend(living)) {
                continue;
            }
            double dSq = self.distanceToSqr(living);
            if (dSq < bestDistSq) {
                bestDistSq = dSq;
                best = living;
            }
        }
        return best;
    }

    private double effectiveMinDamage(LivingEntity target) {
        double hp = target.getHealth() + target.getAbsorptionAmount();
        return hp <= FACEPLACE_HP ? Math.min(2.0, minDamage.get()) : minDamage.get();
    }

    private static boolean isDamageSafeAndEffective(
            LocalPlayer self, double enemyDmg, double selfDmg, double minEnemyDmg, double maxSelfDmg, boolean antiSuicide
    ) {
        if (enemyDmg < minEnemyDmg || selfDmg > maxSelfDmg) {
            return false;
        }
        return !antiSuicide || selfDmg < (self.getHealth() + self.getAbsorptionAmount() - 1.0);
    }

    private static boolean isEnemyInBlocks(ClientLevel level, LivingEntity target) {
        BlockPos feet = target.blockPosition();
        int solidSides = 0;
        for (Direction d : Direction.Plane.HORIZONTAL) {
            if (!level.getBlockState(feet.relative(d)).getCollisionShape(level, feet.relative(d)).isEmpty()) {
                solidSides++;
            }
        }
        return solidSides >= 2;
    }

    private static boolean isStuckHighAboveTarget(ClientLevel level, LocalPlayer self, LivingEntity target) {
        if (self.getY() <= target.getY() + 1.5) {
            return false;
        }
        BlockPos below = self.blockPosition().below();
        return !level.getBlockState(below).is(Blocks.BEDROCK) && !level.getBlockState(below).is(Blocks.OBSIDIAN);
    }

    private record DefenseStats(double armor, double toughness, int epf, int resistanceLevel) {
        static DefenseStats of(LivingEntity entity) {
            double armor = entity.getArmorValue();
            double toughness = entity.getAttributeValue(Attributes.ARMOR_TOUGHNESS);
            int epf = countBlastProtectionEpf(entity);
            MobEffectInstance res = entity.getEffect(MobEffects.RESISTANCE);
            int resLevel = res != null ? res.getAmplifier() + 1 : 0;
            return new DefenseStats(armor, toughness, epf, resLevel);
        }
    }

    private static double estimateDamage(
            ClientLevel level, LivingEntity entity, Vec3 expPos, float power, BlockPos ignoredPos
    ) {
        return estimateDamage(level, entity, expPos, power, ignoredPos, DefenseStats.of(entity));
    }

    private static double estimateDamage(
            ClientLevel level, LivingEntity entity, Vec3 expPos, float power, BlockPos ignoredPos, DefenseStats stats
    ) {
        double doubleRadius = power * 2.0;
        double dist = entity.position().distanceTo(expPos);
        if (dist >= doubleRadius) {
            return 0.0;
        }
        AABB box = entity.getBoundingBox();
        double cx = (box.minX + box.maxX) * 0.5;
        double cy = (box.minY + box.maxY) * 0.5;
        double cz = (box.minZ + box.maxZ) * 0.5;
        // A planned obsidian base must shield both entities just like an existing one.
        // The exploding anchor itself, in contrast, is removed by its explosion.
        AABB support = power == CRYSTAL_POWER && ignoredPos != null ? new AABB(ignoredPos) : null;
        int visible = 0;
        final int total = 9;
        for (int i = 0; i < total; i++) {
            double sx = i == 0 ? cx : ((i & 1) == 0 ? box.minX + 0.05 : box.maxX - 0.05);
            double sy = i == 0 ? cy : ((i & 4) == 0 ? box.minY + 0.05 : box.maxY - 0.05);
            double sz = i == 0 ? cz : ((i & 2) == 0 ? box.minZ + 0.05 : box.maxZ - 0.05);
            Vec3 sample = new Vec3(sx, sy, sz);
            if (support != null && support.clip(sample, expPos).isPresent()) continue;
            BlockHitResult hit = level.clip(new ClipContext(
                    sample, expPos, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, entity));
            if (hit.getType() == HitResult.Type.MISS
                    || (support == null && ignoredPos != null && hit.getType() == HitResult.Type.BLOCK
                    && hit.getBlockPos().equals(ignoredPos))) {
                visible++;
            }
        }
        double exposure = (double) visible / total;
        double raw = calculateRawExplosionDamage(dist, power, exposure);
        Difficulty diff = level.getDifficulty();
        if (diff == Difficulty.PEACEFUL) {
            return 0.0;
        } else if (diff == Difficulty.EASY) {
            raw = Math.min(raw / 2.0 + 1.0, raw);
        } else if (diff == Difficulty.HARD) {
            raw *= 1.5;
        }
        double dmg = applyArmorAndProtection(raw, stats.armor(), stats.toughness(), stats.epf());
        if (stats.resistanceLevel() > 0) {
            dmg *= Math.max(0.0, 1.0 - stats.resistanceLevel() * 0.20);
        }
        return dmg;
    }

    private static int countBlastProtectionEpf(LivingEntity entity) {
        int epf = 0;
        for (EquipmentSlot slot : ARMOR_SLOTS) {
            ItemStack stack = entity.getItemBySlot(slot);
            if (stack.isEmpty()) {
                continue;
            }
            ItemEnchantments ench = stack.getOrDefault(DataComponents.ENCHANTMENTS, ItemEnchantments.EMPTY);
            for (Object2IntMap.Entry<Holder<Enchantment>> entry : ench.entrySet()) {
                if (entry.getKey().is(Enchantments.BLAST_PROTECTION)) {
                    epf += entry.getIntValue() * 2;
                } else if (entry.getKey().is(Enchantments.PROTECTION)) {
                    epf += entry.getIntValue();
                }
            }
        }
        return epf;
    }

    private static int findHotbarItem(Inventory inv, Item item) {
        for (int s = 0; s < 9; s++) {
            if (inv.getItem(s).is(item)) {
                return s;
            }
        }
        return -1;
    }

    private static int findAvailableItemSlot(LocalPlayer player, Item item) {
        Inventory inv = player.getInventory();
        for (int s = 0; s < 9; s++) {
            ItemStack st = inv.getItem(s);
            if (st.is(item) && !player.getCooldowns().isOnCooldown(st)) {
                return s;
            }
        }
        return -1;
    }

    private static int findAnchorDetonateSlot(Inventory inv) {
        int cur = inv.getSelectedSlot();
        if (isSafeDetonateStack(inv.getItem(cur))) {
            return cur;
        }
        for (int s = 0; s < 9; s++) {
            if (isSafeDetonateStack(inv.getItem(s))) {
                return s;
            }
        }
        for (int s = 0; s < 9; s++) {
            if (!inv.getItem(s).is(Items.GLOWSTONE)) {
                return s;
            }
        }
        return -1;
    }

    private static boolean isSafeDetonateStack(ItemStack stack) {
        if (stack.isEmpty()) {
            return true;
        }
        return !stack.is(Items.GLOWSTONE)
                && !stack.is(Items.RESPAWN_ANCHOR)
                && !stack.is(Items.SHIELD)
                && !stack.is(Items.ENDER_PEARL)
                && !stack.is(Items.END_CRYSTAL);
    }
}
