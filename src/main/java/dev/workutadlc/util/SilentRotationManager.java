package dev.workutadlc.util;

import dev.workutadlc.module.ModuleManager;
import dev.workutadlc.module.impl.AimBotModule;
import dev.workutadlc.module.impl.AutoMaceModule;
import dev.workutadlc.module.impl.AutoPotionModule;
import dev.workutadlc.module.impl.WebTrapModule;
import dev.workutadlc.module.impl.CrystalAuraModule;
import dev.workutadlc.module.impl.ElytraTargetModule;
import dev.workutadlc.module.impl.FuntimeHelperModule;
import dev.workutadlc.module.impl.KillAuraModule;
import dev.workutadlc.module.impl.ScaffoldModule;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Tracks the active silent rotation across combat/utility modules so both
 * outgoing movement packets and 3rd-person (F5) character rendering reflect the
 * server-side aim angles without altering the player's camera.
 */
public final class SilentRotationManager {
    private static boolean visualActive;
    private static float prevVisualYaw;
    private static float prevVisualPitch;
    private static float currVisualYaw;
    private static float currVisualPitch;
    private static int lastOwnRocketPlayerId = -1;
    private static int lastOwnRocketTick = -100;
    private static boolean hasLastPacketRot;
    private static float lastPacketYaw;
    private static float lastPacketPitch;

    private SilentRotationManager() {
    }

    /**
     * Resolves the highest-priority active silent rotation for packet spoofing.
     *
     * @return {@code [yaw, pitch]} or {@code null} if no silent rotation is active
     */
    public static float[] resolveActiveRotation(LocalPlayer player) {
        ModuleManager mm = ModuleManager.getInstance();
        AimBotModule aimBot = mm.getAimBot();
        if (aimBot != null && aimBot.isSilentRotationActive()) {
            return new float[]{aimBot.getSilentYaw(), aimBot.getSilentPitch()};
        }
        WebTrapModule webTrap = mm.getWebTrap();
        if (webTrap != null && webTrap.isSilentRotationActive()) {
            return new float[]{webTrap.getSilentYaw(), webTrap.getSilentPitch()};
        }
        AutoPotionModule autoPotion = mm.getAutoPotion();
        if (autoPotion != null && autoPotion.isSilentRotationActive()) {
            return new float[]{autoPotion.getSilentYaw(), autoPotion.getSilentPitch()};
        }
        FuntimeHelperModule funtime = mm.getFuntimeHelper();
        if (funtime != null && funtime.isSilentPitchDownActive()) {
            float yaw = funtime.isSilentYawLocked()
                    ? funtime.getSilentYaw()
                    : (player != null ? player.getYRot() : 0.0f);
            return new float[]{yaw, funtime.getSilentPitch()};
        }
        CrystalAuraModule crystalAura = mm.getCrystalAura();
        if (crystalAura != null && crystalAura.isSilentRotationActive()) {
            return new float[]{crystalAura.getSilentYaw(), crystalAura.getSilentPitch()};
        }
        AutoMaceModule autoMace = mm.getAutoMace();
        if (autoMace != null && autoMace.isSilentRotationActive()) {
            return new float[]{autoMace.getSilentYaw(), autoMace.getSilentPitch()};
        }
        ElytraTargetModule elytraTarget = mm.getElytraTarget();
        if (elytraTarget != null
                && (elytraTarget.isSafetyOverrideActive()
                || elytraTarget.isTotemPopControlling()
                || elytraTarget.isAutoHoldingSpear())
                && elytraTarget.isSilentRotationActive()) {
            return new float[]{elytraTarget.getSilentYaw(), elytraTarget.getSilentPitch()};
        }
        KillAuraModule killAura = mm.getKillAura();
        if (killAura != null && killAura.isSilentRotationActive()) {
            return new float[]{killAura.getSilentYaw(), killAura.getSilentPitch()};
        }
        if (elytraTarget != null && elytraTarget.isSilentRotationActive()) {
            return new float[]{elytraTarget.getSilentYaw(), elytraTarget.getSilentPitch()};
        }
        ScaffoldModule scaffold = mm.getScaffold();
        if (scaffold != null && scaffold.isSilentRotationActive()) {
            return new float[]{scaffold.getSilentYaw(), scaffold.getSilentPitch()};
        }
        dev.workutadlc.module.impl.JesusModule jesus = mm.getJesus();
        if (jesus != null && jesus.isSilentRotationActive()) {
            return new float[]{jesus.getSilentYaw(), jesus.getSilentPitch()};
        }
        dev.workutadlc.module.impl.TargetPearlModule targetPearl = mm.getTargetPearl();
        if (targetPearl != null && targetPearl.isSilentRotationActive()) {
            return new float[]{targetPearl.getSilentYaw(), targetPearl.getSilentPitch()};
        }
        dev.workutadlc.module.impl.ElytraBoosterModule booster = mm.getElytraBooster();
        if (booster != null && booster.isSilentRotationActive()) {
            return new float[]{booster.getSilentYaw(), booster.getSilentPitch()};
        }
        return null;
    }

