package dev.workutadlc.module.impl;

import dev.workutadlc.bind.Bind;
import dev.workutadlc.module.Category;
import dev.workutadlc.module.Module;
import dev.workutadlc.module.ModuleTier;
import dev.workutadlc.module.setting.BooleanSetting;
import dev.workutadlc.module.setting.ModeSetting;
import dev.workutadlc.module.setting.NumberSetting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * Combat module: cancels, reduces, or jump-resets incoming server knockback packets.
 */
public final class VelocityModule extends Module {
    private final ModeSetting mode = addSetting(new ModeSetting(
            "Mode", "Knockback handling mode", List.of("Cancel", "Reduce", "Grim Jump"), "Cancel"
    ));
    private final NumberSetting horizontal = addSetting(new NumberSetting(
            "Horizontal", "Horizontal knockback percentage", 0.0, 100.0, 5.0, 0.0, "%"
    ));
    private final NumberSetting vertical = addSetting(new NumberSetting(
            "Vertical", "Vertical knockback percentage", 0.0, 100.0, 5.0, 0.0, "%"
    ));
    private final BooleanSetting onlyOnGround = addSetting(new BooleanSetting(
            "Only On Ground", "Only modify knockback while standing on ground", false
    ));
    private final BooleanSetting pauseInLiquid = addSetting(new BooleanSetting(
            "Pause In Liquid", "Disable knockback modification in water or lava", true
    ));

    private boolean grimJumpPulse;

    public VelocityModule() {
        super("velocity", "Velocity", "Reduces or cancels incoming knockback from hits and explosions",
                Category.COMBAT, Bind.NONE, false, ModuleTier.RAGE);
    }

    public static double[] computeScaledVelocity(
            String mode,
            double vx,
            double vy,
            double vz,
            double horizPct,
            double vertPct,
            boolean onGround,
            boolean onlyGround,
            boolean inLiquid,
            boolean pauseLiquid
    ) {
        if ((onlyGround && !onGround) || (pauseLiquid && inLiquid) || "Grim Jump".equals(mode)) {
            return null;
        }
        if ("Cancel".equals(mode) && horizPct <= 0.0 && vertPct <= 0.0) {
            return new double[]{0.0, 0.0, 0.0};
        }
        double hMul = Mth.clamp(horizPct / 100.0, 0.0, 1.0);
        double vMul = Mth.clamp(vertPct / 100.0, 0.0, 1.0);
        return new double[]{vx * hMul, vy * vMul, vz * hMul};
    }

    public boolean consumeJumpPulse() {
        if (!isEnabled() || !grimJumpPulse) {
            return false;
        }
        grimJumpPulse = false;
        return true;
    }

    @Override
    protected void onDisable() {
        grimJumpPulse = false;
    }

    public boolean handleEntityMotion(Minecraft mc, ClientboundSetEntityMotionPacket packet) {
        if (!isEnabled() || mc == null || mc.player == null || packet == null) {
            return false;
        }
        LocalPlayer player = mc.player;
        if (packet.id() != player.getId()) {
            return false;
        }
        if ("Grim Jump".equals(mode.get())) {
            if (player.onGround() && !(pauseInLiquid.get() && (player.isInWater() || player.isInLava()))) {
                grimJumpPulse = true;
            }
            return false;
        }

        Vec3 motion = packet.movement();
        double[] next = computeScaledVelocity(
                mode.get(),
                motion.x,
                motion.y,
                motion.z,
                horizontal.get(),
                vertical.get(),
                player.onGround(),
                onlyOnGround.get(),
                player.isInWater() || player.isInLava(),
                pauseInLiquid.get()
        );
        if (next == null) {
            return false;
        }
        Vec3 cur = player.getDeltaMovement();
        double nx = "Cancel".equals(mode.get()) && horizontal.get() <= 0.0 ? cur.x : next[0];
        double ny = "Cancel".equals(mode.get()) && vertical.get() <= 0.0 ? cur.y : next[1];
        double nz = "Cancel".equals(mode.get()) && horizontal.get() <= 0.0 ? cur.z : next[2];
        player.setDeltaMovement(nx, ny, nz);
        return true;
    }
}
