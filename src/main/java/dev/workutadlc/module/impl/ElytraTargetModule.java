package dev.workutadlc.module.impl;

import dev.workutadlc.bind.Bind;
import dev.workutadlc.friend.FriendManager;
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
import dev.workutadlc.render.EntityCache;
import dev.workutadlc.render.WorldRender3D;
import dev.workutadlc.theme.M3ColorScheme;
import dev.workutadlc.theme.M3ThemeManager;
import dev.workutadlc.util.ElytraArmorUtil;
import dev.workutadlc.util.SilentRotationManager;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.BlockTags;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.KineticWeapon;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Combat module: Elytra PvP pursuit controller with Elytra Resolver (velocity/acceleration/ping
 * ghost-box prediction), built-in Elytra Recast (unlimited AirStuck + Chestplate on grounded
 * targets within KillAura reach), KillAura integration, Auto Takeoff, Smart Auto Firework,
 * Defend Evasion, and Anti-Wall/Ceiling Safe.
 */
public final class ElytraTargetModule extends Module {
    public enum TotemPopPhase {
        CLIMB,
        DROP_FALL,
        RECOVER
    }

    private static final EquipmentSlot[] ARMOR_SLOTS = {
            EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET
    };

    private static final int[][] BOX_EDGES = {
            {0, 1}, {1, 3}, {3, 2}, {2, 0},
            {4, 5}, {5, 7}, {7, 6}, {6, 4},
            {0, 4}, {1, 5}, {2, 6}, {3, 7}
    };

    private static final class TrackHistory {
        Vec3 lastPos;
        Vec3 velocity;
        Vec3 accel;
        int lastTick;

        TrackHistory(Vec3 pos, int tick) {
            this.lastPos = pos;
            this.velocity = Vec3.ZERO;
            this.accel = Vec3.ZERO;
            this.lastTick = tick;
        }
    }

    private final ModeSetting flightMode = addSetting(new ModeSetting(
            "Flight Mode", "Aerial pursuit trajectory relative to target",
            List.of("Smart", "Intercept", "Overfly", "Orbit"), "Smart"
    ));
    private final BooleanSetting elytraRecast = addSetting(new BooleanSetting(
            "Elytra Recast",
            "Against a grounded target within KillAura range: always engage unlimited AirStuck, swap to Chestplate, and re-equip Elytra on disengage",
            false
    ));
    private final BooleanSetting maceTotemPop = addSetting(new BooleanSetting(
            "Mace Totem Pop",
            "Calculate exact lethal Mace fall height to pop enemy totem in one hit, climb precisely to that height, drop with Chestplate + Mace & smash",
            true
    ));
    private final BooleanSetting spearCombo = addSetting(new BooleanSetting(
            "Spear Combo",
            "Equip Spear into offhand, charge during Elytra dives while holding Mace in mainhand, and immediately smash with Mace on Spear hit for a Double Totem Pop",
            true
    ));
    private final NumberSetting totemMaxHeight = addSetting(new NumberSetting(
            "Max Height", "Maximum climb altitude above target for Mace totem pop", 12.0, 80.0, 2.0, 48.0, "m"
    ), maceTotemPop::get);
    private final NumberSetting totemSafetyMargin = addSetting(new NumberSetting(
            "Safety Margin", "Extra damage margin above target HP + absorption", 0.0, 6.0, 0.5, 1.5, " HP"
    ), maceTotemPop::get);
    private final NumberSetting maceDelay = addSetting(new NumberSetting(
            "Mace Delay",
            "Delay after Chestplate swap / Spear hit before Mace smash so the server finishes exiting Elytra",
            0.0, 400.0, 10.0, 100.0, "ms"
    ), maceTotemPop::get);
    private final BooleanSetting totemOnlyWithTotem = addSetting(new BooleanSetting(
            "Only Totem", "Only use lethal Mace totem-pop climb when target holds a Totem of Undying", false
    ), maceTotemPop::get);
    private final BooleanSetting elytraResolver = addSetting(new BooleanSetting(
            "Elytra Resolver", "Predict moving/gliding enemy positions using tracked velocity, acceleration & ping", true
    ));
    private final NumberSetting resolverStrength = addSetting(new NumberSetting(
            "Resolver Strength", "Base prediction lookahead ticks for Elytra Resolver", 0.5, 4.5, 0.25, 2.0, "t"
    ), elytraResolver::get);
    private final BooleanSetting pingCompensation = addSetting(new BooleanSetting(
            "Ping Compensation", "Add half-RTT network latency compensation to Elytra Resolver", true
    ), elytraResolver::get);
    private final BooleanSetting resolverBox = addSetting(new BooleanSetting(
            "Resolver Box", "Render 3D predicted Ghost Box for the resolved enemy position", true
    ), elytraResolver::get);
    private final NumberSetting targetRange = addSetting(new NumberSetting(
            "Target Range", "Maximum pursuit target search range", 12.0, 96.0, 2.0, 48.0, "m"
    ));
    private final BooleanSetting elytraLag = addSetting(new BooleanSetting(
            "Elytra Lag",
            "Enable QuickClient pursuit/перегон flight steering around grounded targets",
            true
    ));
    private final NumberSetting lagDistance = addSetting(new NumberSetting(
            "Lag Distance", "QuickClient attack/leave distance threshold for pursuit geometry", 3.0, 15.0, 0.5, 7.0, "m"
    ), elytraLag::get);
    private final BooleanSetting elytraPursuit = addSetting(new BooleanSetting(
            "Elytra Pursuit", "Score safe points behind/around the target using velocity and rotation", true
    ), elytraLag::get);
    private final ModeSetting predictMode = addSetting(new ModeSetting(
            "Predict Mode", "Pursuit target lead source", List.of("From Rotation", "From Speed"), "From Speed"
    ), () -> elytraLag.get() && elytraPursuit.get());
    private final NumberSetting predictBps = addSetting(new NumberSetting(
            "Predict BPS", "Blocks per second cap used by pursuit prediction", 5.0, 30.0, 1.0, 15.0, "bps"
    ), () -> elytraLag.get() && elytraPursuit.get());
    private final NumberSetting predictStrength = addSetting(new NumberSetting(
            "Predict Strength", "Pursuit prediction strength", 0.0, 10.0, 0.5, 3.0, ""
    ), () -> elytraLag.get() && elytraPursuit.get());
    private final ModeSetting pursuitMode = addSetting(new ModeSetting(
            "Pursuit Mode", "QuickClient перегон aggression profile", List.of("Legit", "Half Rage", "Full Rage"), "Legit"
    ), () -> elytraLag.get() && elytraPursuit.get());
    private final MultiSelectSetting options = addSetting(new MultiSelectSetting(
            "Options", "Configure flight safety, targets & visual overlays",
            List.of("Defend Evasion", "Anti-Wall Safe", "Only Players", "Pause On Use", "Render"),
            Set.of("Defend Evasion", "Anti-Wall Safe", "Only Players", "Pause On Use", "Render")
    ));
    private final NumberSetting rotationSpeed = addSetting(new NumberSetting(
            "Rotation Speed", "Maximum turn speed per tick", 30.0, 180.0, 5.0, 85.0, "°"
    ));
    private final NumberSetting smoothness = addSetting(new NumberSetting(
            "Smoothness", "Rotation smoothing factor", 0.05, 0.85, 0.05, 0.25, ""
    ));
    private final BooleanSetting workInGui = addSetting(new BooleanSetting(
            "Work In GUI", "Keep ElytraPvP active while non-text GUI/inventory screens are open", true
    ));

    private final Map<Integer, TrackHistory> histories = new HashMap<>();
    private LivingEntity activeTarget;
    private Vec3 lastResolvedPos;
    private AABB lastResolvedBox;

    private boolean silentActive;
    private float silentYaw;
    private float silentPitch;
    private boolean activeCombat;

    private int fireworkCdTicks;
    private int groundJumpCdTicks;
    private int savedElytraSlot = -1;
    private int evadeTicks;
    private int evadeSide = 1;
    private int pursuitSide = 1;
    private int avoidSide = 1;
    private int avoidHoldTicks;
    private double orbitAngleRad;
    private double climbAngleRad;

    private boolean recastEngaged;
    private LivingEntity recastTarget;
    private boolean swappedToChest;
    private int airStuckCooldownTicks;
    private int recastReengageCdTicks;
    private int elytraPacketCdTicks;
    private int armorSwapCdTicks;

    private TotemPopPhase totemPopPhase = TotemPopPhase.CLIMB;
    private boolean totemPopControlling;
    private double lastTotemRequiredFall = 8.0;
    private double lastTotemDropAltitude = 10.0;
    private int totemSavedWeaponSlot = -1;
    private int totemRecoverTick;
    private int totemRecoverTicks;
    private boolean totemBouncePeakSeen;
    private int totemChestSwapTick = -100;
    private int lastArmorSwapTick = -100;
    private int lastUseItemTick = -100;
    private int autoJumpOverride;
    private boolean dropSteerActive;
    private float dropMoveX;
    private float dropMoveZ;

    private boolean autoHoldingSpearUse;
    private boolean spearDoublePopMaceFollowup;
    private int savedOffhandSpearSlot = -1;
    private boolean spearUsingOffhand;
    private boolean spearHitLandedForSmash;
    private int spearTrackedTargetId = -1;
    private int prevTargetHurtTime;
    private int spearComboCdTicks;
    private boolean safetyOverrideActive;
    private int passResetTicks;
    private boolean diveRocketFired;
    private int diveStartTick = -100;

    private LocalPlayer lastPlayer;
    private ClientLevel lastLevel;

    public ElytraTargetModule() {
        super("elytra_target", "ElytraPvP",
                "Upgraded silent Elytra PvP pursuit with Elytra Resolver, built-in Elytra Recast & KillAura sync",
                Category.COMBAT, Bind.NONE, false, ModuleTier.RAGE);
    }

    public boolean isActiveCombat() {
        return isEnabled() && activeCombat;
    }

    public boolean isSilentRotationActive() {
        return isEnabled() && silentActive;
    }

    public boolean isRecastEngaged() {
        return isEnabled() && recastEngaged;
    }

    public LivingEntity getRecastTarget() {
        return isEnabled() ? recastTarget : null;
    }

    public void onAirStuckSetback() {
        airStuckCooldownTicks = 18;
        if (recastTarget == null || !recastTarget.isAlive() || recastTarget.isFallFlying()) {
            disengageRecast(Minecraft.getInstance(), true);
        }
    }

    public float getSilentYaw() {
        return silentYaw;
    }

    public float getSilentPitch() {
        return silentPitch;
    }

    public LivingEntity getActiveTarget() {
        return isEnabled() ? activeTarget : null;
    }

    public boolean isTotemPopControlling() {
        return isEnabled() && totemPopControlling;
    }

    public boolean isTotemPopClimbing() {
        return isEnabled() && totemPopControlling && totemPopPhase == TotemPopPhase.CLIMB;
    }

    public boolean isTotemPopDiveOrRecover() {
        return isEnabled() && totemPopControlling && totemPopPhase != TotemPopPhase.CLIMB;
    }

    public boolean usedItemThisTick(LocalPlayer player) {
        return isEnabled() && player != null && lastUseItemTick == player.tickCount;
    }

    public int consumeAutoJumpOverride() {
        int val = autoJumpOverride;
        autoJumpOverride = 0;
        return val;
    }

    public boolean isAutoHoldingSpear() {
        return isEnabled() && autoHoldingSpearUse;
    }

    public boolean isHoldingOffhandSpear() {
        return isEnabled()
                && autoHoldingSpearUse
                && spearUsingOffhand
                && lastPlayer != null
                && lastPlayer.isFallFlying();
    }

    public boolean isSafetyOverrideActive() {
        return isEnabled() && safetyOverrideActive;
    }

    public float getRotationSpeed() {
        return rotationSpeed.getFloat();
    }

    public float getSmoothness() {
        return smoothness.getFloat();
    }

    public boolean hasDropSteerInput() {
        return isEnabled() && dropSteerActive;
    }

    public float getDropMoveX() {
        return dropMoveX;
    }

    public float getDropMoveZ() {
        return dropMoveZ;
    }

    public double getLastTotemRequiredFall() {
        return lastTotemRequiredFall;
    }

    public double getLastTotemDropAltitude() {
        return lastTotemDropAltitude;
    }

    public AABB getResolvedTargetBox(LivingEntity entity) {
        if (entity == null) {
            return null;
        }
        if (elytraResolver.get() && entity == activeTarget && lastResolvedBox != null) {
            return lastResolvedBox;
        }
        return entity.getBoundingBox();
    }

    @Override
    protected void onDisable() {
        Minecraft mc = Minecraft.getInstance();
        releaseAutoSpearUse(mc, mc != null ? mc.player : null, true);
        disengageRecast(mc, true);
        if (mc != null && mc.player != null
                && (totemPopControlling || totemSavedWeaponSlot >= 0 || savedOffhandSpearSlot >= 0)) {
            restoreTotemPopGear(mc, mc.player);
        }
        airStuckCooldownTicks = 0;
        resetState();
        lastPlayer = null;
        lastLevel = null;
    }

    private void resetState() {
        histories.clear();
        activeTarget = null;
        lastResolvedPos = null;
        lastResolvedBox = null;
        silentActive = false;
        activeCombat = false;
        recastEngaged = false;
        recastTarget = null;
        swappedToChest = false;
        recastReengageCdTicks = 0;
        elytraPacketCdTicks = 0;
        armorSwapCdTicks = 0;
        fireworkCdTicks = 0;
        groundJumpCdTicks = 0;
        savedElytraSlot = -1;
        evadeTicks = 0;
        evadeSide = 1;
        pursuitSide = 1;
        avoidSide = 1;
        avoidHoldTicks = 0;
        totemPopPhase = TotemPopPhase.CLIMB;
        totemPopControlling = false;
        lastTotemRequiredFall = 8.0;
        lastTotemDropAltitude = 10.0;
        totemSavedWeaponSlot = -1;
        totemRecoverTick = 0;
        totemRecoverTicks = 0;
        totemBouncePeakSeen = false;
        totemChestSwapTick = -100;
        lastArmorSwapTick = -100;
        lastUseItemTick = -100;
        autoJumpOverride = 0;
        autoHoldingSpearUse = false;
        spearDoublePopMaceFollowup = false;
        savedOffhandSpearSlot = -1;
        spearUsingOffhand = false;
        spearHitLandedForSmash = false;
        spearTrackedTargetId = -1;
        prevTargetHurtTime = 0;
        spearComboCdTicks = 0;
        safetyOverrideActive = false;
        passResetTicks = 0;
        diveRocketFired = false;
        diveStartTick = -100;
        clearDropSteer();
    }

    public static boolean shouldStartElytraSpearCharge(
            boolean spearComboEnabled,
            boolean fallFlying,
            boolean hasSpear,
            int spearCdTicks,
            double dist,
            double speed,
            double velAlignment
    ) {
        return spearComboEnabled
                && fallFlying
                && hasSpear
                && spearCdTicks == 0
                && dist >= 6.0
                && dist <= 28.0
                && speed >= 0.78
                && velAlignment >= 0.62;
    }

    public static boolean shouldHoldForChargedSpearHit(
            boolean holdingSpear,
            boolean spearActivelyUsing,
            int ticksUsingSpear,
            int spearDelayTicks,
            boolean targetHurtJustSpiked,
            double boxDist,
            double groundClearance
    ) {
        return holdingSpear
                && spearActivelyUsing
                && ticksUsingSpear >= Math.max(1, spearDelayTicks)
                && !targetHurtJustSpiked
                && boxDist >= 2.45
                && boxDist <= 4.55
                && groundClearance >= 2.3;
    }

    /**
     * Holds active Spear across the full MC 26.3 KineticWeapon hit segment [2.0, 4.5 + speed]
     * so Chestplate pre-swap never aborts the Spear at boxDist 4.6..6.5 before impact.
     */
    public static boolean shouldHoldForSpearDiveWindow(
            boolean holdingSpear,
            boolean spearActivelyUsing,
            int ticksUsingSpear,
            int spearDelayTicks,
            boolean targetHurtJustSpiked,
            double boxDist,
            double speed,
            double groundClearance
    ) {
        if (!holdingSpear || !spearActivelyUsing || targetHurtJustSpiked) {
            return false;
        }
        int delay = Math.max(1, spearDelayTicks);
        double maxSpearRay = 4.5 + Math.max(0.0, speed) + 0.85;
        if (ticksUsingSpear >= delay) {
            return boxDist >= 2.15 && boxDist <= maxSpearRay && groundClearance >= 1.9;
        }
        // Wait 1-3 ticks if Spear is almost armed while approaching the hit window
        return ticksUsingSpear + 3 >= delay
                && boxDist >= 3.2 && boxDist <= maxSpearRay
                && groundClearance >= 2.2;
    }

    /**
     * Computes exact server-tick Spear ray angles by projecting player's eye forward by 1 tick of
     * player velocity (clamped to never overshoot the target) and leading the target by 1 tick + half-RTT.
     */
    public static float[] computeSpearInterceptLookAngles(
            Vec3 eye,
            Vec3 playerVel,
            Vec3 targetCenter,
            Vec3 targetVel,
            double pingMs,
            boolean pingComp
    ) {
        if (eye == null || targetCenter == null) {
            return new float[]{0.0f, 0.0f};
        }
        Vec3 pvel = playerVel != null ? playerVel : Vec3.ZERO;
        Vec3 tvel = targetVel != null ? targetVel : Vec3.ZERO;
        double leadTicks = 1.0 + (pingComp ? Mth.clamp(pingMs / 100.0, 0.0, 1.5) : 0.0);
        Vec3 targetOffset = tvel.scale(leadTicks);
        double offsetLen = targetOffset.length();
        if (offsetLen > 1.4) {
            targetOffset = targetOffset.scale(1.4 / offsetLen);
        }
        Vec3 predTarget = targetCenter.add(targetOffset);

        double dist = eye.distanceTo(predTarget);
        double pSpeed = pvel.length();
        Vec3 nextEye = eye;
        if (pSpeed > 0.05 && dist > 1.2) {
            double stepFrac = Mth.clamp((dist - 1.1) / Math.max(0.5, pSpeed), 0.0, 1.0);
            nextEye = eye.add(pvel.scale(stepFrac));
        }
        return CrystalAuraModule.computeLookAngles(nextEye, predTarget);
    }

    public static double computeSpearDoublePopClimbAltitude(
            double baseDropAltitude,
            boolean spearComboEnabled,
            boolean hasSpear,
            int spearDelayTicks,
            double maxCap,
            double ceilingClearance
    ) {
        double targetAlt = baseDropAltitude;
        if (spearComboEnabled && hasSpear) {
            double spearMinAlt = Math.max(1, spearDelayTicks) * 1.15 + 5.5;
            targetAlt = Math.max(targetAlt, Math.min(Math.max(4.0, maxCap), spearMinAlt));
        }
        return Math.min(targetAlt, Math.max(3.6, ceilingClearance - 2.2));
    }

    public static boolean shouldTriggerSpearToMaceFollowup(
            boolean spearActive,
            boolean hasMace,
            boolean targetHurtJustSpiked,
            int ticksUsingSpear,
            int spearDelayTicks,
            double boxDist,
            double heightAboveTarget
    ) {
        if (!spearActive || !hasMace) {
            return false;
        }
        if (targetHurtJustSpiked && boxDist <= 5.5) {
            return true;
        }
        return ticksUsingSpear >= Math.max(1, spearDelayTicks)
                && boxDist <= 3.1
                && heightAboveTarget >= 1.2;
    }

