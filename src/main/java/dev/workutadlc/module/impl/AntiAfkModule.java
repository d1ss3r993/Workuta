package dev.workutadlc.module.impl;

import dev.workutadlc.bind.Bind;
import dev.workutadlc.module.Category;
import dev.workutadlc.module.Module;
import dev.workutadlc.module.ModuleManager;
import dev.workutadlc.module.setting.BooleanSetting;
import dev.workutadlc.module.setting.MultiSelectSetting;
import dev.workutadlc.module.setting.NumberSetting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Misc module: performs subtle periodic idle actions to prevent AFK server kicks.
 */
public final class AntiAfkModule extends Module {
    private final NumberSetting interval = addSetting(new NumberSetting(
            "Interval", "Base seconds between AFK actions", 10.0, 120.0, 5.0, 35.0, "s"
    ));
    private final MultiSelectSetting actions = addSetting(new MultiSelectSetting(
            "Actions", "Select enabled AntiAFK movements",
            List.of("Jump", "Sneak", "Swing", "Rotate", "Strafe"),
            Set.of("Jump", "Swing", "Rotate")
    ));
    private final BooleanSetting onlyWhenIdle = addSetting(new BooleanSetting(
            "Only When Idle", "Reset timer whenever you move or look manually", true
    ));

    private long nextActionAtMs;
    private double lastX, lastY, lastZ;
    private float lastYaw, lastPitch;
    private boolean posInit;

    private boolean jumpPulse;
    private int sneakTicks;
    private int strafeTicks;
    private float strafeDir;
    private final List<String> poolBuf = new ArrayList<>(6);

    public AntiAfkModule() {
        super("anti_afk", "AntiAFK", "Performs periodic subtle actions to avoid AFK kicks",
                Category.MISC, Bind.NONE, false);
    }

    public static long computeNextIntervalMs(double intervalSec, double random01) {
        double clampedSec = Mth.clamp(intervalSec, 5.0, 180.0);
        double jitter = 0.85 + Mth.clamp(random01, 0.0, 1.0) * 0.30;
        return Math.round(clampedSec * 1000.0 * jitter);
    }

    public boolean consumeJumpPulse() {
        if (!isEnabled() || !jumpPulse) {
            return false;
        }
        jumpPulse = false;
        return true;
    }

    public boolean shouldHoldSneak() {
        return isEnabled() && sneakTicks > 0;
    }

    public float getStrafeImpulse() {
        return (isEnabled() && strafeTicks > 0) ? strafeDir : 0.0f;
    }

    @Override
    protected void onEnable() {
        posInit = false;
        jumpPulse = false;
        sneakTicks = 0;
        strafeTicks = 0;
        nextActionAtMs = System.currentTimeMillis()
                + computeNextIntervalMs(interval.get(), ThreadLocalRandom.current().nextDouble());
    }

    @Override
    protected void onDisable() {
        posInit = false;
        jumpPulse = false;
        sneakTicks = 0;
        strafeTicks = 0;
    }

    @Override
    public void onTick(Minecraft mc) {
        if (sneakTicks > 0) sneakTicks--;
        if (strafeTicks > 0) strafeTicks--;
        jumpPulse = false;

        if (mc == null || mc.player == null || mc.level == null) {
            posInit = false;
            return;
        }
        LocalPlayer player = mc.player;
        FreecamModule freecam = ModuleManager.getInstance().getFreecam();
        if (!player.isAlive() || (freecam != null && freecam.isEnabled())) {
            return;
        }

        long now = System.currentTimeMillis();
        boolean manualInput = player.input != null && player.input.getMoveVector().lengthSquared() > 0.01f
                && strafeTicks == 0;
        double dPosSq = posInit ? player.distanceToSqr(lastX, lastY, lastZ) : 0.0;
        boolean manualRot = posInit && (Math.abs(Mth.wrapDegrees(player.getYRot() - lastYaw)) > 1.5f
                || Math.abs(player.getXRot() - lastPitch) > 1.5f);
        lastX = player.getX();
        lastY = player.getY();
        lastZ = player.getZ();
        lastYaw = player.getYRot();
        lastPitch = player.getXRot();
        posInit = true;

        if (onlyWhenIdle.get() && (manualInput || manualRot || (dPosSq > 0.04 && strafeTicks == 0))) {
            nextActionAtMs = now + computeNextIntervalMs(interval.get(), ThreadLocalRandom.current().nextDouble());
            return;
        }

        if (now < nextActionAtMs || Module.isScreenBlocking(mc, false)) {
            return;
        }
        nextActionAtMs = now + computeNextIntervalMs(interval.get(), ThreadLocalRandom.current().nextDouble());

        poolBuf.clear();
        for (String opt : List.of("Jump", "Sneak", "Swing", "Rotate", "Strafe")) {
            if (actions.isSelected(opt)) {
                poolBuf.add(opt);
            }
        }
        if (poolBuf.isEmpty()) {
            return;
        }
        ThreadLocalRandom rng = ThreadLocalRandom.current();
        String picked = poolBuf.get(rng.nextInt(poolBuf.size()));
        switch (picked) {
            case "Jump" -> {
                if (player.onGround()) {
                    jumpPulse = true;
                }
            }
            case "Sneak" -> sneakTicks = 4;
            case "Swing" -> player.swing(InteractionHand.MAIN_HAND,
                    player.getMainHandItem().getAttackAnimation(), false);
            case "Rotate" -> {
                float dyaw = (float) rng.nextDouble(-14.0, 14.0);
                float dpitch = (float) rng.nextDouble(-4.0, 4.0);
                player.setYRot(player.getYRot() + dyaw);
                player.setXRot(Mth.clamp(player.getXRot() + dpitch, -85.0f, 85.0f));
                lastYaw = player.getYRot();
                lastPitch = player.getXRot();
            }
            case "Strafe" -> {
                strafeTicks = 4;
                strafeDir = rng.nextBoolean() ? 0.65f : -0.65f;
            }
            default -> {
            }
        }
    }
}
