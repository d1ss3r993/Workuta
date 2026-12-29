package dev.workutadlc.module.impl;

import dev.workutadlc.bind.Bind;
import dev.workutadlc.friend.FriendManager;
import dev.workutadlc.module.Category;
import dev.workutadlc.module.Module;
import dev.workutadlc.module.ModuleManager;
import dev.workutadlc.module.ModuleTier;
import dev.workutadlc.module.impl.killaura.AimEnvironment;
import dev.workutadlc.module.impl.killaura.DuelTraining;
import dev.workutadlc.module.impl.killaura.DuelTraining.Status;
import dev.workutadlc.module.impl.killaura.AimRotation;
import dev.workutadlc.module.impl.killaura.AuraAimStrategy;
import dev.workutadlc.module.impl.killaura.CustomRotationProfile;
import dev.workutadlc.module.impl.killaura.KillAuraRotationEngine;
import dev.workutadlc.module.impl.killaura.NeuroSettings;
import dev.workutadlc.module.impl.killaura.MatrixSettings;
import dev.workutadlc.module.impl.killaura.Rotation;
import dev.workutadlc.module.impl.killaura.RotationController;
import dev.workutadlc.module.impl.killaura.RotationMode;
import dev.workutadlc.module.setting.BooleanSetting;
import dev.workutadlc.module.setting.ModeSetting;
import dev.workutadlc.module.setting.MultiSelectSetting;
import dev.workutadlc.module.setting.NumberSetting;
import dev.workutadlc.render.EntityCache;
import dev.workutadlc.util.ElytraArmorUtil;
import dev.workutadlc.util.SilentRotationManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemUseAnimation;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.PiercingWeapon;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import dev.workutadlc.module.impl.killaura.RotationPresets;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.ClipContext;

import java.util.List;
import java.util.Set;

/**
 * Classic combat loop with optional Neuro and Custom rotation strategies.
 */
public final class KillAuraModule extends Module {
    private final ModeSetting rotation = addSetting(new ModeSetting(
            "Rotation", "Grim (snap flick), Matrix (full lock), Shard (ShardAC), Spooky (SpookyAC), Funtime (FunAC), Smooth, Neuro and Custom",
            List.of("Grim", "Matrix", "Shard", "Spooky", "Funtime", "Smooth", "Neuro", "Custom"), "Grim"
    ));
    private final MatrixSettings matrix = new MatrixSettings();
    private final NeuroSettings neuro = new NeuroSettings();
    {
        addSetting(matrix.focus, () -> rotation.is("Matrix"));
        for (var control : matrix.controls) addSetting(control, () -> rotation.is("Matrix"));
        addSetting(neuro.style, () -> rotation.is("Neuro"));
        addSetting(neuro.focus, () -> rotation.is("Neuro"));
        addSetting(neuro.reaction, () -> rotation.is("Neuro"));
        addSetting(neuro.missChance, () -> rotation.is("Neuro"));
        for (var control : neuro.controls) {
            addSetting(control.setting(), () -> rotation.is("Neuro") && neuro.style.is("Manual"));
        }
    }
    private boolean missedLastSwing;
    private final NumberSetting range = addSetting(new NumberSetting(
            "Range", "Maximum melee attack reach", 2.5, 6.0, 0.05, 3.0, "m"
    ));
    private final NumberSetting preAimRange = addSetting(new NumberSetting(
            "Pre-Aim Range", "Extra acquisition distance to start silent rotation early", 0.0, 6.0, 0.25, 1.5, "m"
    ));
    private final NumberSetting fov = addSetting(new NumberSetting(
            "FOV", "Maximum field-of-view cone to acquire targets", 30.0, 360.0, 5.0, 360.0, "°"
    ));
    private final ModeSetting sort = addSetting(new ModeSetting(
            "Sort", "Target priority metric",
            List.of("Distance", "Health", "FOV", "Armor"), "Distance"
    ));
    private final ModeSetting crits = addSetting(new ModeSetting(
            "Crits", "Critical hit timing control",
            List.of("Off", "Smart", "Only Crits"), "Smart"
    ));
    private final ModeSetting moveFix = addSetting(new ModeSetting(
            "Move Fix", "Free (auto with Grim), Target (move relative to target), Focused (move along silent rotation), Off",
            List.of("Free", "Target", "Focused", "Off"), "Free"
    ));
    private final ModeSetting returnMode = addSetting(new ModeSetting(
            "Return",
            "Rotation return mode: Instant (snap back to camera), Camera (move player camera into the rotation), Smooth (ease back using the selected rotation's speed)",
            List.of("Instant", "Camera", "Smooth"), "Smooth"
    ), this::usesEditorRotation);
    private final MultiSelectSetting targets = addSetting(new MultiSelectSetting(
            "Targets", "Select which entity groups KillAura pursues",
            List.of("Players", "Mobs", "Animals", "Invisibles", "Ignore Friends"),
            Set.of("Players", "Invisibles", "Ignore Friends")
    ));
    private final MultiSelectSetting options = addSetting(new MultiSelectSetting(
            "Options", "Configure combat & attack checks",
            List.of("Sprint Reset", "Shield Break", "Raytrace Check", "Through Walls", "Pause On Eat"),
            Set.of("Sprint Reset", "Shield Break", "Raytrace Check", "Pause On Eat")
    ));
    private final BooleanSetting workInGui = addSetting(new BooleanSetting(
            "Work In GUI", "Keep KillAura active while non-text GUI/inventory screens are open", true
    ));

    private final RotationPresets rotationPresets = new RotationPresets(this);
    private int grimFlickHoldTicks;
    private String lastRotation;

    public RotationPresets rotationPresets() { return rotationPresets; }

    private boolean usesEditorRotation() {
        return rotation.is("Neuro") || rotation.is("Custom") || (rotation.is("Matrix") && matrix.isTuned());
    }

    private boolean silentActive;
    private float silentYaw;
    private float silentPitch;
    private LivingEntity activeTarget;
    private LocalPlayer lastPlayer;
    private ClientLevel lastLevel;
    private long tickCounter;
    private long lastAttackTick = -1000L;
    private long lastAttackMs;
    private boolean returnPending;
    private final KillAuraRotationEngine rotationEngine = new KillAuraRotationEngine(new KillAuraAimEnvironment());

    public KillAuraModule() {
        super("kill_aura", "KillAura",
                "Classic aura with six original rotations, Neuro and Custom",
                Category.COMBAT, Bind.NONE, false, ModuleTier.RAGE);
    }

    public ModeSetting getRotationSetting() {
        return rotation;
    }

    public void resetRotationTuningQuiet() {
        matrix.focus.resetQuiet();
        for (var setting : matrix.controls) setting.resetQuiet();
        neuro.style.resetQuiet();
        neuro.focus.resetQuiet();
        for (var control : neuro.controls) control.setting().resetQuiet();
    }