    public static boolean shouldFireDoublePopMaceStrike(
            double boxDist,
            double reach,
            double fallDistance,
            int targetHurtTime,
            double groundClearance,
            double heightAboveTarget
    ) {
        return boxDist <= reach
                && (targetHurtTime <= 1
                || fallDistance >= 4.5
                || groundClearance <= 2.3
                || heightAboveTarget <= 1.15);
    }

    public static boolean shouldUseOffhandSpearDoublePop(
            boolean spearComboEnabled,
            boolean maceTotemPopEnabled,
            boolean hasSpear,
            boolean hasMace,
            boolean targetFallFlying
    ) {
        return spearComboEnabled && maceTotemPopEnabled && hasSpear && hasMace && !targetFallFlying;
    }

    public static boolean shouldStrikeMaceImmediatelyAfterSpearHit(
            boolean spearHitConfirmed,
            double boxDist,
            double reach,
            double fallDistance
    ) {
        return spearHitConfirmed && boxDist <= reach && fallDistance > 1.55;
    }

    private void clearDropSteer() {
        dropSteerActive = false;
        dropMoveX = 0.0f;
        dropMoveZ = 0.0f;
    }

    // ---- Pure testable lethal Mace Totem-Pop physics & height math ----

    public static double computeMaceDamage(
            double fallDistance,
            double baseDamage,
            int densityLevel,
            int breachLevel,
            boolean critical,
            double targetArmor,
            double targetToughness,
            int targetProtEpf,
            int targetResistanceLevel
    ) {
        if (fallDistance <= 1.5) {
            return 0.0;
        }
        double smashBonus;
        if (fallDistance <= 3.0) {
            smashBonus = 4.0 * fallDistance;
        } else if (fallDistance <= 8.0) {
            smashBonus = 12.0 + 2.0 * (fallDistance - 3.0);
        } else {
            smashBonus = 22.0 + (fallDistance - 8.0);
        }
        double densityBonus = Math.max(0, densityLevel) * 0.5 * fallDistance;
        double raw = Math.max(1.0, baseDamage) + smashBonus + densityBonus;
        if (critical) {
            raw *= 1.5;
        }

        double armor = Math.max(0.0, targetArmor);
        double t = 2.0 + Math.max(0.0, targetToughness) / 4.0;
        double effArmor = Mth.clamp((float) (armor - raw / t), (float) (armor * 0.2), 20.0f);
        double armorFrac = Mth.clamp((float) (effArmor / 25.0 - Math.max(0, breachLevel) * 0.15), 0.0f, 1.0f);
        double afterArmor = raw * (1.0 - armorFrac);

        double cappedEpf = Mth.clamp((float) targetProtEpf, 0.0f, 20.0f);
        double afterProt = afterArmor * (1.0 - cappedEpf / 25.0);

        double resMul = targetResistanceLevel > 0
                ? Math.max(0.0, 1.0 - targetResistanceLevel * 0.20)
                : 1.0;
        return afterProt * resMul;
    }

    public static double computeRequiredPopFallHeight(
            double targetHp,
            double targetAbsorption,
            double safetyHp,
            double baseDamage,
            int densityLevel,
            int breachLevel,
            boolean critical,
            double targetArmor,
            double targetToughness,
            int targetProtEpf,
            int targetResistanceLevel,
            double maxClimbHeight
    ) {
        double needed = Math.max(1.0, targetHp) + Math.max(0.0, targetAbsorption) + Math.max(0.0, safetyHp);
        double cap = Math.max(4.0, maxClimbHeight);
        if (targetResistanceLevel >= 5) {
            return Math.min(cap, 6.0);
        }
        if (computeMaceDamage(1.6, baseDamage, densityLevel, breachLevel, critical,
                targetArmor, targetToughness, targetProtEpf, targetResistanceLevel) >= needed) {
            return 2.0;
        }
        if (computeMaceDamage(cap, baseDamage, densityLevel, breachLevel, critical,
                targetArmor, targetToughness, targetProtEpf, targetResistanceLevel) < needed) {
            return cap;
        }
        double lo = 1.6;
        double hi = cap;
        for (int i = 0; i < 28; i++) {
            double mid = 0.5 * (lo + hi);
            double dmg = computeMaceDamage(mid, baseDamage, densityLevel, breachLevel, critical,
                    targetArmor, targetToughness, targetProtEpf, targetResistanceLevel);
            if (dmg >= needed) {
                hi = mid;
            } else {
                lo = mid;
            }
        }
        return Math.min(cap, Math.max(2.0, hi + 0.35));
    }

    public static double computeDropReleaseAltitude(double requiredFallHeight) {
        return Math.max(3.6, requiredFallHeight + 1.9);
    }

    public static boolean shouldReleaseForDrop(
            double curHeightAbove,
            double projectedHeightAbove,
            double dropAltitude,
            double horizDist,
            double requiredFallHeight,
            double vy
    ) {
        double dropHorizRadius = Mth.clamp(1.6 + requiredFallHeight * 0.06, 1.9, 2.8);
        return horizDist <= dropHorizRadius
                && (curHeightAbove >= dropAltitude - 0.5
                || (curHeightAbove >= dropAltitude - 2.0 && projectedHeightAbove >= dropAltitude + 0.3 && vy > 0.15));
    }

    public static boolean shouldStartDiveFromClimb(
            double curHeightAbove,
            double projectedHeightAbove,
            double dropAltitude,
            double horizDist,
            double requiredFallHeight,
            double vy
    ) {
        return shouldReleaseForDrop(curHeightAbove, projectedHeightAbove, dropAltitude, horizDist, requiredFallHeight, vy)
                || (curHeightAbove >= dropAltitude - 0.8 && horizDist <= Math.max(4.5, requiredFallHeight * 0.55));
    }

    public static boolean shouldExecuteInstantElytraSmash(
            double boxDist,
            double reach,
            double fallDistance,
            double curHeightAbove
    ) {
        return boxDist <= reach && fallDistance > 1.55;
    }

    public static boolean shouldPrepareChestplateForSmash(
            double boxDist,
            double reach,
            double fallDistance,
            double speed,
            boolean holdingSpearForHit
    ) {
        if (holdingSpearForHit || fallDistance <= 1.55) {
            return false;
        }
        double prepDist = reach + Mth.clamp(speed * 1.45, 1.8, 3.5);
        return boxDist <= prepDist;
    }

    public static boolean shouldDropFreefallToBuildFall(
            double curHeightAbove,
            double horizDist,
            double fallDistance,
            double vy,
            boolean holdingSpearForHit
    ) {
        return !holdingSpearForHit
                && fallDistance <= 1.55
                && curHeightAbove >= 2.8
                && curHeightAbove <= 7.5
                && horizDist <= 3.5
                && vy > -0.55;
    }

    public static boolean shouldAllowSpearMaceFollowup(
            boolean maceTotemPopEnabled,
            boolean targetFallFlying,
            double fallDistance
    ) {
        return maceTotemPopEnabled && !targetFallFlying && fallDistance > 1.55;
    }

    public static boolean shouldSelectSwordForChase(
            boolean totemDiveOrRecover,
            boolean holdingSpear,
            boolean holdingMace,
            double boxDist,
            double kaRange
    ) {
        return !totemDiveOrRecover && !holdingSpear && holdingMace && boxDist <= kaRange + 3.5;
    }

    public static boolean shouldFireDiveRocket(
            boolean fallFlying,
            int cdTicks,
            boolean hasActiveRocket,
            double vy,
            double velAlign,
            double speed,
            double boxDist,
            double reach
    ) {
        return fallFlying
                && cdTicks == 0
                && !hasActiveRocket
                && boxDist > reach + 0.5
                && (vy > -0.55 || velAlign < 0.78 || speed < 1.15);
    }

    public static float[] computeDropSteerVector(double dx, double dz, float playerYaw) {
        double horiz = Math.hypot(dx, dz);
        if (horiz <= 0.35) {
            return new float[]{0.0f, 0.0f};
        }
        double rad = Math.toRadians(playerYaw);
        double sin = Math.sin(rad);
        double cos = Math.cos(rad);
        double forward = (dx * (-sin) + dz * cos) / horiz;
        double strafe = (dx * cos + dz * sin) / horiz;
        float qStrafe = Math.abs(strafe) >= 0.30 ? (float) Math.signum(strafe) : 0.0f;
        float qForward = Math.abs(forward) >= 0.30 ? (float) Math.signum(forward) : 0.0f;
        return new float[]{qStrafe, qForward};
    }

    public static boolean shouldFireClimbRocket(
            boolean fallFlying,
            int cdTicks,
            boolean hasActiveRocket,
            double speed,
            double vy,
            double velAlignment,
            double pitchDeg,
            double projectedHeightAbove,
            double dropAltitude,
            double dist3D
    ) {
        if (!fallFlying || cdTicks > 0 || hasActiveRocket) {
            return false;
        }
        if (vy > 0.06 && pitchDeg > 8.0) {
            return true;
        }
        if (speed > 0.35 && velAlignment < 0.65 && dist3D > 3.2) {
            return true;
        }
        if (projectedHeightAbove >= dropAltitude - 0.5 && pitchDeg < 0.0) {
            return false;
        }
        if (projectedHeightAbove < dropAltitude - 1.0 && speed < 1.30) {
            return true;
        }
        return speed < 1.12;
    }

    public static boolean shouldEngageRecast(
            boolean elytraRecastEnabled,
            boolean targetFallFlying,
            double distToTarget,
            double killAuraRange
    ) {
        return elytraRecastEnabled && !targetFallFlying && distToTarget <= killAuraRange;
    }

    public static boolean shouldMaintainRecast(
            boolean elytraRecastEnabled,
            boolean targetAlive,
            boolean targetFallFlying,
            double distToTarget,
            double killAuraRange
    ) {
        return elytraRecastEnabled && targetAlive && !targetFallFlying && distToTarget <= killAuraRange;
    }

    public static boolean shouldActivateAirStuck(
            boolean onGround,
            boolean inWaterOrLava,
            boolean onClimbable,
            boolean creativeFlying,
            int cooldownTicks
    ) {
        return !onGround && !inWaterOrLava && !onClimbable && !creativeFlying && cooldownTicks <= 0;
    }

    private void disengageRecast(Minecraft mc, boolean restoreElytra) {
        AirStuckModule airStuck = ModuleManager.getInstance().getAirStuck();
        if (airStuck != null && airStuck.isManagedByRecast()) {
            airStuck.releaseRecastFreeze(mc);
        }
        if (restoreElytra && swappedToChest && mc != null && mc.player != null
                && !ElytraArmorUtil.isWearingElytra(mc.player)) {
            ElytraArmorUtil.equipElytra(mc, mc.player, savedElytraSlot);
        }
        swappedToChest = false;
        recastEngaged = false;
        recastTarget = null;
        recastReengageCdTicks = 12;
    }

    public void onAttack(Player player, Entity target) {
        pursuitSide = -pursuitSide;
        if (!isEnabled() || !options.isSelected("Defend Evasion") || !activeCombat || player == null
                || target != activeTarget || !player.isFallFlying()
                || !(target instanceof LivingEntity lv) || !lv.isFallFlying()) {
            return;
        }
        evadeTicks = 5;
        evadeSide = -evadeSide;
    }

    // ---- Pure testable Elytra Resolver & Flight math ----

    /**
     * Predicts future target anchor using tracked velocity, acceleration and optional latency compensation.
     */
    public static Vec3 resolveTargetPosition(
            Vec3 curPos,
            Vec3 velocity,
            Vec3 acceleration,
            double baseLeadTicks,
            double pingMs,
            boolean pingComp
    ) {
        if (curPos == null) {
            return Vec3.ZERO;
        }
        Vec3 vel = velocity != null ? velocity : Vec3.ZERO;
        Vec3 acc = acceleration != null ? acceleration : Vec3.ZERO;
        double spd = vel.length();
        if (spd < 0.12) {
            return curPos;
        }
        double speedFactor = Mth.clamp((spd - 0.10) / 0.45, 0.0, 1.0);
        double lead = baseLeadTicks * speedFactor
                + (pingComp ? Mth.clamp(pingMs / 50.0, 0.0, 3.5) * 0.55 : 0.0);
        lead = Math.min(6.0, lead);
        return curPos
                .add(vel.scale(lead))
                .add(acc.scale(0.5 * lead * lead * 0.40));
    }

    /**
     * Dynamically scales Elytra Resolver lookahead based on distance and closing speed so close
     * swings never over-lead while fast aerial chases track cleanly.
     */
    public static Vec3 resolveAdaptiveTargetPosition(
            Vec3 playerPos,
            double playerSpeed,
            Vec3 curPos,
            Vec3 velocity,
            Vec3 acceleration,
            double baseLeadTicks,
            double pingMs,
            boolean pingComp
    ) {
        if (curPos == null) {
            return Vec3.ZERO;
        }
        Vec3 vel = velocity != null ? velocity : Vec3.ZERO;
        Vec3 acc = acceleration != null ? acceleration : Vec3.ZERO;
        double spd = vel.length();
        if (spd < 0.12) {
            return curPos;
        }
        double dist = playerPos != null ? playerPos.distanceTo(curPos) : 12.0;
        double speedFactor = Mth.clamp((spd - 0.10) / 0.45, 0.0, 1.0);
        double pingTicks = pingComp ? Mth.clamp(pingMs / 50.0, 0.0, 3.5) * 0.55 : 0.0;
        double fullLead = Math.min(6.0, baseLeadTicks * speedFactor + pingTicks);
        double interceptTicks = (dist / Math.max(1.1, playerSpeed)) * 0.85;
        double lead = dist < 4.5
                ? fullLead * Mth.clamp(dist / 4.5, 0.35, 1.0)
                : Math.min(fullLead, Math.max(0.5 * baseLeadTicks * speedFactor, interceptTicks + pingTicks * 0.5));
        return curPos
                .add(vel.scale(lead))
                .add(acc.scale(0.5 * lead * lead * 0.40));
    }

    /**
     * QuickClient pursuit prediction: optional lead along target velocity and target look direction.
     */
    public static Vec3 predictPursuitTarget(
            Vec3 targetPos, Vec3 targetVel, Vec3 targetLook, String predictMode,
            double predictBps, double predictStrength
    ) {
        if (targetPos == null) {
            return Vec3.ZERO;
        }
        Vec3 vel = targetVel != null ? targetVel : Vec3.ZERO;
        double speed = Math.hypot(vel.x, vel.z);
        double strength = Math.max(0.0, predictStrength);
        double bps = Math.max(5.0, predictBps);
        if ("From Rotation".equals(predictMode)) {
            Vec3 look = targetLook != null ? new Vec3(targetLook.x, 0.0, targetLook.z) : Vec3.ZERO;
            double lead = strength * 0.25;
            Vec3 result = targetPos.add(vel.scale(lead));
            if (look.lengthSqr() > 1.0E-6) {
                double lookLead = Math.min(bps / 20.0, speed) * lead;
                result = result.add(look.normalize().scale(lookLead));
            }
            return result;
        }
        double ratio = Math.min(1.5, speed * 20.0 / bps);
        double lead = Math.max(0.0, strength * 0.35 * ratio);
        return targetPos.add(vel.scale(lead));
    }

    /**
     * Scores obstacle-safe pursuit points behind and around the target (QuickClient method05303/05305).
     */
    public static Vec3 computePursuitPoint(
            ClientLevel level, LocalPlayer player, Vec3 targetEye, Vec3 targetVel, Vec3 targetLook,
            Vec3 playerEye, Vec3 playerVel, float curYaw, float curPitch,
            double lagDistance, String pursuitMode, int side
    ) {
        if (targetEye == null || playerEye == null) {
            return null;
        }
        Vec3 dir = new Vec3(
                targetVel != null ? targetVel.x : 0.0,
                0.0,
                targetVel != null ? targetVel.z : 0.0
        );
        if (dir.lengthSqr() < 1.0E-4 && targetLook != null) {
            dir = new Vec3(targetLook.x, 0.0, targetLook.z);
        }
        if (dir.lengthSqr() < 1.0E-4) {
            Vec3 towardPlayer = playerEye.subtract(targetEye);
            dir = new Vec3(towardPlayer.x, 0.0, towardPlayer.z);
        }
        dir = dir.lengthSqr() < 1.0E-4 ? new Vec3(0.0, 0.0, 1.0) : dir.normalize().reverse();
        Vec3 perp = new Vec3(-dir.z, 0.0, dir.x);
        perp = perp.lengthSqr() < 1.0E-4 ? new Vec3(1.0, 0.0, 0.0) : perp.normalize();
        double modeScale = "Full Rage".equals(pursuitMode) ? 0.82 : ("Half Rage".equals(pursuitMode) ? 1.0 : 1.15);
        double base = Math.max(5.0, lagDistance) * modeScale;
        List<Vec3> offsets = new java.util.ArrayList<>();
        for (double distance : new double[]{base, base + 2.5, base + 5.0}) {
            double vertical = Math.clamp(distance * 0.3, -1.5, 1.5);
            Vec3 forward = dir.scale(distance);
            Vec3 sideways = perp.scale(distance);
            offsets.add(forward.add(0.0, vertical, 0.0));
            offsets.add(forward.add(perp.scale(distance * 0.5)).add(0.0, vertical, 0.0));
            offsets.add(forward.subtract(perp.scale(distance * 0.5)).add(0.0, vertical, 0.0));
            offsets.add(sideways.add(0.0, vertical, 0.0));
            offsets.add(sideways.reverse().add(0.0, vertical, 0.0));
        }
        Vec3 preferred = null;
        Vec3 other = null;
        double preferredScore = Double.NEGATIVE_INFINITY;
        double otherScore = Double.NEGATIVE_INFINITY;
        for (Vec3 offset : offsets) {
            double horizontal = Math.hypot(offset.x, offset.z);
            if (horizontal < 1.0) {
                continue;
            }
            Vec3 point = targetEye.add(offset);
            if (!isSafePursuitPoint(level, player, point, playerEye)
                    || !isPursuitPathSafe(level, player, playerEye, point)) {
                continue;
            }
            double angle = pursuitAngleDistance(playerEye, point, curYaw, curPitch);
            double verticalRatio = Math.max(0.0, offset.y) / Math.max(0.5, horizontal);
            double verticalPenalty = Math.max(0.0, verticalRatio - 0.3) * 6.0;
            double align = Math.max(0.0, (offset.x * dir.x + offset.z * dir.z) / horizontal);
            double score = -angle + align * 6.0 + horizontal * 0.2 - verticalPenalty;
            double lateral = offset.x * perp.x + offset.z * perp.z;
            if (lateral * side > 0.0) {
                if (score > preferredScore) {
                    preferredScore = score;
                    preferred = point;
                }
            } else if (score > otherScore) {
                otherScore = score;
                other = point;
            }
        }
        return preferred != null ? preferred : other;
    }

