package dev.workutadlc.module.impl;

import dev.workutadlc.bind.Bind;
import dev.workutadlc.module.Category;
import dev.workutadlc.module.Module;
import dev.workutadlc.module.ModuleTier;
import dev.workutadlc.module.setting.BooleanSetting;
import dev.workutadlc.module.setting.MultiSelectSetting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.util.Mth;

import java.util.List;
import java.util.Set;

/**
 * Combat module: cancels incoming knockback while Elytra-flying, in water, or (when selected) on ground,
 * and optionally cancels crystal explosion knockback.
 */
public final class VelocityModule extends Module {
    private final MultiSelectSetting conditions = addSetting(new MultiSelectSetting(
            "Conditions", "Situations where incoming knockback is cancelled",
            List.of("Elytra", "Ground", "Water"),
            Set.of("Elytra", "Ground", "Water")
    ));
    private final BooleanSetting affectCrystals = addSetting(new BooleanSetting(
            "Affect Crystals", "Also cancel explosion knockback from crystals", false
    ));

    private boolean grimJumpPulse;

    public VelocityModule() {
        super("velocity", "Velocity", "Cancels incoming knockback while gliding, in water, or on ground",
                Category.COMBAT, Bind.NONE, false, ModuleTier.RAGE);
    }

    /**
     * Legacy knockback scaling helper kept for existing callers/tests.
     * Real module behavior uses {@link #handleEntityMotion(Minecraft, ClientboundSetEntityMotionPacket)}.
     */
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

    /**
     * Legacy jump pulse accessor kept for the keyboard mixin; the Dimasik-based module has no jump mode.
     */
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

    /**
     * Returns {@code true} when a self {@link ClientboundSetEntityMotionPacket} must be cancelled.
     */
    public boolean handleEntityMotion(Minecraft mc, ClientboundSetEntityMotionPacket packet) {
        if (!isEnabled() || mc == null || mc.player == null || mc.level == null || packet == null) {
            return false;
        }
        if (packet.id() != mc.player.getId()) {
            return false;
        }
        return matchesConditions(mc);
    }

    /**
     * Returns {@code true} when explosion knockback (crystals) must be stripped.
     */
    public boolean shouldCancelCrystalKnockback() {
        if (!isEnabled() || !affectCrystals.get()) {
            return false;
        }
        return matchesConditions(Minecraft.getInstance());
    }

    private boolean matchesConditions(Minecraft mc) {
        if (mc == null || mc.player == null || mc.level == null) {
            return false;
        }
        LocalPlayer player = mc.player;
        boolean elytra = player.isFallFlying() && conditions.isSelected("Elytra");
        boolean water = player.isInWater() && conditions.isSelected("Water");
        return elytra || water || conditions.isSelected("Ground");
    }
}
