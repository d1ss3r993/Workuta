package dev.workutadlc.module.impl;

import dev.workutadlc.bind.Bind;
import dev.workutadlc.event.FireworkBoostEvent;
import dev.workutadlc.event.PlayerSync;
import dev.workutadlc.module.Category;
import dev.workutadlc.module.Module;
import dev.workutadlc.module.ModuleTier;
import dev.workutadlc.module.setting.BooleanSetting;
import dev.workutadlc.module.setting.ModeSetting;
import dev.workutadlc.module.setting.NumberSetting;
import dev.workutadlc.render.PulseDrawContext;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.Packet;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * Port of Dimasik's ElytraBooster: enhances firework acceleration while gliding.
 * Modes: ReallyWorld (prediction replacement), GroundedGrim (movement controller),
 * BravoHvH (angle table boosts), Custom (per-axis 5-degree range sliders).
 */
public final class ElytraBoosterModule extends Module {
    private static final String MODE_REALLY_WORLD = "ReallyWorld";
    private static final String MODE_GROUNDED_GRIM = "GroundedGrim";
    private static final String MODE_BRAVO = "BravoHvH";
    private static final String MODE_CUSTOM = "Custom";
    private static final float ANTI_TARGET_PITCH = -59.0F;
    private static final float YAW_STEP = 75.0F;
    private static final float PITCH_STEP = 45.0F;

    private final ModeSetting mode = addSetting(new ModeSetting(
            "Mode", "Elytra booster profile",
            List.of(MODE_REALLY_WORLD, MODE_GROUNDED_GRIM, MODE_BRAVO, MODE_CUSTOM), MODE_REALLY_WORLD
    ));
    private final BooleanSetting antiTarget = addSetting(new BooleanSetting(
            "Anti-Target", "Hold -59 pitch while gliding in ReallyWorld mode", false
    ), () -> mode.is(MODE_REALLY_WORLD));
    private final BooleanSetting displayCurrentRotation = addSetting(new BooleanSetting(
            "Display Current Rotation", "Draw current wrapped yaw/pitch on HUD", false
    ));
    private final BooleanSetting workInGui = addSetting(new BooleanSetting(
            "Work In GUI", "Keep booster active while non-text GUI screens are open", true
    ));

    private final NumberSetting x0 = axisX("X 0-5", 1.5);
    private final NumberSetting x5 = axisX("X 5-10", 1.5);
    private final NumberSetting x10 = axisX("X 10-15", 1.5);
    private final NumberSetting x15 = axisX("X 15-20", 1.5);
    private final NumberSetting x20 = axisX("X 20-25", 1.5);
    private final NumberSetting x25 = axisX("X 25-30", 1.5);
    private final NumberSetting x30 = axisX("X 30-35", 1.5);
    private final NumberSetting x35 = axisX("X 35-40", 1.5);
    private final NumberSetting x40 = axisX("X 40-45", 1.5);
    private final NumberSetting y0 = axisY("Y 0-5", 1.5);
    private final NumberSetting y5 = axisY("Y 5-10", 1.5);
    private final NumberSetting y10 = axisY("Y 10-15", 1.5);
    private final NumberSetting y15 = axisY("Y 15-20", 1.5);
    private final NumberSetting y20 = axisY("Y 20-25", 1.5);
    private final NumberSetting y25 = axisY("Y 25-30", 1.5);
    private final NumberSetting y30 = axisY("Y 30-35", 1.5);
    private final NumberSetting y35 = axisY("Y 35-40", 1.5);
    private final NumberSetting y40 = axisY("Y 40-45", 1.5);

    private final ElytraBoosterPredictor predictor = new ElytraBoosterPredictor();
    private final ElytraBoosterController controller = new ElytraBoosterController();

    private boolean silentRotationActive;
    private float silentYaw;
    private float silentPitch;
    private boolean rotationInitialized;

    public ElytraBoosterModule() {
        super("elytra_booster", "ElytraBooster", "Enhances firework acceleration while flying with elytra",
                Category.MOVEMENT, Bind.NONE, false, ModuleTier.RAGE);
    }

    private NumberSetting axisX(String name, double def) {
        return (NumberSetting) addSetting(new NumberSetting(name, "Custom X/Z boost for this angle range", 1.5, 2.5, 0.01, def, ""),
                () -> mode.is(MODE_CUSTOM));
    }

    private NumberSetting axisY(String name, double def) {
        return (NumberSetting) addSetting(new NumberSetting(name, "Custom Y boost for this angle range", 1.5, 2.5, 0.01, def, ""),
                () -> mode.is(MODE_CUSTOM));
    }

    private static float wrap180(float angle) {
        float wrapped = angle % 180.0F;
        if (wrapped > 90.0F) {
            wrapped -= 180.0F;
        } else if (wrapped < -90.0F) {
            wrapped += 180.0F;
        }
        return wrapped;
    }