    private static double pursuitAngleDistance(Vec3 eye, Vec3 point, float curYaw, float curPitch) {
        Vec3 delta = point.subtract(eye);
        double horizontal = Math.hypot(delta.x, delta.z);
        float yaw = (float) (Math.toDegrees(Math.atan2(delta.z, delta.x)) - 90.0);
        float pitch = (float) -Math.toDegrees(Math.atan2(delta.y, horizontal));
        return Math.abs(Mth.wrapDegrees(yaw - curYaw)) + Math.abs(pitch - curPitch);
    }

    private static boolean isSafePursuitPoint(
            ClientLevel level, LocalPlayer player, Vec3 point, Vec3 playerEye
    ) {
        if (level == null || player == null || point == null || playerEye == null) {
            return true;
        }
        Vec3 movement = point.subtract(playerEye);
        AABB box = player.getBoundingBox().move(movement).inflate(0.3);
        if (!level.noCollision(player, box) || level.containsAnyLiquid(box)) {
            return false;
        }
        BlockPos min = BlockPos.containing(box.minX, box.minY, box.minZ);
        BlockPos max = BlockPos.containing(box.maxX, box.maxY, box.maxZ);
        if (Math.abs(max.getX() - min.getX()) > 8 || Math.abs(max.getY() - min.getY()) > 8
                || Math.abs(max.getZ() - min.getZ()) > 8) {
            return true;
        }
        for (BlockPos pos : BlockPos.betweenClosed(min, max)) {
            BlockState state = level.getBlockState(pos);
            if (state.isAir()) {
                continue;
            }
            if (state.is(BlockTags.LEAVES)) {
                return false;
            }
            String path = BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath();
            if (path.contains("glass")) {
                return false;
            }
        }
        return true;
    }

    private static boolean isPursuitPathSafe(
            ClientLevel level, LocalPlayer player, Vec3 from, Vec3 to
    ) {
        if (level == null || player == null || from == null || to == null) {
            return true;
        }
        double distance = from.distanceTo(to);
        int steps = Math.max(2, (int) Math.ceil(distance / 0.4));
        for (int i = 1; i <= steps; i++) {
            Vec3 sample = from.add(to.subtract(from).scale((double) i / steps));
            if (!isSafePursuitPoint(level, player, sample, from)) {
                return false;
            }
        }
        return true;
    }

    /**
     * Combat-optimal flight point:
     * - Mace drop: climb directly above the target to the lethal fall altitude, then dive onto chest.
     * - Spear double-pop setup: approach target chest/upper torso directly with lead.
     * - Fallback: direct intercept toward target center.
     */
    public static Vec3 computeCombatAimPoint(
            Vec3 playerEye, Vec3 playerVel, Vec3 targetPos, double targetHeight, Vec3 targetVel,
            boolean useMaceDrop, boolean hasSpear, boolean spearCombo,
            double requiredFall, double climbAlt, double maxLeadDistance
    ) {
        if (targetPos == null) {
            return Vec3.ZERO;
        }
        Vec3 vel = targetVel != null ? targetVel : Vec3.ZERO;
        double eyeY = playerEye != null ? playerEye.y : targetPos.y + 1.62;
        double playerY = eyeY - 1.62;
        double curHeightAbove = playerY - targetPos.y;
        double horizDist = playerEye != null
                ? Math.hypot(targetPos.x - playerEye.x, targetPos.z - playerEye.z)
                : 0.0;
        if (useMaceDrop) {
            if (shouldStartStraightDive(curHeightAbove, climbAlt, horizDist)) {
                double diveLead = Mth.clamp(horizDist / 3.0, 0.0, 1.5);
                Vec3 base = applyLeadLimit(targetPos, vel.scale(diveLead), maxLeadDistance);
                return base.add(0.0, targetHeight * 0.5, 0.0);
            }
            double verticalRate = playerVel != null ? Math.max(0.25, playerVel.y * 0.5 + 0.75) : 0.75;
            double climbTicks = Math.max(0.0, climbAlt - curHeightAbove) / verticalRate;
            double leadTicks = Mth.clamp(climbTicks * 0.55, 0.0, 8.0);
            Vec3 base = applyLeadLimit(targetPos, vel.scale(leadTicks), maxLeadDistance);
            return new Vec3(base.x, targetPos.y + climbAlt, base.z);
        }
        double leadTicks = playerEye != null
                ? Mth.clamp(playerEye.distanceTo(targetPos) / 12.0, 0.0, 1.5)
                : 0.5;
        Vec3 base = applyLeadLimit(targetPos, vel.scale(leadTicks), maxLeadDistance);
        double aimHeight = hasSpear && spearCombo ? targetHeight * 0.72 + 0.35 : targetHeight * 0.6;
        return base.add(0.0, aimHeight, 0.0);
    }

    private static Vec3 applyLeadLimit(Vec3 targetPos, Vec3 leadOffset, double maxLeadDistance) {
        if (leadOffset == null || leadOffset.lengthSqr() < 1.0E-8) {
            return targetPos;
        }
        if (maxLeadDistance <= 0.0) {
            return targetPos;
        }
        double leadLen = leadOffset.length();
        if (leadLen > maxLeadDistance) {
            return targetPos.add(leadOffset.scale(maxLeadDistance / leadLen));
        }
        return targetPos.add(leadOffset);
    }

    /**
     * Translates {@code curBox} from {@code curPos} to {@code resolvedPos}.
     */
    public static AABB resolveTargetBox(AABB curBox, Vec3 curPos, Vec3 resolvedPos) {
        if (curBox == null || curPos == null || resolvedPos == null) {
            return curBox;
        }
        return curBox.move(resolvedPos.x - curPos.x, resolvedPos.y - curPos.y, resolvedPos.z - curPos.z);
    }

    /**
     * Computes aerial pursuit or evasion [yaw, pitch] angles for Smart, Intercept, Overfly, Orbit or Defend Evasion.
     */
    public static float[] computeFlightAngles(
            String flightMode,
            Vec3 playerPos,
            Vec3 playerVel,
            Vec3 resolvedPos,
            double targetHeight,
            double dist,
            boolean evading,
            int evadeSide,
            double orbitAngleRad
    ) {
        return computeFlightAngles(
                flightMode, playerPos, playerVel, resolvedPos,
                targetHeight, dist, evading, evadeSide, orbitAngleRad, true, 3.0
        );
    }

    public static float[] computeFlightAngles(
            String flightMode,
            Vec3 playerPos,
            Vec3 playerVel,
            Vec3 resolvedPos,
            double targetHeight,
            double dist,
            boolean evading,
            int evadeSide,
            double orbitAngleRad,
            boolean targetFallFlying,
            double killAuraRange
    ) {
        return computeFlightAngles(
                flightMode, playerPos, playerVel, resolvedPos,
                targetHeight, dist, evading, evadeSide, orbitAngleRad,
                targetFallFlying, killAuraRange, false
        );
    }

    public static float[] computeFlightAngles(
            String flightMode,
            Vec3 playerPos,
            Vec3 playerVel,
            Vec3 resolvedPos,
            double targetHeight,
            double dist,
            boolean evading,
            int evadeSide,
            double orbitAngleRad,
            boolean targetFallFlying,
            double killAuraRange,
            boolean hasMace
    ) {
        if (playerPos == null || resolvedPos == null) {
            return new float[]{0.0f, 0.0f};
        }
        if (evading) {
            float[] toTarget = CrystalAuraModule.computeLookAngles(
                    playerPos, resolvedPos.add(0.0, targetHeight * 0.5, 0.0)
            );
            int side = evadeSide >= 0 ? 1 : -1;
            return new float[]{Mth.wrapDegrees(toTarget[0] + side * 34.0f), -24.0f};
        }

        String mode = flightMode == null ? "Smart" : flightMode;
        Vec3 aimPoint;
        boolean clampClimbPitch = false;
        boolean useOrbitOrEvade = false;
        double horizDist = Math.hypot(resolvedPos.x - playerPos.x, resolvedPos.z - playerPos.z);
        double heightAbove = playerPos.y - resolvedPos.y;
        double vy = playerVel != null ? playerVel.y : 0.0;
        double projectedHeight = heightAbove + Math.max(0.0, vy) * 7.5;
        if (hasMace && !targetFallFlying && ("Smart".equals(mode) || "Overfly".equals(mode))) {
            if (horizDist <= 5.5 && (heightAbove >= 5.5 || (heightAbove >= 4.0 && vy > 0.35))) {
                // Overhead with enough height (or upward momentum carrying us there): dive onto target chest
                aimPoint = resolvedPos.add(0.0, targetHeight * 0.65, 0.0);
            } else if (dist > 4.2 && dist <= 22.0 && heightAbove < 7.5 && projectedHeight < 8.0) {
                // Gain Mace fall height cleanly without overshooting skyward
                aimPoint = resolvedPos.add(0.0, targetHeight + 8.5, 0.0);
                clampClimbPitch = true;
            } else {
                aimPoint = computeInterceptPoint(playerPos, playerVel, resolvedPos, targetHeight, dist, mode, targetFallFlying);
            }
        } else if ("Smart".equals(mode) && !targetFallFlying && dist <= 9.5 && dist > Math.max(1.5, killAuraRange)) {
            // Swoop over grounded enemy right into KillAura/Recast reach
            aimPoint = resolvedPos.add(0.0, targetHeight * 0.90, 0.0);
        } else if ("Overfly".equals(mode)) {
            aimPoint = resolvedPos.add(0.0, targetHeight + (dist > 4.5 ? 2.6 : 0.9), 0.0);
        } else if ("Orbit".equals(mode)) {
            double r = dist > 5.0 ? 1.5 : 2.9;
            aimPoint = resolvedPos.add(Math.cos(orbitAngleRad) * r, targetHeight * 0.65 + 0.8, Math.sin(orbitAngleRad) * r);
            useOrbitOrEvade = true;
        } else {
            aimPoint = computeInterceptPoint(playerPos, playerVel, resolvedPos, targetHeight, dist, mode, targetFallFlying);
        }
        float[] res = useOrbitOrEvade
                ? CrystalAuraModule.computeLookAngles(playerPos, aimPoint)
                : computeVelocityPursuitAngles(playerPos, playerVel, aimPoint, dist);
        if (clampClimbPitch) {
            res[1] = Math.max(-32.0f, res[1]);
        }
        return res;
    }

    /**
     * Angular velocity-pursuit steering: counter-steers laterally (up to ~53 deg) to kill Elytra
     * inertia drift cleanly across medium distances while tapering to zero lead inside strike range.
     */
    public static float[] computeVelocityPursuitAngles(
            Vec3 playerPos, Vec3 playerVel, Vec3 targetPoint, double dist3D
    ) {
        return computeVelocityPursuitAngles(playerPos, playerVel, targetPoint, dist3D, 3.0);
    }

    public static float[] computeVelocityPursuitAngles(
            Vec3 playerPos, Vec3 playerVel, Vec3 targetPoint, double dist3D, double zeroLeadDist
    ) {
        if (playerPos == null || targetPoint == null) {
            return new float[]{0.0f, 0.0f};
        }
        float[] base = CrystalAuraModule.computeLookAngles(playerPos, targetPoint);
        double dx = targetPoint.x - playerPos.x;
        double dy = targetPoint.y - playerPos.y;
        double dz = targetPoint.z - playerPos.z;
        double hLen = Math.hypot(dx, dz);
        if (playerVel == null || hLen <= 0.35) {
            return base;
        }

        double ux = dx / hLen;
        double uz = dz / hLen;
        double rx = -uz;
        double rz = ux;
        double vClose = playerVel.x * ux + playerVel.z * uz;
        double vLat = playerVel.x * rx + playerVel.z * rz;
        if (vClose > 0.35 && Math.abs(vLat) <= 0.22) {
            return base;
        }

        float distTaper = Mth.clamp((float) ((dist3D - zeroLeadDist) / 2.4), 0.0f, 1.0f);
        double horizSpeed = Math.hypot(playerVel.x, playerVel.z);
        double tLat = Mth.clamp((Math.abs(vLat) - 0.22) / 0.55, 0.0, 1.0);
        double tClose = Mth.clamp((0.65 - vClose) / 0.55, 0.0, 1.0);
        double severity = Math.max(tLat, tClose);
        double gain = Mth.lerp(severity, 0.38, 1.25);
        double maxCorrRad = Mth.lerp(severity, 0.22, 0.72);
        double desiredSide = Mth.clamp(-vLat * gain * distTaper, -1.65, 1.65);
        double desiredFwd = Math.max(0.70, Math.min(1.50, Math.max(horizSpeed, 0.90)));
        double corrAngle = Mth.clamp(Math.atan2(desiredSide, desiredFwd), -maxCorrRad, maxCorrRad);

        double cosA = Math.cos(corrAngle);
        double sinA = Math.sin(corrAngle);
        double steerX = ux * cosA + rx * sinA;
        double steerZ = uz * cosA + rz * sinA;
        float yaw = Mth.wrapDegrees((float) Math.toDegrees(Math.atan2(-steerX, steerZ)));

        float pitch = base[1];
        if (distTaper > 0.05f && ((playerVel.y > 0.12 && dy < 1.2) || (playerVel.y < -0.25 && dy > -0.5))) {
            double effDy = dy + Mth.clamp(-playerVel.y * 0.95 * distTaper, -2.5, 2.5);
            pitch = Mth.clamp((float) Math.toDegrees(-Math.atan2(effDy, Math.max(1e-5, hLen))), -85.0f, 85.0f);
        }
        return new float[]{yaw, pitch};
    }

    private static Vec3 computeInterceptPoint(
            Vec3 playerPos, Vec3 playerVel, Vec3 resolvedPos, double targetHeight,
            double dist, String mode, boolean targetFallFlying
    ) {
        if (!targetFallFlying) {
            return new Vec3(resolvedPos.x, resolvedPos.y + Math.max(1.15, targetHeight * 0.72), resolvedPos.z);
        }
        Vec3 pv = playerVel != null ? playerVel : Vec3.ZERO;
        double yOffset = ("Smart".equals(mode) && dist <= 5.5 && Math.hypot(pv.x, pv.z) > 1.35)
                ? targetHeight * 0.85
                : targetHeight * 0.65;
        return new Vec3(resolvedPos.x, resolvedPos.y + yOffset, resolvedPos.z);
    }

