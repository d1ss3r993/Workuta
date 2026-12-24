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
 * Movement module: accelerates vertical climbing speed on ladders and vines.
 */
public final class FastLadderModule extends Module {
    private final ModeSetting mode = addSetting(new ModeSetting(
            "Mode", "Ladder climbing boost mode", List.of("Vanilla", "Matrix", "Instant"), "Vanilla"
    ));
    private final NumberSetting speed = addSetting(new NumberSetting(
            "Speed", "Vertical climb speed", 0.15, 0.60, 0.05, 0.30, ""
    ));
    private final BooleanSetting onlyLookingUp = addSetting(new BooleanSetting(
            "Only Looking Up", "Only boost ladder climb speed when looking upwards", false
    ));

    public FastLadderModule() {
        super("fast_ladder", "FastLadder", "Boosts vertical climbing speed on ladders and vines",
                Category.MOVEMENT, Bind.NONE, false, ModuleTier.RAGE);
    }

    public static double computeClimbVy(
            String mode,
            double speedSetting,
            boolean movingUp,
            float pitch,
            boolean onlyLookingUp
    ) {
        if (!movingUp || (onlyLookingUp && pitch > -5.0f)) {
            return 0.0;
        }
        double clamped = Mth.clamp(speedSetting, 0.12, 0.65);
        if ("Matrix".equals(mode)) {
            return Math.min(clamped, 0.24);
        }
        if ("Instant".equals(mode)) {
            return Math.max(clamped, 0.42);
        }
        return clamped;
    }

    @Override
    public void onTick(Minecraft mc) {
        if (mc == null || mc.player == null || mc.level == null) {
            return;
        }
        LocalPlayer player = mc.player;
        FreecamModule freecam = ModuleManager.getInstance().getFreecam();
        if (!player.isAlive() || player.isSpectator() || player.isShiftKeyDown()
                || !player.onClimbable() || (freecam != null && freecam.isEnabled())) {
            return;
        }
        boolean movingForwardOrJump = player.horizontalCollision
                || (mc.options != null && mc.options.keyJump.isDown())
                || (player.input != null && player.input.getMoveVector().y > 0.1f);
        double vy = computeClimbVy(mode.get(), speed.get(), movingForwardOrJump, player.getXRot(), onlyLookingUp.get());
        if (vy > 0.0) {
            Vec3 vel = player.getDeltaMovement();
            if (vel.y < vy) {
                player.setDeltaMovement(vel.x, vy, vel.z);
            }
        }
    }
}
