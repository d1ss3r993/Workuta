package dev.workutadlc.module.impl;

import dev.workutadlc.bind.Bind;
import dev.workutadlc.friend.FriendManager;
import dev.workutadlc.module.Category;
import dev.workutadlc.module.Module;
import dev.workutadlc.module.ModuleManager;
import dev.workutadlc.module.setting.BooleanSetting;
import dev.workutadlc.module.setting.NumberSetting;
import dev.workutadlc.render.EntityCache;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

/**
 * Combat module: silky-smooth legit aim assist with interpolated tracking,
 * damped angular velocity, C1 smoothstep deceleration, and sub-GCD remainder accumulation.
 */
public final class AimAssistModule extends Module {
    private final NumberSetting distance = addSetting(new NumberSetting(
            "Distance", "Maximum target acquisition distance", 2.0, 8.0, 0.25, 4.5, "m"
    ));
    private final NumberSetting fov = addSetting(new NumberSetting(
            "FOV", "Maximum angular cone from crosshair", 10.0, 180.0, 5.0, 75.0, "°"
    ));
    private final NumberSetting speed = addSetting(new NumberSetting(
            "Speed", "Base rotation speed multiplier", 0.1, 10.0, 0.1, 3.0, ""
    ));
    private final NumberSetting smoothness = addSetting(new NumberSetting(
            "Smoothness", "Camera damping factor (higher = silkier ease-in/out)", 0.1, 1.0, 0.05, 0.65, ""
    ));
    private final BooleanSetting playersOnly = addSetting(new BooleanSetting(
            "Players Only", "Only assist aiming onto players", false
    ));
    private final BooleanSetting verticalAim = addSetting(new BooleanSetting(
            "Vertical Aim", "Smoothly adjust camera pitch toward target torso", true
    ));
    private final BooleanSetting clickOnly = addSetting(new BooleanSetting(
            "Click Only", "Assist only while holding Attack (LMB)", false
    ));

    private double driftPhase = 0.0;
    private int lastTargetId = -1;
    private float yawVel = 0.0f;
    private float pitchVel = 0.0f;
    private float yawRemainder = 0.0f;
    private float pitchRemainder = 0.0f;
    private long windPauseUntilNanos = 0L;
    private long itemUsePauseUntilNanos = 0L;
    private ClientLevel lastLevel = null;
    private LivingEntity cachedTickTarget = null;
    private int cachedTickNum = Integer.MIN_VALUE;

    public AimAssistModule() {
        super("aim_assist", "AimAssist", "Silky-smooth legit aim assist with velocity damping & GCD",
                Category.COMBAT, Bind.NONE, false);
    }

    public static boolean shouldPauseForWindCharge(
            boolean funtimeWindBusy,
            boolean holdingWindChargeMainHand,
            boolean usingWindChargeOffhand
    ) {
        return funtimeWindBusy || holdingWindChargeMainHand || usingWindChargeOffhand;
    }

    public static boolean shouldPauseForItemUse(
            boolean isUsingItem,
            boolean handsBusy,
            boolean useKeyDown,
            boolean holdingUsableItem
    ) {
        return TriggerBotModule.shouldPauseForItemUse(isUsingItem, handsBusy, useKeyDown, holdingUsableItem);
    }

    @Override
    protected void onDisable() {
        resetMotionState();
        lastLevel = null;
    }

    private void resetMotionState() {
        lastTargetId = -1;
        cachedTickTarget = null;
        cachedTickNum = Integer.MIN_VALUE;
        yawVel = 0.0f;
        pitchVel = 0.0f;
        yawRemainder = 0.0f;
        pitchRemainder = 0.0f;
        windPauseUntilNanos = 0L;
        itemUsePauseUntilNanos = 0L;
    }

    @Override
    public void onTick(Minecraft mc) {
        if (mc == null || mc.player == null || mc.level == null) {
            cachedTickTarget = null;
            return;
        }
        if (lastLevel != mc.level) {
            lastLevel = mc.level;
            resetMotionState();
        }
        cachedTickTarget = findBestTarget(mc, mc.player, 1.0f);
        cachedTickNum = mc.player.tickCount;
    }

    /**
     * Smoothly accelerates and decelerates angular velocity without overshoot or jitter.
     */
    public static float computeSmoothVelocity(
            float currentVel,
            float errorDeg,
            float maxDegPerSec,
            float smoothness,
            float dt
    ) {
        float absErr = Math.abs(errorDeg);
        float softZone = 5.0f;
        float t = Mth.clamp((absErr - 0.35f) / softZone, 0.0f, 1.0f);
        // C1 smoothstep envelope avoids any abrupt velocity cutoff near center
        float smoothEnvelope = t * t * (3.0f - 2.0f * t);
        float ramp = Mth.clamp(absErr / 24.0f, 0.0f, 1.0f);
        float desiredSpeed = maxDegPerSec * smoothEnvelope * (0.18f + 0.82f * ramp);
        float targetVel = Math.copySign(desiredSpeed, errorDeg);

        boolean braking = Math.abs(targetVel) < Math.abs(currentVel) || Math.signum(targetVel) != Math.signum(currentVel);
        float baseRate = 24.0f - Mth.clamp(smoothness, 0.1f, 1.0f) * 14.0f; // 10..22.6 1/s
        float responseRate = braking ? baseRate * 2.4f : baseRate;
        float blend = 1.0f - (float) Math.exp(-responseRate * Math.max(0.0005f, dt));
        return currentVel + (targetVel - currentVel) * blend;
    }

