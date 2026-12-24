package dev.workutadlc.module.impl;

import dev.workutadlc.bind.Bind;
import dev.workutadlc.friend.FriendManager;
import dev.workutadlc.module.Category;
import dev.workutadlc.module.Module;
import dev.workutadlc.module.ModuleTier;
import dev.workutadlc.module.setting.BooleanSetting;
import dev.workutadlc.module.setting.ModeSetting;
import dev.workutadlc.module.setting.MultiSelectSetting;
import dev.workutadlc.module.setting.NumberSetting;
import dev.workutadlc.render.EntityCache;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TridentItem;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Random;
import java.util.Set;

/**
 * Port of QuickClient AimBot: ballistic projectile aimbot for Bow, Crossbow and Trident with
 * smooth/snap silent rotations, charge prediction, auto shot and reachability checks.
 */
public final class AimBotModule extends Module {
    public enum Weapon {
        BOW(3.0f),
        CROSSBOW(3.15f),
        TRIDENT(2.5f);

        final float baseSpeed;

        Weapon(float baseSpeed) {
            this.baseSpeed = baseSpeed;
        }
    }

    public record AimSolution(
            List<Vec3> points,
            Vec3 hitPos,
            float yaw,
            float pitch,
            float timeTicks,
            boolean reachable
    ) {
    }

    private final ModeSetting rotationMode = addSetting(new ModeSetting(
            "Rotation Mode", "Smooth interpolates toward the ballistic solution; Snap locks instantly",
            List.of("Smooth", "Snap"), "Smooth"
    ));
    private final MultiSelectSetting weapons = addSetting(new MultiSelectSetting(
            "Weapon", "Projectile weapons used by AimBot",
            List.of("Bow", "Crossbow", "Trident"),
            Set.of("Bow", "Crossbow")
    ));
    private final NumberSetting detectionDistance = addSetting(new NumberSetting(
            "Detection Distance", "Maximum eye-to-eye target distance", 3.0, 50.0, 1.0, 15.0, "m"
    ));
    private final MultiSelectSetting targets = addSetting(new MultiSelectSetting(
            "Targets", "Entity groups pursued by AimBot",
            List.of("Players", "Mobs", "Friends"),
            Set.of("Players")
    ));
    private final BooleanSetting autoShot = addSetting(new BooleanSetting(
            "Auto Shot", "Automatically release/use the weapon once aim is ready", true
    ));
    private final NumberSetting waitTicks = addSetting(new NumberSetting(
            "Wait Ticks", "Minimum draw/charge ticks before auto shot", 3.0, 20.0, 1.0, 15.0, "t"
    ), autoShot::get);
    private final NumberSetting randomCharge = addSetting(new NumberSetting(
            "Random Charge", "Random extra draw ticks used to humanize charge timing", 0.0, 10.0, 1.0, 0.0, "t"
    ), autoShot::get);
    private final NumberSetting shotPause = addSetting(new NumberSetting(
            "Shot Pause", "Minimum delay between shots", 0.0, 5.0, 0.1, 0.0, "s"
    ), autoShot::get);
    private final NumberSetting aimBoundary = addSetting(new NumberSetting(
            "Aim Boundary", "Maximum allowed aim error while auto firing without Require Hit", 0.5, 4.0, 0.1, 1.5, "°"
    ), autoShot::get);
    private final BooleanSetting requireHit = addSetting(new BooleanSetting(
            "Require Hit", "Only auto fire when the simulated projectile path intersects the target", false
    ), autoShot::get);
    private final NumberSetting turnSpeed = addSetting(new NumberSetting(
            "Turn Speed", "Smooth rotation speed", 1.0, 20.0, 1.0, 10.0, ""
    ));

    private LivingEntity target;
    private AimSolution aim;
    private float silentYaw;
    private float silentPitch;
    private boolean silentActive;
    private int waitTicksCounter;
    private boolean pendingShot;
    private boolean pendingUseRelease;
    private int pendingStartTick = Integer.MIN_VALUE;
    private boolean releasedByModule;
    private long lastShotMs;
    private Integer randomChargeOffset;
    private final Random random = new Random();

    public AimBotModule() {
        super("aim_bot", "AimBot", "Ballistic Bow, Crossbow and Trident aimbot with auto shot",
                Category.COMBAT, Bind.NONE, false, ModuleTier.RAGE);
    }

    public ModeSetting getRotationModeSetting() {
        return rotationMode;
    }