    /**
     * Resolves the active silent flight-steering rotation for Elytra physics and firework rockets,
     * matching packet rotation during active Elytra combat.
     *
     * @return {@code [yaw, pitch]} or {@code null} if no flight module is steering
     */
    public static float[] resolveActiveFlightRotation() {
        ModuleManager mm = ModuleManager.getInstance();
        AutoMaceModule autoMace = mm.getAutoMace();
        if (autoMace != null && autoMace.isFlightActive()) {
            return new float[]{autoMace.getSilentYaw(), autoMace.getSilentPitch()};
        }
        ElytraTargetModule elytraTarget = mm.getElytraTarget();
        if (elytraTarget != null
                && (elytraTarget.isSafetyOverrideActive()
                || elytraTarget.isTotemPopControlling()
                || elytraTarget.isAutoHoldingSpear())
                && elytraTarget.isSilentRotationActive()) {
            return new float[]{elytraTarget.getSilentYaw(), elytraTarget.getSilentPitch()};
        }
        KillAuraModule killAura = mm.getKillAura();
        if (elytraTarget != null && elytraTarget.isActiveCombat()
                && killAura != null && killAura.isSilentRotationActive()) {
            return new float[]{killAura.getSilentYaw(), killAura.getSilentPitch()};
        }
        if (elytraTarget != null && elytraTarget.isSilentRotationActive()) {
            return new float[]{elytraTarget.getSilentYaw(), elytraTarget.getSilentPitch()};
        }
        dev.workutadlc.module.impl.JesusModule jesus = mm.getJesus();
        if (jesus != null && jesus.isSilentRotationActive()) {
            return new float[]{jesus.getSilentYaw(), jesus.getSilentPitch()};
        }
        dev.workutadlc.module.impl.TargetPearlModule targetPearl = mm.getTargetPearl();
        if (targetPearl != null && targetPearl.isSilentRotationActive()) {
            return new float[]{targetPearl.getSilentYaw(), targetPearl.getSilentPitch()};
        }
        dev.workutadlc.module.impl.ElytraBoosterModule booster = mm.getElytraBooster();
        if (booster != null && booster.isSilentRotationActive()) {
            return new float[]{booster.getSilentYaw(), booster.getSilentPitch()};
        }
        return null;
    }

    /**
     * Resolves the yaw to use for ground movement / jump MoveFix so EntityMixin and LivingEntityMixin
     * share a single consistent priority rule.
     */
    public static Float resolveMoveFixYaw(LocalPlayer self) {
        if (self == null || self.isFallFlying()) {
            return null;
        }
        ModuleManager mm = ModuleManager.getInstance();
        ElytraTargetModule et = mm.getElytraTarget();
        if (et != null && et.isSilentRotationActive()) {
            return null;
        }
        KillAuraModule ka = mm.getKillAura();
        if (ka != null && ka.isMoveFixActive()) {
            // Smart keeps vanilla camera-relative walking and sprint jumps.
            return "Smart".equals(ka.getEffectiveMoveFixMode()) ? null : ka.getSilentYaw();
        }
        ScaffoldModule sc = mm.getScaffold();
        if (sc != null && sc.isMoveFixActive()) {
            return sc.getSilentYaw();
        }
        return null;
    }

    /**
     * Returns true when any combat/potion/utility module holds a higher-priority silent rotation than Scaffold.
     */
    public static boolean hasHigherPriorityRotationThanScaffold() {
        ModuleManager mm = ModuleManager.getInstance();
        AimBotModule aimBot = mm.getAimBot();
        if (aimBot != null && aimBot.isSilentRotationActive()) {
            return true;
        }
        WebTrapModule webTrap = mm.getWebTrap();
        if (webTrap != null && webTrap.isSilentRotationActive()) {
            return true;
        }
        AutoPotionModule autoPotion = mm.getAutoPotion();
        if (autoPotion != null && autoPotion.isSilentRotationActive()) {
            return true;
        }
        FuntimeHelperModule funtime = mm.getFuntimeHelper();
        if (funtime != null && funtime.isSilentPitchDownActive()) {
            return true;
        }
        CrystalAuraModule crystalAura = mm.getCrystalAura();
        if (crystalAura != null && crystalAura.isSilentRotationActive()) {
            return true;
        }
        AutoMaceModule autoMace = mm.getAutoMace();
        if (autoMace != null && autoMace.isSilentRotationActive()) {
            return true;
        }
        ElytraTargetModule elytraTarget = mm.getElytraTarget();
        if (elytraTarget != null && elytraTarget.isSilentRotationActive()) {
            return true;
        }
        KillAuraModule killAura = mm.getKillAura();
        return killAura != null && killAura.isSilentRotationActive();
    }

    public static void recordOwnFireworkBoost(int playerEntityId, int playerTickCount) {
        lastOwnRocketPlayerId = playerEntityId;
        lastOwnRocketTick = playerTickCount;
    }

