package dev.workutadlc.module.impl;

import dev.workutadlc.bind.Bind;
import dev.workutadlc.event.MovementInput;
import dev.workutadlc.module.Category;
import dev.workutadlc.module.Module;
import dev.workutadlc.module.ModuleTier;
import dev.workutadlc.module.setting.ModeSetting;
import dev.workutadlc.util.ElapsedTimer;
import dev.workutadlc.util.SilentPacketSender;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundDisconnectPacket;
import net.minecraft.network.protocol.game.ClientboundLoginPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundRespawnPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * Player module: prevents fall damage using packet spoofing / elytra-glide spoofing profiles.
 */
public final class NoFallModule extends Module {
    private static final String MODE_GRIM_72 = "Grim 72";
    private static final String MODE_GRIM_73 = "Grim 73";
    private static final String MODE_REALLY_WORLD = "ReallyWorld";
    private static final String MODE_FUNTIME = "FunTime";

    private static final double FALL_FLAG_DISTANCE = 3.0;
    private static final long ELYTRA_GLIDE_DELAY_MS = 200L;
    private static final long FALL_COMBO_TIMEOUT_MS = 300L;
    private static final int POSITION_COUNTDOWN = 2;

    private final ModeSetting mode = addSetting(new ModeSetting(
            "Mode", "Fall damage bypass mode",
            List.of(MODE_GRIM_72, MODE_GRIM_73, MODE_REALLY_WORLD, MODE_FUNTIME),
            MODE_GRIM_72
    ));

    private final ElapsedTimer fallTimer = new ElapsedTimer();
    private final ElapsedTimer elytraGlideTimer = new ElapsedTimer();

    /** Tick countdown set on server position correction (Grim 73 / ReallyWorld / FunTime). */
    private volatile int grimCountdown;
    /** Tick countdown set on server position correction (Grim 72). */
    private volatile int grim72Countdown;
    /** Fall distance flag (&gt; 3 blocks) used by the outgoing packet hook. */
    private volatile boolean fallFlag;
    /** True between the silent ground-status packet and the server position correction. */
    private volatile boolean fallTimerActive;
    /** One-shot jump pulse used by the ReallyWorld movement input correction. */
    private boolean jumpPulseConsumed;
    /** Tick until which the ReallyWorld jump pulse is suppressed. */
    private int jumpCooldownTick;

    /**
     * Lightweight local fallback for Dimasik's TickRateScale base scale (0.5x while {@link #grimCountdown == 2}).
     * WorkutaDLC has no global tick-rate override service, so this value is only tracked here.
     */
    private volatile float tickRateScale = 1.0f;
    private boolean tickScaleActive;

    public NoFallModule() {
        super("no_fall", "NoFall", "Prevents fall damage via packet and elytra spoofing profiles",
                Category.PLAYER, Bind.NONE, false, ModuleTier.RAGE);
    }

    /**
     * Legacy helper kept for existing tests/callers.
     */
    public static boolean shouldTriggerNoFall(
            double fallDistance,
            double triggerDist,
            boolean onGround,
            boolean inWater,
            boolean isFallFlying,
            boolean ignoreElytra
    ) {
        if (onGround || inWater || (ignoreElytra && isFallFlying)) {
            return false;
        }
        return fallDistance >= triggerDist;
    }

    @Override
    protected void onEnable() {
        resetState();
        Minecraft mc = Minecraft.getInstance();
        if (MODE_REALLY_WORLD.equals(mode.get()) && mc != null && mc.player != null && !hasWorkingElytra(mc.player)) {
            mc.player.sendSystemMessage(Component.literal("NoFall ReallyWorld: working elytra required"));
        }
    }

    @Override
    protected void onDisable() {
        resetState();
    }

    public void resetState() {
        disableTickScale();
        grimCountdown = 0;
        grim72Countdown = 0;
        fallFlag = false;
        fallTimerActive = false;
        jumpPulseConsumed = false;
        jumpCooldownTick = 0;
    }

    /**
     * Fallback tick scale requested by the Grim 72/73 timing window (1.0 or 0.5).
     */
    public float getTickRateScale() {
        return tickRateScale;
    }

    private void disableTickScale() {
        if (tickScaleActive) {
            tickRateScale = 1.0f;
            tickScaleActive = false;
        }
    }

    private void enableHalfTickScale() {
        tickRateScale = 0.5f;
        tickScaleActive = true;
    }

    @Override
    public void onTick(Minecraft mc) {
        if (mc == null || mc.player == null || mc.level == null) {
            resetState();
            return;
        }
        LocalPlayer player = mc.player;
        if (MODE_REALLY_WORLD.equals(mode.get())) {
            disableTickScale();
            fallTimerActive = false;
            fallFlag = false;
            grimCountdown = 0;
            grim72Countdown = 0;
            if (player.onGround()) {
                jumpPulseConsumed = false;
                jumpCooldownTick = 0;
            }
            return;
        }

        jumpPulseConsumed = false;
        jumpCooldownTick = 0;
        if (!isGrim73OrFunTime()) {
            disableTickScale();
        }

        if (MODE_GRIM_72.equals(mode.get())) {
            fallFlag = player.fallDistance > FALL_FLAG_DISTANCE;
            if (grim72Countdown > 0) {
                grim72Countdown--;
            }
            if (fallFlag && !player.onGround() && wouldLandNextTick(player) && elytraGlideTimer.hasElapsed(ELYTRA_GLIDE_DELAY_MS)) {
                SilentPacketSender.sendSilently(new ServerboundPlayerCommandPacket(
                        player, ServerboundPlayerCommandPacket.Action.START_FALL_FLYING));
                SilentPacketSender.sendSilently(new ServerboundPlayerCommandPacket(
                        player, ServerboundPlayerCommandPacket.Action.START_FALL_FLYING));
                elytraGlideTimer.reset();
                fallTimerActive = true;
                fallTimer.reset();
            }
            if (fallTimer.hasElapsed(FALL_COMBO_TIMEOUT_MS)) {
                fallTimerActive = false;
                grim72Countdown = 0;
            }
        }

        if (isGrim73OrFunTime()) {
            fallFlag = player.fallDistance > FALL_FLAG_DISTANCE;
            if (grimCountdown == 2) {
                enableHalfTickScale();
            }
            if (grimCountdown <= 1) {
                disableTickScale();
            }
            if (grimCountdown > 0) {
                grimCountdown--;
            }
            if (fallTimer.hasElapsed(FALL_COMBO_TIMEOUT_MS)) {
                fallTimerActive = false;
                grimCountdown = 0;
            }
        }
    }

