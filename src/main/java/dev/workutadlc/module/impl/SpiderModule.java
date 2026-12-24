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
 * Movement module: allows climbing vertical block walls like a spider.
 */
public final class SpiderModule extends Module {
    private final ModeSetting mode = addSetting(new ModeSetting(
            "Mode", "Wall climb motion mode", List.of("Vanilla", "Matrix"), "Vanilla"
    ));
    private final NumberSetting speed = addSetting(new NumberSetting(
            "Speed", "Vertical wall climb velocity", 0.15, 0.50, 0.05, 0.25, ""
    ));
    private final BooleanSetting onlyMoving = addSetting(new BooleanSetting(
            "Only Moving", "Only climb walls while pressing movement keys", true
    ));

    private int climbTicks;

    public SpiderModule() {
        super("spider", "Spider", "Climbs vertical block walls upon horizontal collision",
                Category.MOVEMENT, Bind.NONE, false, ModuleTier.RAGE);
    }

    public static double computeWallClimbVy(
            boolean horizontalCollision,
            boolean moving,
            boolean onlyMoving,
            String mode,
            double speedSetting,
            int tickCount
    ) {
        if (!horizontalCollision || (onlyMoving && !moving)) {
            return 0.0;
        }
        double clamped = Mth.clamp(speedSetting, 0.12, 0.55);
        if ("Matrix".equals(mode)) {
            return (tickCount % 2 == 0) ? Math.min(clamped, 0.42) : 0.0;
        }
        return clamped;
    }

    @Override
    protected void onDisable() {
        climbTicks = 0;
    }

    @Override
    public void onTick(Minecraft mc) {
        if (mc == null || mc.player == null || mc.level == null) {
            climbTicks = 0;
            return;
        }
        LocalPlayer player = mc.player;
        FreecamModule freecam = ModuleManager.getInstance().getFreecam();
        if (!player.isAlive() || player.isSpectator() || player.onClimbable()
                || player.isInWater() || player.isInLava() || player.isFallFlying()
                || player.getAbilities().flying || (freecam != null && freecam.isEnabled())) {
            climbTicks = 0;
            return;
        }
        boolean moving = player.input != null && player.input.getMoveVector().lengthSquared() > 0.01f;
        climbTicks++;
        double vy = computeWallClimbVy(
                player.horizontalCollision,
                moving,
                onlyMoving.get(),
                mode.get(),
                speed.get(),
                climbTicks
        );
        if (vy > 0.0) {
            Vec3 vel = player.getDeltaMovement();
            player.setDeltaMovement(vel.x, vy, vel.z);
            player.resetFallDistance();
        }
    }
}