    @Override
    public void onTick(Minecraft mc) {
        if (mc == null || mc.player == null || mc.level == null || mc.gameMode == null || !mc.player.isAlive()) {
            releaseAutoSpearUse(mc, mc != null ? mc.player : null, true);
            disengageRecast(mc, false);
            airStuckCooldownTicks = 0;
            resetState();
            lastPlayer = null;
            lastLevel = null;
            return;
        }
        LocalPlayer player = mc.player;
        ClientLevel level = mc.level;
        if (player != lastPlayer || level != lastLevel) {
            releaseAutoSpearUse(mc, player, true);
            disengageRecast(mc, false);
            airStuckCooldownTicks = 0;
            resetState();
            lastPlayer = player;
            lastLevel = level;
        }

        if (fireworkCdTicks > 0) {
            fireworkCdTicks--;
        }
        if (groundJumpCdTicks > 0) {
            groundJumpCdTicks--;
        }
        if (evadeTicks > 0) {
            evadeTicks--;
        }
        if (avoidHoldTicks > 0) {
            avoidHoldTicks--;
        }
        if (airStuckCooldownTicks > 0) {
            airStuckCooldownTicks--;
        }
        if (recastReengageCdTicks > 0) {
            recastReengageCdTicks--;
        }
        if (elytraPacketCdTicks > 0) {
            elytraPacketCdTicks--;
        }
        if (armorSwapCdTicks > 0) {
            armorSwapCdTicks--;
        }
        if (spearComboCdTicks > 0) {
            spearComboCdTicks--;
        }
        if (passResetTicks > 0) {
            passResetTicks--;
        }
        orbitAngleRad = (orbitAngleRad + 0.34) % (Math.PI * 2.0);
        climbAngleRad = (climbAngleRad + 0.10) % (Math.PI * 2.0);
        safetyOverrideActive = false;

        FreecamModule freecam = ModuleManager.getInstance().getFreecam();
        if (Module.isScreenBlocking(mc, workInGui.get())
                || AutoSwapModule.isWheelActive()
                || EmotesModule.isWheelActive()
                || (freecam != null && freecam.isEnabled())
                || (options.isSelected("Pause On Use") && isUsingNonSpearItem(mc, player))) {
            releaseAutoSpearUse(mc, player);
            disengageRecast(mc, true);
            activeCombat = false;
            relaxSilentRotation(player, mc);
            return;
        }

        KillAuraModule killAura = ModuleManager.getInstance().getKillAura();
        if (killAura == null || !killAura.isEnabled()) {
            releaseAutoSpearUse(mc, player);
            disengageRecast(mc, true);
            activeTarget = null;
            activeCombat = false;
            relaxSilentRotation(player, mc);
            return;
        }

        // AutoMace owns Elytra <-> Chestplate swaps and flight steering while active
        AutoMaceModule autoMace = ModuleManager.getInstance().getAutoMace();
        if (autoMace != null && autoMace.isActive()) {
            releaseAutoSpearUse(mc, player, true);
            disengageRecast(mc, false);
            clearDropSteer();
            spearDoublePopMaceFollowup = false;
            spearHitLandedForSmash = false;
            totemPopControlling = false;
            totemPopPhase = TotemPopPhase.CLIMB;
            activeCombat = false;
            silentActive = false;
            return;
        }

        LivingEntity target = findTarget(player, level, killAura);
        activeTarget = target;
        if (target == null) {
            releaseAutoSpearUse(mc, player, true);
            disengageRecast(mc, true);
            clearDropSteer();
            if (totemPopControlling || totemSavedWeaponSlot >= 0 || savedOffhandSpearSlot >= 0) {
                restoreTotemPopGear(mc, player);
            }
            spearDoublePopMaceFollowup = false;
            spearHitLandedForSmash = false;
            spearTrackedTargetId = -1;
            prevTargetHurtTime = 0;
            totemPopControlling = false;
            totemPopPhase = TotemPopPhase.CLIMB;
            activeCombat = false;
            relaxSilentRotation(player, mc);
            return;
        }

        boolean targetHurtJustSpiked = target.getId() == spearTrackedTargetId && target.hurtTime > prevTargetHurtTime;
        spearTrackedTargetId = target.getId();
        prevTargetHurtTime = target.hurtTime;

        Inventory inv = player.getInventory();
        if (shouldRunTotemPop(inv, player, target)) {
            if (recastEngaged) {
                disengageRecast(mc, false);
            }
            totemPopControlling = true;
            activeCombat = true;
            updateHistories(level, player.tickCount);
            Vec3 curTargetPos = target.position();
            Vec3 pvel = player.getDeltaMovement();
            Vec3 resolvedPos = curTargetPos;
            if (elytraResolver.get()) {
                TrackHistory hist = histories.get(target.getId());
                Vec3 vel = hist != null ? hist.velocity : target.getDeltaMovement();
                Vec3 acc = hist != null ? hist.accel : Vec3.ZERO;
                double pingMs = resolvePingMs(mc, player);
                resolvedPos = resolveAdaptiveTargetPosition(
                        player.getEyePosition(), pvel.length(),
                        curTargetPos, vel, acc, resolverStrength.get(), pingMs, pingCompensation.get()
                );
            }
            lastResolvedPos = resolvedPos;
            lastResolvedBox = resolveTargetBox(target.getBoundingBox(), curTargetPos, resolvedPos);
            tickTotemPop(mc, player, level, inv, target, resolvedPos, targetHurtJustSpiked);
            return;
        } else if (totemPopControlling) {
            clearDropSteer();
            if (totemSavedWeaponSlot >= 0 || savedOffhandSpearSlot >= 0 || !ElytraArmorUtil.isWearingElytra(player)) {
                restoreTotemPopGear(mc, player);
                lastArmorSwapTick = player.tickCount;
            }
            spearDoublePopMaceFollowup = false;
            spearHitLandedForSmash = false;
            totemPopControlling = false;
            totemPopPhase = TotemPopPhase.CLIMB;
        }

        double kaRange = killAura.getEffectiveAttackRange(player);
        double boxDist = TriggerBotModule.distanceToBox(player.getEyePosition(), target.getBoundingBox());
        AirStuckModule airStuck = ModuleManager.getInstance().getAirStuck();

        // Built-in Elytra Recast: unlimited AirStuck + Chestplate on grounded targets within KillAura reach
        if (recastEngaged) {
            if (!shouldMaintainRecast(elytraRecast.get(), target.isAlive() && !target.isRemoved(),
                    target.isFallFlying(), boxDist, kaRange + 0.45)) {
                disengageRecast(mc, true);
            } else {
                recastTarget = target;
                activeCombat = false;
                if (ElytraArmorUtil.isWearingElytra(player) && armorSwapCdTicks == 0) {
                    int slot = ElytraArmorUtil.exitElytraChestSlot(mc, player);
                    armorSwapCdTicks = 4;
                    if (slot >= 0) {
                        savedElytraSlot = slot;
                        swappedToChest = true;
                        lastArmorSwapTick = player.tickCount;
                        lastUseItemTick = player.tickCount;
                    }
                }
                if (player.isFallFlying() && !ElytraArmorUtil.isWearingElytra(player)) {
                    player.stopFallFlying();
                }
                if (airStuck != null && !airStuck.isManagedByRecast() && shouldActivateAirStuck(
                        player.onGround(),
                        player.isInWater() || player.isInLava(),
                        player.onClimbable(),
                        player.getAbilities().flying,
                        airStuckCooldownTicks
                )) {
                    airStuck.engageRecastFreeze(mc);
                }
                relaxSilentRotation(player, mc);
                return;
            }
        } else if (recastReengageCdTicks == 0
                && shouldEngageRecast(elytraRecast.get(), target.isFallFlying(), boxDist, kaRange)) {
            releaseAutoSpearUse(mc, player);
            recastEngaged = true;
            recastTarget = target;
            activeCombat = false;
            if (ElytraArmorUtil.isWearingElytra(player)) {
                int slot = ElytraArmorUtil.exitElytraChestSlot(mc, player);
                armorSwapCdTicks = 4;
                if (slot >= 0) {
                    savedElytraSlot = slot;
                    swappedToChest = true;
                    lastArmorSwapTick = player.tickCount;
                    lastUseItemTick = player.tickCount;
                }
            }
            if (player.isFallFlying() && !ElytraArmorUtil.isWearingElytra(player)) {
                player.stopFallFlying();
            }
            if (airStuck != null && shouldActivateAirStuck(
                    player.onGround(),
                    player.isInWater() || player.isInLava(),
                    player.onClimbable(),
                    player.getAbilities().flying,
                    airStuckCooldownTicks
            )) {
                airStuck.engageRecastFreeze(mc);
            }
            silentActive = false;
            return;
        }

        activeCombat = true;

        updateHistories(level, player.tickCount);
        Vec3 curTargetPos = target.position();
        Vec3 pvel = player.getDeltaMovement();
        Vec3 resolvedPos = curTargetPos;
        if (elytraResolver.get()) {
            TrackHistory hist = histories.get(target.getId());
            Vec3 vel = hist != null ? hist.velocity : target.getDeltaMovement();
            Vec3 acc = hist != null ? hist.accel : Vec3.ZERO;
            double pingMs = resolvePingMs(mc, player);
            resolvedPos = resolveAdaptiveTargetPosition(
                    player.getEyePosition(), pvel.length(),
                    curTargetPos, vel, acc, resolverStrength.get(), pingMs, pingCompensation.get()
            );
        }
        lastResolvedPos = resolvedPos;
        lastResolvedBox = resolveTargetBox(target.getBoundingBox(), curTargetPos, resolvedPos);

        double dist = player.position().distanceTo(curTargetPos);
        double groundClearance = computeGroundClearance(level,
                player.getX() + pvel.x * 1.8, player.getY(), player.getZ() + pvel.z * 1.8);

        if (!player.isFallFlying() && ElytraArmorUtil.hasUsableElytra(inv, player)) {
            releaseAutoSpearUse(mc, player);
            if (!ElytraArmorUtil.isWearingElytra(player)) {
                if (armorSwapCdTicks == 0) {
                    ElytraArmorUtil.equipElytra(mc, player, savedElytraSlot);
                    armorSwapCdTicks = 4;
                    lastArmorSwapTick = player.tickCount;
                    lastUseItemTick = player.tickCount;
                }
                return;
            }
            float[] toTarget = CrystalAuraModule.computeLookAngles(player.getEyePosition(), resolvedPos);
            applyFlightRotation(mc, player, toTarget[0], -24.0f, 115.0f, 0.14f);
            requestVanillaTakeoffJump(player);
            return;
        }

        double speed = pvel.length();
        double dxT = resolvedPos.x - player.getX();
        double dzT = resolvedPos.z - player.getZ();
        double hLenT = Math.hypot(dxT, dzT);
        double vClose = hLenT > 1e-4 ? (pvel.x * dxT + pvel.z * dzT) / hLenT : 0.0;
        if (!target.isFallFlying() && boxDist <= 2.4 && vClose < -0.15 && passResetTicks == 0) {
            passResetTicks = 5;
        }
        boolean hasMace = ElytraArmorUtil.findAnyItem(inv, Items.MACE) >= 0;
        boolean hasSpear = hasAnySpear(inv, player);
        boolean targetGrounded = !target.isFallFlying();
        TrackHistory flightHist = histories.get(target.getId());
        Vec3 targetVel = flightHist != null ? flightHist.velocity : target.getDeltaMovement();
        boolean combatFlight = targetGrounded
                && ((hasMace && maceTotemPop.get()) || (hasSpear && spearCombo.get()));
        float tgtYaw;
        float tgtPitch;
        if (evadeTicks > 0) {
            float[] angles = computeFlightAngles(
                    flightMode.get(), player.getEyePosition(), pvel, resolvedPos,
                    target.getBbHeight(), dist, true, evadeSide, orbitAngleRad,
                    target.isFallFlying(), kaRange, hasMace && maceTotemPop.get()
            );
            tgtYaw = angles[0];
            tgtPitch = angles[1];
        } else if (combatFlight) {
            TotemMaceCandidate bestMace = hasMace ? findBestMaceSlotAndStats(inv, target, player) : null;
            boolean useMaceDrop = bestMace != null && maceTotemPop.get();
            double requiredFall = 0.0;
            double climbAlt = 0.0;
            if (useMaceDrop) {
                double ceiling = computeCeilingAboveTarget(
                        level, target.getX(), target.getY(), target.getZ(), totemMaxHeight.get() + 4.0
                );
                climbAlt = computeDoublePopClimbAltitude(
                        bestMace.requiredFall(), spearCombo.get(), hasSpear,
                        getBestSpearDelayTicks(inv, player), totemMaxHeight.get(), ceiling
                );
                requiredFall = bestMace.requiredFall();
                lastTotemRequiredFall = requiredFall;
                lastTotemDropAltitude = climbAlt;
            }
            double modeScale = "Full Rage".equals(pursuitMode.get()) ? 1.25
                    : ("Half Rage".equals(pursuitMode.get()) ? 1.0 : 0.8);
            double maxLead = elytraLag.get() && elytraPursuit.get()
                    ? lagDistance.get() * modeScale
                    : 0.0;
            Vec3 combatAim = computeCombatAimPoint(
                    player.getEyePosition(), pvel, resolvedPos, target.getBbHeight(), targetVel,
                    useMaceDrop, hasSpear, spearCombo.get(), requiredFall, climbAlt, maxLead
            );
            double zeroLead = useMaceDrop && player.getY() < target.getY() + climbAlt - 1.0 ? 1.0 : 1.6;
            float[] combatAngles = computeVelocityPursuitAngles(
                    player.getEyePosition(), pvel, combatAim,
                    player.getEyePosition().distanceTo(combatAim), zeroLead
            );
            tgtYaw = combatAngles[0];
            tgtPitch = combatAngles[1];
            boolean collided = player.horizontalCollision
                    || !level.noCollision(player, player.getBoundingBox().inflate(0.02));
            if (collided && fireworkCdTicks == 0 && !hasActiveBoostRocket(player)) {
                tryFireBoostRocket(mc, player, 10);
            }
        } else {
            float[] angles = computeFlightAngles(
                    flightMode.get(), player.getEyePosition(), pvel, resolvedPos,
                    target.getBbHeight(), dist, false, evadeSide, orbitAngleRad,
                    target.isFallFlying(), kaRange, hasMace && maceTotemPop.get()
            );
            tgtYaw = angles[0];
            tgtPitch = angles[1];
        }
        if (passResetTicks > 0 && !target.isFallFlying() && dist < 7.5 && evadeTicks == 0) {
            tgtYaw = silentActive ? silentYaw : player.getYRot();
            tgtPitch = -16.0f;
        }

        boolean lowCeiling = false;
        double ceilingClearance = 12.0;
        if (options.isSelected("Anti-Wall Safe") && player.isFallFlying()) {
            ceilingClearance = computeCeilingClearance(level, player.getX(), player.getY(), player.getZ());
            lowCeiling = ceilingClearance < 2.2;
            Vec3 approachPt = findUnderCanopyApproachPoint(level, player, resolvedPos, target.getBbHeight());
            Vec3 navTarget = resolvedPos;
            if (approachPt != null) {
                navTarget = approachPt;
                float[] appAngles = computeVelocityPursuitAngles(
                        player.getEyePosition(), pvel, approachPt, player.position().distanceTo(approachPt)
                );
                tgtYaw = appAngles[0];
                tgtPitch = appAngles[1];
            }
            float[] safe = apply3DObstacleAvoidance(
                    level, player, navTarget, pvel, tgtYaw, tgtPitch,
                    groundClearance, ceilingClearance, target.isFallFlying(), target.getY()
            );
            tgtYaw = safe[0];
            tgtPitch = safe[1];
        }

        applyFlightRotation(mc, player, tgtYaw, tgtPitch, rotationSpeed.getFloat(), smoothness.getFloat());

        Vec3 lookDir = Vec3.directionFromRotation(silentPitch, silentYaw);
        double velAlignment = speed > 0.15 ? pvel.normalize().dot(lookDir) : 1.0;
        double heightAboveTarget = player.getY() - resolvedPos.y;

        if (savedOffhandSpearSlot >= 0 && !isSpearStack(player.getOffhandItem())) {
            savedOffhandSpearSlot = -1;
        }
        InteractionHand activeSpearHand = resolveActiveSpearHand(player);
        boolean holdingOrUsingSpear = activeSpearHand != null;
        ensureChaseSwordSelected(inv, player, holdingOrUsingSpear, boxDist, kaRange,
                maceTotemPop.get() && !target.isFallFlying());
        if (holdingOrUsingSpear && autoHoldingSpearUse && !player.isUsingItem() && mc.gameMode != null) {
            if (mc.options != null) {
                mc.options.keyUse.setDown(true);
            }
            lastUseItemTick = player.tickCount;
            InteractionHand useHand = activeSpearHand;
            withSilentPacketRotation(player, () -> mc.gameMode.useItem(player, useHand));
        }
        if (holdingOrUsingSpear && boxDist <= 7.2) {
            Vec3 centerPt = (target.isFallFlying() && lastResolvedBox != null)
                    ? lastResolvedBox.getCenter()
                    : target.getBoundingBox().getCenter();
            boolean clearForSpearLock = !options.isSelected("Anti-Wall Safe")
                    || (!isObstacleBetweenPlayerAndTarget(
                    measureClearanceAlongDir(level, player, player.getEyePosition(), centerPt.subtract(player.getEyePosition()), boxDist, target.getY()),
                    boxDist) && groundClearance >= 1.8);
            if (clearForSpearLock) {
                TrackHistory hist = histories.get(target.getId());
                Vec3 tvel = hist != null ? hist.velocity : target.getDeltaMovement();
                double pingMs = resolvePingMs(mc, player);
                float[] direct = computeSpearInterceptLookAngles(
                        player.getEyePosition(), pvel, centerPt, tvel, pingMs, pingCompensation.get()
                );
                float spearPitch = direct[1];
                if (options.isSelected("Anti-Wall Safe") && player.isFallFlying()) {
                    float safeSpearPitch = computeKineticSafePitch(
                            spearPitch, groundClearance, pvel.y, Math.hypot(pvel.x, pvel.z), lowCeiling
                    );
                    if (Math.abs(safeSpearPitch - spearPitch) > 1.5f) {
                        safetyOverrideActive = true;
                        spearPitch = safeSpearPitch;
                    }
                }
                applyFlightRotation(
                        mc, player, direct[0], spearPitch,
                        Math.min(130.0f, Math.max(rotationSpeed.getFloat(), 105.0f)),
                        Math.min(0.06f, smoothness.getFloat())
                );
                lookDir = Vec3.directionFromRotation(silentPitch, silentYaw);
                velAlignment = speed > 0.15 ? pvel.normalize().dot(lookDir) : 1.0;
            }
        }
        boolean offhandDoublePop = shouldUseOffhandSpearDoublePop(
                spearCombo.get(), maceTotemPop.get(), hasAnySpear(inv, player), hasMace, target.isFallFlying()
        );
        if (!offhandDoublePop && savedOffhandSpearSlot >= 0) {
            restoreOffhandSpear(mc, player);
        }
        if (spearCombo.get() && player.isFallFlying() && hasAnySpear(inv, player)) {
            if (!holdingOrUsingSpear
                    && shouldStartElytraSpearCharge(true, true, true, spearComboCdTicks, dist, speed, velAlignment)) {
                if (offhandDoublePop) {
                    if (prepareOffhandSpearDoublePop(mc, player, inv, target)) {
                        activeSpearHand = resolveActiveSpearHand(player);
                        holdingOrUsingSpear = activeSpearHand != null;
                    }
                } else {
                    equipBestSpear(mc, player, inv);
                    startAutoSpearUse(mc, player, InteractionHand.MAIN_HAND);
                    activeSpearHand = resolveActiveSpearHand(player);
                    holdingOrUsingSpear = activeSpearHand != null;
                }
            }
            if (holdingOrUsingSpear) {
                ItemStack spearStack = activeSpearHand == InteractionHand.OFF_HAND
                        ? player.getOffhandItem()
                        : player.getMainHandItem();
                KineticWeapon kw = spearStack.get(DataComponents.KINETIC_WEAPON);
                int spearDelay = kw != null ? kw.delayTicks() : 10;
                boolean holdForSpear = shouldHoldForSpearDiveWindow(
                        true, player.isUsingItem(), player.getTicksUsingItem(), spearDelay,
                        targetHurtJustSpiked, boxDist, speed, groundClearance
                );
                if (!holdForSpear
                        && shouldAllowSpearMaceFollowup(maceTotemPop.get(), target.isFallFlying(), player.fallDistance)
                        && shouldTriggerSpearToMaceFollowup(true, hasMace, targetHurtJustSpiked,
                        player.getTicksUsingItem(), spearDelay, boxDist, player.getY() - target.getY())) {
                    spearHitLandedForSmash = targetHurtJustSpiked && boxDist <= 6.8;
                    enterSpearDoublePopMaceFollowup(mc, player, inv, target);
                    return;
                }
                if (targetHurtJustSpiked && boxDist <= 6.8) {
                    releaseAutoSpearUse(mc, player, true);
                    spearComboCdTicks = 12;
                    holdingOrUsingSpear = false;
                } else if (autoHoldingSpearUse && !holdForSpear
                        && (boxDist < 2.15 || (boxDist <= kaRange + 0.8 && player.getTicksUsingItem() < spearDelay))) {
                    releaseAutoSpearUse(mc, player, true);
                    spearComboCdTicks = 8;
                    holdingOrUsingSpear = false;
                } else if (autoHoldingSpearUse && (dist > 28.0 || speed < 0.45)) {
                    releaseAutoSpearUse(mc, player, true);
                    holdingOrUsingSpear = false;
                }
            }
        } else if (autoHoldingSpearUse || savedOffhandSpearSlot >= 0) {
            releaseAutoSpearUse(mc, player, true);
            holdingOrUsingSpear = false;
        }

        Vec3 toTargetDir = resolvedPos.add(0.0, target.getBbHeight() * 0.6, 0.0).subtract(player.getEyePosition());
        double velAlignToTarget = (speed > 0.15 && toTargetDir.lengthSqr() > 1e-6)
                ? pvel.normalize().dot(toTargetDir.normalize())
                : 1.0;
        double rocketVelAlign = Math.max(velAlignment, velAlignToTarget);
        boolean suppressStrikeWindowRocket = (boxDist <= kaRange + 0.8 && speed >= 0.65 && velAlignToTarget >= 0.55)
                || (!player.getOffhandItem().is(Items.FIREWORK_ROCKET) && boxDist <= 13.0 && speed >= 0.90 && velAlignToTarget >= 0.72)
                || (holdingOrUsingSpear
                && !player.getOffhandItem().is(Items.FIREWORK_ROCKET)
                && dist <= 13.0
                && speed >= 0.85
                && rocketVelAlign >= 0.68);
        if (!suppressStrikeWindowRocket && shouldFireSmartRocket(player.isFallFlying(), fireworkCdTicks,
                hasActiveBoostRocket(player), speed, groundClearance, dist, silentPitch, evadeTicks > 0,
                pvel.y, rocketVelAlign, heightAboveTarget)) {
            if (holdingOrUsingSpear) {
                releaseAutoSpearUse(mc, player, true);
            }
            int smartDelay = computeSmartFireworkDelayTicks(
                    speed, groundClearance, dist, silentPitch, evadeTicks > 0, lowCeiling,
                    pvel.y, rocketVelAlign
            );
            tryFireBoostRocket(mc, player, smartDelay);
        }
    }

    public static float computeAntiWallSafePitch(
            float tgtPitch,
            boolean dangerGround,
            boolean wallAhead,
            boolean lowCeiling,
            double groundClearance,
            double vy
    ) {
        if (dangerGround || wallAhead) {
            if (lowCeiling) {
                return Math.max(tgtPitch, 6.0f);
            }
            if (wallAhead) {
                return Math.min(tgtPitch, -16.0f);
            }
            if (vy > 0.15) {
                return tgtPitch;
            }
            return groundClearance < 1.6 ? Math.min(tgtPitch, -14.0f) : Math.min(tgtPitch, -6.0f);
        }
        if (lowCeiling && tgtPitch < 0.0f) {
            return Math.max(tgtPitch, 6.0f);
        }
        return tgtPitch;
    }

