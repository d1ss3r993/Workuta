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
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * Elytra firework booster with fine 5-degree stepped angle profiles ("Angles"),
 * YouGame BravoHvH all-angle/pitch acceleration ("Bravo"), and subtle "Legit" speed.
 */
public final class SuperFireworkModule extends Module {
    private static final double[] ANGLES_5DEG_XZ = {
            1.56, // 0-5°
            1.60, // 5-10°
            1.65, // 10-15°
            1.71, // 15-20°
            1.78, // 20-25°
            1.85, // 25-30°
            1.92, // 30-35°
            1.98, // 35-40°
            2.04  // 40-45°
    };

    private static final double[] BRAVO_5DEG_XZ = {
            1.68, // 0-5°
            1.74, // 5-10°
            1.81, // 10-15°
            1.89, // 15-20°
            1.98, // 20-25°
            2.07, // 25-30°
            2.16, // 30-35°
            2.24, // 35-40°
            2.32  // 40-45°
    };

    private final ModeSetting mode = addSetting(new ModeSetting(
            "Mode",
            "Angles: 5° diagonal brackets; Bravo: BravoHvH all-angle 40+ BPS boost; Legit: subtle safe boost",
            List.of("Angles", "Bravo", "Legit"),
            "Angles"
    ));
    private final NumberSetting strength = addSetting(
            new NumberSetting("Strength", "Multiplier for angle-based horizontal firework speed", 0.85, 1.25, 0.02, 1.00, "x"),
            () -> !"Legit".equals(mode.get())
    );
    private final BooleanSetting postBoost = addSetting(
            new BooleanSetting("Post-Boost", "Maintain horizontal momentum carry during the post-boost window", true),
            () -> !"Legit".equals(mode.get())
    );
    private final BooleanSetting workInGui = addSetting(new BooleanSetting(
            "Work In GUI", "Allow firework boosts while non-text GUI/inventory screens are open", true
    ));

    private long lastFireworkBoostMs;
    private float lastBoostPitch;

    public SuperFireworkModule() {
        super(
                "super_firework",
                "SuperFirework",
                "Stepped 5° angle firework boost (Angles), BravoHvH preset (Bravo), and mild Legit acceleration",
                Category.MOVEMENT,
                Bind.NONE,
                false,
                ModuleTier.RAGE
        );
    }

    @Override
    protected void onDisable() {
        lastFireworkBoostMs = 0L;
        lastBoostPitch = 0.0f;
    }

    @Override
    public void onTick(Minecraft mc) {
        String curMode = mode.get();
        if (!isEnabled() || "Legit".equals(curMode) || !postBoost.get() || mc == null || mc.player == null
                || Module.isScreenBlocking(mc, workInGui.get())) {
            return;
        }
        LocalPlayer player = mc.player;
        if (!player.isFallFlying() || player.isInWater() || player.isInLava() || player.horizontalCollision) {
            return;
        }
        AirStuckModule airStuck = ModuleManager.getInstance().getAirStuck();
        if (airStuck != null && airStuck.shouldCancelMove()) {
            return;
        }
        ElytraTargetModule elytraTarget = ModuleManager.getInstance().getElytraTarget();
        if (elytraTarget != null && elytraTarget.isRecastEngaged()) {
            // Do not push horizontal carry while ElytraTarget is holding grounded recast melee.
            return;
        }
        long elapsed = System.currentTimeMillis() - lastFireworkBoostMs;
        if (!shouldApplyPostBoost(curMode, elapsed, Math.abs(lastBoostPitch))) {
            return;
        }
        Vec3 vel = player.getDeltaMovement();
        double horiz = Math.hypot(vel.x, vel.z);
        double maxHoriz = "Bravo".equals(curMode) ? 2.52 : 2.35;
        double tickMul = "Bravo".equals(curMode) ? 1.05 : 1.028;
        if (horiz > 0.35 && horiz < maxHoriz) {
            double scale = Math.min(tickMul, maxHoriz / horiz);
            player.setDeltaMovement(vel.x * scale, vel.y, vel.z * scale);
        }
    }