    private static float folded(float wrapped) {
        float abs = Math.abs(wrapped);
        return abs > 45.0F ? 90.0F - abs : abs;
    }

    private static float pickAxis(NumberSetting[] settings, float absYaw, float absPitch) {
        if (absYaw <= 5.0F && absPitch <= 5.0F) return settings[0].getFloat();
        if (absYaw <= 10.0F && absPitch <= 10.0F) return settings[1].getFloat();
        if (absYaw <= 15.0F && absPitch <= 15.0F) return settings[2].getFloat();
        if (absYaw <= 20.0F && absPitch <= 20.0F) return settings[3].getFloat();
        if (absYaw <= 25.0F && absPitch <= 25.0F) return settings[4].getFloat();
        if (absYaw <= 30.0F && absPitch <= 30.0F) return settings[5].getFloat();
        if (absYaw <= 35.0F && absPitch <= 35.0F) return settings[6].getFloat();
        if (absYaw <= 40.0F && absPitch <= 40.0F) return settings[7].getFloat();
        return settings[8].getFloat();
    }

    private static float pickY(NumberSetting[] settings, float absPitch) {
        if (absPitch <= 5.0F) return settings[0].getFloat();
        if (absPitch <= 10.0F) return settings[1].getFloat();
        if (absPitch <= 15.0F) return settings[2].getFloat();
        if (absPitch <= 20.0F) return settings[3].getFloat();
        if (absPitch <= 25.0F) return settings[4].getFloat();
        if (absPitch <= 30.0F) return settings[5].getFloat();
        if (absPitch <= 35.0F) return settings[6].getFloat();
        if (absPitch <= 40.0F) return settings[7].getFloat();
        return settings[8].getFloat();
    }

    public static float[] computeTableBoosts(String mode, float yaw, float pitch) {
        float wrappedYaw = folded(wrap180(yaw));
        float wrappedPitch = folded(wrap180(pitch));
        float bx = 1.5F;
        float by = 1.5F;
        if (MODE_BRAVO.equals(mode)) {
            if (wrappedYaw <= 5.0F && wrappedPitch <= 5.0F) bx = 1.64F;
            else if (wrappedYaw <= 10.0F && wrappedPitch <= 10.0F) bx = 1.67F;
            else if (wrappedYaw <= 15.0F && wrappedPitch <= 15.0F) bx = 1.68F;
            else if (wrappedYaw <= 20.0F && wrappedPitch <= 20.0F) bx = 1.73F;
            else if (wrappedYaw <= 25.0F && wrappedPitch <= 25.0F) bx = 1.77F;
            else if (wrappedYaw <= 30.0F && wrappedPitch <= 30.0F) bx = 1.87F;
            else if (wrappedYaw <= 35.0F && wrappedPitch <= 35.0F) bx = 2.01F;
            else bx = 2.05F;

            if (wrappedPitch <= 5.0F) by = 1.65F;
            else if (wrappedPitch <= 10.0F) by = 1.70F;
            else if (wrappedPitch <= 15.0F) by = 1.71F;
            else if (wrappedPitch <= 20.0F) by = 1.74F;
            else if (wrappedPitch <= 25.0F) by = 1.79F;
            else if (wrappedPitch <= 30.0F) by = 1.91F;
            else if (wrappedPitch <= 35.0F) by = 2.01F;
            else by = 2.02F;
        }
        return new float[]{bx, by};
    }