    public static float computeKineticSafePitch(
            float tgtPitch, double groundClearance, double vy, double horizSpeed, boolean lowCeiling
    ) {
        if (lowCeiling) {
            return Math.max(tgtPitch, 6.0f);
        }
        double projectedGc = groundClearance + Math.min(0.0, vy) * 2.0;
        if (vy < -0.55 && projectedGc < 0.75) {
            return Math.min(tgtPitch, -26.0f);
        }
        if (vy < -0.30 && projectedGc < 1.05) {
            return Math.min(tgtPitch, -8.0f);
        }
        if (groundClearance < 1.15 && horizSpeed > 1.0 && tgtPitch > 0.0f) {
            return Math.min(tgtPitch, -4.0f);
        }
        return tgtPitch;
    }

    public static float[] computeClimbApproachAngles(
            Vec3 playerPos, Vec3 playerVel, Vec3 targetPos, double dropAltitude, float curYaw
    ) {
        if (playerPos == null || targetPos == null) {
            return new float[]{curYaw, -30.0f};
        }
        double horizDist = Math.hypot(targetPos.x - playerPos.x, targetPos.z - playerPos.z);
        double curHeightAbove = playerPos.y - targetPos.y;
        if (curHeightAbove < dropAltitude - 1.5) {
            if (horizDist < 5.5) {
                return new float[]{curYaw, -34.0f};
            }
            Vec3 climbPt = new Vec3(targetPos.x, targetPos.y + dropAltitude, targetPos.z);
            float[] look = CrystalAuraModule.computeLookAngles(playerPos, climbPt);
            return new float[]{look[0], Mth.clamp(look[1], -36.0f, 5.0f)};
        }
        Vec3 levelPt = new Vec3(targetPos.x, targetPos.y + Math.max(curHeightAbove, dropAltitude), targetPos.z);
        float[] look = CrystalAuraModule.computeLookAngles(playerPos, levelPt);
        return new float[]{look[0], Mth.clamp(look[1], -12.0f, 14.0f)};
    }

    public static double computeDoublePopClimbAltitude(
            double requiredFall,
            boolean spearComboEnabled,
            boolean hasSpear,
            int spearDelayTicks,
            double maxCap,
            double ceilingAboveTarget
    ) {
        double maceAlt = Math.max(6.0, requiredFall + 4.0);
        double spearAlt = (spearComboEnabled && hasSpear)
                ? (Math.max(1, spearDelayTicks) * 1.6 + 5.0)
                : 0.0;
        double cap = Math.max(6.0, maxCap);
        double desired = Math.min(cap, Math.max(maceAlt, spearAlt));
        return Math.min(desired, Math.max(4.5, ceilingAboveTarget - 2.5));
    }

    public static float[] computeStraightClimbAngles(
            Vec3 playerPos, Vec3 targetPos, double climbAlt, float curYaw
    ) {
        if (playerPos == null || targetPos == null) {
            return new float[]{curYaw, -70.0f};
        }
        double horizDist = Math.hypot(targetPos.x - playerPos.x, targetPos.z - playerPos.z);
        double curH = playerPos.y - targetPos.y;
        if (curH < climbAlt - 1.5) {
            if (horizDist <= 3.0) {
                return new float[]{curYaw, -72.0f};
            }
            Vec3 apex = new Vec3(targetPos.x, targetPos.y + climbAlt, targetPos.z);
            float[] look = CrystalAuraModule.computeLookAngles(playerPos, apex);
            return new float[]{look[0], Mth.clamp(look[1], -75.0f, 5.0f)};
        }
        Vec3 levelApex = new Vec3(targetPos.x, targetPos.y + Math.max(curH, climbAlt), targetPos.z);
        float[] look = CrystalAuraModule.computeLookAngles(playerPos, levelApex);
        return new float[]{look[0], Mth.clamp(look[1], -10.0f, 12.0f)};
    }

    public static boolean shouldStartStraightDive(double curHeightAbove, double climbAlt, double horizDist) {
        double coneRadius = Mth.clamp(climbAlt * 0.48, 4.5, 11.0);
        return curHeightAbove >= climbAlt - 1.2 && horizDist <= coneRadius;
    }

    public static boolean shouldFireStraightClimbRocket(
            boolean fallFlying, int cdTicks, boolean hasActiveRocket,
            double curHeightAbove, double climbAlt, double vy, double speed, float pitchDeg
    ) {
        if (!fallFlying || cdTicks > 0 || hasActiveRocket) {
            return false;
        }
        if (curHeightAbove < climbAlt - 1.5) {
            return pitchDeg <= -15.0f && (vy < 0.85 || speed < 1.25);
        }
        return speed < 1.05;
    }

    public static boolean isSpearDoublePopHitDetected(
            boolean holdingSpear, boolean wasRecentlyStabbed, boolean targetHurtJustSpiked, double boxDist
    ) {
        return holdingSpear && (wasRecentlyStabbed || (targetHurtJustSpiked && boxDist <= 6.8));
    }

    public static int computeMaceDelayTicks(double maceDelayMs) {
        return maceDelayMs <= 0.0 ? 1 : Math.max(1, (int) Math.ceil(maceDelayMs / 50.0));
    }

    public static boolean isMaceDelayElapsed(
            int ticksSinceSwap, int requiredDelayTicks, double groundClearance, double vy
    ) {
        if (ticksSinceSwap < 1) {
            return false;
        }
        if (ticksSinceSwap >= Math.max(1, requiredDelayTicks)) {
            return true;
        }
        return groundClearance <= Math.max(1.25, Math.max(0.1, -vy) * 1.15);
    }

    public static double computeChestSwapPrepDistance(double reach, double speed, int delayTicks) {
        int d = Math.max(1, delayTicks);
        double lead = Mth.clamp(Math.max(0.5, speed) * (d + 0.85), 1.6, 3.2 + d * 2.2);
        return reach + lead;
    }

    public static boolean isVelocityPathBlocked(
            double velClear, double probeDist, double speed, double distToTarget
    ) {
        if (velClear >= probeDist - 0.15) {
            return false;
        }
        double effectiveDist = Math.min(probeDist, Math.max(0.5, distToTarget));
        return velClear < Math.max(2.6, speed * 2.2)
                || isObstacleBetweenPlayerAndTarget(velClear, effectiveDist);
    }

    public static boolean isRocketFlightPathSafe(
            double clearDist, double speed, double groundClearance, float pitchDeg
    ) {
        double minClear = Math.max(4.5, speed * 3.0);
        if (clearDist < minClear) {
            return false;
        }
        if (pitchDeg > 18.0f && groundClearance < Math.max(4.5, speed * 2.8)) {
            return false;
        }
        return true;
    }

    public static boolean shouldAbortDropForGroundSafety(
            double groundClearance, double vy, double fallDistance,
            double boxDist, double reach, boolean smashReadyThisTick
    ) {
        if (fallDistance <= 3.0 || vy >= -0.15) {
            return false;
        }
        double downSpeed = Math.max(0.1, -vy);
        if (boxDist > reach && boxDist <= reach + downSpeed * 1.35 && groundClearance - downSpeed > 1.15) {
            return false;
        }
        double emergencyGc = Math.max(3.2, downSpeed * 3.2);
        if (boxDist > reach && groundClearance <= emergencyGc) {
            return true;
        }
        return !smashReadyThisTick && groundClearance <= Math.max(2.4, downSpeed * 2.2);
    }

    public static boolean isTargetUnderCanopy(double centerCeiling, int blockedColumnsOf9, double requiredDropAlt) {
        return centerCeiling < Math.max(4.5, requiredDropAlt + 1.5) || blockedColumnsOf9 >= 4;
    }

    public static boolean isObstacleBetweenPlayerAndTarget(double hitDist, double targetDist) {
        return hitDist >= 0.0 && hitDist < Math.max(0.5, targetDist - 0.35);
    }

    public static boolean isObstacleBlockHit(
            boolean hitUpFace, double hitY, double floorRefY, double eyeY
    ) {
        // Flat ground/floor at or below the target's feet is NOT a wall or tree trunk;
        // vertical ground clearance is handled by pitch-only safety, never sideways swerving.
        return !(hitUpFace && hitY <= floorRefY + 0.35 && hitY < eyeY - 0.35);
    }

    public static double scoreAvoidanceCandidate(
            double clearDist,
            double probeDist,
            float yawOffsetDeg,
            float pitchOffsetDeg,
            boolean sameAsPrevSide,
            double targetAlignDot,
            double groundClearance,
            double ceilingClearance
    ) {
        double frac = Mth.clamp(clearDist / Math.max(0.5, probeDist), 0.0, 1.0);
        double score = frac * 6.0
                + (clearDist >= probeDist - 0.15 ? 3.5 : 0.0)
                + targetAlignDot * 1.4
                - Math.abs(yawOffsetDeg) * 0.011
                - Math.abs(pitchOffsetDeg) * 0.014
                + (sameAsPrevSide ? 0.35 : 0.0);
        if (ceilingClearance < 2.6 && pitchOffsetDeg < -2.0f) {
            score -= 4.0;
        }
        if (groundClearance < 2.4 && pitchOffsetDeg > 2.0f) {
            score -= 4.5;
        }
        return score;
    }

    private static double measureClearanceAlongDir(
            ClientLevel level, LocalPlayer player, Vec3 eye, Vec3 dir, double maxDist
    ) {
        return measureClearanceAlongDir(level, player, eye, dir, maxDist, Double.NEGATIVE_INFINITY);
    }

    private static double measureClearanceAlongDir(
            ClientLevel level, LocalPlayer player, Vec3 eye, Vec3 dir, double maxDist, double floorRefY
    ) {
        if (level == null || player == null || eye == null || dir == null || maxDist <= 0.0) {
            return maxDist;
        }
        double lenSq = dir.lengthSqr();
        if (lenSq < 1e-8) {
            return maxDist;
        }
        Vec3 norm = dir.scale(1.0 / Math.sqrt(lenSq));
        double minDist = clipRayDist(level, player, eye, norm, maxDist, floorRefY);
        double horizLen = Math.hypot(norm.x, norm.z);
        if (horizLen > 1e-5) {
            double rx = -norm.z / horizLen * 0.42;
            double rz = norm.x / horizLen * 0.42;
            minDist = Math.min(minDist, clipRayDist(level, player, eye.add(rx, 0.0, rz), norm, maxDist, floorRefY));
            minDist = Math.min(minDist, clipRayDist(level, player, eye.add(-rx, 0.0, -rz), norm, maxDist, floorRefY));
        }
        minDist = Math.min(minDist, clipRayDist(level, player, eye.add(0.0, -0.35, 0.0), norm, maxDist, floorRefY));
        return minDist;
    }

    private static double clipRayDist(
            ClientLevel level, LocalPlayer player, Vec3 start, Vec3 normDir, double maxDist, double floorRefY
    ) {
        Vec3 end = start.add(normDir.scale(maxDist));
        HitResult hit = level.clip(new ClipContext(
                start, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player
        ));
        if (hit instanceof BlockHitResult bhr && bhr.getType() == HitResult.Type.BLOCK) {
            boolean hitUpFace = bhr.getDirection() == net.minecraft.core.Direction.UP;
            if (Double.isFinite(floorRefY) && !isObstacleBlockHit(hitUpFace, bhr.getLocation().y, floorRefY, start.y)) {
                return maxDist;
            }
            return Math.min(maxDist, start.distanceTo(bhr.getLocation()));
        }
        return maxDist;
    }

    private static boolean isLookVectorBlocked(
            ClientLevel level, LocalPlayer player, float yaw, float pitch, double dist, double floorRefY
    ) {
        if (level == null || player == null) {
            return false;
        }
        Vec3 dir = Vec3.directionFromRotation(pitch, yaw);
        return measureClearanceAlongDir(level, player, player.getEyePosition(), dir, dist, floorRefY) < dist;
    }