    @Override
    public void onFrameUpdate(Minecraft mc, float dt) {
        if (dev.workutadlc.neuro.Neuro.recording() || !isEnabled() || mc == null || mc.player == null || mc.level == null || mc.gui == null || mc.options == null) {
            resetMotionState();
            lastLevel = null;
            return;
        }
        if (lastLevel != mc.level) {
            resetMotionState();
            lastLevel = mc.level;
        }
        if (mc.gui.screen() != null || !mc.player.isAlive() || mc.player.isSpectator()) {
            resetMotionState();
            return;
        }
        ModuleManager mm = ModuleManager.getInstance();
        FreecamModule freecam = mm.getFreecam();
        FreeLookModule freeLook = mm.getFreeLook();
        if ((freecam != null && freecam.isEnabled())
                || (freeLook != null && freeLook.isEnabled())
                || AutoSwapModule.isWheelActive()
                || EmotesModule.isWheelActive()) {
            decayVelocities(dt);
            return;
        }
        FuntimeHelperModule ft = mm.getFuntimeHelper();
        boolean windBusy = ft != null && ft.isWindChargeBusy();
        boolean holdingWindMain = mc.player.getMainHandItem().is(Items.WIND_CHARGE);
        boolean usingWindOff = mc.player.getOffhandItem().is(Items.WIND_CHARGE)
                && mc.options != null && mc.options.keyUse.isDown();
        long nowNs = System.nanoTime();
        if (shouldPauseForWindCharge(windBusy, holdingWindMain, usingWindOff)) {
            windPauseUntilNanos = nowNs + 150_000_000L;
            yawVel = 0.0f;
            pitchVel = 0.0f;
            yawRemainder = 0.0f;
            pitchRemainder = 0.0f;
            return;
        }
        if (nowNs < windPauseUntilNanos) {
            decayVelocities(dt);
            return;
        }
        if (TriggerBotModule.isPlayerUsingOrHoldingUse(mc, mc.player)) {
            itemUsePauseUntilNanos = nowNs + 150_000_000L;
            yawVel = 0.0f;
            pitchVel = 0.0f;
            yawRemainder = 0.0f;
            pitchRemainder = 0.0f;
            return;
        }
        if (nowNs < itemUsePauseUntilNanos) {
            decayVelocities(dt);
            return;
        }
        if (clickOnly.get() && mc.options != null && !mc.options.keyAttack.isDown()) {
            decayVelocities(dt);
            return;
        }

        LocalPlayer player = mc.player;
        float partial = mc.getDeltaTracker().getGameTimeDeltaPartialTick(true);
        LivingEntity target;
        if (cachedTickNum == player.tickCount && cachedTickTarget != null
                && cachedTickTarget.isAlive() && !cachedTickTarget.isRemoved()
                && cachedTickTarget.level() == mc.level && !cachedTickTarget.isSpectator()) {
            target = cachedTickTarget;
        } else {
            target = findBestTarget(mc, player, partial);
            cachedTickTarget = target;
            cachedTickNum = player.tickCount;
        }
        if (target == null) {
            lastTargetId = -1;
            decayVelocities(dt);
            return;
        }
        if (target.getId() != lastTargetId) {
            lastTargetId = target.getId();
            driftPhase += 0.9;
        }

        // Ultra-slow, subtle organic breathing drift (never jagged high-frequency jitter)
        driftPhase += dt * 0.65;
        double swayX = Math.sin(driftPhase * 0.55) * 0.032;
        double swayY = Math.sin(driftPhase * 0.42 + 0.8) * 0.045;
        double swayZ = Math.cos(driftPhase * 0.50) * 0.032;

        Vec3 eye = player.getEyePosition(partial);
        double tx = Mth.lerp(partial, target.xo, target.getX()) + swayX;
        double ty = Mth.lerp(partial, target.yo, target.getY()) + target.getBbHeight() * 0.72 + swayY;
        double tz = Mth.lerp(partial, target.zo, target.getZ()) + swayZ;

        double dx = tx - eye.x;
        double dy = ty - eye.y;
        double dz = tz - eye.z;
        double horiz = Math.hypot(dx, dz);

        float targetYaw = (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90.0);
        float targetPitch = (float) (-Math.toDegrees(Math.atan2(dy, horiz)));

        float yawDiff = Mth.wrapDegrees(targetYaw - player.getYRot());
        float pitchDiff = Mth.wrapDegrees(targetPitch - player.getXRot());

        float spd = speed.getFloat();
        float maxDegPerSec = 32.0f + spd * 38.0f;
        float sm = smoothness.getFloat();

        yawVel = computeSmoothVelocity(yawVel, yawDiff, maxDegPerSec, sm, dt);
        float rawYawStep = yawVel * dt;
        // Never overshoot target angle in a single frame
        if (Math.abs(rawYawStep) > Math.abs(yawDiff)) {
            rawYawStep = yawDiff;
            yawVel *= 0.5f;
        }

        float rawPitchStep = 0.0f;
        if (verticalAim.get()) {
            pitchVel = computeSmoothVelocity(pitchVel, pitchDiff, maxDegPerSec * 0.75f, sm, dt);
            rawPitchStep = pitchVel * dt;
            if (Math.abs(rawPitchStep) > Math.abs(pitchDiff)) {
                rawPitchStep = pitchDiff;
                pitchVel *= 0.5f;
            }
        } else {
            pitchVel = 0.0f;
            pitchRemainder = 0.0f;
        }

        double sensitivity = mc.options.sensitivity().get();
        yawRemainder += rawYawStep;
        float qYaw = quantizeGcd(yawRemainder, sensitivity);
        yawRemainder -= qYaw;

        pitchRemainder += rawPitchStep;
        float qPitch = verticalAim.get() ? quantizeGcd(pitchRemainder, sensitivity) : 0.0f;
        pitchRemainder -= qPitch;

        if (Math.abs(qYaw) > 1e-6f) {
            player.setYRot(player.getYRot() + qYaw);
        }
        if (verticalAim.get() && Math.abs(qPitch) > 1e-6f) {
            player.setXRot(Mth.clamp(player.getXRot() + qPitch, -90.0f, 90.0f));
        }
    }