    public void handleFireworkBoost(FireworkBoostEvent event) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) {
            return;
        }
        if (mode.is(MODE_GROUNDED_GRIM)) {
            controller.onFireworkBoost(event);
        } else if (mode.is(MODE_REALLY_WORLD)) {
            if (event.getEntity() == player && !player.isInWater()) {
                predictor.onFireworkBoost(event, player);
            }
        } else {
            float wrappedYaw = folded(wrap180(player.getYRot()));
            float wrappedPitch = folded(wrap180(player.getXRot()));
            float bx = 1.5F;
            float by = 1.5F;
            if (mode.is(MODE_BRAVO)) {
                float[] table = computeTableBoosts(MODE_BRAVO, player.getYRot(), player.getXRot());
                bx = table[0];
                by = table[1];
            } else if (mode.is(MODE_CUSTOM)) {
                bx = pickAxis(new NumberSetting[]{x0, x5, x10, x15, x20, x25, x30, x35, x40}, wrappedYaw, wrappedPitch);
                by = pickY(new NumberSetting[]{y0, y5, y10, y15, y20, y25, y30, y35, y40}, wrappedPitch);
                if (by > bx) {
                    bx = by;
                }
            }
            event.setBoostX(bx);
            event.setBoostY(by);
            event.setBoostZ(bx);
        }
    }

    public Vec3 handleGlidingVelocity(Vec3 currentVelocity) {
        if (!isEnabled()) {
            return currentVelocity;
        }
        if (mode.is(MODE_GROUNDED_GRIM)) {
            return controller.onGlidingVelocity(currentVelocity);
        }
        LocalPlayer player = Minecraft.getInstance().player;
        if (mode.is(MODE_REALLY_WORLD) && player != null) {
            return predictor.onGlidingVelocity(currentVelocity, player);
        }
        return currentVelocity;
    }

    @Override
    protected void onEnable() {
        predictor.reset();
        controller.reset();
        resetSilentRotation();
    }

    @Override
    protected void onDisable() {
        predictor.reset();
        controller.reset();
        resetSilentRotation();
    }

    private void resetSilentRotation() {
        silentRotationActive = false;
        rotationInitialized = false;
        silentYaw = 0.0F;
        silentPitch = 0.0F;
    }

    private boolean antiTargetActive(LocalPlayer player) {
        return antiTarget.get() && mode.is(MODE_REALLY_WORLD) && player != null && player.isFallFlying();
    }

    private void updateAntiTargetRotation(LocalPlayer player) {
        if (!antiTargetActive(player)) {
            silentRotationActive = false;
            rotationInitialized = false;
            return;
        }
        if (!rotationInitialized) {
            silentYaw = player.getYRot();
            silentPitch = player.getXRot();
            rotationInitialized = true;
        }
        float desiredYaw = player.getYRot();
        float desiredPitch = ANTI_TARGET_PITCH;
        float yawDelta = Mth.wrapDegrees(desiredYaw - silentYaw);
        float pitchDelta = desiredPitch - silentPitch;
        silentYaw = silentYaw + Mth.clamp(yawDelta, -YAW_STEP, YAW_STEP);
        silentPitch = Mth.clamp(silentPitch + Mth.clamp(pitchDelta, -PITCH_STEP, PITCH_STEP), -90.0F, 90.0F);
        silentRotationActive = true;
    }

    public boolean isSilentRotationActive() {
        return isEnabled() && silentRotationActive;
    }

    public float getSilentYaw() {
        return silentYaw;
    }

    public float getSilentPitch() {
        return silentPitch;
    }

    @Override
    public void onTick(Minecraft mc) {
        if (mc != null && Module.isScreenBlocking(mc, workInGui.get())) {
            silentRotationActive = false;
            return;
        }
        LocalPlayer player = mc != null ? mc.player : null;
        if (mode.is(MODE_GROUNDED_GRIM)) {
            controller.onPlayerTick();
        } else {
            controller.reset();
        }
        updateAntiTargetRotation(player);
        if (mode.is(MODE_REALLY_WORLD) && player != null && mc.level != null && player.isFallFlying()) {
            predictor.trackPlayer(player);
        } else {
            predictor.reset();
        }
    }

    @Override
    public boolean onPacketSend(Packet<?> packet) {
        if (mode.is(MODE_GROUNDED_GRIM)) {
            controller.onPacketSend(packet);
        }
        return false;
    }

    @Override
    public boolean onPacketReceive(Packet<?> packet) {
        if (mode.is(MODE_GROUNDED_GRIM)) {
            controller.onPacketReceive(packet);
        }
        return false;
    }

    @Override
    public void onSyncPosition(LocalPlayer player, PlayerSync sync) {
        if (antiTargetActive(player)) {
            updateAntiTargetRotation(player);
            sync.setYaw(player.getYRot());
            sync.setPitch(player.getXRot());
        }
    }

    @Override
    public void onSyncPositionPost(LocalPlayer player, PlayerSync sync, boolean positionMatched) {
        if (mode.is(MODE_REALLY_WORLD) && player != null && !sync.isCancelled()) {
            predictor.onSyncPost(player, player.position(), true, positionMatched, true);
        }
    }

    @Override
    public void onHudRender(PulseDrawContext ctx, DeltaTracker deltaTracker, float dt) {
        if (!displayCurrentRotation.get()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc != null ? mc.player : null;
        if (player == null || mc.level == null || ctx == null) {
            return;
        }
        int yaw = (int) wrap180(player.getYRot());
        int pitch = (int) wrap180(player.getXRot());
        float cx = ctx.getLogicalWidth() * 0.5f;
        float cy = ctx.getLogicalHeight() * 0.5f;
        int color = 0xFFEBEBEB;
        ctx.drawCenteredText("Yaw: " + yaw + "\u00b0", cx, cy + 40.0f, 7.0f, color, false);
        ctx.drawCenteredText("Pitch: " + pitch + "\u00b0", cx, cy + 56.0f, 7.0f, color, false);
    }

    public ModeSetting getModeSetting() {
        return mode;
    }
}