    private static double[] measureCanopyCoverage(ClientLevel level, Vec3 targetPos) {
        if (level == null || targetPos == null) {
            return new double[]{12.0, 0.0};
        }
        int cx = Mth.floor(targetPos.x);
        int cz = Mth.floor(targetPos.z);
        int startY = Mth.floor(targetPos.y + 1.8);
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        double centerCeiling = 12.0;
        int blockedCols = 0;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                boolean colBlocked = false;
                for (int dy = 1; dy <= 8; dy++) {
                    pos.set(cx + dx, startY + dy, cz + dz);
                    if (!level.getBlockState(pos).getCollisionShape(level, pos).isEmpty()) {
                        if (dx == 0 && dz == 0) {
                            centerCeiling = Math.min(centerCeiling, dy + 1.0);
                        }
                        if (dy <= 7) {
                            colBlocked = true;
                        }
                        break;
                    }
                }
                if (colBlocked) {
                    blockedCols++;
                }
            }
        }
        return new double[]{centerCeiling, blockedCols};
    }

    private static Vec3 findUnderCanopyApproachPoint(
            ClientLevel level, LocalPlayer player, Vec3 resolvedPos, double targetHeight
    ) {
        if (level == null || player == null || resolvedPos == null) {
            return null;
        }
        Vec3 eye = player.getEyePosition();
        Vec3 targetChest = resolvedPos.add(0.0, targetHeight * 0.6, 0.0);
        double distToTarget = eye.distanceTo(targetChest);
        if (distToTarget <= 2.4) {
            return null;
        }
        Vec3 directDir = targetChest.subtract(eye);
        double directClear = measureClearanceAlongDir(level, player, eye, directDir, distToTarget, resolvedPos.y);
        if (!isObstacleBetweenPlayerAndTarget(directClear, distToTarget)) {
            return null;
        }

        Vec3 bestEntry = null;
        double bestScore = Double.NEGATIVE_INFINITY;
        double[] radii = {4.2, 5.8};
        for (double r : radii) {
            for (int i = 0; i < 8; i++) {
                double ang = (Math.PI * 2.0 * i) / 8.0;
                Vec3 entry = new Vec3(
                        resolvedPos.x + Math.cos(ang) * r,
                        resolvedPos.y + 1.15,
                        resolvedPos.z + Math.sin(ang) * r
                );
                BlockPos bp = BlockPos.containing(entry);
                if (!level.getBlockState(bp).getCollisionShape(level, bp).isEmpty()
                        || !level.getBlockState(bp.above()).getCollisionShape(level, bp.above()).isEmpty()) {
                    continue;
                }
                HitResult legToTarget = level.clip(new ClipContext(
                        entry, targetChest, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player
                ));
                if (legToTarget.getType() == HitResult.Type.BLOCK
                        && entry.distanceTo(legToTarget.getLocation()) < entry.distanceTo(targetChest) - 0.35) {
                    continue;
                }
                double eyeToEntryDist = eye.distanceTo(entry);
                double clearToEntry = measureClearanceAlongDir(
                        level, player, eye, entry.subtract(eye), Math.max(1.0, eyeToEntryDist)
                );
                double score = (clearToEntry >= eyeToEntryDist - 0.4 ? 6.0 : clearToEntry) - eyeToEntryDist * 0.35;
                if (score > bestScore) {
                    bestScore = score;
                    bestEntry = entry;
                }
            }
        }
        return bestEntry;
    }

    private float[] apply3DObstacleAvoidance(
            ClientLevel level,
            LocalPlayer player,
            Vec3 resolvedPos,
            Vec3 pvel,
            float tgtYaw,
            float tgtPitch,
            double groundClearance,
            double ceilingClearance,
            boolean targetFallFlying,
            double floorRefY
    ) {
        double speed = pvel != null ? pvel.length() : 0.0;
        double vy = pvel != null ? pvel.y : 0.0;
        double horizDistToTarget = Math.hypot(resolvedPos.x - player.getX(), resolvedPos.z - player.getZ());
        double dangerHorizGate = targetFallFlying ? 3.8 : 6.5;
        boolean dangerGround = vy < -0.15
                && groundClearance < Math.max(1.8, -vy * 1.9)
                && (horizDistToTarget > dangerHorizGate || (groundClearance < 0.85 && vy < -0.50));
        boolean lowCeiling = ceilingClearance < 2.2;

        double probeDist = Mth.clamp(speed * 4.5, 4.2, 9.5);
        Vec3 eye = player.getEyePosition();
        Vec3 targetChest = resolvedPos.add(0.0, 1.0, 0.0);
        double distToTarget = eye.distanceTo(targetChest);

        Vec3 desiredDir = Vec3.directionFromRotation(tgtPitch, tgtYaw);
        double desClear = measureClearanceAlongDir(level, player, eye, desiredDir, probeDist, floorRefY);
        boolean desBlocked = desClear < probeDist - 0.15
                && isObstacleBetweenPlayerAndTarget(desClear, Math.min(probeDist, distToTarget));

        boolean velBlocked = false;
        if (speed > 0.2 && (distToTarget > 5.0 || desBlocked)) {
            double velClear = measureClearanceAlongDir(level, player, eye, pvel, probeDist, floorRefY);
            velBlocked = isVelocityPathBlocked(velClear, probeDist, speed, distToTarget);
        }

        double horizSpeed = pvel != null ? Math.hypot(pvel.x, pvel.z) : 0.0;
        if (!desBlocked && !velBlocked) {
            avoidHoldTicks = 0;
            float safePitch = computeAntiWallSafePitch(tgtPitch, dangerGround, false, lowCeiling, groundClearance, vy);
            safePitch = computeKineticSafePitch(safePitch, groundClearance, vy, horizSpeed, lowCeiling);
            if (Math.abs(safePitch - tgtPitch) > 1.5f) {
                safetyOverrideActive = true;
            }
            return new float[]{tgtYaw, safePitch};
        }

        float[] yawOffsets = {0.0f, 25.0f, -25.0f, 52.0f, -52.0f, 82.0f, -82.0f, 115.0f, -115.0f, 150.0f, -150.0f};
        float[] pitchOffsets = {0.0f, -22.0f, 18.0f, -40.0f};
        Vec3 toTargetVec = targetChest.subtract(eye);
        Vec3 toTargetDir = toTargetVec.lengthSqr() > 1e-8 ? toTargetVec.normalize() : desiredDir;

        float bestYaw = tgtYaw;
        float bestPitch = tgtPitch;
        float bestYawOff = 0.0f;
        double bestScore = Double.NEGATIVE_INFINITY;
        for (float yOff : yawOffsets) {
            for (float pOff : pitchOffsets) {
                float candYaw = Mth.wrapDegrees(tgtYaw + yOff);
                float candPitch = Mth.clamp(tgtPitch + pOff, -48.0f, 45.0f);
                Vec3 candDir = Vec3.directionFromRotation(candPitch, candYaw);
                double clearDist = measureClearanceAlongDir(level, player, eye, candDir, probeDist, floorRefY);
                boolean sameSide = avoidHoldTicks > 0 && yOff != 0.0f && ((yOff > 0.0f) == (avoidSide > 0));
                double score = scoreAvoidanceCandidate(
                        clearDist, probeDist, yOff, pOff, sameSide,
                        candDir.dot(toTargetDir), groundClearance, ceilingClearance
                );
                if (score > bestScore) {
                    bestScore = score;
                    bestYaw = candYaw;
                    bestPitch = candPitch;
                    bestYawOff = yOff;
                }
            }
        }
        if (bestYawOff != 0.0f) {
            avoidSide = bestYawOff > 0.0f ? 1 : -1;
            avoidHoldTicks = 12;
        }
        float finalPitch = computeAntiWallSafePitch(bestPitch, dangerGround, false, lowCeiling, groundClearance, vy);
        finalPitch = computeKineticSafePitch(finalPitch, groundClearance, vy, horizSpeed, lowCeiling);
        safetyOverrideActive = true;
        return new float[]{bestYaw, finalPitch};
    }

    public static int computeSmartFireworkDelayTicks(
            double speed,
            double groundClearance,
            double distToTarget,
            double pitchDeg,
            boolean evading,
            boolean lowCeiling
    ) {
        return computeSmartFireworkDelayTicks(
                speed, groundClearance, distToTarget, pitchDeg, evading, lowCeiling, -0.8, 1.0
        );
    }

    public static int computeSmartFireworkDelayTicks(
            double speed,
            double groundClearance,
            double distToTarget,
            double pitchDeg,
            boolean evading,
            boolean lowCeiling,
            double vy,
            double velAlignment
    ) {
        if ((vy > 0.06 && pitchDeg > 8.0) || (speed > 0.35 && velAlignment < 0.65)) {
            return 8;
        }
        if (pitchDeg > 28.0 && vy <= -0.60) {
            return 20;
        }
        if (pitchDeg > 28.0) {
            return 10;
        }
        if ((groundClearance <= 4.0 || lowCeiling) && speed < 1.25) {
            return 7;
        }
        if (pitchDeg <= -32.0 && speed < 1.10) {
            return 8;
        }
        if (evading) {
            return 10;
        }
        if (distToTarget > 18.0) {
            return 10;
        }
        if (distToTarget <= 7.0 && speed >= 1.05) {
            return 18;
        }
        return 13;
    }

    public static boolean shouldFireSmartRocket(
            boolean fallFlying,
            int cdTicks,
            boolean hasActiveRocket,
            double speed,
            double groundClearance,
            double distToTarget,
            double pitchDeg,
            boolean evading
    ) {
        return shouldFireSmartRocket(
                fallFlying, cdTicks, hasActiveRocket, speed, groundClearance,
                distToTarget, pitchDeg, evading, -0.8, 1.0, 0.0
        );
    }

    public static boolean shouldFireSmartRocket(
            boolean fallFlying,
            int cdTicks,
            boolean hasActiveRocket,
            double speed,
            double groundClearance,
            double distToTarget,
            double pitchDeg,
            boolean evading,
            double vy,
            double velAlignment,
            double heightAboveTarget
    ) {
        if (!fallFlying || cdTicks > 0 || hasActiveRocket) {
            return false;
        }
        // Drifting upward on inertia while trying to dive down: fire immediately to kill lift
        if (vy > 0.06 && pitchDeg > 8.0) {
            return true;
        }
        // High above target and not plunging steeply yet: boost downward dive
        if (pitchDeg > 18.0 && heightAboveTarget > 4.5 && vy > -0.55) {
            return true;
        }
        // Inertia carries player off-course from aim vector: snap velocity onto target
        if (speed > 0.35 && velAlignment < 0.65 && distToTarget > 3.2) {
            return true;
        }
        if (pitchDeg > 32.0 && groundClearance > 5.0 && vy <= -0.60 && velAlignment >= 0.70) {
            return false;
        }
        return speed < 1.15
                || (pitchDeg < -25.0 && speed < 1.32)
                || (groundClearance <= 4.0 && speed < 1.25)
                || (distToTarget > 10.0 && speed < 1.38)
                || (evading && speed < 1.32);
    }

    private void applyFlightRotation(
            Minecraft mc, LocalPlayer player, float tgtYaw, float tgtPitch, float speedDeg, float smooth
    ) {
        double sens = mc.options != null ? mc.options.sensitivity().get() : 0.5;
        float clampedPitch = Mth.clamp(tgtPitch, -89.5f, 89.5f);
        float curY = silentActive ? silentYaw : player.getYRot();
        float curP = silentActive ? silentPitch : player.getXRot();
        float[] next = CrystalAuraModule.stepSmoothRotation(curY, curP, tgtYaw, clampedPitch, speedDeg, smooth, sens);
        silentActive = true;
        silentYaw = next[0];
        silentPitch = next[1];
    }

    private void updateHistories(ClientLevel level, int tick) {
        Iterator<Map.Entry<Integer, TrackHistory>> it = histories.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<Integer, TrackHistory> en = it.next();
            Entity e = level.getEntity(en.getKey());
            if (!(e instanceof LivingEntity living) || !living.isAlive()) {
                it.remove();
            } else {
                TrackHistory h = en.getValue();
                int dt = Math.max(1, tick - h.lastTick);
                Vec3 curPos = living.position();
                if (dt <= 4) {
                    Vec3 rawVel = curPos.subtract(h.lastPos).scale(1.0 / dt);
                    if (rawVel.lengthSqr() > 16.0) {
                        h.velocity = Vec3.ZERO;
                        h.accel = Vec3.ZERO;
                    } else {
                        Vec3 prevVel = h.velocity;
                        Vec3 nextVel = prevVel.scale(0.35).add(rawVel.scale(0.65));
                        Vec3 rawAcc = nextVel.subtract(prevVel).scale(1.0 / dt);
                        h.accel = h.accel.scale(0.45).add(rawAcc.scale(0.55));
                        h.velocity = nextVel;
                    }
                } else {
                    h.velocity = living.getDeltaMovement();
                    h.accel = Vec3.ZERO;
                }
                h.lastPos = curPos;
                h.lastTick = tick;
            }
        }
        if (activeTarget != null && !histories.containsKey(activeTarget.getId())) {
            histories.put(activeTarget.getId(), new TrackHistory(activeTarget.position(), tick));
        }
    }

    private static double resolvePingMs(Minecraft mc, LocalPlayer player) {
        if (mc.getConnection() == null) {
            return 0.0;
        }
        PlayerInfo info = mc.getConnection().getPlayerInfo(player.getUUID());
        return info != null ? Math.max(0.0, info.getLatency()) : 0.0;
    }

    private LivingEntity findTarget(LocalPlayer self, ClientLevel level, KillAuraModule killAura) {
        double maxDist = targetRange.get();
        double maxDistSq = maxDist * maxDist;

        TargetEspModule targetEsp = ModuleManager.getInstance().getTargetEsp();
        if (targetEsp != null) {
            LivingEntity active = targetEsp.getActiveTarget();
            if (isValidTarget(self, active, maxDistSq)) {
                return active;
            }
        }
        if (killAura != null && killAura.isEnabled()) {
            LivingEntity kaTarget = killAura.getActiveTarget();
            if (isValidTarget(self, kaTarget, maxDistSq)) {
                return kaTarget;
            }
        }
        LivingEntity best = null;
        double bestDistSq = maxDistSq;
        EntityCache cache = EntityCache.getInstance();
        Iterable<? extends Entity> livingEntities = cache.isValidFor(level)
                ? cache.getLiving()
                : level.entitiesForRendering();
        for (Entity e : livingEntities) {
            if (!(e instanceof LivingEntity living) || !isValidTarget(self, living, maxDistSq)) {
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

    private boolean isValidTarget(LocalPlayer self, LivingEntity living, double maxDistSq) {
        if (living == null || living == self || !living.isAlive() || living.isRemoved()
                || living.isSpectator() || !living.isAttackable()) {
            return false;
        }
        if (options.isSelected("Only Players") && !(living instanceof Avatar)) {
            return false;
        }
        if (FriendManager.getInstance().isFriend(living)) {
            return false;
        }
        return self.distanceToSqr(living) <= maxDistSq;
    }

    private static double computeGroundClearance(ClientLevel level, double x, double y, double z) {
        if (level == null) {
            return 12.0;
        }
        int bx = Mth.floor(x);
        int bz = Mth.floor(z);
        int startY = Mth.floor(y);
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int dy = 0; dy <= 12; dy++) {
            pos.set(bx, startY - dy, bz);
            var shape = level.getBlockState(pos).getCollisionShape(level, pos);
            if (!shape.isEmpty()) {
                double topY = (startY - dy) + shape.max(net.minecraft.core.Direction.Axis.Y);
                return Math.max(0.0, y - topY);
            }
        }
        return 12.0;
    }

    private boolean shouldRunTotemPop(Inventory inv, LocalPlayer player, LivingEntity target) {
        if (target == null) {
            return false;
        }
        if (spearDoublePopMaceFollowup
                && (totemPopPhase == TotemPopPhase.DROP_FALL || totemPopPhase == TotemPopPhase.RECOVER)
                && ElytraArmorUtil.findAnyItem(inv, Items.MACE) >= 0) {
            return true;
        }
        if (!maceTotemPop.get() || target.isFallFlying()) {
            return false;
        }
        if (ElytraArmorUtil.findAnyItem(inv, Items.MACE) < 0) {
            return false;
        }
        if (totemPopPhase == TotemPopPhase.CLIMB
                && (!ElytraArmorUtil.hasUsableElytra(inv, player) || !ElytraArmorUtil.canExitElytraChestSlot(inv, player))) {
            return false;
        }
        if (totemPopPhase == TotemPopPhase.CLIMB
                && options.isSelected("Anti-Wall Safe")
                && player != null
                && player.level() instanceof ClientLevel cl) {
            double[] canopy = measureCanopyCoverage(cl, target.position());
            if (isTargetUnderCanopy(canopy[0], (int) canopy[1], Math.min(lastTotemDropAltitude, 10.0))) {
                return false;
            }
        }
        return !totemOnlyWithTotem.get()
                || target.getMainHandItem().is(Items.TOTEM_OF_UNDYING)
                || target.getOffhandItem().is(Items.TOTEM_OF_UNDYING);
    }

    private void tickTotemPop(
            Minecraft mc, LocalPlayer player, ClientLevel level, Inventory inv, LivingEntity target,
            Vec3 resolvedPos, boolean targetHurtJustSpiked
    ) {
        switch (totemPopPhase) {
            case CLIMB -> tickTotemPopClimb(mc, player, level, inv, target, resolvedPos);
            case DROP_FALL -> tickTotemPopDropFall(mc, player, level, inv, target, resolvedPos, targetHurtJustSpiked);
            case RECOVER -> tickTotemPopRecover(mc, player, level);
        }
    }

    private void tickTotemPopClimb(
            Minecraft mc, LocalPlayer player, ClientLevel level, Inventory inv, LivingEntity target,
            Vec3 resolvedPos
    ) {
        clearDropSteer();
        diveRocketFired = false;
        totemChestSwapTick = -100;
        spearHitLandedForSmash = false;
        spearDoublePopMaceFollowup = false;
        if (autoHoldingSpearUse || savedOffhandSpearSlot >= 0) {
            releaseAutoSpearUse(mc, player, true);
        }
        TotemMaceCandidate bestMace = findBestMaceSlotAndStats(inv, target, player);
        if (bestMace == null) {
            totemPopControlling = false;
            return;
        }

        double maxCap = totemMaxHeight.get();
        double ceilingAboveTarget = computeCeilingAboveTarget(level, target.getX(), target.getY(), target.getZ(), maxCap + 4.0);
        boolean hasSpear = hasAnySpear(inv, player);
        int bestSpearDelay = getBestSpearDelayTicks(inv, player);
        double climbAlt = computeDoublePopClimbAltitude(
                bestMace.requiredFall(), spearCombo.get(), hasSpear, bestSpearDelay, maxCap, ceilingAboveTarget
        );
        lastTotemRequiredFall = bestMace.requiredFall();
        lastTotemDropAltitude = climbAlt;

        Vec3 pvel = player.getDeltaMovement();
        double speed = pvel.length();
        double curHeightAbove = player.getY() - target.getY();
        double horizDist = Math.hypot(resolvedPos.x - player.getX(), resolvedPos.z - player.getZ());
        double groundClearance = computeGroundClearance(level,
                player.getX() + pvel.x * 1.6, player.getY(), player.getZ() + pvel.z * 1.6);

        if (!player.isFallFlying()) {
            if (!ElytraArmorUtil.isWearingElytra(player)) {
                if (armorSwapCdTicks == 0) {
                    ElytraArmorUtil.equipElytra(mc, player, savedElytraSlot);
                    armorSwapCdTicks = 3;
                    lastArmorSwapTick = player.tickCount;
                    lastUseItemTick = player.tickCount;
                }
                return;
            }
            float steadyYaw = silentActive ? silentYaw : player.getYRot();
            applyFlightRotation(mc, player, steadyYaw, -62.0f, 160.0f, 0.04f);
            requestVanillaTakeoffJump(player);
            return;
        }

        if (shouldStartStraightDive(curHeightAbove, climbAlt, horizDist)) {
            Vec3 chestTarget = target.getBoundingBox().getCenter();
            float[] diveLook = CrystalAuraModule.computeLookAngles(player.getEyePosition(), chestTarget);
            applyFlightRotation(mc, player, diveLook[0], diveLook[1], 180.0f, 0.02f);
            equipBestMaceForDrop(mc, player, inv, bestMace.slot());
            if (fireworkCdTicks == 0 && !hasActiveBoostRocket(player)) {
                diveRocketFired = tryFireBoostRocket(mc, player, 12);
            }
            diveStartTick = player.tickCount;
            totemPopPhase = TotemPopPhase.DROP_FALL;
            return;
        }

        float steadyYaw = silentActive ? silentYaw : player.getYRot();
        float[] desired = computeStraightClimbAngles(player.getEyePosition(), resolvedPos, climbAlt, steadyYaw);
        float tgtYaw = desired[0];
        float tgtPitch = desired[1];

        if (options.isSelected("Anti-Wall Safe")) {
            double probe = Math.max(4.5, speed * 3.5);
            Vec3 climbDir = Vec3.directionFromRotation(tgtPitch, tgtYaw);
            double clear = measureClearanceAlongDir(level, player, player.getEyePosition(), climbDir, probe, target.getY());
            if (clear < probe - 0.15 || groundClearance < 2.0) {
                double ceilingClearance = computeCeilingClearance(level, player.getX(), player.getY(), player.getZ());
                Vec3 aimPoint = new Vec3(resolvedPos.x, target.getY() + climbAlt, resolvedPos.z);
                float[] safe = apply3DObstacleAvoidance(
                        level, player, aimPoint, pvel, tgtYaw, tgtPitch,
                        groundClearance, ceilingClearance, false, target.getY()
                );
                tgtYaw = safe[0];
                tgtPitch = safe[1];
            }
        }

        applyFlightRotation(mc, player, tgtYaw, tgtPitch, 150.0f, 0.05f);

        if (shouldFireStraightClimbRocket(true, fireworkCdTicks, hasActiveBoostRocket(player),
                curHeightAbove, climbAlt, pvel.y, speed, silentPitch)) {
            tryFireBoostRocket(mc, player, 10);
        }
    }

    private void tickTotemPopDropFall(
            Minecraft mc, LocalPlayer player, ClientLevel level, Inventory inv, LivingEntity target,
            Vec3 resolvedPos, boolean targetHurtJustSpiked
    ) {
        if (player.onGround()) {
            clearDropSteer();
            diveRocketFired = false;
            releaseAutoSpearUse(mc, player, true);
            spearDoublePopMaceFollowup = false;
            spearHitLandedForSmash = false;
            totemPopPhase = TotemPopPhase.RECOVER;
            totemRecoverTick = player.tickCount;
            totemRecoverTicks = 0;
            totemBouncePeakSeen = false;
            return;
        }

        Vec3 eye = player.getEyePosition();
        Vec3 targetCenter = target.getBoundingBox().getCenter();
        double boxDist = TriggerBotModule.distanceToBox(eye, target.getBoundingBox());
        double reach = Math.max(3.05, player.entityInteractionRange());
        double curHeightAbove = player.getY() - target.getY();
        double horizDist = Math.hypot(target.getX() - player.getX(), target.getZ() - player.getZ());
        Vec3 pvel = player.getDeltaMovement();
        double speed = pvel.length();
        double gc = computeGroundClearance(level, player.getX(), player.getY(), player.getZ());

        if (savedOffhandSpearSlot >= 0 && !isSpearStack(player.getOffhandItem())) {
            savedOffhandSpearSlot = -1;
        }

        boolean hasSpear = hasAnySpear(inv, player);
        boolean wantOffhandSpear = spearCombo.get() && hasSpear;
        if (player.isFallFlying() && wantOffhandSpear && player.tickCount > diveStartTick) {
            if (!diveRocketFired && curHeightAbove >= 8.0 && gc >= 6.5
                    && fireworkCdTicks == 0 && !hasActiveBoostRocket(player) && boxDist >= 4.0) {
                float[] downLook = CrystalAuraModule.computeLookAngles(eye, targetCenter);
                applyFlightRotation(mc, player, downLook[0], downLook[1], 180.0f, 0.02f);
                diveRocketFired = tryFireBoostRocket(mc, player, 12);
                return;
            }
            if (boxDist >= 3.2) {
                if (!isSpearStack(player.getOffhandItem()) || !autoHoldingSpearUse) {
                    prepareOffhandSpearDoublePop(mc, player, inv, target);
                } else if (!player.isUsingItem() && mc.gameMode != null) {
                    if (mc.options != null) {
                        mc.options.keyUse.setDown(true);
                    }
                    lastUseItemTick = player.tickCount;
                    withSilentPacketRotation(player, () -> mc.gameMode.useItem(player, InteractionHand.OFF_HAND));
                }
            }
        }

        InteractionHand activeSpearHand = resolveActiveSpearHand(player);
        ItemStack activeSpearStack = activeSpearHand == InteractionHand.OFF_HAND
                ? player.getOffhandItem()
                : (activeSpearHand == InteractionHand.MAIN_HAND ? player.getMainHandItem() : ItemStack.EMPTY);
        boolean holdingSpear = !activeSpearStack.isEmpty() && (player.isUsingItem() || autoHoldingSpearUse);
        boolean stabbed = holdingSpear && player.wasRecentlyStabbed(target, 3);
        boolean spearHitNow = isSpearDoublePopHitDetected(holdingSpear, stabbed, targetHurtJustSpiked, boxDist);
        if (spearHitNow) {
            spearHitLandedForSmash = true;
            spearDoublePopMaceFollowup = true;
            releaseAutoSpearUse(mc, player, false);
            holdingSpear = false;
        }

        int requiredMaceDelayTicks = computeMaceDelayTicks(maceDelay.get());

        // A. Exit Elytra & execute Mace smash on Spear hit or at close strike distance
        if (player.isFallFlying()) {
            boolean noSpearPrep = !holdingSpear
                    && boxDist <= computeChestSwapPrepDistance(reach, speed, requiredMaceDelayTicks)
                    && player.fallDistance > 1.55;
            boolean spearDeadzoneFallback = holdingSpear
                    && player.fallDistance > 1.55
                    && (boxDist <= 2.45
                    || (boxDist <= reach + 0.75
                    && gc <= Math.max(2.6, Math.abs(pvel.y) * (Math.min(requiredMaceDelayTicks, 2) + 0.85))));
            boolean lowFallOverheadDrop = !holdingSpear
                    && player.fallDistance <= 1.55
                    && curHeightAbove >= 3.2 && curHeightAbove <= 12.0
                    && horizDist <= 3.5
                    && gc >= 3.5;
            if (spearHitNow || noSpearPrep || spearDeadzoneFallback || lowFallOverheadDrop) {
                releaseAutoSpearUse(mc, player, false);
                Vec3 aimPt = SilentRotationManager.closestPointOnBox(eye, target.getBoundingBox().deflate(0.04));
                float[] look = CrystalAuraModule.computeLookAngles(eye, aimPt);
                applyFlightRotation(mc, player, look[0], look[1], 180.0f, 0.02f);
                if (ElytraArmorUtil.isWearingElytra(player)) {
                    int slot = ElytraArmorUtil.exitElytraChestSlot(mc, player);
                    if (slot >= 0) {
                        savedElytraSlot = slot;
                    }
                    armorSwapCdTicks = 3;
                    lastArmorSwapTick = player.tickCount;
                    lastUseItemTick = player.tickCount;
                }
                if (!ElytraArmorUtil.isWearingElytra(player)) {
                    player.stopFallFlying();
                }
                TotemMaceCandidate bestMace = findBestMaceSlotAndStats(inv, target, player);
                if (bestMace != null && !inv.getSelectedItem().is(Items.MACE)) {
                    equipBestMaceForDrop(mc, player, inv, bestMace.slot());
                }
                totemChestSwapTick = player.tickCount;
                return;
            }

            // B. Dead-straight dive guidance toward target center while fall-flying
            if ((curHeightAbove < 0.8 && boxDist > reach + 1.2)
                    || (boxDist > 6.0 && pvel.y > 0.25 && curHeightAbove < lastTotemDropAltitude * 0.5)) {
                releaseAutoSpearUse(mc, player, true);
                diveRocketFired = false;
                spearHitLandedForSmash = false;
                totemPopPhase = TotemPopPhase.CLIMB;
                return;
            }

            float[] direct;
            if (holdingSpear) {
                TrackHistory hist = histories.get(target.getId());
                Vec3 tvel = hist != null ? hist.velocity : target.getDeltaMovement();
                double pingMs = resolvePingMs(mc, player);
                direct = computeSpearInterceptLookAngles(
                        eye, pvel, targetCenter, tvel, pingMs, pingCompensation.get()
                );
            } else {
                direct = CrystalAuraModule.computeLookAngles(eye, targetCenter);
            }
            float diveYaw = direct[0];
            float divePitch = direct[1];

            if (options.isSelected("Anti-Wall Safe")) {
                double directClear = measureClearanceAlongDir(level, player, eye, targetCenter.subtract(eye), boxDist, target.getY());
                boolean blocked = isObstacleBetweenPlayerAndTarget(directClear, boxDist);
                if (blocked && curHeightAbove > 2.2) {
                    double[] canopy = measureCanopyCoverage(level, target.position());
                    if (isTargetUnderCanopy(canopy[0], (int) canopy[1], 6.0)) {
                        releaseAutoSpearUse(mc, player, true);
                        diveRocketFired = false;
                        spearHitLandedForSmash = false;
                        totemPopPhase = TotemPopPhase.CLIMB;
                        return;
                    }
                }
            }

            applyFlightRotation(mc, player, diveYaw, divePitch, 165.0f, 0.03f);
            TotemMaceCandidate bestMace = findBestMaceSlotAndStats(inv, target, player);
            if (bestMace != null && !inv.getSelectedItem().is(Items.MACE)) {
                equipBestMaceForDrop(mc, player, inv, bestMace.slot());
            }
            return;
        }

        // C. Free-falling without Elytra: wait Mace Delay after Chestplate swap/Spear hit, then smash
        int ticksSinceSwap = player.tickCount - totemChestSwapTick;
        boolean delayElapsed = isMaceDelayElapsed(ticksSinceSwap, requiredMaceDelayTicks, gc, pvel.y);
        if (boxDist <= reach + 0.15 && player.fallDistance > 1.55) {
            releaseAutoSpearUse(mc, player, false);
            Vec3 aimPt = SilentRotationManager.closestPointOnBox(eye, target.getBoundingBox().deflate(0.04));
            float[] look = CrystalAuraModule.computeLookAngles(eye, aimPt);
            applyFlightRotation(mc, player, look[0], look[1], 180.0f, 0.02f);
            TotemMaceCandidate bestMace = findBestMaceSlotAndStats(inv, target, player);
            if (bestMace != null && !inv.getSelectedItem().is(Items.MACE)) {
                equipBestMaceForDrop(mc, player, inv, bestMace.slot());
            }
            if (delayElapsed) {
                boolean smashed = executeTotemSmashStrike(mc, player, inv, target);
                if (smashed) {
                    clearDropSteer();
                    diveRocketFired = false;
                    spearDoublePopMaceFollowup = false;
                    spearHitLandedForSmash = false;
                    spearComboCdTicks = 10;
                    totemPopPhase = TotemPopPhase.RECOVER;
                    totemRecoverTick = player.tickCount;
                    totemRecoverTicks = 0;
                    totemBouncePeakSeen = false;
                } else if (gc <= Math.max(1.3, Math.abs(pvel.y) * 1.15)) {
                    abortTotemDropToClimb(mc, player);
                }
            } else {
                float[] steer = computeDropSteerVector(target.getX() - player.getX(), target.getZ() - player.getZ(), player.getYRot());
                dropMoveX = steer[0];
                dropMoveZ = steer[1];
                dropSteerActive = Math.abs(dropMoveX) > 0.01f || Math.abs(dropMoveZ) > 0.01f;
            }
            return;
        }

        if (shouldAbortDropForGroundSafety(gc, pvel.y, player.fallDistance, boxDist, reach + 0.15, false)
                || (horizDist > 4.5 && gc >= 3.5)) {
            abortTotemDropToClimb(mc, player);
            return;
        }

        float[] steer = computeDropSteerVector(target.getX() - player.getX(), target.getZ() - player.getZ(), player.getYRot());
        dropMoveX = steer[0];
        dropMoveZ = steer[1];
        dropSteerActive = Math.abs(dropMoveX) > 0.01f || Math.abs(dropMoveZ) > 0.01f;

        Vec3 aimPt = SilentRotationManager.closestPointOnBox(eye, target.getBoundingBox().deflate(0.04));
        float[] look = CrystalAuraModule.computeLookAngles(eye, aimPt);
        applyFlightRotation(mc, player, look[0], look[1], 140.0f, 0.05f);

        TotemMaceCandidate bestMace = findBestMaceSlotAndStats(inv, target, player);
        if (bestMace != null && !inv.getSelectedItem().is(Items.MACE)) {
            equipBestMaceForDrop(mc, player, inv, bestMace.slot());
        }
    }

    private void tickTotemPopRecover(Minecraft mc, LocalPlayer player, ClientLevel level) {
        clearDropSteer();
        diveRocketFired = false;
        spearDoublePopMaceFollowup = false;
        spearHitLandedForSmash = false;
        totemRecoverTicks++;
        int since = Math.max(totemRecoverTicks, player.tickCount - totemRecoverTick);
        float safeYaw = silentActive ? silentYaw : player.getYRot();

        if (since >= 1 || player.onGround()) {
            if (!ElytraArmorUtil.isWearingElytra(player) || totemSavedWeaponSlot >= 0 || savedOffhandSpearSlot >= 0) {
                restoreTotemPopGear(mc, player);
                applyFlightRotation(mc, player, safeYaw, -62.0f, 160.0f, 0.05f);
                lastArmorSwapTick = player.tickCount;
                armorSwapCdTicks = 3;
                return;
            }
            if (player.isFallFlying() || since >= 8) {
                applyFlightRotation(mc, player, safeYaw, -62.0f, 160.0f, 0.05f);
                totemPopPhase = TotemPopPhase.CLIMB;
                return;
            }
            applyFlightRotation(mc, player, safeYaw, -62.0f, 160.0f, 0.05f);
            if (player.onGround()) {
                requestVanillaTakeoffJump(player);
                totemPopPhase = TotemPopPhase.CLIMB;
                return;
            }
            if (player.tickCount > lastArmorSwapTick) {
                requestVanillaTakeoffJump(player);
            }
            return;
        }
        applyFlightRotation(mc, player, safeYaw, -62.0f, 160.0f, 0.05f);
    }

    private void abortTotemDropToClimb(Minecraft mc, LocalPlayer player) {
        clearDropSteer();
        diveRocketFired = false;
        releaseAutoSpearUse(mc, player, true);
        spearDoublePopMaceFollowup = false;
        spearHitLandedForSmash = false;
        if (player != null) {
            float safeYaw = silentActive ? silentYaw : player.getYRot();
            applyFlightRotation(mc, player, safeYaw, -62.0f, 160.0f, 0.05f);
            safetyOverrideActive = true;
            boolean urgentFall = player.fallDistance > 3.5;
            if (!ElytraArmorUtil.isWearingElytra(player) && (urgentFall || armorSwapCdTicks == 0)) {
                ElytraArmorUtil.equipElytra(mc, player, savedElytraSlot);
                armorSwapCdTicks = 4;
                lastArmorSwapTick = player.tickCount;
            } else if (ElytraArmorUtil.isWearingElytra(player) && !player.isFallFlying()) {
                requestVanillaTakeoffJump(player);
            }
        }
        totemPopPhase = TotemPopPhase.CLIMB;
    }

    private void restoreTotemPopGear(Minecraft mc, LocalPlayer player) {
        restoreOffhandSpear(mc, player);
        if (!ElytraArmorUtil.isWearingElytra(player)) {
            ElytraArmorUtil.equipElytra(mc, player, savedElytraSlot);
        }
        if (totemSavedWeaponSlot >= 0 && totemSavedWeaponSlot < 9 && player != null) {
            Inventory inv = player.getInventory();
            if (inv.getSelectedSlot() != totemSavedWeaponSlot) {
                inv.setSelectedSlot(totemSavedWeaponSlot);
            }
        }
        totemSavedWeaponSlot = -1;
    }

    private void equipBestMaceForDrop(Minecraft mc, LocalPlayer player, Inventory inv, int maceSlot) {
        int cur = inv.getSelectedSlot();
        if (maceSlot == cur && inv.getSelectedItem().is(Items.MACE)) {
            return;
        }
        if (totemSavedWeaponSlot < 0) {
            totemSavedWeaponSlot = cur;
        }
        if (maceSlot >= 0 && maceSlot < 9) {
            inv.setSelectedSlot(maceSlot);
        } else {
            int ensured = ElytraArmorUtil.ensureHotbarItem(mc, player, Items.MACE, cur);
            if (ensured >= 0) {
                inv.setSelectedSlot(ensured);
            }
        }
    }

    private boolean executeTotemSmashStrike(Minecraft mc, LocalPlayer player, Inventory inv, LivingEntity target) {
        if (ElytraArmorUtil.isBlockingWithShield(target)) {
            ElytraArmorUtil.AxeSwapState axeSwap = ElytraArmorUtil.swapToAxe(mc, player);
            if (axeSwap != null) {
                try {
                    withSilentPacketRotation(player, () -> {
                        mc.gameMode.attack(player, target);
                        ItemStack axe = player.getInventory().getSelectedItem();
                        player.swing(InteractionHand.MAIN_HAND, axe.getAttackAnimation(), false);
                    });
                } finally {
                    ElytraArmorUtil.restoreAfterAxeSwap(mc, player, axeSwap);
                }
                return false;
            }
        }
        if (player.isSprinting()) {
            if (player.connection != null) {
                player.connection.send(new ServerboundPlayerCommandPacket(
                        player, ServerboundPlayerCommandPacket.Action.STOP_SPRINTING
                ));
            }
            player.setSprinting(false);
        }
        TotemMaceCandidate bestMace = findBestMaceSlotAndStats(inv, target, player);
        if (bestMace != null && !inv.getSelectedItem().is(Items.MACE)) {
            equipBestMaceForDrop(mc, player, inv, bestMace.slot());
        }
        withSilentPacketRotation(player, () -> {
            mc.gameMode.attack(player, target);
            ItemStack weapon = player.getInventory().getSelectedItem();
            player.swing(InteractionHand.MAIN_HAND, weapon.getAttackAnimation(), false);
        });
        return true;
    }

    private record TotemMaceCandidate(int slot, double requiredFall) {
    }

    private TotemMaceCandidate findBestMaceSlotAndStats(Inventory inv, LivingEntity target, LocalPlayer player) {
        double maxCap = totemMaxHeight.get();
        double safety = totemSafetyMargin.get();
        double targetHp = Math.max(1.0, target.getHealth());
        double targetAbs = Math.max(0.0, target.getAbsorptionAmount());
        double targetArmor = target.getArmorValue();
        double targetToughness = target.getAttributeValue(Attributes.ARMOR_TOUGHNESS);
        int targetProtEpf = estimateTargetProtectionEpf(target);
        int targetRes = getEffectLevel(target, MobEffects.RESISTANCE);

        boolean holdingMace = inv.getSelectedItem().is(Items.MACE);
        boolean canEnvCrit = !player.hasEffect(MobEffects.BLINDNESS)
                && !player.hasEffect(MobEffects.SLOW_FALLING)
                && !player.isInWater()
                && !player.isInLava()
                && !player.onClimbable();
        boolean willCrit = canEnvCrit && holdingMace
                && (player.getAttackStrengthScale(0.5f) >= 0.90f
                || player.getOffhandItem().is(Items.FIREWORK_ROCKET));
        double baseDmg = computePlayerBaseDamage(player, willCrit || holdingMace);

        TotemMaceCandidate best = null;
        for (int s = 0; s < 36; s++) {
            ItemStack st = inv.getItem(s);
            if (!st.is(Items.MACE)) {
                continue;
            }
            int density = getEnchantLevel(st, Enchantments.DENSITY);
            int breach = getEnchantLevel(st, Enchantments.BREACH);
            double reqFall = computeRequiredPopFallHeight(
                    targetHp, targetAbs, safety, baseDmg, density, breach, willCrit,
                    targetArmor, targetToughness, targetProtEpf, targetRes, maxCap
            );
            if (best == null || reqFall < best.requiredFall()) {
                best = new TotemMaceCandidate(s, reqFall);
            }
        }
        return best;
    }

    private int findBestHotbarMace(Inventory inv, LivingEntity target, LocalPlayer player) {
        double maxCap = totemMaxHeight.get();
        double safety = totemSafetyMargin.get();
        double targetHp = Math.max(1.0, target.getHealth());
        double targetAbs = Math.max(0.0, target.getAbsorptionAmount());
        double targetArmor = target.getArmorValue();
        double targetToughness = target.getAttributeValue(Attributes.ARMOR_TOUGHNESS);
        int targetProtEpf = estimateTargetProtectionEpf(target);
        int targetRes = getEffectLevel(target, MobEffects.RESISTANCE);
        double baseDmg = computePlayerBaseDamage(player, true);

        int bestSlot = -1;
        double bestReq = Double.POSITIVE_INFINITY;
        for (int s = 0; s < 9; s++) {
            ItemStack st = inv.getItem(s);
            if (!st.is(Items.MACE)) {
                continue;
            }
            int density = getEnchantLevel(st, Enchantments.DENSITY);
            int breach = getEnchantLevel(st, Enchantments.BREACH);
            double req = computeRequiredPopFallHeight(
                    targetHp, targetAbs, safety, baseDmg, density, breach, true,
                    targetArmor, targetToughness, targetProtEpf, targetRes, maxCap
            );
            if (req < bestReq) {
                bestReq = req;
                bestSlot = s;
            }
        }
        return bestSlot;
    }

    private static double computePlayerBaseDamage(LocalPlayer player, boolean fullCharge) {
        int strengthLvl = getEffectLevel(player, MobEffects.STRENGTH);
        int weaknessLvl = getEffectLevel(player, MobEffects.WEAKNESS);
        double base = Math.max(1.0, 6.0 + 3.0 * strengthLvl - 4.0 * weaknessLvl);
        return fullCharge ? base : base * 0.25;
    }

    private static int getEffectLevel(LivingEntity entity, Holder<MobEffect> effect) {
        if (entity == null || effect == null) {
            return 0;
        }
        MobEffectInstance inst = entity.getEffect(effect);
        return inst != null ? inst.getAmplifier() + 1 : 0;
    }

    private static int getEnchantLevel(ItemStack stack, net.minecraft.resources.ResourceKey<Enchantment> key) {
        if (stack == null || stack.isEmpty() || key == null) {
            return 0;
        }
        ItemEnchantments ench = stack.getOrDefault(DataComponents.ENCHANTMENTS, ItemEnchantments.EMPTY);
        for (Object2IntMap.Entry<Holder<Enchantment>> entry : ench.entrySet()) {
            if (entry.getKey().is(key)) {
                return entry.getIntValue();
            }
        }
        return 0;
    }

    private static int estimateTargetProtectionEpf(LivingEntity target) {
        if (target == null) {
            return 0;
        }
        int totalEpf = 0;
        for (EquipmentSlot slot : ARMOR_SLOTS) {
            ItemStack stack = target.getItemBySlot(slot);
            if (stack.isEmpty() || stack.is(Items.ELYTRA)) {
                continue;
            }
            ItemEnchantments ench = stack.getOrDefault(DataComponents.ENCHANTMENTS, ItemEnchantments.EMPTY);
            if (ench.isEmpty() && stack.isEnchanted()) {
                totalEpf += 4;
                continue;
            }
            for (Object2IntMap.Entry<Holder<Enchantment>> entry : ench.entrySet()) {
                if (entry.getKey().is(Enchantments.PROTECTION)) {
                    totalEpf += entry.getIntValue();
                }
            }
        }
        return Math.min(20, totalEpf);
    }

    public static boolean isSpearStack(ItemStack stack) {
        return stack != null && !stack.isEmpty()
                && (stack.is(ItemTags.SPEARS) || stack.has(DataComponents.KINETIC_WEAPON));
    }

    private static boolean isUsingNonSpearItem(Minecraft mc, LocalPlayer player) {
        if (player != null) {
            if (player.isUsingItem() && isSpearStack(player.getUseItem())) {
                return false;
            }
            boolean useDown = mc != null && mc.options != null && mc.options.keyUse.isDown();
            if (useDown && (isSpearStack(player.getMainHandItem()) || isSpearStack(player.getOffhandItem()))) {
                return false;
            }
        }
        return TriggerBotModule.isPlayerUsingOrHoldingUse(mc, player);
    }

    private static int getBestSpearDelayTicks(Inventory inv, LocalPlayer player) {
        if (player != null && isSpearStack(player.getOffhandItem())) {
            KineticWeapon kw = player.getOffhandItem().get(DataComponents.KINETIC_WEAPON);
            return kw != null ? Math.max(1, kw.delayTicks()) : 8;
        }
        return getBestSpearDelayTicks(inv);
    }

    private static boolean hasAnySpear(Inventory inv, LocalPlayer player) {
        return (player != null && isSpearStack(player.getOffhandItem())) || findBestSpearSlot(inv) >= 0;
    }

    private InteractionHand resolveActiveSpearHand(LocalPlayer player) {
        if (player == null) {
            return null;
        }
        if (isSpearStack(player.getOffhandItem())
                && (spearUsingOffhand
                || (player.isUsingItem() && player.getUsedItemHand() == InteractionHand.OFF_HAND)
                || autoHoldingSpearUse)) {
            return InteractionHand.OFF_HAND;
        }
        if (isSpearStack(player.getMainHandItem())
                && (autoHoldingSpearUse
                || (player.isUsingItem() && player.getUsedItemHand() == InteractionHand.MAIN_HAND))) {
            return InteractionHand.MAIN_HAND;
        }
        return null;
    }

    private boolean prepareOffhandSpearDoublePop(
            Minecraft mc, LocalPlayer player, Inventory inv, LivingEntity target
    ) {
        if (mc == null || player == null || inv == null) {
            return false;
        }
        if (!isSpearStack(player.getOffhandItem())) {
            int spearSlot = findBestSpearSlot(inv);
            if (spearSlot < 0 || !ElytraArmorUtil.swapWithOffhand(mc, player, spearSlot)) {
                return false;
            }
            savedOffhandSpearSlot = spearSlot;
            lastUseItemTick = player.tickCount;
        }
        TotemMaceCandidate bestMace = target != null ? findBestMaceSlotAndStats(inv, target, player) : null;
        if (bestMace != null) {
            equipBestMaceForDrop(mc, player, inv, bestMace.slot());
        } else {
            int hotbarMace = ElytraArmorUtil.ensureHotbarItem(mc, player, Items.MACE, inv.getSelectedSlot());
            if (hotbarMace >= 0) {
                if (totemSavedWeaponSlot < 0) {
                    totemSavedWeaponSlot = inv.getSelectedSlot();
                }
                inv.setSelectedSlot(hotbarMace);
            }
        }
        startAutoSpearUse(mc, player, InteractionHand.OFF_HAND);
        return isSpearStack(player.getOffhandItem());
    }

    private void restoreOffhandSpear(Minecraft mc, LocalPlayer player) {
        if (savedOffhandSpearSlot < 0) {
            return;
        }
        if (player == null || mc == null || mc.gameMode == null) {
            savedOffhandSpearSlot = -1;
            return;
        }
        if (!isSpearStack(player.getOffhandItem())) {
            savedOffhandSpearSlot = -1;
            return;
        }
        if (player.containerMenu == player.inventoryMenu) {
            ElytraArmorUtil.swapWithOffhand(mc, player, savedOffhandSpearSlot);
            savedOffhandSpearSlot = -1;
        }
    }

    private static int getBestSpearDelayTicks(Inventory inv) {
        int slot = findBestSpearSlot(inv);
        if (slot < 0 || inv == null) {
            return 8;
        }
        KineticWeapon kw = inv.getItem(slot).get(DataComponents.KINETIC_WEAPON);
        return kw != null ? Math.max(1, kw.delayTicks()) : 8;
    }

    private static int findBestSpearSlot(Inventory inv) {
        if (inv == null) {
            return -1;
        }
        int bestSlot = -1;
        int bestScore = -1;
        for (int s = 0; s < 36; s++) {
            ItemStack st = inv.getItem(s);
            if (!isSpearStack(st)) {
                continue;
            }
            KineticWeapon kw = st.get(DataComponents.KINETIC_WEAPON);
            int score = (kw != null ? (int) (kw.damageMultiplier() * 100.0f) : 0)
                    + spearMaterialScore(st)
                    + (s < 9 ? 5 : 0);
            if (score > bestScore) {
                bestScore = score;
                bestSlot = s;
            }
        }
        return bestSlot;
    }

    private static int spearMaterialScore(ItemStack st) {
        if (st.is(Items.NETHERITE_SPEAR)) {
            return 70;
        }
        if (st.is(Items.DIAMOND_SPEAR)) {
            return 60;
        }
        if (st.is(Items.IRON_SPEAR)) {
            return 50;
        }
        if (st.is(Items.COPPER_SPEAR)) {
            return 40;
        }
        if (st.is(Items.STONE_SPEAR)) {
            return 30;
        }
        if (st.is(Items.GOLDEN_SPEAR)) {
            return 20;
        }
        if (st.is(Items.WOODEN_SPEAR)) {
            return 10;
        }
        return 15;
    }

    private void equipBestSpear(Minecraft mc, LocalPlayer player, Inventory inv) {
        int slot = findBestSpearSlot(inv);
        if (slot < 0) {
            return;
        }
        if (inv.getSelectedSlot() == slot) {
            return;
        }
        if (totemSavedWeaponSlot < 0) {
            totemSavedWeaponSlot = inv.getSelectedSlot();
        }
        if (slot < 9) {
            inv.setSelectedSlot(slot);
        } else {
            ItemStack st = inv.getItem(slot);
            int hotbar = ElytraArmorUtil.ensureHotbarItem(mc, player, st.getItem(), inv.getSelectedSlot());
            if (hotbar >= 0) {
                inv.setSelectedSlot(hotbar);
            }
        }
    }

    private void startAutoSpearUse(Minecraft mc, LocalPlayer player) {
        InteractionHand hand = player != null && isSpearStack(player.getOffhandItem())
                ? InteractionHand.OFF_HAND
                : InteractionHand.MAIN_HAND;
        startAutoSpearUse(mc, player, hand);
    }

    private void startAutoSpearUse(Minecraft mc, LocalPlayer player, InteractionHand hand) {
        if (mc == null || player == null || hand == null) {
            return;
        }
        ItemStack stack = hand == InteractionHand.OFF_HAND ? player.getOffhandItem() : player.getMainHandItem();
        if (!isSpearStack(stack)) {
            return;
        }
        spearUsingOffhand = hand == InteractionHand.OFF_HAND;
        if (mc.options != null) {
            mc.options.keyUse.setDown(true);
            autoHoldingSpearUse = true;
        }
        if (!player.isUsingItem() && mc.gameMode != null) {
            lastUseItemTick = player.tickCount;
            withSilentPacketRotation(player, () -> mc.gameMode.useItem(player, hand));
        }
    }

    private void releaseAutoSpearUse(Minecraft mc, LocalPlayer player) {
        releaseAutoSpearUse(mc, player, true);
    }

    private void releaseAutoSpearUse(Minecraft mc, LocalPlayer player, boolean restoreOffhand) {
        if (autoHoldingSpearUse) {
            if (mc != null && mc.options != null) {
                mc.options.keyUse.setDown(false);
            }
            autoHoldingSpearUse = false;
        }
        if (player != null && player.isUsingItem() && isSpearStack(player.getUseItem())
                && mc != null && mc.gameMode != null) {
            mc.gameMode.releaseUsingItem(player);
        }
        spearUsingOffhand = false;
        if (restoreOffhand) {
            restoreOffhandSpear(mc, player);
        }
        if (player != null && !spearDoublePopMaceFollowup && !totemPopControlling
                && totemSavedWeaponSlot >= 0 && totemSavedWeaponSlot < 9
                && isSpearStack(player.getInventory().getSelectedItem())) {
            player.getInventory().setSelectedSlot(totemSavedWeaponSlot);
            totemSavedWeaponSlot = -1;
        }
    }

    private void enterSpearDoublePopMaceFollowup(
            Minecraft mc, LocalPlayer player, Inventory inv, LivingEntity target
    ) {
        spearDoublePopMaceFollowup = true;
        releaseAutoSpearUse(mc, player, false);
        Vec3 eye = player.getEyePosition();
        Vec3 aimPt = SilentRotationManager.closestPointOnBox(eye, target.getBoundingBox().deflate(0.04));
        float[] look = CrystalAuraModule.computeLookAngles(eye, aimPt);
        applyFlightRotation(
                mc, player, look[0], look[1],
                Math.min(115.0f, Math.max(rotationSpeed.getFloat(), 90.0f)),
                Math.min(0.12f, smoothness.getFloat())
        );
        int elytraSlot = ElytraArmorUtil.equipChestplate(mc, player);
        if (elytraSlot >= 0) {
            savedElytraSlot = elytraSlot;
        }
        armorSwapCdTicks = 4;
        lastArmorSwapTick = player.tickCount;
        lastUseItemTick = player.tickCount;
        if (player.isFallFlying()) {
            player.stopFallFlying();
        }
        TotemMaceCandidate bestMace = findBestMaceSlotAndStats(inv, target, player);
        if (bestMace != null) {
            equipBestMaceForDrop(mc, player, inv, bestMace.slot());
        } else {
            int hotbarMace = ElytraArmorUtil.ensureHotbarItem(mc, player, Items.MACE, inv.getSelectedSlot());
            if (hotbarMace >= 0) {
                if (totemSavedWeaponSlot < 0) {
                    totemSavedWeaponSlot = inv.getSelectedSlot();
                }
                inv.setSelectedSlot(hotbarMace);
            }
        }
        totemChestSwapTick = player.tickCount;
        totemPopControlling = true;
        activeCombat = true;
        totemPopPhase = TotemPopPhase.DROP_FALL;
    }

    private void requestVanillaTakeoffJump(LocalPlayer player) {
        if (player == null) {
            return;
        }
        if (player.onGround()) {
            if (groundJumpCdTicks == 0) {
                autoJumpOverride = 1;
                groundJumpCdTicks = 4;
            }
            return;
        }
        if (!player.isInWater() && ElytraArmorUtil.isWearingElytra(player)
                && player.tickCount > lastArmorSwapTick && elytraPacketCdTicks == 0) {
            if (player.input != null && player.input.keyPresses.jump()) {
                autoJumpOverride = -1;
            } else {
                autoJumpOverride = 1;
                elytraPacketCdTicks = 3;
            }
        }
    }

    private void ensureChaseSwordSelected(
            Inventory inv, LocalPlayer player, boolean holdingSpear, double boxDist, double kaRange, boolean maceTotemActive
    ) {
        if (inv == null || (player != null && player.isUsingItem())) {
            return;
        }
        ItemStack current = inv.getSelectedItem();
        boolean holdingNonSword = !current.is(ItemTags.SWORDS) && !isSpearStack(current);
        double swordRange = maceTotemActive ? kaRange : Math.max(kaRange, 12.5);
        if (!shouldSelectSwordForChase(isTotemPopDiveOrRecover(), holdingSpear, holdingNonSword, boxDist, swordRange)) {
            return;
        }
        if (totemSavedWeaponSlot >= 0 && totemSavedWeaponSlot < 9
                && inv.getItem(totemSavedWeaponSlot).is(ItemTags.SWORDS)) {
            inv.setSelectedSlot(totemSavedWeaponSlot);
            return;
        }
        int swordSlot = ElytraArmorUtil.findBestHotbarSword(inv);
        if (swordSlot >= 0) {
            inv.setSelectedSlot(swordSlot);
        }
    }

    private static double computeCeilingAboveTarget(ClientLevel level, double x, double y, double z, double maxScan) {
        if (level == null) {
            return maxScan;
        }
        int bx = Mth.floor(x);
        int bz = Mth.floor(z);
        int startY = Mth.floor(y + 1.8);
        int limit = Math.max(4, (int) Math.ceil(maxScan));
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int dy = 1; dy <= limit; dy++) {
            pos.set(bx, startY + dy, bz);
            if (!level.getBlockState(pos).getCollisionShape(level, pos).isEmpty()) {
                return dy + 1.0;
            }
        }
        return maxScan;
    }

    private boolean tryFireBoostRocket(Minecraft mc, LocalPlayer player, int smartDelayTicks) {
        if (mc.gameMode == null) {
            return false;
        }
        if (options.isSelected("Anti-Wall Safe") && player.isFallFlying() && mc.level != null) {
            Vec3 pvel = player.getDeltaMovement();
            double speed = pvel.length();
            double probe = Math.max(4.5, speed * 3.0);
            double clearDist = measureClearanceAlongDir(
                    mc.level, player, player.getEyePosition(),
                    Vec3.directionFromRotation(silentPitch, silentYaw),
                    probe, Double.NEGATIVE_INFINITY
            );
            double gc = computeGroundClearance(
                    mc.level, player.getX() + pvel.x * 1.8, player.getY(), player.getZ() + pvel.z * 1.8
            );
            if (!isRocketFlightPathSafe(clearDist, speed, gc, silentPitch)) {
                return false;
            }
        }
        if (player.getOffhandItem().is(Items.FIREWORK_ROCKET)) {
            boolean[] used = {false};
            lastUseItemTick = player.tickCount;
            withSilentPacketRotation(player, () -> {
                var res = mc.gameMode.useItem(player, InteractionHand.OFF_HAND);
                if (res.consumesAction()) {
                    used[0] = true;
                }
            });
            if (used[0]) {
                fireworkCdTicks = Math.max(6, smartDelayTicks);
            }
            return used[0];
        }
        Inventory inv = player.getInventory();
        int prevSlot = inv.getSelectedSlot();
        int rocketSlot = ElytraArmorUtil.ensureHotbarItem(mc, player, Items.FIREWORK_ROCKET, prevSlot);
        if (rocketSlot < 0) {
            return false;
        }
        if (rocketSlot != prevSlot) {
            inv.setSelectedSlot(rocketSlot);
        }
        boolean[] used = {false};
        lastUseItemTick = player.tickCount;
        try {
            withSilentPacketRotation(player, () -> {
                var res = mc.gameMode.useItem(player, InteractionHand.MAIN_HAND);
                if (res.consumesAction()) {
                    used[0] = true;
                }
            });
        } finally {
            if (inv.getSelectedSlot() != prevSlot) {
                inv.setSelectedSlot(prevSlot);
            }
        }
        if (used[0]) {
            fireworkCdTicks = Math.max(6, smartDelayTicks);
        }
        return used[0];
    }

    private static boolean hasActiveBoostRocket(LocalPlayer player) {
        return SilentRotationManager.hasActiveOwnFireworkBoost(player);
    }

    private void relaxSilentRotation(LocalPlayer player, Minecraft mc) {
        if (!silentActive || player == null || mc == null) {
            silentActive = false;
            return;
        }
        double sens = mc.options != null ? mc.options.sensitivity().get() : 0.5;
        float[] next = CrystalAuraModule.stepSmoothRotation(
                silentYaw, silentPitch, player.getYRot(), player.getXRot(),
                rotationSpeed.getFloat(), smoothness.getFloat(), sens
        );
        silentYaw = next[0];
        silentPitch = next[1];
        if (Math.abs(Mth.wrapDegrees(player.getYRot() - silentYaw)) < 1.5f
                && Math.abs(player.getXRot() - silentPitch) < 1.5f) {
            silentActive = false;
        }
    }

    private void withSilentPacketRotation(LocalPlayer player, Runnable action) {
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

    private static double computeCeilingClearance(ClientLevel level, double x, double y, double z) {
        if (level == null) {
            return 12.0;
        }
        int bx = Mth.floor(x);
        int bz = Mth.floor(z);
        int startY = Mth.floor(y + 1.8);
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int dy = 1; dy <= 10; dy++) {
            pos.set(bx, startY + dy, bz);
            if (!level.getBlockState(pos).getCollisionShape(level, pos).isEmpty()) {
                return dy - 0.8;
            }
        }
        return 12.0;
    }

    @Override
    public void onWorldRender(WorldRender3D.Context ctx) {
        if (!isEnabled() || !options.isSelected("Render")) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null) {
            return;
        }
        float alpha = Mth.clamp(getToggleAnim().getValue(), 0.0f, 1.0f);
        if (alpha <= 0.02f) {
            return;
        }

        M3ColorScheme scheme = M3ThemeManager.getInstance().getScheme();
        double cx = ctx.camX();
        double cy = ctx.camY();
        double cz = ctx.camZ();

        if (recastEngaged && recastTarget != null && recastTarget.isAlive()) {
            float tx = (float) (recastTarget.getX() - cx);
            float ty = (float) (recastTarget.getY() + 0.06 - cy);
            float tz = (float) (recastTarget.getZ() - cz);
            ctx.collector().submitCustomGeometry(ctx.poseStack(), Draw3D.worldAdditive(), (pose, vc) ->
                    Draw3D.emitGroundRing(pose, vc, tx, ty, tz,
                            0.55f, 0.92f,
                            ColorUtil.withAlpha(scheme.tertiary(), 0),
                            ColorUtil.scaleAlpha(scheme.tertiary(), 0.85f * alpha), 32)
            );
            return;
        }

        if (!activeCombat || activeTarget == null || !activeTarget.isAlive()) {
            return;
        }

        Vec3 resPos = lastResolvedPos != null ? lastResolvedPos : activeTarget.position();
        AABB resBox = lastResolvedBox != null ? lastResolvedBox : activeTarget.getBoundingBox();
        double px = mc.player.getX() - cx;
        double py = mc.player.getY() + 0.8 - cy;
        double pz = mc.player.getZ() - cz;

        ctx.collector().submitCustomGeometry(ctx.poseStack(), Draw3D.worldAdditive(), (pose, vc) -> {
            // Pursuit vector line
            Draw3D.emitBeamRibbon(pose, vc,
                    (float) px, (float) py, (float) pz,
                    (float) (resPos.x - cx), (float) (resPos.y + activeTarget.getBbHeight() * 0.6 - cy), (float) (resPos.z - cz),
                    0.038f, 0.038f,
                    ColorUtil.scaleAlpha(scheme.primary(), 0.65f * alpha),
                    ColorUtil.scaleAlpha(scheme.tertiary(), 0.85f * alpha));

            // 12-edge 3D Elytra Resolver Ghost Box
            if (elytraResolver.get() && resolverBox.get() && resBox != null) {
                float[][] c = {
                        {(float) (resBox.minX - cx), (float) (resBox.minY - cy), (float) (resBox.minZ - cz)},
                        {(float) (resBox.maxX - cx), (float) (resBox.minY - cy), (float) (resBox.minZ - cz)},
                        {(float) (resBox.minX - cx), (float) (resBox.maxY - cy), (float) (resBox.minZ - cz)},
                        {(float) (resBox.maxX - cx), (float) (resBox.maxY - cy), (float) (resBox.minZ - cz)},
                        {(float) (resBox.minX - cx), (float) (resBox.minY - cy), (float) (resBox.maxZ - cz)},
                        {(float) (resBox.maxX - cx), (float) (resBox.minY - cy), (float) (resBox.maxZ - cz)},
                        {(float) (resBox.minX - cx), (float) (resBox.maxY - cy), (float) (resBox.maxZ - cz)},
                        {(float) (resBox.maxX - cx), (float) (resBox.maxY - cy), (float) (resBox.maxZ - cz)}
                };
                int colA = ColorUtil.scaleAlpha(scheme.secondary(), 0.85f * alpha);
                int colB = ColorUtil.scaleAlpha(scheme.tertiary(), 0.90f * alpha);
                for (int[] edge : BOX_EDGES) {
                    float[] a = c[edge[0]];
                    float[] b = c[edge[1]];
                    Draw3D.emitBeamRibbon(pose, vc, a[0], a[1], a[2], b[0], b[1], b[2], 0.022f, 0.022f, colA, colB);
                }
            }

            if (totemPopControlling) {
                float tx = (float) (activeTarget.getX() - cx);
                float baseY = (float) (activeTarget.getY() - cy);
                float dropY = (float) (activeTarget.getY() + lastTotemDropAltitude - cy);
                float tz = (float) (activeTarget.getZ() - cz);
                boolean readyOrFalling = totemPopPhase == TotemPopPhase.DROP_FALL
                        || mc.player.getY() >= activeTarget.getY() + lastTotemDropAltitude - 0.5;
                int accent = readyOrFalling ? scheme.tertiary() : scheme.primary();
                Draw3D.emitGroundRing(pose, vc, tx, dropY, tz,
                        0.85f, 1.35f,
                        ColorUtil.withAlpha(accent, 0),
                        ColorUtil.scaleAlpha(accent, 0.90f * alpha), 36);
                Draw3D.emitBeamRibbon(pose, vc,
                        tx, baseY + 0.1f, tz,
                        tx, dropY, tz,
                        0.030f, 0.030f,
                        ColorUtil.scaleAlpha(accent, 0.72f * alpha),
                        ColorUtil.scaleAlpha(scheme.secondary(), 0.85f * alpha));
            }
        });
    }
}