    public MultiSelectSetting getWeaponSetting() {
        return weapons;
    }

    public MultiSelectSetting getTargetsSetting() {
        return targets;
    }

    public NumberSetting getDetectionDistanceSetting() {
        return detectionDistance;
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
        return isEnabled() ? target : null;
    }

    public AimSolution getActiveSolution() {
        return isEnabled() ? aim : null;
    }

    @Override
    protected void onDisable() {
        resetState();
    }

    private void resetState() {
        target = null;
        aim = null;
        silentActive = false;
        waitTicksCounter = 0;
        pendingShot = false;
        pendingUseRelease = false;
        pendingStartTick = Integer.MIN_VALUE;
        releasedByModule = false;
        lastShotMs = 0L;
        randomChargeOffset = null;
    }

    private Weapon weaponFor(LocalPlayer player) {
        if (player == null) {
            return null;
        }
        ItemStack stack = player.getMainHandItem();
        if (stack.getItem() instanceof BowItem) {
            return weapons.isSelected("Bow") ? Weapon.BOW : null;
        }
        if (stack.getItem() instanceof CrossbowItem) {
            return weapons.isSelected("Crossbow") ? Weapon.CROSSBOW : null;
        }
        if (stack.getItem() instanceof TridentItem) {
            return weapons.isSelected("Trident") ? Weapon.TRIDENT : null;
        }
        return null;
    }

    private static boolean isBowOrTrident(Weapon weapon) {
        return weapon == Weapon.BOW || weapon == Weapon.TRIDENT;
    }

    private boolean isWeaponReady(LocalPlayer player, Weapon weapon) {
        if (player == null || weapon == null) {
            return false;
        }
        ItemStack stack = player.getMainHandItem();
        return switch (weapon) {
            case BOW -> player.isUsingItem() && BowItem.getPowerForTime(player.getTicksUsingItem()) > 0.0f;
            case CROSSBOW -> CrossbowItem.isCharged(stack);
            case TRIDENT -> player.isUsingItem() && player.getTicksUsingItem() >= 10;
        };
    }

    private boolean isAimActive(LocalPlayer player, Weapon weapon, Minecraft mc) {
        if (player == null || weapon == null || target == null) {
            return false;
        }
        if (weapon == Weapon.CROSSBOW) {
            return CrossbowItem.isCharged(player.getMainHandItem());
        }
        return player.isUsingItem()
                || (mc.options != null && mc.options.keyUse.isDown())
                || waitTicksCounter > 0;
    }

    private boolean shouldApplyAim(Weapon weapon) {
        boolean snapOrCrossbow = rotationMode.is("Snap") || weapon == Weapon.CROSSBOW;
        return !snapOrCrossbow || waitTicksCounter > 0 || pendingShot || releasedByModule;
    }

    @Override
    public void onTick(Minecraft mc) {
        if (mc == null || mc.player == null || mc.level == null || mc.gameMode == null) {
            resetState();
            return;
        }
        LocalPlayer player = mc.player;
        Weapon weapon = weaponFor(player);
        if (weapon == null || !isWeaponReady(player, weapon)) {
            target = null;
            aim = null;
            silentActive = false;
            if (waitTicksCounter > 0) {
                waitTicksCounter--;
            }
            finishPendingShot(mc, player);
            return;
        }

        refreshAim(mc, player, 1.0f, weapon);
        if (isAimActive(player, weapon, mc)) {
            if (aim != null) {
                if (shouldApplyAim(weapon)) {
                    applyAimRotation(player, aim);
                }
                maybeAutoShot(mc, player, weapon);
            } else {
                silentActive = false;
            }
        } else {
            aim = null;
            silentActive = false;
        }
        if (waitTicksCounter > 0) {
            waitTicksCounter--;
        }
        finishPendingShot(mc, player);
    }

    /**
     * Called from MultiPlayerGameMode#releaseUsingItem before vanilla stops item use.
     * Returning true cancels the vanilla release so AimBot can fire on the next aimed tick.
     */
    public boolean onStopUsingItem(LocalPlayer player) {
        if (!isEnabled() || player == null) {
            return false;
        }
        Weapon weapon = weaponFor(player);
        if (!isBowOrTrident(weapon)) {
            return false;
        }
        if (releasedByModule) {
            return false;
        }
        if (pendingShot) {
            return true;
        }
        Minecraft mc = Minecraft.getInstance();
        refreshAim(mc, player, 1.0f, weapon);
        if (aim != null) {
            applyAimRotation(player, aim);
            startPendingShot(player, true);
            return true;
        }
        return false;
    }