    private void decayVelocities(float dt) {
        float damp = (float) Math.exp(-14.0 * Math.max(0.0005f, dt));
        yawVel *= damp;
        pitchVel *= damp;
        yawRemainder *= damp;
        pitchRemainder *= damp;
    }

    /**
     * Quantizes a rotation delta to Minecraft's exact mouse sensitivity GCD grid.
     */
    public static float quantizeGcd(float delta, double sensitivity) {
        if (Math.abs(delta) < 1e-6f) {
            return 0.0f;
        }
        double f = sensitivity * 0.6 + 0.2;
        double gcd = f * f * f * 1.2;
        if (gcd < 1e-6) {
            return delta;
        }
        return (float) (Math.round(delta / gcd) * gcd);
    }

    private LivingEntity findBestTarget(Minecraft mc, LocalPlayer player, float partial) {
        double maxDist = distance.get();
        double maxDistSq = maxDist * maxDist;
        double halfFov = fov.get() * 0.5;
        Vec3 eye = player.getEyePosition(partial);

        LivingEntity best = null;
        double bestScore = Double.MAX_VALUE;

        EntityCache cache = EntityCache.getInstance();
        Iterable<? extends Entity> entities = cache.isValidFor(mc.level)
                ? cache.getLiving()
                : mc.level.entitiesForRendering();
        for (Entity entity : entities) {
            if (!(entity instanceof LivingEntity living) || entity == player || entity instanceof ArmorStand) {
                continue;
            }
            if (!living.isAlive() || living.isInvisible() || living.isSpectator() || !living.isAttackable()) {
                continue;
            }
            if (FriendManager.getInstance().isFriend(living)) {
                continue;
            }
            if (playersOnly.get() && !(living instanceof Avatar)) {
                continue;
            }
            double tx = Mth.lerp(partial, living.xo, living.getX());
            double ty = Mth.lerp(partial, living.yo, living.getY()) + living.getBbHeight() * 0.72;
            double tz = Mth.lerp(partial, living.zo, living.getZ());
            double dx = tx - eye.x;
            double dy = ty - eye.y;
            double dz = tz - eye.z;
            double distSq = dx * dx + dy * dy + dz * dz;
            if (distSq > maxDistSq || distSq < 0.04) {
                continue;
            }
            double dist = Math.sqrt(distSq);
            double yaw = Math.toDegrees(Math.atan2(dz, dx)) - 90.0;
            double pitch = -Math.toDegrees(Math.atan2(dy, Math.hypot(dx, dz)));
            double yawErr = Math.abs(Mth.wrapDegrees((float) (yaw - player.getYRot())));
            double pitchErr = Math.abs(Mth.wrapDegrees((float) (pitch - player.getXRot())));
            double angDist = Math.hypot(yawErr, pitchErr);
            if (angDist > halfFov || !player.hasLineOfSight(living)) {
                continue;
            }
            double score = angDist + dist * 2.5;
            if (living.getId() == lastTargetId) {
                score *= 0.80; // hysteresis prevents rapid target switching
            }
            if (score < bestScore) {
                bestScore = score;
                best = living;
            }
        }
        return best;
    }
}