    public static boolean hasActiveOwnFireworkBoost(LocalPlayer player) {
        return player != null
                && lastOwnRocketPlayerId == player.getId()
                && player.tickCount >= lastOwnRocketTick
                && (player.tickCount - lastOwnRocketTick) <= 1;
    }

    public static void recordTick(LocalPlayer player, float[] activeRot) {
        float playerYaw = player != null ? player.getYRot() : 0.0f;
        float playerPitch = player != null ? player.getXRot() : 0.0f;
        if (activeRot != null && activeRot.length >= 2) {
            recordTickAngles(true, activeRot[0], activeRot[1], playerYaw, playerPitch);
        } else {
            recordTickAngles(false, playerYaw, playerPitch, playerYaw, playerPitch);
        }
    }

    public static void recordTickAngles(
            boolean active,
            float targetYaw,
            float targetPitch,
            float playerYaw,
            float playerPitch
    ) {
        if (!active) {
            visualActive = false;
            prevVisualYaw = playerYaw;
            prevVisualPitch = playerPitch;
            currVisualYaw = playerYaw;
            currVisualPitch = playerPitch;
            return;
        }
        if (!visualActive) {
            prevVisualYaw = playerYaw;
            prevVisualPitch = playerPitch;
        } else {
            prevVisualYaw = currVisualYaw;
            prevVisualPitch = currVisualPitch;
        }
        currVisualYaw = targetYaw;
        currVisualPitch = clampPitch(targetPitch);
        visualActive = true;
    }

    public static boolean isVisualActive() {
        return visualActive;
    }

    public static float[] interpolateVisual(float partialTicks) {
        return interpolateVisual(prevVisualYaw, prevVisualPitch, currVisualYaw, currVisualPitch, partialTicks);
    }

    public static float[] interpolateVisual(
            float prevYaw,
            float prevPitch,
            float currYaw,
            float currPitch,
            float partialTicks
    ) {
        float t = Math.max(0.0f, Math.min(1.0f, partialTicks));
        float deltaYaw = wrapDegrees(currYaw - prevYaw);
        float yaw = prevYaw + deltaYaw * t;
        float pitch = clampPitch(prevPitch + (currPitch - prevPitch) * t);
        return new float[]{yaw, pitch};
    }

    public static float wrapDegrees(float degrees) {
        float value = degrees % 360.0f;
        if (value >= 180.0f) {
            value -= 360.0f;
        }
        if (value < -180.0f) {
            value += 360.0f;
        }
        return value;
    }

    public static float unwrapContinuousYaw(float targetYaw, float referenceYaw) {
        return referenceYaw + wrapDegrees(targetYaw - referenceYaw);
    }

    public static void recordPacketRotation(float yaw, float pitch) {
        lastPacketYaw = yaw;
        lastPacketPitch = clampPitch(pitch);
        hasLastPacketRot = true;
    }

    public static boolean hasLastPacketRotation() {
        return hasLastPacketRot;
    }

    public static float getLastPacketYaw() {
        return lastPacketYaw;
    }

    public static float getLastPacketPitch() {
        return lastPacketPitch;
    }

    private static float clampPitch(float pitch) {
        return Math.max(-90.0f, Math.min(90.0f, pitch));
    }

    /**
     * Computes true 3D angular separation (in degrees) between two yaw/pitch look directions,
     * avoiding gimbal-lock yaw spikes near steep pitches.
     */
    public static float computeAngle3D(float yawA, float pitchA, float yawB, float pitchB) {
        double yA = Math.toRadians(yawA);
        double pA = Math.toRadians(pitchA);
        double yB = Math.toRadians(yawB);
        double pB = Math.toRadians(pitchB);
        double cosPA = Math.cos(pA);
        double cosPB = Math.cos(pB);
        double ax = -Math.sin(yA) * cosPA;
        double ay = -Math.sin(pA);
        double az = Math.cos(yA) * cosPA;
        double bx = -Math.sin(yB) * cosPB;
        double by = -Math.sin(pB);
        double bz = Math.cos(yB) * cosPB;
        double dot = Mth.clamp(ax * bx + ay * by + az * bz, -1.0, 1.0);
        return (float) Math.toDegrees(Math.acos(dot));
    }

    /**
     * Returns the point on {@code box} closest to {@code from}.
     */
    public static Vec3 closestPointOnBox(Vec3 from, AABB box) {
        if (from == null || box == null) {
            return Vec3.ZERO;
        }
        return new Vec3(
                Mth.clamp(from.x, box.minX, box.maxX),
                Mth.clamp(from.y, box.minY, box.maxY),
                Mth.clamp(from.z, box.minZ, box.maxZ)
        );
    }

    public static void reset() {
        visualActive = false;
        prevVisualYaw = 0.0f;
        prevVisualPitch = 0.0f;
        currVisualYaw = 0.0f;
        currVisualPitch = 0.0f;
        lastOwnRocketPlayerId = -1;
        lastOwnRocketTick = -100;
        hasLastPacketRot = false;
        lastPacketYaw = 0.0f;
        lastPacketPitch = 0.0f;
    }
}
