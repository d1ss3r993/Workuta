package dev.workutadlc.module.impl;

import dev.workutadlc.bind.Bind;
import dev.workutadlc.module.Category;
import dev.workutadlc.module.Module;
import dev.workutadlc.module.ModuleManager;
import dev.workutadlc.module.ModuleTier;
import dev.workutadlc.module.setting.BooleanSetting;
import dev.workutadlc.module.setting.ModeSetting;
import dev.workutadlc.module.setting.NumberSetting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * Movement module (Rage): redirects horizontal momentum smoothly in mid-air or continuously toward movement input.
 */
public final class StrafeModule extends Module {
    private final ModeSetting mode = addSetting(new ModeSetting(
            "Mode", "Where directional strafing applies", List.of("Air", "Full", "Matrix"), "Air"
    ));
    private final NumberSetting strength = addSetting(new NumberSetting(
            "Strength", "Directional velocity blend strength per tick", 0.1, 1.0, 0.05, 0.85, "x"
    ));
    private final NumberSetting speed = addSetting(new NumberSetting(
            "Speed", "Horizontal air speed multiplier", 1.0, 1.35, 0.01, 1.04, "x"
    ));
    private final BooleanSetting autoJump = addSetting(new BooleanSetting(
            "Auto Jump", "Automatically jump while holding movement keys", false
    ));
    private final BooleanSetting pauseInLiquid = addSetting(new BooleanSetting(
            "Pause In Liquid", "Disable strafe redirection in water or lava", true
    ));

    public StrafeModule() {
        super("strafe", "Strafe", "Smooth mid-air and ground directional strafing",
                Category.MOVEMENT, Bind.NONE, false, ModuleTier.RAGE);
    }

    public static double[] computeStrafeVelocity(
            double curVx,
            double curVz,
            float moveForward,
            float moveStrafe,
            float yawDeg,
            float strengthFactor,
            double speedMul,
            double minBaseSpeed
    ) {
        double inputLen = Math.hypot(moveForward, moveStrafe);
        if (inputLen < 1e-4) {
            return new double[]{curVx, curVz};
        }
        double curSpeed = Math.hypot(curVx, curVz);
        double targetSpeed = Math.max(curSpeed, minBaseSpeed) * Math.max(1.0, speedMul);
        double yawRad = Math.toRadians(yawDeg);
        double fwdX = -Math.sin(yawRad);
        double fwdZ = Math.cos(yawRad);
        double leftX = Math.cos(yawRad);
        double leftZ = Math.sin(yawRad);

        double normFwd = moveForward / inputLen;
        double normStrafe = moveStrafe / inputLen;
        double dirX = fwdX * normFwd + leftX * normStrafe;
        double dirZ = fwdZ * normFwd + leftZ * normStrafe;
        double dirLen = Math.hypot(dirX, dirZ);
        if (dirLen < 1e-6) {
            return new double[]{curVx, curVz};
        }
        dirX /= dirLen;
        dirZ /= dirLen;

        double desVx = dirX * targetSpeed;
        double desVz = dirZ * targetSpeed;
        float k = Mth.clamp(strengthFactor, 0.05f, 1.0f);
        return new double[]{
                Mth.lerp(k, curVx, desVx),
                Mth.lerp(k, curVz, desVz)
        };
    }

    public boolean shouldAutoJump() {
        if (!isEnabled() || !autoJump.get()) {
            return false;
        }
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc != null ? mc.player : null;
        if (p == null || !p.onGround() || p.isShiftKeyDown()) {
            return false;
        }
        if (pauseInLiquid.get() && (p.isInWater() || p.isInLava())) {
            return false;
        }
        return p.input != null && p.input.getMoveVector().lengthSquared() > 0.01f;
    }

    @Override
    public void onTick(Minecraft mc) {
        if (mc == null || mc.player == null || mc.level == null) {
            return;
        }
        LocalPlayer player = mc.player;
        ModuleManager mm = ModuleManager.getInstance();
        FreecamModule freecam = mm.getFreecam();
        AirStuckModule airStuck = mm.getAirStuck();
        if (!player.isAlive() || player.isSpectator()
                || player.isFallFlying() || player.isPassenger() || player.getAbilities().flying
                || (freecam != null && freecam.isEnabled())
                || (airStuck != null && airStuck.isEnabled())
                || (pauseInLiquid.get() && (player.isInWater() || player.isInLava()))
                || Module.isScreenBlocking(mc, false)) {
            return;
        }
        if ("Air".equals(mode.get()) && player.onGround()) {
            return;
        }
        if (player.input == null || player.input.getMoveVector().lengthSquared() < 0.01f) {
            return;
        }

        double maxSpeedCap = "Matrix".equals(mode.get()) ? Math.min(1.06, speed.get()) : speed.get();
        float blend = "Matrix".equals(mode.get()) ? Math.min(0.65f, strength.getFloat()) : strength.getFloat();
        double minBase = player.isSprinting() ? 0.255 : 0.21;
        Vec3 vel = player.getDeltaMovement();
        var mv = player.input.getMoveVector();
        double[] next = computeStrafeVelocity(
                vel.x, vel.z,
                mv.y,
                mv.x,
                player.getYRot(),
                blend,
                maxSpeedCap,
                minBase
        );
        player.setDeltaMovement(next[0], vel.y, next[1]);
    }
}
