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
 * Movement module (Rage): boosts swimming speed and vertical agility in water.
 */
public final class WaterSpeedModule extends Module {
    private final ModeSetting mode = addSetting(new ModeSetting(
            "Mode", "Water propulsion style", List.of("Dolphin", "Smooth", "Matrix"), "Dolphin"
    ));
    private final NumberSetting speed = addSetting(new NumberSetting(
            "Speed", "Horizontal swim speed multiplier", 1.0, 2.2, 0.05, 1.28, "x"
    ));
    private final NumberSetting vertical = addSetting(new NumberSetting(
            "Vertical", "Vertical climb/dive boost when Jump or Sneak is held", 0.0, 0.35, 0.01, 0.12, ""
    ));
    private final BooleanSetting autoSwim = addSetting(new BooleanSetting(
            "Auto Swim", "Automatically enter swim pose while moving in water", true
    ));

    public WaterSpeedModule() {
        super("water_speed", "WaterSpeed", "Accelerates horizontal and vertical swimming speed in water",
                Category.MOVEMENT, Bind.NONE, false, ModuleTier.RAGE);
    }

    public static double[] computeSwimVelocity(
            double curVx,
            double curVy,
            double curVz,
            float moveForward,
            float moveStrafe,
            float yawDeg,
            boolean jumpDown,
            boolean sneakDown,
            String mode,
            double speedMul,
            double verticalSpd
    ) {
        double inputLen = Math.hypot(moveForward, moveStrafe);
        double vx = curVx;
        double vz = curVz;
        if (inputLen > 1e-4) {
            double yawRad = Math.toRadians(yawDeg);
            double dirX = (-Math.sin(yawRad) * moveForward + Math.cos(yawRad) * moveStrafe) / inputLen;
            double dirZ = (Math.cos(yawRad) * moveForward + Math.sin(yawRad) * moveStrafe) / inputLen;
            double curH = Math.hypot(curVx, curVz);
            double base = "Matrix".equals(mode) ? 0.155 * Math.min(speedMul, 1.35)
                    : ("Smooth".equals(mode) ? 0.175 * speedMul : 0.215 * speedMul);
            double targetH = Math.max(curH, base);
            float blend = "Matrix".equals(mode) ? 0.45f : ("Smooth".equals(mode) ? 0.55f : 0.85f);
            vx = Mth.lerp(blend, curVx, dirX * targetH);
            vz = Mth.lerp(blend, curVz, dirZ * targetH);
        }
        double vy = curVy;
        if (verticalSpd > 0.0) {
            if (jumpDown && !sneakDown) {
                vy = Math.max(curVy, verticalSpd);
            } else if (sneakDown && !jumpDown) {
                vy = Math.min(curVy, -verticalSpd);
            }
        }
        return new double[]{vx, vy, vz};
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
        if (!player.isAlive() || player.isSpectator() || !player.isInWater()
                || player.isFallFlying() || player.isPassenger()
                || (freecam != null && freecam.isEnabled())
                || (airStuck != null && airStuck.isEnabled())) {
            return;
        }
        if (autoSwim.get() && player.isSprinting() && !player.isSwimming()) {
            player.setSwimming(true);
        }
        if (player.input == null) {
            return;
        }
        Vec3 vel = player.getDeltaMovement();
        boolean jumpDown = mc.options != null && mc.options.keyJump.isDown();
        boolean sneakDown = mc.options != null && mc.options.keyShift.isDown();
        var mv = player.input.getMoveVector();
        double[] next = computeSwimVelocity(
                vel.x, vel.y, vel.z,
                mv.y,
                mv.x,
                player.getYRot(),
                jumpDown,
                sneakDown,
                mode.get(),
                speed.get(),
                vertical.get()
        );
        player.setDeltaMovement(next[0], next[1], next[2]);
    }
}
