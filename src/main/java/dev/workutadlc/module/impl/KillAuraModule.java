package dev.workutadlc.module.impl;

import dev.workutadlc.neuro.Neuro;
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
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.PiercingWeapon;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.Set;

/**
 * Combat module: KillAura with server/anticheat-specific silent rotations for Spookytime (MX+Grim),
 * Funtime (FunAC+Polar), Holyworld (NetVision), Reallyworld (Grim+Matrix) and Shard (ShardAC/Spacetimes),
 * Free (auto with Reallyworld snap) / Target / Focused MoveFix, sprint reset, smart/only crits,
 * shield break, MaceHelper smash integration & ElytraPvP sync.
 */
public final class KillAuraModule extends Module {
    private final ModeSetting rotation = addSetting(new ModeSetting(
            "Rotation",
            "Spookytime (MX+Grim humanized OU), Funtime (FunAC+Polar Fitts/pink noise), Holyworld (NetVision 360 smooth), Reallyworld (Grim+Matrix snaps), Shard (ShardAC/Spacetimes multi-point continuous)",
            List.of("Spookytime", "Funtime", "Holyworld", "Reallyworld", "Shard"), "Spookytime"
    ));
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
            "Move Fix", "Free (auto with Reallyworld), Target (move relative to target), Focused (move along silent rotation), Off",
            List.of("Free", "Target", "Focused", "Off"), "Free"
    ));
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

    private boolean silentActive;
    private float silentYaw;
    private float silentPitch;
    private LivingEntity activeTarget;
    private LocalPlayer lastPlayer;
    private ClientLevel lastLevel;
    private long tickCounter;
    private long lastAttackTick = -1000L;

    public KillAuraModule() {
        super("kill_aura", "KillAura",
                "Silent combat aura with server rotations for Spookytime, Funtime, Holyworld, Reallyworld & Shard",
                Category.COMBAT, Bind.NONE, false, ModuleTier.RAGE);
    }

    public ModeSetting getRotationSetting() {
        return rotation;
    }

    public NumberSetting getRangeSetting() {
        return range;
    }

    public ModeSetting getMoveFixSetting() {
        return moveFix;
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

    public boolean isSilentRotationActive() {
        return isEnabled() && silentActive;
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
        if ("Reallyworld".equalsIgnoreCase(rotationMode) && "Off".equalsIgnoreCase(configuredMoveFix)) {
            return "Free";
        }
        return configuredMoveFix == null ? "Free" : configuredMoveFix;
    }

    public String getEffectiveMoveFixMode() {
        return resolveEffectiveMoveFixMode(rotation.get(), moveFix.get());
    }

    public boolean isMoveFixActive() {
        return isSilentRotationActive() && !"Off".equals(getEffectiveMoveFixMode());
    }

    public boolean isMoveFixFree() {
        return isSilentRotationActive() && "Free".equals(getEffectiveMoveFixMode());
    }

    public boolean isMoveFixTarget() {
        return isSilentRotationActive() && "Target".equals(getEffectiveMoveFixMode());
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
        resetState();
        lastPlayer = null;
        lastLevel = null;
    }

    private void resetState() {
        silentActive = false;
        activeTarget = null;
        tickCounter = 0L;
        lastAttackTick = -1000L;
    }

    // ---- Pure testable rotation, MoveFix, raytrace & crit math ----

    private static double hash01(long seed) {
        long z = seed + 0x9E3779B97F4A7C15L;
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        z ^= z >>> 31;
        return (z >>> 11) * (1.0 / (1L << 53));
    }

    private static double hashSigned(long seed) {
        return hash01(seed) * 2.0 - 1.0;
    }

    /** Deterministic Gaussian sample for organic tremor/noise. */
    private static double gaussian(long seed) {
        double u1 = Math.max(1e-9, hash01(seed * 2L + 1L));
        double u2 = hash01(seed * 2L + 2L);
        return Math.sqrt(-2.0 * Math.log(u1)) * Math.cos(2.0 * Math.PI * u2);
    }

    /** Smooth value-noise in [-1, 1] used for OU-like drift and pink noise. */
    private static double valueNoise(double t, long channel) {
        long i = (long) Math.floor(t);
        double f = t - i;
        double u = f * f * (3.0 - 2.0 * f);
        double a = hash01((i * 7349L) ^ (channel * 9151L));
        double b = hash01(((i + 1L) * 7349L) ^ (channel * 9151L));
        return (a + (b - a) * u) * 2.0 - 1.0;
    }

    private static double noiseSigned(double t, long channel) {
        return valueNoise(t, channel);
    }

    /**
     * Computes one GCD-quantized silent rotation step with the default distance and no recent hit.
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
        return computeRotationStep(mode, curYaw, curPitch, tgtYaw, tgtPitch,
                attackStrength, mouseSens, tickSeed, 1.8f, 99, false);
    }

    /**
     * Computes one GCD-quantized silent rotation step tailored to the target server/anticheat:
     * Spookytime (MX + Grim), Funtime (FunAC + Polar), Holyworld (NetVision), Reallyworld (Grim + Matrix)
     * and Shard (ShardAC/Spacetimes).
     */
    public static float[] computeRotationStep(
            String mode,
            float curYaw,
            float curPitch,
            float tgtYaw,
            float tgtPitch,
            float attackStrength,
            double mouseSens,
            long tickSeed,
            float targetDistance,
            int ticksSinceAttack,
            boolean airborne
    ) {
        String m = mode == null ? "" : mode;
        double dYawRaw = Mth.wrapDegrees(tgtYaw - curYaw);
        double clampedTgtPitch = Mth.clamp(tgtPitch, -89.0f, 89.0f);
        double dPitchRaw = clampedTgtPitch - curPitch;
        double hDist = Math.hypot(dYawRaw, dPitchRaw);

        double s = Mth.clamp(mouseSens, 0.05, 2.0) * 0.6 + 0.2;
        double gcd = s * s * s * 1.2;

        float maxYaw;
        float maxPitch;
        double stepYaw;
        double stepPitch;

        switch (m) {
            case "Spookytime" -> {
                // MX heuristic + ML: humanized head tracking, OU-like drift, post-hit 180 ms micro-shake,
                // organic 1-14 deg jolts every ~45 ticks (30-80 range) while acquiring.
                maxYaw = 64.0f;
                maxPitch = 36.0f;
                double gainYaw = Mth.clamp(0.36 + 0.14 * (1.0 - Math.exp(-hDist / 38.0))
                        + 0.06 * Math.sin(tickSeed * 0.23) + 0.05 * noiseSigned(tickSeed * 0.11, 1), 0.26, 0.66);
                double gainPitch = Mth.clamp(0.27 + 0.11 * (1.0 - Math.exp(-hDist / 42.0))
                        + 0.05 * Math.cos(tickSeed * 0.19 + 0.8) + 0.04 * noiseSigned(tickSeed * 0.13, 2), 0.20, 0.52);
                double driftYaw = valueNoise(tickSeed * 0.17, 11) * 0.55 + valueNoise(tickSeed * 0.43, 13) * 0.25;
                double driftPitch = valueNoise(tickSeed * 0.19, 17) * 0.40 + valueNoise(tickSeed * 0.51, 19) * 0.22;
                double tremorYaw = gaussian(tickSeed * 31 + 7) * 0.16;
                double tremorPitch = gaussian(tickSeed * 37 + 9) * 0.12;
                if (ticksSinceAttack >= 0 && ticksSinceAttack <= 4) {
                    // ~180 ms post-hit: tiny organic shake, never a snap.
                    tremorYaw += Math.sin(tickSeed * 3.1) * 0.55 + gaussian(tickSeed * 53 + 3) * 0.25;
                    tremorPitch += Math.cos(tickSeed * 2.7) * 0.40 + gaussian(tickSeed * 59 + 5) * 0.20;
                }
                double joltYaw = 0.0;
                double joltPitch = 0.0;
                long window = Math.floorDiv(tickSeed, 45L);
                for (long w = window - 1; w <= window; w++) {
                    long event = w * 45L + (long) (hash01(w * 131L + 3L) * 45.0);
                    if (event == tickSeed && hDist > 10.0
                            && (ticksSinceAttack < 0 || ticksSinceAttack > 4)) {
                        double sign = hash01(w * 17L + 1L) < 0.5 ? -1.0 : 1.0;
                        double mag = 1.2 + hash01(w * 29L + 5L) * 2.8;
                        if (hDist > 35.0) {
                            mag += 4.0 + hash01(w * 31L + 7L) * 10.0;
                        }
                        joltYaw = sign * mag * 0.8;
                        joltPitch = (hash01(w * 37L + 9L) * 2.0 - 1.0) * mag * 0.45;
                    }
                }
                double onTarget = Math.min(1.0, hDist / 2.0);
                stepYaw = dYawRaw * gainYaw + (driftYaw + tremorYaw + joltYaw) * onTarget;
                stepPitch = dPitchRaw * gainPitch + (driftPitch + tremorPitch + joltPitch) * onTarget;
                stepYaw += Math.sin(tickSeed * 0.61 + 0.3) * 0.06;
                stepPitch += Math.cos(tickSeed * 0.47 + 1.1) * 0.05;
            }
            case "Funtime" -> {
                // FunAC behavioral model + Polar: Fitts-law acceleration, pink noise + breathing + tremor,
                // distinct yaw/pitch speeds (snap yaw ~113, pitch speed ~9), random speed kicks,
                // breaks every ~15-40 ticks, airborne noise, pitch "Heisenberg" uncertainty.
                maxYaw = 113.0f;
                maxPitch = 9.5f;
                double fitts = 1.0 - Math.exp(-Math.max(0.5, targetDistance) / 4.5);
                double angularUrgency = 1.0 - Math.exp(-hDist / 45.0);
                double phase = 0.5 + 0.5 * Math.sin(tickSeed * 0.21 + 0.9);
                double gainYaw = Mth.clamp(0.14 + 0.22 * fitts + 0.10 * angularUrgency + 0.06 * phase
                        + 0.05 * hashSigned(tickSeed * 71 + 3), 0.13, 0.70);
                double gainPitch = Mth.clamp(0.09 + 0.16 * fitts + 0.07 * angularUrgency + 0.04 * Math.cos(tickSeed * 0.17)
                        + 0.04 * hashSigned(tickSeed * 73 + 5), 0.09, 0.56);
                double kick = hash01(tickSeed * 79 + 11) < 0.04 ? 1.6 : 1.0;
                gainYaw = Math.min(0.74, gainYaw * kick);
                gainPitch = Math.min(0.60, gainPitch * kick);
                double breathYaw = Math.sin(tickSeed * 0.13 + 0.4) * 0.34;
                double breathPitch = Math.sin(tickSeed * 0.15 + 1.7) * 0.25;
                double pinkYaw = (valueNoise(tickSeed * 0.09, 21) * 0.6
                        + valueNoise(tickSeed * 0.23, 22) * 0.3
                        + valueNoise(tickSeed * 0.50, 23) * 0.1) * 0.52;
                double pinkPitch = (valueNoise(tickSeed * 0.10, 24) * 0.6
                        + valueNoise(tickSeed * 0.27, 25) * 0.3
                        + valueNoise(tickSeed * 0.55, 26) * 0.1) * 0.38;
                double tremorYaw = gaussian(tickSeed * 101 + 1) * 0.22;
                double tremorPitch = gaussian(tickSeed * 103 + 3) * 0.16;
                double pitchUncertainty = gaussian(tickSeed * 131 + 7) * 0.12;
                if (airborne) {
                    tremorYaw += hashSigned(tickSeed * 107 + 5) * 0.75;
                    tremorPitch += hashSigned(tickSeed * 109 + 7) * 0.50;
                }
                long epoch = Math.floorDiv(tickSeed, 28L);
                long event = epoch * 28L + (long) (hash01(epoch * 151L + 13L) * 28.0);
                double breakYaw = 0.0;
                double breakPitch = 0.0;
                if (event == tickSeed && hDist < 14.0) {
                    breakYaw = hashSigned(epoch * 19L + 3) * 1.6;
                    breakPitch = hashSigned(epoch * 23L + 7) * 0.8;
                }
                double onTarget = Math.min(1.0, hDist / 1.5);
                stepYaw = dYawRaw * gainYaw + (breathYaw + pinkYaw + tremorYaw + breakYaw) * onTarget;
                stepPitch = dPitchRaw * gainPitch
                        + (breathPitch + pinkPitch + tremorPitch + pitchUncertainty + breakPitch) * onTarget;
            }
            case "Holyworld" -> {
                // NetVision AI: 360 smooth GCD-quantized tracking with light continuous head shake,
                // breathing drift, clamped yaw/pitch (min 1.0, max speed * 1.5) so aim never freezes.
                maxYaw = 86.0f;
                maxPitch = 50.0f;
                double gainYaw = Mth.clamp(0.30 + 0.20 * (1.0 - Math.exp(-hDist / 34.0))
                        + 0.05 * Math.sin(tickSeed * 0.16), 0.24, 0.60);
                double gainPitch = Mth.clamp(0.24 + 0.14 * (1.0 - Math.exp(-hDist / 38.0))
                        + 0.04 * Math.cos(tickSeed * 0.19 + 0.5), 0.19, 0.48);
                double shakeYaw = Math.sin(tickSeed * 0.90) * 0.52 + Math.sin(tickSeed * 2.30 + 0.7) * 0.17
                        + gaussian(tickSeed * 43 + 3) * 0.13;
                double shakePitch = Math.cos(tickSeed * 0.82 + 0.4) * 0.40 + Math.sin(tickSeed * 2.10 + 1.3) * 0.13
                        + gaussian(tickSeed * 47 + 5) * 0.10;
                double breathYaw = Math.sin(tickSeed * 0.11 + 1.2) * 0.28;
                double breathPitch = Math.cos(tickSeed * 0.09 + 0.6) * 0.20;
                double onTarget = Math.min(1.0, hDist / 1.6);
                stepYaw = dYawRaw * gainYaw + (shakeYaw + breathYaw) * onTarget;
                stepPitch = dPitchRaw * gainPitch + (shakePitch + breathPitch) * onTarget;
                if (Math.abs(dYawRaw) > 0.05) {
                    stepYaw = Math.signum(dYawRaw) * Mth.clamp(Math.abs(stepYaw), 1.0, maxYaw);
                }
                if (Math.abs(dPitchRaw) > 0.05) {
                    stepPitch = Math.signum(dPitchRaw) * Mth.clamp(Math.abs(stepPitch), 1.0, maxPitch);
                }
            }
            case "Reallyworld" -> {
                // Grim + Matrix: default snaps on attack readiness, smooth capped tracking otherwise,
                // exact GCD grid with tiny jitter to avoid duplicate deltas.
                double gainYaw = Mth.clamp(0.42 + 0.14 * Math.sin(tickSeed * 0.17)
                        + 0.08 * noiseSigned(tickSeed * 0.09, 3), 0.32, 0.64);
                double gainPitch = Mth.clamp(0.36 + 0.11 * Math.cos(tickSeed * 0.21 + 0.7), 0.27, 0.55);
                double jitterYaw = gaussian(tickSeed * 61 + 1) * 0.06;
                double jitterPitch = gaussian(tickSeed * 67 + 3) * 0.045;
                if (attackStrength >= 0.88f) {
                    maxYaw = 180.0f;
                    maxPitch = 90.0f;
                    stepYaw = dYawRaw + jitterYaw * 0.9;
                    stepPitch = dPitchRaw + jitterPitch * 0.9;
                } else {
                    maxYaw = 66.0f;
                    maxPitch = 42.0f;
                    stepYaw = dYawRaw * gainYaw + jitterYaw;
                    stepPitch = dPitchRaw * gainPitch + jitterPitch;
                }
            }
            case "Shard" -> {
                // ShardAC / Spacetimes: continuous non-stop aiming with painter drift, multi-point
                // target offsets (see computeAimPoint), slowdown when closing distance, varied speed.
                double progress = Mth.clamp((targetDistance - 1.0) / 2.6, 0.0, 1.0);
                maxYaw = (float) (44.0 + 58.0 * progress);
                maxPitch = (float) (26.0 + 30.0 * progress);
                double gainYaw = Mth.clamp(0.19 + 0.34 * progress + 0.05 * Math.sin(tickSeed * 0.27)
                        + 0.04 * noiseSigned(tickSeed * 0.31, 31), 0.16, 0.56);
                double gainPitch = Mth.clamp(0.13 + 0.25 * progress + 0.04 * Math.cos(tickSeed * 0.23 + 0.6)
                        + 0.03 * noiseSigned(tickSeed * 0.37, 33), 0.11, 0.44);
                double driftYaw = Math.sin(tickSeed * 0.37) * 0.40 + Math.sin(tickSeed * 0.83 + 1.1) * 0.17
                        + noiseSigned(tickSeed * 0.61, 41) * 0.42;
                double driftPitch = Math.cos(tickSeed * 0.31 + 0.4) * 0.29 + Math.sin(tickSeed * 0.71 + 2.0) * 0.13
                        + noiseSigned(tickSeed * 0.57, 43) * 0.31;
                double jitterYaw = gaussian(tickSeed * 113 + 1) * 0.18;
                double jitterPitch = gaussian(tickSeed * 127 + 3) * 0.13;
                double onTarget = Math.min(1.0, hDist / 1.2);
                stepYaw = dYawRaw * gainYaw + (driftYaw + jitterYaw) * onTarget;
                stepPitch = dPitchRaw * gainPitch + (driftPitch + jitterPitch) * onTarget;
            }
            default -> {
                maxYaw = 40.0f;
                maxPitch = 26.0f;
                stepYaw = dYawRaw * 0.30 + Math.sin(tickSeed * 0.7) * 0.20;
                stepPitch = dPitchRaw * 0.24 + Math.cos(tickSeed * 0.6) * 0.14;
            }
        }

        double rawStepYaw = stepYaw;
        double rawStepPitch = stepPitch;
        stepYaw = Mth.clamp(stepYaw, -maxYaw, maxYaw);
        stepPitch = Mth.clamp(stepPitch, -maxPitch, maxPitch);

        boolean continuous = switch (m) {
            case "Spookytime", "Funtime", "Holyworld", "Shard" -> true;
            default -> false;
        };
        if (gcd > 1e-5) {
            stepYaw = Math.round(stepYaw / gcd) * gcd;
            stepPitch = Math.round(stepPitch / gcd) * gcd;
            if (continuous) {
                if (Math.abs(stepYaw) < 1e-5) {
                    double sign = Math.abs(dYawRaw) > 1e-4 ? dYawRaw
                            : (Math.abs(rawStepYaw) > 1e-6 ? rawStepYaw
                            : (Math.sin(tickSeed * 0.71) >= 0.0 ? 1.0 : -1.0));
                    stepYaw = Math.copySign(gcd, sign);
                }
                if (Math.abs(stepPitch) < 1e-5) {
                    double sign = Math.abs(dPitchRaw) > 1e-4 ? dPitchRaw
                            : (Math.abs(rawStepPitch) > 1e-6 ? rawStepPitch
                            : (Math.cos(tickSeed * 0.53) >= 0.0 ? 1.0 : -1.0));
                    stepPitch = Math.copySign(gcd, sign);
                }
            } else {
                if (Math.abs(stepYaw) < 1e-5 && Math.abs(dYawRaw) > gcd * 0.75) {
                    stepYaw = Math.copySign(gcd, dYawRaw);
                }
                if (Math.abs(stepPitch) < 1e-5 && Math.abs(dPitchRaw) > gcd * 0.75) {
                    stepPitch = Math.copySign(gcd, dPitchRaw);
                }
            }
        }

        float nextYaw = Mth.wrapDegrees((float) (curYaw + stepYaw));
        float nextPitch = Mth.clamp((float) (curPitch + stepPitch), -89.0f, 89.0f);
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
        if (Neuro.recording()) {
            resetState();
            return;
        }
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
        tickCounter++;

        if (!player.isAlive() || player.isSpectator()
                || Module.isScreenBlocking(mc, workInGui.get())
                || AutoSwapModule.isWheelActive()
                || EmotesModule.isWheelActive()) {
            activeTarget = null;
            relaxSilentRotation(player, mc);
            return;
        }
        FreecamModule freecam = ModuleManager.getInstance().getFreecam();
        if (freecam != null && freecam.isEnabled()) {
            activeTarget = null;
            relaxSilentRotation(player, mc);
            return;
        }
        if (options.isSelected("Pause On Eat") && TriggerBotModule.isPlayerUsingOrHoldingUse(mc, player)) {
            activeTarget = null;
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
                    maxSyncRange = "Reallyworld".equals(rotation.get())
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
            relaxSilentRotation(player, mc);
            return;
        }

        if (aimBox == null) {
            aimBox = target.getBoundingBox();
        }

        Vec3 eye = player.getEyePosition();
        String rotMode = rotation.get();
        Vec3 aimPt = computeAimPoint(eye, aimBox, target, rotMode, tickCounter);
        float[] desired = CrystalAuraModule.computeLookAngles(eye, aimPt);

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

        if ("Reallyworld".equals(rotMode)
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
        int ticksSinceAttack = lastAttackTick < 0L || tickCounter - lastAttackTick > 100L
                ? 99 : (int) (tickCounter - lastAttackTick);
        float[] next = (elytraControlling && player.isFallFlying() && !"Reallyworld".equals(rotMode))
                ? CrystalAuraModule.stepSmoothRotation(
                        curY, curP, desired[0], desired[1],
                        Math.max(105.0f, elytraTarget.getRotationSpeed()),
                        Math.min(0.15f, elytraTarget.getSmoothness()),
                        sens)
                : computeRotationStep(
                        rotMode, curY, curP, desired[0], desired[1], maceSmash ? 1.0f : strength, sens, tickCounter,
                        (float) Math.max(0.0, checkDist), ticksSinceAttack, !player.onGround()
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

        float requiredStrength = switch (rotMode) {
            case "Funtime" -> 0.88f + 0.05f * (float) hash01(tickCounter * 97L + 3L);
            case "Shard" -> 0.91f + 0.05f * (float) Math.abs(Math.sin(tickCounter * 1.73));
            case "Holyworld" -> 0.92f;
            case "Spookytime" -> 0.93f;
            case "Reallyworld" -> 0.93f;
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

        if (options.isSelected("Raytrace Check")
                && !rayIntersectsBox(eye, silentYaw, silentPitch, aimBox, effectiveAttackRange + 0.5)
                && !rayIntersectsBox(eye, silentYaw, silentPitch, reachBox, effectiveAttackRange + 0.5)
                && SilentRotationManager.computeAngle3D(silentYaw, silentPitch, desired[0], desired[1]) > 24.0f) {
            return;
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
        if (airStuck != null && airStuck.isManagedByRecast()) {
            airStuck.pulseRecastAttack(player);
        }
        lastAttackTick = tickCounter;
        executeAttack(mc, player, target, held, maceHelper);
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

    private static AABB safeDeflate(AABB box, double amount) {
        double maxAmount = Math.min(box.getXsize(), Math.min(box.getYsize(), box.getZsize())) * 0.35;
        return box.deflate(Math.max(0.0, Math.min(amount, maxAmount)));
    }

    private static Vec3 computeAimPoint(Vec3 eye, AABB box, LivingEntity target, String rotMode, long tick) {
        double cx = box.getCenter().x;
        double cz = box.getCenter().z;
        double h = box.getYsize() > 0.05 ? box.getYsize() : Math.max(0.4, target.getBbHeight());

        if ("Shard".equals(rotMode)) {
            // Multi-points across the body: mostly center/torso, some head, occasionally legs (not at feet).
            AABB tightened = safeDeflate(box, 0.08);
            double w = Math.max(0.15, tightened.getXsize());
            double d = Math.max(0.15, tightened.getZsize());
            long seg = Math.floorDiv(tick, 7L);
            double zoneRoll = hash01(seg * 131L + 7L);
            double sx = hashSigned(seg * 17L + 3L);
            double sz = hashSigned(seg * 19L + 5L);
            double ox;
            double oz;
            double yFrac;
            if (zoneRoll < 0.60) {
                ox = sx * 0.22 * w;
                oz = sz * 0.22 * d;
                yFrac = 0.50 + 0.12 * hash01(seg * 23L + 9L);
            } else if (zoneRoll < 0.80) {
                ox = sx * 0.10 * w;
                oz = sz * 0.10 * d;
                yFrac = 0.80 + 0.07 * hash01(seg * 29L + 11L);
            } else if (zoneRoll < 0.90) {
                ox = sx * 0.16 * w;
                oz = sz * 0.16 * d;
                yFrac = 0.27 + 0.06 * hash01(seg * 31L + 13L);
            } else {
                ox = Math.copySign(0.28 * w, sx == 0.0 ? 1.0 : sx);
                oz = sz * 0.28 * d;
                yFrac = 0.48 + 0.12 * hash01(seg * 37L + 15L);
            }
            double aimX = Mth.clamp(cx + ox + 0.04 * w * Math.sin(tick * 0.90), tightened.minX, tightened.maxX);
            double aimZ = Mth.clamp(cz + oz + 0.04 * d * Math.cos(tick * 0.83), tightened.minZ, tightened.maxZ);
            double aimY = Mth.clamp(box.minY + h * yFrac, tightened.minY, tightened.maxY);
            return new Vec3(aimX, aimY, aimZ);
        }
        if ("Spookytime".equals(rotMode)) {
            // MX/Grim: aim at the head with randomized multi-points around it.
            AABB tightened = safeDeflate(box, 0.05);
            double w = Math.max(0.12, tightened.getXsize());
            double d = Math.max(0.12, tightened.getZsize());
            double nx = 0.10 * Math.sin(tick * 0.61) + 0.06 * Math.sin(tick * 1.37 + 1.2);
            double nz = 0.10 * Math.cos(tick * 0.53) + 0.06 * Math.sin(tick * 1.21 + 0.4);
            double aimX = Mth.clamp(cx + nx * w, tightened.minX, tightened.maxX);
            double aimZ = Mth.clamp(cz + nz * d, tightened.minZ, tightened.maxZ);
            double yFrac = 0.82 + 0.035 * Math.sin(tick * 0.47 + 0.6) + 0.02 * Math.sin(tick * 1.13);
            double aimY = Mth.clamp(box.minY + h * yFrac, tightened.minY, tightened.maxY);
            return new Vec3(aimX, aimY, aimZ);
        }
        if ("Funtime".equals(rotMode)) {
            // FunAC/Polar: drifting multi-points on upper torso/head with vertical uncertainty.
            AABB tightened = safeDeflate(box, 0.06);
            double w = Math.max(0.12, tightened.getXsize());
            double d = Math.max(0.12, tightened.getZsize());
            double nx = 0.18 * Math.sin(tick * 0.29) + 0.08 * Math.sin(tick * 0.73 + 0.8);
            double nz = 0.18 * Math.cos(tick * 0.27) + 0.08 * Math.sin(tick * 0.67 + 1.9);
            double aimX = Mth.clamp(cx + nx * w, tightened.minX, tightened.maxX);
            double aimZ = Mth.clamp(cz + nz * d, tightened.minZ, tightened.maxZ);
            double yFrac = 0.70 + 0.10 * Math.sin(tick * 0.31 + 0.4) + 0.05 * Math.sin(tick * 0.89 + 2.1);
            double aimY = Mth.clamp(box.minY + h * yFrac, tightened.minY, tightened.maxY);
            return new Vec3(aimX, aimY, aimZ);
        }
        if ("Holyworld".equals(rotMode)) {
            // NetVision: smooth human-like upper-torso tracking with light drift.
            AABB tightened = safeDeflate(box, 0.08);
            double w = Math.max(0.12, tightened.getXsize());
            double d = Math.max(0.12, tightened.getZsize());
            double nx = 0.07 * Math.sin(tick * 0.19) + 0.03 * Math.sin(tick * 0.67 + 0.5);
            double nz = 0.07 * Math.cos(tick * 0.17 + 1.1);
            double aimX = Mth.clamp(cx + nx * w, tightened.minX, tightened.maxX);
            double aimZ = Mth.clamp(cz + nz * d, tightened.minZ, tightened.maxZ);
            double yFrac = 0.68 + 0.06 * Math.sin(tick * 0.23 + 0.7);
            double aimY = Mth.clamp(box.minY + h * yFrac, tightened.minY, tightened.maxY);
            return new Vec3(aimX, aimY, aimZ);
        }
        // Reallyworld (Grim/Matrix) and fallback: closest stable point inside the reachable box.
        AABB tightened = safeDeflate(box, 0.04);
        return SilentRotationManager.closestPointOnBox(eye, tightened);
    }

    private LivingEntity findBestTarget(LocalPlayer self, ClientLevel level, double maxRange) {
        Vec3 eye = self.getEyePosition();
        double halfFov = fov.get() * 0.5;
        String sortMode = sort.get();
        boolean allowWalls = options.isSelected("Through Walls");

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
            if (!allowWalls && !self.hasLineOfSight(living)) {
                continue;
            }

            double score = switch (sortMode) {
                case "Health" -> living.getHealth() + living.getAbsorptionAmount();
                case "FOV" -> angDist;
                case "Armor" -> living.getArmorValue() * 100.0 + dist;
                default -> dist;
            };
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
        return allowWalls || self.hasLineOfSight(living);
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

    private void relaxSilentRotation(LocalPlayer player, Minecraft mc) {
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