    public NeuroSettings neuroSettings() { return neuro; }
    public MatrixSettings matrixSettings() { return matrix; }

    public NumberSetting getRangeSetting() {
        return range;
    }

    public ModeSetting getMoveFixSetting() {
        return moveFix;
    }

    public ModeSetting getReturnModeSetting() {
        return returnMode;
    }

    public boolean hasPendingReturn() {
        return returnPending;
    }

    public void tickPendingReturn(Minecraft mc) {
        if (!returnPending) {
            return;
        }
        LocalPlayer player = mc != null ? mc.player : null;
        if (player == null || player != lastPlayer || !silentActive) {
            silentActive = false;
            returnPending = false;
            return;
        }
        relaxSilentRotation(player, mc);
        if (!silentActive) {
            returnPending = false;
        }
    }

    /**
     * Smooth return speed/smoothness per selected KillAura rotation.
     */
    public static float[] resolveReturnSmoothParams(String rotMode) {
        String mode = KillAuraRotationEngine.savedMode(rotMode);
        return switch (mode) {
            case "Matrix" -> new float[]{135.0f, 0.12f};
            case "Neuro" -> new float[]{65.0f, 0.30f};
            case "Custom" -> {
                float speedCurve = CustomRotationProfile.get().evaluate(CustomRotationProfile.SPEED_CURVE, 0.5f);
                yield new float[]{Math.clamp(120.0f * speedCurve + 30.0f, 45.0f, 170.0f), 0.18f};
            }
            default -> new float[]{85.0f, 0.25f};
        };
    }

    public double getEffectiveAttackRange(LocalPlayer player) {
        double baseRange = range.get();
        if (player == null) {
            return baseRange;
        }
        return baseRange <= 3.05
                ? Math.min(baseRange, Math.max(3.0, player.entityInteractionRange()))
                : baseRange;
    }

    static boolean pausesForFood(String mode, ItemUseAnimation animation) {
        return "Neuro".equals(mode) && (animation == ItemUseAnimation.EAT || animation == ItemUseAnimation.DRINK);
    }

    private boolean consuming(LocalPlayer player) {
        if (player == null || !player.isUsingItem()) return false;
        ItemUseAnimation animation = player.getUseItem().getUseAnimation();
        return pausesForFood(rotation.get(), animation)
                || (options.isSelected("Pause On Eat")
                    && (animation == ItemUseAnimation.EAT || animation == ItemUseAnimation.DRINK));
    }

    public static boolean missSwing(int chance, boolean previousMiss, int roll) {
        return !previousMiss && roll < chance;
    }