    public void applyVelocityBoost(LocalPlayer player, Vec3 prevVel, float yaw, float pitch) {
        if (!isEnabled() || player == null || prevVel == null
                || Module.isScreenBlocking(Minecraft.getInstance(), workInGui.get())) {
            return;
        }
        double[] speeds = computeBoostSpeeds(mode.get(), yaw, pitch, strength.get());
        double sxz = speeds[0];
        double sy = speeds[1];
        Vec3 look = Vec3.directionFromRotation(pitch, yaw);
        Vec3 boosted = prevVel.add(
                look.x * 0.1 + (look.x * sxz - prevVel.x) * 0.5,
                look.y * 0.1 + (look.y * sy - prevVel.y) * 0.5,
                look.z * 0.1 + (look.z * sxz - prevVel.z) * 0.5
        );
        player.setDeltaMovement(boosted);
        lastFireworkBoostMs = System.currentTimeMillis();
        lastBoostPitch = pitch;
    }

    public static double[] computeBoostSpeeds(
            String modeName,
            float yaw,
            float pitch,
            double strengthMul
    ) {
        String m = modeName == null ? "Angles" : modeName;
        double mul = Math.max(0.5, Math.min(1.5, strengthMul));
        float absPitch = Math.abs(pitch);
        float mod90 = ((yaw % 90.0f) + 90.0f) % 90.0f;
        float angleFromCardinal = Math.min(mod90, 90.0f - mod90);
        int bucket = Math.min(8, Math.max(0, (int) (angleFromCardinal / 5.0f)));

        if ("Legit".equals(m)) {
            double baseXZ = 1.57 + 0.05 * (angleFromCardinal / 45.0);
            double baseY = absPitch > 55.0f ? 1.51 : 1.53;
            return new double[]{baseXZ, baseY};
        }

        if ("Bravo".equals(m)) {
            double baseXZ = BRAVO_5DEG_XZ[bucket];
            double baseY;
            double xzPitchMul;
            if (absPitch <= 15.0f) {
                baseY = 1.66;
                xzPitchMul = 1.00;
            } else if (absPitch <= 35.0f) {
                baseY = 1.62;
                xzPitchMul = 0.98;
            } else if (absPitch < 55.0f) {
                baseY = 1.57;
                xzPitchMul = 0.95;
            } else {
                baseY = 1.52;
                xzPitchMul = 0.91;
            }
            double xz = Math.max(1.52, Math.min(2.70, baseXZ * xzPitchMul * mul));
            double y = Math.max(1.50, Math.min(2.25, baseY * (0.95 + 0.05 * mul)));
            return new double[]{xz, y};
        }

        // Default "Angles" (fine 5° brackets: 0-5, 5-10, 10-15, 15-20, ..., 40-45°)
        double baseXZ = ANGLES_5DEG_XZ[bucket];
        double baseY;
        double xzPitchMul;
        if (absPitch <= 20.0f) {
            baseY = 1.62;
            xzPitchMul = 1.00;
        } else if (absPitch <= 40.0f) {
            baseY = 1.58;
            xzPitchMul = 0.97;
        } else if (absPitch <= 55.0f) {
            baseY = 1.54;
            xzPitchMul = 0.93;
        } else {
            baseY = 1.51;
            xzPitchMul = 0.89;
        }
        double xz = Math.max(1.48, Math.min(2.55, baseXZ * xzPitchMul * mul));
        double y = Math.max(1.48, Math.min(2.15, baseY * (0.95 + 0.05 * mul)));
        return new double[]{xz, y};
    }

    public static boolean shouldApplyPostBoost(String modeName, long elapsedMs, float absPitch) {
        if ("Legit".equals(modeName)) {
            return false;
        }
        if ("Bravo".equals(modeName)) {
            long windowEndMs = absPitch < 55.0f ? 620L : 680L;
            return elapsedMs >= 100L && elapsedMs <= windowEndMs;
        }
        long windowEndMs = absPitch < 55.0f ? 580L : 640L;
        return elapsedMs >= 120L && elapsedMs <= windowEndMs;
    }

    public ModeSetting getModeSetting() {
        return mode;
    }

    public NumberSetting getStrengthSetting() {
        return strength;
    }

    public BooleanSetting getPostBoostSetting() {
        return postBoost;
    }
}