    /**
     * Called from MultiPlayerGameMode#useItem before vanilla uses the item.
     * Returning true cancels the vanilla use so AimBot can fire the charged crossbow with aim applied.
     */
    public boolean onUseItem(LocalPlayer player, InteractionHand hand) {
        if (!isEnabled() || player == null || hand != InteractionHand.MAIN_HAND) {
            return false;
        }
        Weapon weapon = weaponFor(player);
        if (weapon != Weapon.CROSSBOW || !CrossbowItem.isCharged(player.getMainHandItem())) {
            return false;
        }
        if (releasedByModule) {
            return false;
        }
        if (pendingShot) {
            return true;
        }
        Minecraft mc = Minecraft.getInstance();
        refreshAim(mc, player, 1.0f, weapon);
        if (aim != null) {
            applyAimRotation(player, aim);
            startPendingShot(player, false);
            return true;
        }
        return false;
    }

    private void startPendingShot(LocalPlayer player, boolean useRelease) {
        pendingShot = true;
        pendingUseRelease = useRelease;
        pendingStartTick = player.tickCount;
        waitTicksCounter = Math.max(waitTicksCounter, 2);
    }

    private void finishPendingShot(Minecraft mc, LocalPlayer player) {
        if (!pendingShot) {
            return;
        }
        ItemStack main = player.getMainHandItem();
        boolean valid = pendingUseRelease
                ? (main.getItem() instanceof BowItem || main.getItem() instanceof TridentItem)
                : (main.getItem() instanceof CrossbowItem && CrossbowItem.isCharged(main));
        if (!valid) {
            pendingShot = false;
            pendingUseRelease = false;
            pendingStartTick = Integer.MIN_VALUE;
            return;
        }
        if (player.tickCount < pendingStartTick + 2) {
            if (aim != null) {
                applyAimRotation(player, aim);
            }
            return;
        }
        if (aim != null) {
            applyAimRotation(player, aim);
        }
        releasedByModule = true;
        try {
            if (pendingUseRelease) {
                mc.gameMode.releaseUsingItem(player);
            } else {
                mc.gameMode.useItem(player, InteractionHand.MAIN_HAND);
            }
        } finally {
            releasedByModule = false;
        }
        pendingShot = false;
        pendingUseRelease = false;
        lastShotMs = System.currentTimeMillis();
        randomChargeOffset = null;
        waitTicksCounter = Math.max(waitTicksCounter, 2);
    }

    private void maybeAutoShot(Minecraft mc, LocalPlayer player, Weapon weapon) {
        if (!autoShot.get() || aim == null || mc.gameMode == null || pendingShot) {
            return;
        }
        if (System.currentTimeMillis() - lastShotMs < (long) (shotPause.get() * 1000.0)) {
            return;
        }
        if (weapon != Weapon.CROSSBOW) {
            int needed = waitTicks.getInt() + randomChargeOffset();
            if (player.getTicksUsingItem() < Math.max(0, needed)) {
                return;
            }
            if (!requireHit.get()) {
                float boundary = aimBoundary.getFloat();
                float curYaw = silentActive ? silentYaw : player.getYRot();
                float curPitch = silentActive ? silentPitch : player.getXRot();
                if (Math.abs(Mth.wrapDegrees(curYaw - aim.yaw())) > boundary
                        || Math.abs(curPitch - aim.pitch()) > boundary) {
                    return;
                }
            }
            if (requireHit.get() && !aim.reachable()) {
                return;
            }
            if (weapon == Weapon.BOW && BowItem.getPowerForTime(player.getTicksUsingItem()) < 0.1f) {
                return;
            }
            startPendingShot(player, true);
        } else if (!requireHit.get() || aim.reachable()) {
            startPendingShot(player, false);
        }
    }

    private int randomChargeOffset() {
        int max = randomCharge.getInt();
        if (max <= 0) {
            return 0;
        }
        if (randomChargeOffset == null) {
            int value = (int) Math.round(random.nextGaussian() * (max / 2.0));
            randomChargeOffset = Mth.clamp(value, -max, max);
        }
        return randomChargeOffset;
    }