    @Override
    public boolean onPacketSend(Packet<?> packet) {
        if (isGrim73OrFunTime()
                && packet instanceof ServerboundMovePlayerPacket movePacket
                && fallFlag
                && movePacket.isOnGround()
                && grimCountdown == 0) {
            SilentPacketSender.sendSilently(new ServerboundMovePlayerPacket.StatusOnly(true, false));
            fallTimer.reset();
            fallTimerActive = true;
        }
        return false;
    }

    @Override
    public boolean onPacketReceive(Packet<?> packet) {
        if (packet instanceof ClientboundLoginPacket
                || packet instanceof ClientboundDisconnectPacket
                || packet instanceof ClientboundRespawnPacket) {
            resetState();
        }
        if (packet instanceof ClientboundPlayerPositionPacket && fallTimerActive) {
            if (MODE_GRIM_72.equals(mode.get())) {
                grim72Countdown = POSITION_COUNTDOWN;
            } else if (isGrim73OrFunTime()) {
                grimCountdown = POSITION_COUNTDOWN;
            }
            fallTimerActive = false;
        }
        return false;
    }

    @Override
    public void onMovementInput(MovementInput input) {
        if (input == null) {
            return;
        }
        String currentMode = mode.get();

        // MovementInputEvent (pre-correction) listeners.
        if (!MODE_REALLY_WORLD.equals(currentMode)) {
            if (isFunTimeFalling()) {
                input.zeroMovement(false);
            }
            if (MODE_GRIM_72.equals(currentMode)) {
                if (fallTimerActive) {
                    input.setJumping(false);
                }
                if (grim72Countdown == 2) {
                    input.setJumping(false);
                }
                if (grim72Countdown == 1) {
                    input.setJumping(true);
                }
            } else {
                if (fallTimerActive) {
                    input.setJumping(false);
                }
                if (grimCountdown == 2) {
                    input.setJumping(false);
                }
                if (grimCountdown == 1) {
                    input.setJumping(true);
                }
            }
        }

        // MovementInputEvent.AfterCorrection listeners.
        if (MODE_REALLY_WORLD.equals(currentMode)) {
            applyReallyWorldJump(input);
        }
        if (isFunTimeFalling()) {
            input.zeroMovement(grimCountdown == 1);
        }
    }

    /**
     * ReallyWorld jump pulse: presses jump for a single tick while falling (unless the player is already
     * holding jump or a cooldown/pulse was already consumed).
     */
    private void applyReallyWorldJump(MovementInput input) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null || mc.level == null) {
            return;
        }
        LocalPlayer player = mc.player;
        if (jumpPulseConsumed) {
            input.setJumping(false);
            jumpPulseConsumed = false;
            return;
        }
        if (!player.onGround()
                && !player.isFallFlying()
                && !player.isPassenger()
                && !player.getAbilities().flying
                && !player.isInWater()
                && !player.isInLava()
                && !player.onClimbable()
                && !player.hasEffect(MobEffects.LEVITATION)
                && !(player.getDeltaMovement().y >= 0.0)
                && player.tickCount >= jumpCooldownTick
                && hasWorkingElytra(player)) {
            if (player.input != null && player.input.keyPresses.jump()) {
                input.setJumping(false);
            } else {
                input.setJumping(true);
                jumpPulseConsumed = true;
                jumpCooldownTick = player.tickCount + 2;
            }
        }
    }

    private boolean isFunTimeFalling() {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null || !MODE_FUNTIME.equals(mode.get())) {
            return false;
        }
        LocalPlayer player = mc.player;
        return !player.onGround()
                && player.fallDistance > 0.0
                && player.getDeltaMovement().y < 0.0
                && !player.isFallFlying()
                && !player.isInWater()
                && !player.isInLava()
                && !player.isPassenger()
                && !player.getAbilities().flying;
    }

    private boolean isGrim73OrFunTime() {
        return mode.is(MODE_GRIM_73) || mode.is(MODE_FUNTIME);
    }

    private static boolean hasWorkingElytra(LocalPlayer player) {
        ItemStack chest = player.getItemBySlot(EquipmentSlot.CHEST);
        return chest.is(Items.ELYTRA) && chest.getDamageValue() < chest.getMaxDamage() - 1;
    }

    /**
     * Lightweight approximation of Dimasik's {@code SimulatedPlayer.В(1).аН}: predicts whether the player
     * will collide with the ground during the next tick after gravity is applied.
     * (Elytra glide is intentionally not simulated; callers only use this while falling.)
     */
    private static boolean wouldLandNextTick(LocalPlayer player) {
        if (player.onGround()) {
            return true;
        }
        Vec3 motion = player.getDeltaMovement();
        if (motion.y >= 0.0) {
            return false;
        }
        double nextY = (motion.y - 0.08) * 0.98;
        AABB swept = player.getBoundingBox().move(0.0, nextY, 0.0);
        return !player.level().noCollision(player, swept);
    }
}