    public boolean isSilentRotationActive() {
        return (isEnabled() || returnPending) && silentActive && !consuming(lastPlayer);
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

    public static String resolveEffectiveMoveFixMode(String rotationMode, String configuredMoveFix) {
        if ("Grim".equalsIgnoreCase(rotationMode) && "Off".equalsIgnoreCase(configuredMoveFix)) {
            return "Free";
        }
        if ("Smart".equalsIgnoreCase(configuredMoveFix)) return "Focused";
        return configuredMoveFix == null ? "Free" : configuredMoveFix;
    }

    public String getEffectiveMoveFixMode() {
        return resolveEffectiveMoveFixMode(rotation.get(), moveFix.get());
    }

    public boolean isMoveFixActive() {
        return isEnabled() && isSilentRotationActive() && !"Off".equals(getEffectiveMoveFixMode());
    }

    public boolean isMoveFixFree() {
        return isEnabled() && isSilentRotationActive() && "Free".equals(getEffectiveMoveFixMode());
    }

    public boolean isMoveFixTarget() {
        return isEnabled() && isSilentRotationActive() && "Target".equals(getEffectiveMoveFixMode());
    }

    public float getTargetYaw(LocalPlayer player) {
        if (player != null && activeTarget != null && activeTarget.isAlive()) {
            return CrystalAuraModule.computeLookAngles(
                    player.getEyePosition(), activeTarget.getBoundingBox().getCenter()
            )[0];
        }
        return silentYaw;
    }

    @Override
    protected void onDisable() {
        if (!usesEditorRotation() && !neuro.training.teaching()) {
            resetState();
            lastPlayer = null;
            lastLevel = null;
            return;
        }
        if (neuro.training.teaching()) {
            neuro.training.interrupt(Status.ARMED);
            neuro.training.save();
        }
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc != null && mc.player != null ? mc.player : lastPlayer;
        if (silentActive && player != null && "Smooth".equals(returnMode.get())) {
            rotationEngine.reset();
            activeTarget = null;
            returnPending = true;
            lastPlayer = player;
            if (mc != null) {
                lastLevel = mc.level;
            }
            tickCounter = 0L;
            lastAttackTick = -1000L;
            return;
        }
        if (silentActive && player != null) {
            if ("Camera".equals(returnMode.get())) {
                applyCameraReturn(player);
            } else {
                silentActive = false;
                AimRotation.resetForPlayer(player);
            }
        }
        resetState();
        lastPlayer = null;
        lastLevel = null;
    }

    public void startTeaching() {
        resetState();
        neuro.training.start();
    }

    public void finishTeaching() {
        neuro.training.finish();
        // Do not transition from manual play straight into automatic attacks.
        if (isEnabled()) setEnabled(false);
    }

    @Override public void onHudRender(dev.workutadlc.render.PulseDrawContext ctx,
                                      net.minecraft.client.DeltaTracker delta, float dt) {
        if (isEnabled() && neuro.training.teaching() && Minecraft.getInstance().gui.screen()==null) {
            dev.workutadlc.gui.DuelPanel.indicator(ctx,neuro.training);
        }
    }

    private void recordDuel(Minecraft mc, LocalPlayer player) {
        DuelTraining data=neuro.training;
        if (!isEnabled() || data.paused() || !player.isAlive() || player.isSpectator()) {
            data.interrupt(Status.ARMED);
            return;
        }
        if (player.isUsingItem() && pausesForFood("Neuro",player.getUseItem().getUseAnimation())) {
            data.interrupt(Status.FOOD);
            return;
        }
        if (mc.gui.screen()!=null || AutoSwapModule.isWheelActive() || EmotesModule.isWheelActive()) {
            data.interrupt(Status.MENU);
            return;
        }
        var mm=ModuleManager.getInstance();
        if (mm.getFreecam().isEnabled()) {
            data.interrupt(Status.FREECAM);
            return;
        }
        if (mm.getAutoPotion().isSilentRotationActive()) {
            data.interrupt(Status.AUTO_POTION);
            return;
        }
        boolean mace=player.getMainHandItem().is(Items.MACE);
        Vec3 eye=player.getEyePosition();
        double best=mace ? 12 : 6;
        LivingEntity target=null;
        var cache=EntityCache.getInstance();
        Iterable<? extends Entity> nearby=cache.isValidFor(mc.level) ? cache.getLiving() : mc.level.entitiesForRendering();
        for (Entity candidate:nearby) {
            if (!(candidate instanceof Avatar other) || !(other instanceof Player || FakePlayerModule.isFakePlayer(other))
                    || !isEntityBasicEligible(player,other)) continue;
            double range=TriggerBotModule.distanceToBox(eye,other.getBoundingBox());
            boolean preferred=other.getId()==data.preferred();
            if (range>(preferred ? (mace ? 12 : 6) : best) || exposedPoint(player,other)==null) continue;
            if (preferred) { target=other; break; }
            best=range;
            target=other;
        }
        if (target==null) {
            data.interrupt(Status.WAIT);
            return;
        }
        var obs=DuelTraining.Observation.of(new Rotation(player.getYRot(),player.getXRot()),eye,
                target.getBoundingBox(),player.getDeltaMovement().y,player.getAttackStrengthScale(.5f));
        data.observe(target.getId(),mace,target.hurtTime>0 || player.hurtTime>0,obs);
    }

    private void resetState() {
        grimFlickHoldTicks = 0;
        lastRotation = null;
        if (neuro.training.teaching()) neuro.training.interrupt(Status.ARMED);
        silentActive = false;
        returnPending = false;
        activeTarget = null;
        missedLastSwing = false;
        tickCounter = 0L;
        lastAttackTick = -1000L;
        rotationEngine.reset();
    }

    private void applyCameraReturn(LocalPlayer player) {
        float yaw = silentYaw;
        float pitch = Mth.clamp(silentPitch, -90.0f, 90.0f);
        player.setYRot(yaw);
        player.yRotO = yaw;
        player.setXRot(pitch);
        player.xRotO = pitch;
        player.yHeadRot = yaw;
        player.yBodyRot = yaw;
        player.yBodyRotO = yaw;
        silentActive = false;
        returnPending = false;
        AimRotation.resetForPlayer(player);
    }

    // ---- Pure testable rotation, MoveFix, raytrace & crit math ----

    // ---- Pure testable rotation, MoveFix, raytrace & crit math ----

    /**
     * Computes one GCD-quantized silent rotation step tailored to Grim, Matrix, Shard, Funtime or Spookytime.
     */
    public static float[] computeRotationStep(
            String mode,
            float curYaw,
            float curPitch,
            float tgtYaw,
            float tgtPitch,
            float attackStrength,
            double mouseSens,
            long tickSeed
    ) {
        String m = mode == null ? "Grim" : mode;
        double dYawRaw = Mth.wrapDegrees(tgtYaw - curYaw);
        double clampedTgtPitch = Mth.clamp(tgtPitch, -89.5f, 89.5f);
        double dPitchRaw = clampedTgtPitch - curPitch;

        float maxYaw;
        float maxPitch;
        float dampYaw;
        float dampPitch;
        double jitterYaw = 0.0;
        double jitterPitch = 0.0;

        double phaseA = (tickSeed & 0xFFFFL) * 0.43;
        double phaseB = (tickSeed & 0xFFFFL) * 0.71;

        switch (m) {
            case "Grim" -> {
                if (attackStrength >= 0.85f) {
                    maxYaw = 180.0f;
                    maxPitch = 90.0f;
                    dampYaw = 1.0f;
                    dampPitch = 1.0f;
                } else {
                    maxYaw = 140.0f;
                    maxPitch = 80.0f;
                    dampYaw = 0.85f;
                    dampPitch = 0.85f;
                }
            }
            case "Matrix" -> {
                maxYaw = 180.0f;
                maxPitch = 90.0f;
                dampYaw = 1.0f;
                dampPitch = 1.0f;
            }
            case "Shard" -> {
                double distFactor = Mth.clamp(Math.hypot(dYawRaw, dPitchRaw) / 45.0, 0.35, 1.0);
                maxYaw = 58.0f;
                maxPitch = 36.0f;
                dampYaw = (float) (0.42 + 0.26 * distFactor + 0.06 * Math.sin(phaseA));
                dampPitch = (float) (0.34 + 0.20 * distFactor + 0.05 * Math.cos(phaseB));
                jitterYaw = Math.sin(phaseA * 1.37) * 0.45 + Math.cos(phaseB * 2.13) * 0.28;
                jitterPitch = Math.cos(phaseA * 1.19) * 0.32 + Math.sin(phaseB * 1.77) * 0.22;
            }
            case "Spooky", "Spookytime" -> {
                maxYaw = 48.0f;
                maxPitch = 28.0f;
                dampYaw = (float) (0.44 + 0.14 * Math.abs(Math.sin(phaseA * 0.8)));
                dampPitch = (float) (0.28 + 0.09 * Math.abs(Math.cos(phaseB * 0.7)));
                jitterYaw = Math.sin(phaseA * 1.17) * 0.95 + Math.cos(phaseB * 1.89) * 0.55;
                jitterPitch = Math.cos(phaseA * 0.91) * 0.65 + Math.sin(phaseB * 1.53) * 0.38;
            }
            case "Funtime" -> {
                if (attackStrength >= 0.84f) {
                    maxYaw = 84.0f;
                    maxPitch = 52.0f;
                    dampYaw = 0.86f;
                    dampPitch = 0.80f;
                    jitterYaw = Math.sin(phaseA * 1.3) * 0.65;
                    jitterPitch = Math.cos(phaseB * 1.1) * 0.42;
                } else {
                    maxYaw = 32.0f;
                    maxPitch = 22.0f;
                    dampYaw = 0.24f;
                    dampPitch = 0.20f;
                    jitterYaw = Math.sin(phaseA * 0.85) * 3.8;
                    jitterPitch = Math.cos(phaseB * 0.75) * 2.0;
                }
            }
            default -> {
                // Smooth universal legit tracking suitable for all anticheats
                maxYaw = 34.0f;
                maxPitch = 22.0f;
                dampYaw = 0.28f;
                dampPitch = 0.22f;
                jitterYaw = Math.sin(phaseA * 0.7) * 0.22;
                jitterPitch = Math.cos(phaseB * 0.6) * 0.14;
            }
        }

        float stepYaw = (float) (dYawRaw * dampYaw + jitterYaw);
        float stepPitch = (float) (dPitchRaw * dampPitch + jitterPitch);

        stepYaw = Mth.clamp(stepYaw, -maxYaw, maxYaw);
        stepPitch = Mth.clamp(stepPitch, -maxPitch, maxPitch);

        double s = Mth.clamp(mouseSens, 0.05, 2.0) * 0.6 + 0.2;
        double gcd = s * s * s * 1.2;
        if (gcd > 1e-5) {
            stepYaw = (float) (Math.round(stepYaw / gcd) * gcd);
            stepPitch = (float) (Math.round(stepPitch / gcd) * gcd);
            if (Math.abs(stepYaw) < 1e-5f && Math.abs(dYawRaw) > gcd * 0.75) {
                stepYaw = (float) (Math.signum(dYawRaw) * gcd);
            }
            if (Math.abs(stepPitch) < 1e-5f && Math.abs(dPitchRaw) > gcd * 0.75) {
                stepPitch = (float) (Math.signum(dPitchRaw) * gcd);
            }
        }

        float nextYaw = Mth.wrapDegrees(curYaw + stepYaw);
        float nextPitch = Mth.clamp(curPitch + stepPitch, -89.5f, 89.5f);
        return new float[]{nextYaw, nextPitch};
    }

    /**
     * Rotates horizontal WASD movement vector from {@code refYaw} into {@code silentYaw} frame
     * and chooses the optimal 8-direction WASD pair maximizing cosine similarity.
     */
    public static float[] computeFreeMoveFix(float moveX, float moveZ, float refYaw, float silentYaw) {
        double inLen = Math.hypot(moveX, moveZ);
        if (inLen < 1e-3) {
            return new float[]{0.0f, 0.0f};
        }
        double nx = moveX / inLen;
        double nz = moveZ / inLen;
        double deltaRad = Math.toRadians(refYaw - silentYaw);
        double cos = Math.cos(deltaRad);
        double sin = Math.sin(deltaRad);
        double rx = nx * cos - nz * sin;
        double rz = nz * cos + nx * sin;

        float bestX = 0.0f;
        float bestZ = 0.0f;
        double bestDot = Double.NEGATIVE_INFINITY;
        for (int sx = -1; sx <= 1; sx++) {
            for (int sz = -1; sz <= 1; sz++) {
                if (sx == 0 && sz == 0) {
                    continue;
                }
                double invLen = (sx != 0 && sz != 0) ? (1.0 / Math.sqrt(2.0)) : 1.0;
                double dot = (rx * sx + rz * sz) * invLen;
                if (dot > bestDot) {
                    bestDot = dot;
                    bestX = sx;
                    bestZ = sz;
                }
            }
        }
        return new float[]{bestX, bestZ};
    }

    /**
     * Checks whether a ray from {@code eye} along {@code (yaw, pitch)} hits the inflated target bounding box.
     */
    public static boolean rayIntersectsBox(Vec3 eye, float yaw, float pitch, AABB box, double maxDist) {
        if (eye == null || box == null) {
            return false;
        }
        double yawRad = Math.toRadians(yaw);
        double pitchRad = Math.toRadians(pitch);
        double cosP = Math.cos(pitchRad);
        Vec3 look = new Vec3(-Math.sin(yawRad) * cosP, -Math.sin(pitchRad), Math.cos(yawRad) * cosP);
        Vec3 end = eye.add(look.scale(maxDist + 0.15));
        return box.inflate(0.08).clip(eye, end).isPresent();
    }

    /**
     * Pure crit readiness check for Off / Smart / Only Crits modes.
     */
    public static boolean shouldAttackCrit(
            String critMode, boolean onGround, double fallDistance, boolean jumpHeld, boolean cannotCritEnv
    ) {
        if ("Off".equalsIgnoreCase(critMode) || cannotCritEnv) {
            return true;
        }
        boolean critReady = !onGround && fallDistance > 0.05;
        if ("Only Crits".equalsIgnoreCase(critMode)) {
            return critReady;
        }
        // Smart: wait for falling crit when jumping or airborne; swing immediately when grounded without Space
        if (jumpHeld || !onGround) {
            return critReady;
        }
        return true;
    }

    public static boolean isAllowedElytraAttackItem(
            boolean isSword, boolean isSpear, boolean isMaceSmash, boolean isShieldBreakAxe
    ) {
        return isSword || isSpear || isMaceSmash || isShieldBreakAxe;
    }

    public static AABB resolveElytraAttackBox(
            AABB realBox, AABB resolvedBox, double realBoxDist, double effectiveRange
    ) {
        if (realBox == null) {
            return resolvedBox;
        }
        if (realBoxDist <= effectiveRange + 1.0 || resolvedBox == null) {
            return realBox;
        }
        return resolvedBox;
    }

    @Override
    public void onTick(Minecraft mc) {
        if (mc == null || mc.player == null || mc.level == null || mc.gameMode == null || mc.options == null) {
            resetState();
            lastPlayer = null;
            lastLevel = null;
            return;
        }
        LocalPlayer player = mc.player;
        ClientLevel level = mc.level;
        if (player != lastPlayer || level != lastLevel) {
            resetState();
            lastPlayer = player;
            lastLevel = level;
        }
        if (!rotation.get().equals(lastRotation)) {
            resetState();
            lastRotation = rotation.get();
        }
        tickCounter++;
        boolean edited = usesEditorRotation();
        returnPending = false;

        if (neuro.training.teaching()) {
            // Manual demonstration only, even during pauses or when there is no valid opponent.
            if (silentActive || activeTarget!=null) resetState();
            recordDuel(mc,player);
            return;
        }
        if (edited && consuming(player)) {
            if (silentActive || activeTarget != null) {
                silentActive = false;
                activeTarget = null;
                rotationEngine.reset();
            }
            return;
        }
        if (grimFlickHoldTicks > 0) {
            grimFlickHoldTicks--;
        }

        if (!player.isAlive() || player.isSpectator()
                || Module.isScreenBlocking(mc, workInGui.get())
                || AutoSwapModule.isWheelActive()
                || EmotesModule.isWheelActive()) {
            activeTarget = null;
            if (edited) rotationEngine.clearTarget(player);
            relaxSilentRotation(player, mc);
            return;
        }
        FreecamModule freecam = ModuleManager.getInstance().getFreecam();
        if (freecam != null && freecam.isEnabled()) {
            activeTarget = null;
            if (edited) rotationEngine.clearTarget(player);
            relaxSilentRotation(player, mc);
            return;
        }
        if (!edited && options.isSelected("Pause On Eat") && TriggerBotModule.isPlayerUsingOrHoldingUse(mc, player)) {
            activeTarget = null;
            if (edited) rotationEngine.clearTarget(player);
            relaxSilentRotation(player, mc);
            return;
        }
        AutoPotionModule autoPotion = ModuleManager.getInstance().getAutoPotion();
        if (autoPotion != null && autoPotion.isSilentRotationActive()) {
            silentActive = false;
            return;
        }
        AutoMaceModule autoMaceMod = ModuleManager.getInstance().getAutoMace();
        if (autoMaceMod != null && autoMaceMod.isActive()) {
            activeTarget = autoMaceMod.getActiveTarget();
            silentActive = false;
            return;
        }
        ElytraTargetModule etTotem = ModuleManager.getInstance().getElytraTarget();
        if (etTotem != null && etTotem.isEnabled()) {
            LivingEntity etTarget = etTotem.getActiveTarget();
            boolean etInMeleeReach = etTarget != null
                    && TriggerBotModule.distanceToBox(player.getEyePosition(), etTarget.getBoundingBox()) <= getEffectiveAttackRange(player);
            if (etTotem.isTotemPopControlling()
                    || etTotem.isAutoHoldingSpear()
                    || (!etInMeleeReach && etTotem.usedItemThisTick(player))) {
                activeTarget = etTarget;
                silentActive = false;
                return;
            }
        }

        ElytraTargetModule elytraTarget = ModuleManager.getInstance().getElytraTarget();
        boolean elytraControlling = elytraTarget != null && elytraTarget.isEnabled()
                && elytraTarget.isActiveCombat() && elytraTarget.getActiveTarget() != null;

        double effectiveAttackRange = getEffectiveAttackRange(player);
        double searchRange = effectiveAttackRange + preAimRange.get();

        LivingEntity target = null;
        AABB aimBox = null;
        if (elytraControlling) {
            LivingEntity et = elytraTarget.getActiveTarget();
            if (isEntityEligible(player, et, options.isSelected("Through Walls"))) {
                double maxSyncRange = Math.max(searchRange, effectiveAttackRange + 3.0);
                double d;
                if (player.isFallFlying()) {
                    double boxD = TriggerBotModule.distanceToBox(player.getEyePosition(), et.getBoundingBox());
                    AABB resolvedBox = elytraTarget.getResolvedTargetBox(et);
                    double resD = resolvedBox != null
                            ? TriggerBotModule.distanceToBox(player.getEyePosition(), resolvedBox)
                            : boxD;
                    d = Math.min(boxD, resD);
                    maxSyncRange = "Grim".equals(rotation.get())
                            ? effectiveAttackRange + 0.70
                            : effectiveAttackRange + 0.95;
                } else {
                    d = player.distanceTo(et);
                }
                if (d <= maxSyncRange) {
                    target = et;
                    aimBox = resolveElytraAttackBox(
                            et.getBoundingBox(), elytraTarget.getResolvedTargetBox(et),
                            TriggerBotModule.distanceToBox(player.getEyePosition(), et.getBoundingBox()),
                            effectiveAttackRange
                    );
                } else {
                    // Let ElytraTarget steer silent flight unobstructed while far away
                    activeTarget = et;
                    silentActive = false;
                    return;
                }
            }
        }

        if (target == null) {
            target = findBestTarget(player, level, searchRange);
        }
        activeTarget = target;
        if (target == null) {
            if (edited) rotationEngine.clearTarget(player);
            relaxSilentRotation(player, mc);
            return;
        }

        if (aimBox == null) {
            aimBox = target.getBoundingBox();
        }

        Vec3 eye = player.getEyePosition();
        String rotMode = rotation.get();

        AABB reachBox = target.getBoundingBox();
        double boxDist = TriggerBotModule.distanceToBox(eye, reachBox);
        double resolvedDist = aimBox != reachBox ? TriggerBotModule.distanceToBox(eye, aimBox) : boxDist;
        double checkDist = Math.min(boxDist, resolvedDist);
        float strength = player.getAttackStrengthScale(0.5f);
        ItemStack held = player.getItemInHand(InteractionHand.MAIN_HAND);
        boolean holdingMace = held.is(Items.MACE) && player.fallDistance > 1.5;
        MaceHelperModule maceHelper = ModuleManager.getInstance().getMaceHelper();
        boolean maceHelperReady = maceHelper != null && maceHelper.isEnabled()
                && maceHelper.isReadyForKillAuraSmash(player, target);
        boolean maceSmash = holdingMace || maceHelperReady;

        boolean tracking = "Neuro".equals(rotMode);
        if (edited) {
            // The camera can move freely between acquisitions. Keep an ongoing return continuous.
            if (!silentActive) AimRotation.resetForPlayer(player);
            Rotation next = rotationEngine.update(rotMode, mc, player, target);
            if (next == null) {
                relaxSilentRotation(player, mc);
                return;
            }
            // Choose exposed points in the strategy, never replace a bounded turn with an instant snap.
            silentActive = true;
            silentYaw = next.yaw();
            silentPitch = next.pitch();
            if (tracking && !rotationEngine.neuroReadyForSwing()) return;
            Vec3 hitPoint = contact(eye, next, reachBox, effectiveAttackRange + (tracking ? 0 : .05));
            if (hitPoint == null) {
                if (tracking || (options.isSelected("Raytrace Check") && !elytraControlling)) return;
                hitPoint = reachBox.getCenter();
            }
            if (!options.isSelected("Through Walls") && !openRay(player,eye,hitPoint)) return;

            // Keep tracking while blocking, without interrupting the raised shield.
            if (player.isUsingItem() && player.getUseItem().getUseAnimation() == ItemUseAnimation.BLOCK) return;
            if (boxDist > effectiveAttackRange + 0.05) {
                return;
            }
            if (!options.isSelected("Through Walls") && eye.distanceTo(hitPoint) > effectiveAttackRange + .05) return;

        } else {
            Vec3 aimPt = computeAimPoint(eye, aimBox, target, rotMode, tickCounter);
            float[] desired = CrystalAuraModule.computeLookAngles(eye, aimPt);
            if ("Grim".equals(rotMode) && grimFlickHoldTicks == 0
                    && ((strength < 0.85f && !maceSmash) || checkDist > effectiveAttackRange + 0.25)) {
                if (elytraControlling && player.isFallFlying()) {
                    silentActive = false;
                } else {
                    relaxSilentRotation(player, mc);
                }
                return;
            }

            double sens = mc.options.sensitivity().get();
            float curY = silentActive
                    ? silentYaw
                    : (elytraControlling && elytraTarget.isSilentRotationActive() ? elytraTarget.getSilentYaw() : player.getYRot());
            float curP = silentActive
                    ? silentPitch
                    : (elytraControlling && elytraTarget.isSilentRotationActive() ? elytraTarget.getSilentPitch() : player.getXRot());
            float[] next = (elytraControlling && player.isFallFlying()
                    && !"Grim".equals(rotMode) && !"Matrix".equals(rotMode))
                    ? CrystalAuraModule.stepSmoothRotation(
                            curY, curP, desired[0], desired[1],
                            Math.max(105.0f, elytraTarget.getRotationSpeed()),
                            Math.min(0.15f, elytraTarget.getSmoothness()),
                            sens)
                    : computeRotationStep(
                            rotMode, curY, curP, desired[0], desired[1], maceSmash ? 1.0f : strength, sens, tickCounter
                    );
            silentActive = true;
            silentYaw = next[0];
            silentPitch = next[1];

            if (boxDist > effectiveAttackRange + 0.05) {
                return;
            }
            if (!options.isSelected("Through Walls") && !player.hasLineOfSight(target)) {
                return;
            }

            if (options.isSelected("Raytrace Check")
                    && !rayIntersectsBox(eye, silentYaw, silentPitch, aimBox, effectiveAttackRange + 0.5)
                    && !rayIntersectsBox(eye, silentYaw, silentPitch, reachBox, effectiveAttackRange + 0.5)
                    && SilentRotationManager.computeAngle3D(silentYaw, silentPitch, desired[0], desired[1]) > 24.0f) {
                return;
            }

        }

        float requiredStrength = switch (rotMode) {
            case "Funtime" -> 0.90f;
            case "Shard" -> 0.91f + 0.05f * (float) Math.abs(Math.sin(tickCounter * 1.73));
            case "Smooth" -> 0.94f;
            default -> 0.93f;
        };
        if (elytraControlling && player.isFallFlying()) {
            requiredStrength = Math.min(requiredStrength, 0.85f);
        }
        if (!maceSmash && strength < requiredStrength) {
            return;
        }

        AirStuckModule airStuck = ModuleManager.getInstance().getAirStuck();
        boolean frozenInAirStuck = airStuck != null && airStuck.isActivelyFrozen() && player.fallDistance <= 0.05;
        boolean cannotCritEnv = player.isInWater() || player.isInLava() || player.onClimbable()
                || player.isPassenger() || player.getAbilities().flying || player.isFallFlying()
                || player.hasEffect(MobEffects.BLINDNESS) || player.hasEffect(MobEffects.SLOW_FALLING)
                || frozenInAirStuck;
        boolean jumpHeld = mc.options.keyJump.isDown();
        if (!shouldAttackCrit(crits.get(), player.onGround(), player.fallDistance, jumpHeld, cannotCritEnv)) {
            return;
        }

        if ("Grim".equals(rotMode)) {
            grimFlickHoldTicks = 1;
        }
        if (elytraControlling) {
            boolean isSword = held.is(ItemTags.SWORDS);
            boolean isSpear = ElytraTargetModule.isSpearStack(held);
            boolean shieldBreak = options.isSelected("Shield Break") && ElytraArmorUtil.isBlockingWithShield(target);
            if (!isAllowedElytraAttackItem(isSword, isSpear, maceSmash, shieldBreak)) {
                int swordSlot = ElytraArmorUtil.findBestHotbarSword(player.getInventory());
                if (swordSlot >= 0 && !player.isUsingItem()) {
                    player.getInventory().setSelectedSlot(swordSlot);
                    held = player.getItemInHand(InteractionHand.MAIN_HAND);
                } else if (!(held.is(ItemTags.AXES) || held.is(Items.TRIDENT) || held.is(Items.MACE))) {
                    return;
                }
            }
        }
        // Roll once per eligible swing, after reach, cooldown and visibility checks.
        if (tracking && neuro.training.track(held.is(Items.MACE)).active()==null && !maceSmash && !elytraControlling
                && !rotationEngine.inCombo() && missSwing(neuro.missChance.getInt(), missedLastSwing, ThreadLocalRandom.current().nextInt(100))) {
            missedLastSwing = true;
            lastAttackTick = tickCounter;
            lastAttackMs = System.currentTimeMillis();
            player.swing(InteractionHand.MAIN_HAND, held.getAttackAnimation(), false);
            player.resetAttackStrengthTicker();
            return;
        }
        missedLastSwing = false;
        if (airStuck != null && airStuck.isManagedByRecast()) {
            airStuck.pulseRecastAttack(player);
        }
        lastAttackTick = tickCounter;
        lastAttackMs = System.currentTimeMillis();
        executeAttack(mc, player, target, held, maceHelper);
        if (tracking) rotationEngine.onSwing();
    }

    private float resolveRequiredAttackStrength(String rotMode) {
        return switch (rotMode) {
            case "Matrix" -> 0.90f;
            case "Custom" -> 0.93f;
            default -> 0.93f;
        };
    }

    private boolean isCritReady(Minecraft mc, LocalPlayer player, AirStuckModule airStuck) {
        boolean frozenInAirStuck = airStuck != null && airStuck.isActivelyFrozen() && player.fallDistance <= 0.05;
        boolean cannotCritEnv = player.isInWater() || player.isInLava() || player.onClimbable()
                || player.isPassenger() || player.getAbilities().flying || player.isFallFlying()
                || player.hasEffect(MobEffects.BLINDNESS) || player.hasEffect(MobEffects.SLOW_FALLING)
                || frozenInAirStuck;
        boolean jumpHeld = mc.options.keyJump.isDown();
        return shouldAttackCrit(crits.get(), player.onGround(), player.fallDistance, jumpHeld, cannotCritEnv);
    }

    private boolean isAimAttackReady(Minecraft mc, LocalPlayer player, LivingEntity target) {
        if (mc == null || player == null || target == null || !target.isAlive()) {
            return false;
        }
        double effectiveRange = getEffectiveAttackRange(player);
        double dist = TriggerBotModule.distanceToBox(player.getEyePosition(), target.getBoundingBox());
        if (dist > effectiveRange + 0.05) {
            return false;
        }
        if (!options.isSelected("Through Walls") && exposedPoint(player,target) == null) {
            return false;
        }
        float strength = player.getAttackStrengthScale(0.5f);
        ItemStack held = player.getItemInHand(InteractionHand.MAIN_HAND);
        boolean holdingMace = held.is(Items.MACE) && player.fallDistance > 1.5;
        MaceHelperModule maceHelper = ModuleManager.getInstance().getMaceHelper();
        boolean maceSmash = holdingMace || (maceHelper != null && maceHelper.isEnabled()
                && maceHelper.isReadyForKillAuraSmash(player, target));
        if (!maceSmash && strength < resolveRequiredAttackStrength(rotation.get())) {
            return false;
        }
        AirStuckModule airStuck = ModuleManager.getInstance().getAirStuck();
        return isCritReady(mc, player, airStuck);
    }

    private final class KillAuraAimEnvironment implements AimEnvironment {
        @Override
        public double attackRange() {
            return getEffectiveAttackRange(Minecraft.getInstance().player);
        }

        @Override
        public double searchRange() {
            return attackRange() + preAimRange.get();
        }

        @Override
        public NeuroSettings neuroSettings() { return neuro; }

        @Override
        public MatrixSettings matrixSettings() { return matrix; }

        @Override
        public int reactionTicks() {
            return neuro.reactionTicks();
        }

        @Override
        public Rotation visibleRotation(LocalPlayer player, LivingEntity target, Rotation desired) {
            if (attackThroughWalls()) return desired;
            Vec3 eye = player.getEyePosition();
            AABB box = target.getBoundingBox();
            Vec3 hit = contact(eye, desired, box, eye.distanceTo(box.getCenter()) + 2);
            if (hit != null && openRay(player,eye,hit)) return desired;
            Vec3 exposed = exposedPoint(player,target);
            return exposed == null ? null : Rotation.between(eye,exposed);
        }

        @Override
        public boolean attackThroughWalls() {
            return options.isSelected("Through Walls");
        }

        @Override
        public boolean canRun() {
            return true;
        }

        @Override
        public boolean isAvailable() {
            return true;
        }

        @Override
        public boolean usesRaycast() {
            return options.isSelected("Raytrace Check");
        }

        @Override
        public boolean requiresLineOfSight() {
            return !options.isSelected("Through Walls");
        }

        @Override
        public boolean onlyCriticalHits() {
            return !"Off".equalsIgnoreCase(crits.get());
        }

        @Override
        public boolean criticalJumpOnly() {
            return false;
        }

        @Override
        public boolean shouldAttack() {
            return options.isSelected("Pause On Eat");
        }

        @Override
        public boolean attackThroughShield() {
            return false;
        }

        @Override
        public boolean breakShields() {
            return options.isSelected("Shield Break");
        }

        @Override
        public boolean pauseInContainers() {
            return false;
        }

        @Override
        public boolean usesCustomAim() {
            return true;
        }

        @Override
        public boolean smoothRotation() {
            return false;
        }

        @Override
        public float speedFactor() {
            return 1.0f;
        }

        @Override
        public RotationMode rotationMode() {
            return RotationMode.SILENT;
        }

        @Override
        public LivingEntity target() {
            return activeTarget;
        }

        @Override
        public boolean hasSword(LocalPlayer player) {
            if (player == null || !player.getMainHandItem().is(Items.MACE)
                    || player.onGround() || player.isFallFlying()) {
                return false;
            }
            AirStuckModule airStuck = ModuleManager.getInstance().getAirStuck();
            if (airStuck != null && airStuck.isEnabled()) {
                return false;
            }
            return player.getDeltaMovement().y < 0.0
                    && player.fallDistance - player.getDeltaMovement().y > 1.5;
        }

        @Override
        public CustomRotationProfile customProfile() {
            return CustomRotationProfile.get();
        }

        @Override
        public boolean canStartAttack(Minecraft client, LocalPlayer player, LivingEntity target) {
            return isAimAttackReady(client, player, target);
        }

        @Override
        public boolean canAttack(
                Minecraft client,
                LocalPlayer player,
                LivingEntity target,
                float amount,
                int index,
                boolean allowNormalHit,
                boolean trackJump,
                int predictionTicks
        ) {
            if (client == null || player == null || target == null) {
                return false;
            }
            double dist = TriggerBotModule.distanceToBox(player.getEyePosition(), target.getBoundingBox());
            if (dist > getEffectiveAttackRange(player) + 0.05) {
                return false;
            }
            if (System.currentTimeMillis() - lastAttackMs < Math.max(0L, 500L - index)) {
                return false;
            }
            return player.getAttackStrengthScale(0.5f) >= 0.9f || isAimAttackReady(client, player, target);
        }

        @Override
        public boolean canPerformAttack(
                Minecraft client,
                LocalPlayer player,
                LivingEntity target,
                RotationController controller,
                AuraAimStrategy strategy
        ) {
            return isAimAttackReady(client, player, target);
        }

        @Override
        public void tryAttack(Minecraft client, LocalPlayer player, LivingEntity target) {
        }
    }

    private void executeAttack(
            Minecraft mc, LocalPlayer player, LivingEntity target, ItemStack held, MaceHelperModule maceHelper
    ) {
        ElytraArmorUtil.AxeSwapState axeSwap = null;
        if (options.isSelected("Shield Break") && ElytraArmorUtil.isBlockingWithShield(target)) {
            axeSwap = ElytraArmorUtil.swapToAxe(mc, player);
            if (axeSwap != null) {
                held = player.getInventory().getSelectedItem();
            }
        }

        boolean resetSprint = options.isSelected("Sprint Reset") && player.isSprinting();
        if (resetSprint) {
            if (player.connection != null) {
                player.connection.send(new ServerboundPlayerCommandPacket(
                        player, ServerboundPlayerCommandPacket.Action.STOP_SPRINTING
                ));
            }
            player.setSprinting(false);
        }

        try {
            final ItemStack weapon = held;
            withSilentPacketRotation(player, () -> {
                PiercingWeapon pw = weapon.get(DataComponents.PIERCING_WEAPON);
                if (pw != null && !player.getCooldowns().isOnCooldown(weapon)) {
                    mc.gameMode.piercingAttack(weapon.getAttackAnimation(), pw);
                } else {
                    mc.gameMode.attack(player, target);
                    ItemStack activeWeapon = player.getInventory().getSelectedItem();
                    player.swing(InteractionHand.MAIN_HAND, activeWeapon.getAttackAnimation(), false);
                }
            });
        } finally {
            if (maceHelper == null || !maceHelper.isOtherRestorePending()) {
                ElytraArmorUtil.restoreAfterAxeSwap(mc, player, axeSwap);
            }
        }
    }

    private static Vec3 computeAimPoint(Vec3 eye, AABB box, LivingEntity target, String rotMode, long tick) {
        if ("Shard".equals(rotMode)) {
            AABB tightened = box.deflate(0.08);
            double w = Math.max(0.2, tightened.getXsize());
            double d = Math.max(0.2, tightened.getZsize());
            double h = Math.max(0.4, target.getBbHeight());
            double aimX = Mth.clamp(box.getCenter().x + 0.18 * w * Math.sin(tick * 0.41), tightened.minX, tightened.maxX);
            double aimZ = Mth.clamp(box.getCenter().z + 0.18 * d * Math.cos(tick * 0.47), tightened.minZ, tightened.maxZ);
            double yFrac = 0.58 + 0.18 * Math.cos(tick * 0.53);
            double aimY = Mth.clamp(box.minY + h * yFrac, tightened.minY, tightened.maxY);
            return new Vec3(aimX, aimY, aimZ);
        }
        if ("Funtime".equals(rotMode) || "Spooky".equals(rotMode) || "Spookytime".equals(rotMode)) {
            AABB tightened = box.deflate(0.04);
            Vec3 base = SilentRotationManager.closestPointOnBox(eye, tightened);
            double h = Math.max(0.4, target.getBbHeight());
            double yFrac = 0.62 + 0.14 * Math.sin(tick * 0.37);
            double aimY = Mth.clamp(box.minY + h * yFrac, tightened.minY, tightened.maxY);
            return new Vec3(base.x, aimY, base.z);
        }
        if ("Smooth".equals(rotMode)) {
            return box.deflate(0.10).getCenter();
        }
        AABB tightened = box.deflate(0.04);
        return SilentRotationManager.closestPointOnBox(eye, tightened);
    }

    static Vec3 contact(Vec3 eye, Rotation rotation, AABB box, double range) {
        if (box.contains(eye)) return eye;
        return box.clip(eye,eye.add(rotation.directionVector().scale(range))).orElse(null);
    }

    private static boolean openRay(LocalPlayer player, Vec3 eye, Vec3 point) {
        return player.level().clip(new ClipContext(eye, point, ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, player)).getType() == HitResult.Type.MISS;
    }

    private static Vec3 exposedPoint(LocalPlayer player, LivingEntity target) {
        Vec3 eye = player.getEyePosition();
        return exposedPoint(eye, target.getBoundingBox(), point -> openRay(player,eye,point));
    }

    // Test the near face of the hitbox, so cover behind the target cannot block a hit.
    private static final double[] HEIGHTS = {.55,.25,.08,.85,.4,.7,.96,.16};
    static Vec3 exposedPoint(Vec3 eye, AABB box, java.util.function.Predicate<Vec3> visible) {
        if (box.contains(eye)) return eye;
        Vec3 center = box.getCenter();
        boolean alongZ = Math.abs(eye.z-center.z) >= Math.abs(eye.x-center.x);
        for (int side=0;side<3;side++) {
            double lateral = side==0 ? 0 : side==1 ? -.43 : .43;
            for (double h : HEIGHTS) {
                Vec3 end = new Vec3(center.x + (alongZ ? lateral*box.getXsize() : 0),
                        box.minY+h*box.getYsize(),center.z + (alongZ ? 0 : lateral*box.getZsize()));
                Vec3 hit = box.clip(eye,end).orElse(end);
                if (visible.test(hit)) return hit;
            }
        }
        return null;
    }

    // Prevent tiny differences in distance restarting acquisition every tick.
    static double focusScore(double score, boolean current, double reach) {
        return current && score <= reach ? score - .22 : score;
    }

    private LivingEntity findBestTarget(LocalPlayer self, ClientLevel level, double maxRange) {
        Vec3 eye = self.getEyePosition();
        double halfFov = fov.get() * 0.5;
        String sortMode = sort.get();
        boolean allowWalls = options.isSelected("Through Walls");
        boolean focus = "Neuro".equals(rotation.get()) && "Distance".equals(sortMode);
        double reach = getEffectiveAttackRange(self);

        LivingEntity best = null;
        double bestScore = Double.POSITIVE_INFINITY;

        EntityCache cache = EntityCache.getInstance();
        Iterable<? extends Entity> entities = cache.isValidFor(level)
                ? cache.getLiving()
                : level.entitiesForRendering();
        for (Entity e : entities) {
            if (!(e instanceof LivingEntity living) || !isEntityBasicEligible(self, living)) {
                continue;
            }
            double dist = TriggerBotModule.distanceToBox(eye, living.getBoundingBox());
            if (dist > maxRange) {
                continue;
            }
            float[] ang = CrystalAuraModule.computeLookAngles(eye, living.getBoundingBox().getCenter());
            float angDist = (float) Math.hypot(Mth.wrapDegrees(ang[0] - self.getYRot()), ang[1] - self.getXRot());
            if (halfFov < 179.9 && angDist > halfFov) {
                continue;
            }
            if (!allowWalls && !canSeeTarget(self, living)) {
                continue;
            }

            double score = switch (sortMode) {
                case "Health" -> living.getHealth() + living.getAbsorptionAmount();
                case "FOV" -> angDist;
                case "Armor" -> living.getArmorValue() * 100.0 + dist;
                default -> dist;
            };
            if (focus) score = focusScore(score, living == activeTarget, reach);
            if (score < bestScore) {
                bestScore = score;
                best = living;
            }
        }
        return best;
    }

    private boolean isEntityEligible(LocalPlayer self, LivingEntity living, boolean allowWalls) {
        if (!isEntityBasicEligible(self, living)) {
            return false;
        }
        return allowWalls || canSeeTarget(self, living);
    }

    private boolean canSeeTarget(LocalPlayer self, LivingEntity target) {
        return usesEditorRotation() ? exposedPoint(self, target) != null : self.hasLineOfSight(target);
    }

    private boolean isEntityBasicEligible(LocalPlayer self, LivingEntity living) {
        if (living == null || living == self || living instanceof ArmorStand
                || !living.isAlive() || living.isRemoved() || living.isSpectator() || !living.isAttackable()) {
            return false;
        }
        if (!targets.isSelected("Invisibles") && living.isInvisible()) {
            return false;
        }
        if (targets.isSelected("Ignore Friends") && FriendManager.getInstance().isFriend(living)) {
            return false;
        }
        if (living instanceof Avatar) {
            return targets.isSelected("Players");
        }
        if (living instanceof Enemy) {
            return targets.isSelected("Mobs");
        }
        if (living instanceof Animal) {
            return targets.isSelected("Animals");
        }
        return targets.isSelected("Mobs");
    }

    private void relaxClassicRotation(LocalPlayer player, Minecraft mc) {
        if (!silentActive || player == null || mc == null) {
            silentActive = false;
            return;
        }
        double sens = mc.options != null ? mc.options.sensitivity().get() : 0.5;
        float[] next = CrystalAuraModule.stepSmoothRotation(
                silentYaw, silentPitch, player.getYRot(), player.getXRot(),
                85.0f, 0.25f, sens
        );
        silentYaw = next[0];
        silentPitch = next[1];
        if (Math.abs(Mth.wrapDegrees(player.getYRot() - silentYaw)) < 1.5f
                && Math.abs(player.getXRot() - silentPitch) < 1.5f) {
            silentActive = false;
        }
    }

    private void relaxSilentRotation(LocalPlayer player, Minecraft mc) {
        if (!usesEditorRotation()) {
            relaxClassicRotation(player, mc);
            return;
        }
        if (!silentActive || player == null || mc == null) {
            silentActive = false;
            return;
        }
        if ("Instant".equals(returnMode.get())) {
            silentActive = false;
            returnPending = false;
            AimRotation.resetForPlayer(player);
            return;
        }
        if ("Camera".equals(returnMode.get())) {
            applyCameraReturn(player);
            return;
        }
        double sens = mc.options != null ? mc.options.sensitivity().get() : 0.5;
        float[] params = resolveReturnSmoothParams(rotation.get());
        float[] next = CrystalAuraModule.stepSmoothRotation(
                silentYaw, silentPitch, player.getYRot(), player.getXRot(),
                params[0], params[1], sens
        );
        silentYaw = next[0];
        silentPitch = next[1];
        AimRotation.recordApplied(player, silentYaw, silentPitch);
        if (Math.abs(Mth.wrapDegrees(player.getYRot() - silentYaw)) < 1.5f
                && Math.abs(player.getXRot() - silentPitch) < 1.5f) {
            silentActive = false;
            returnPending = false;
            AimRotation.resetForPlayer(player);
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
}