    private void applyAimRotation(LocalPlayer player, AimSolution solution) {
        if (solution == null) {
            return;
        }
        if (rotationMode.is("Snap")) {
            silentYaw = solution.yaw();
            silentPitch = solution.pitch();
            silentActive = true;
            return;
        }
        boolean wasActive = silentActive;
        float curYaw = wasActive ? silentYaw : player.getYRot();
        float curPitch = wasActive ? silentPitch : player.getXRot();
        float maxStep = Math.max(1.0f, turnSpeed.getFloat() * 6.0f);
        float dYaw = Mth.wrapDegrees(solution.yaw() - curYaw);
        float dPitch = solution.pitch() - curPitch;
        silentYaw = Mth.wrapDegrees(curYaw + Mth.clamp(dYaw, -maxStep, maxStep));
        silentPitch = Mth.clamp(curPitch + Mth.clamp(dPitch, -maxStep, maxStep), -90.0f, 90.0f);
        silentActive = true;
    }

    private void refreshAim(Minecraft mc, LocalPlayer player, float partial, Weapon weapon) {
        List<LivingEntity> candidates = collectTargets(mc, player);
        if (candidates.isEmpty()) {
            target = null;
            aim = null;
            return;
        }
        float curYaw = silentActive ? silentYaw : player.getYRot();
        float curPitch = silentActive ? silentPitch : player.getXRot();
        Vec3 eye = player.getEyePosition();
        candidates.sort(Comparator.comparingDouble(living -> angleScore(eye, curYaw, curPitch, living)));
        for (LivingEntity living : candidates) {
            AimSolution solution = computeSolution(mc, player, living, weapon, partial);
            if (solution != null && solution.reachable()) {
                target = living;
                aim = solution;
                return;
            }
        }
        target = null;
        aim = null;
    }

    private static double angleScore(Vec3 eye, float yaw, float pitch, LivingEntity living) {
        Vec3 point = new Vec3(living.getX(), living.getY() + living.getBbHeight() * 0.5, living.getZ());
        float[] angles = AimBotMath.angles(eye, point);
        double dYaw = Mth.wrapDegrees(angles[0] - yaw);
        double dPitch = angles[1] - pitch;
        return dYaw * dYaw + dPitch * dPitch;
    }

    private List<LivingEntity> collectTargets(Minecraft mc, LocalPlayer player) {
        List<LivingEntity> result = new ArrayList<>();
        if (mc.level == null) {
            return result;
        }
        EntityCache cache = EntityCache.getInstance();
        Iterable<? extends Entity> entities = cache.isValidFor(mc.level)
                ? cache.getLiving()
                : mc.level.entitiesForRendering();
        double maxDist = detectionDistance.get();
        Vec3 eye = player.getEyePosition();
        for (Entity entity : entities) {
            if (!(entity instanceof LivingEntity living) || !isValidTarget(player, living)) {
                continue;
            }
            if (eye.distanceTo(living.getEyePosition()) > maxDist) {
                continue;
            }
            result.add(living);
        }
        return result;
    }

    private boolean isValidTarget(LocalPlayer self, LivingEntity living) {
        if (living == null || living == self || living.isDeadOrDying() || !living.isAlive() || living.tickCount < 3) {
            return false;
        }
        if (living instanceof Player) {
            boolean friend = FriendManager.getInstance().isFriend(living);
            if (friend && !targets.isSelected("Friends")) {
                return false;
            }
            return targets.isSelected("Players");
        }
        return living instanceof Mob && targets.isSelected("Mobs");
    }

    private AimSolution computeSolution(
            Minecraft mc, LocalPlayer player, LivingEntity living, Weapon weapon, float partial
    ) {
        Vec3 eye = player.getEyePosition(partial);
        Vec3 aimPoint = living.getPosition(partial).add(0.0, living.getBbHeight() * 0.5, 0.0);
        Vec3 targetVel = new Vec3(
                living.getX() - living.xo,
                living.getY() - living.yo,
                living.getZ() - living.zo
        );
        double factor = targetSpeedFactor(living);
        if (factor != 1.0) {
            targetVel = new Vec3(targetVel.x * factor, targetVel.y, targetVel.z * factor);
        }
        Vec3 playerVel = playerVelocityFor(player, weapon);
        double speed = projectileSpeed(player, weapon);
        if (speed < 0.05) {
            return directSolution(mc, player, eye, aimPoint);
        }
        int leadTicks = weapon == Weapon.BOW && autoShot.get()
                ? Math.max(0, waitTicks.getInt() + randomChargeOffset() - player.getTicksUsingItem())
                : 0;
        Vec3 launchTarget = AimBotMath.leadPosition(aimPoint, targetVel, leadTicks);
        float[] angles = AimBotMath.solveAngles(eye, launchTarget, targetVel, playerVel, speed);
        if (angles == null) {
            return directSolution(mc, player, eye, aimPoint);
        }
        angles = AimBotMath.refineAngles(
                eye, angles[0], angles[1], speed, playerVel, launchTarget, targetVel
        );
        List<Vec3> points = simulateTrajectory(mc, player, eye, angles[0], angles[1], speed, playerVel);
        if (points.isEmpty()) {
            return null;
        }
        Vec3 hitPos = points.getLast();
        AimBotMath.SimHit sim = AimBotMath.simulateArrow(
                eye, angles[0], angles[1], speed, playerVel, launchTarget, targetVel
        );
        float time = sim != null ? leadTicks + sim.ticks() : 0.0f;
        boolean reachable = sim != null && pathIntersectsTarget(points, sim.target(), living);
        return new AimSolution(points, hitPos, angles[0], angles[1], time, reachable);
    }

    private static double targetSpeedFactor(LivingEntity living) {
        MobEffectInstance speed = living.getEffect(MobEffects.SPEED);
        MobEffectInstance slow = living.getEffect(MobEffects.SLOWNESS);
        return AimBotMath.potionSpeedFactor(
                speed != null, speed != null ? speed.getAmplifier() : 0,
                slow != null, slow != null ? slow.getAmplifier() : 0
        );
    }

    private static Vec3 playerVelocityFor(LocalPlayer player, Weapon weapon) {
        if (weapon == Weapon.CROSSBOW) {
            return Vec3.ZERO;
        }
        Vec3 vel = player.getDeltaMovement();
        return new Vec3(vel.x, player.onGround() ? 0.0 : vel.y, vel.z);
    }

    private double projectileSpeed(LocalPlayer player, Weapon weapon) {
        if (weapon != Weapon.BOW) {
            return weapon.baseSpeed;
        }
        int ticks = player.getTicksUsingItem();
        if (autoShot.get()) {
            int predicted = waitTicks.getInt() + randomChargeOffset();
            if (predicted > ticks) {
                ticks = predicted;
            }
        }
        float power = BowItem.getPowerForTime(ticks);
        return Math.max(0.05, power * weapon.baseSpeed);
    }

    private AimSolution directSolution(Minecraft mc, LocalPlayer player, Vec3 eye, Vec3 point) {
        float[] angles = AimBotMath.angles(eye, point);
        BlockHitResult hit = player.level().clip(new ClipContext(
                eye, point, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player
        ));
        boolean blocked = hit.getType() != HitResult.Type.MISS;
        Vec3 end = blocked ? hit.getLocation() : point;
        List<Vec3> points = new ArrayList<>(2);
        points.add(eye);
        points.add(end);
        return new AimSolution(points, end, angles[0], angles[1], 0.0f, !blocked);
    }

    private List<Vec3> simulateTrajectory(
            Minecraft mc, LocalPlayer player, Vec3 eye, float yaw, float pitch, double speed, Vec3 playerVel
    ) {
        List<Vec3> points = new ArrayList<>();
        Vec3 pos = eye;
        Vec3 velocity = Vec3.directionFromRotation(pitch, yaw).scale(speed).add(playerVel);
        for (int tick = 0; tick < 90; tick++) {
            points.add(pos);
            Vec3 next = pos.add(velocity);
            BlockHitResult hit = player.level().clip(new ClipContext(
                    pos, next, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player
            ));
            if (hit.getType() != HitResult.Type.MISS) {
                points.add(hit.getLocation());
                return points;
            }
            pos = next;
            velocity = velocity.scale(AimBotMath.DRAG).add(0.0, -AimBotMath.GRAVITY, 0.0);
            if (mc.level != null && pos.y < mc.level.getMinY()) {
                break;
            }
        }
        points.add(pos);
        return points;
    }

    private static boolean pathIntersectsTarget(List<Vec3> points, Vec3 simulatedTarget, LivingEntity target) {
        if (points == null || points.size() < 2 || simulatedTarget == null || target == null) {
            return false;
        }
        var box = target.getBoundingBox();
        Vec3 center = box.getCenter();
        var moved = box.move(simulatedTarget.subtract(center)).inflate(0.15);
        for (int i = 0; i < points.size() - 1; i++) {
            if (moved.clip(points.get(i), points.get(i + 1)).isPresent()) {
                return true;
            }
        }
        return false;
    }
}
