package dev.workutadlc.module.impl;

import dev.workutadlc.bind.Bind;
import dev.workutadlc.module.Category;
import dev.workutadlc.module.Module;
import dev.workutadlc.module.ModuleManager;
import dev.workutadlc.module.setting.BooleanSetting;
import dev.workutadlc.module.setting.NumberSetting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

/**
 * Movement module: automatically jumps at the exact edge of a block for effortless parkour jumps.
 */
public final class ParkourModule extends Module {
    private final NumberSetting edgeMargin = addSetting(new NumberSetting(
            "Edge Margin", "Distance ahead of player feet to check for drop-off", 0.05, 0.35, 0.01, 0.18, "m"
    ));
    private final BooleanSetting onlySprinting = addSetting(new BooleanSetting(
            "Only Sprinting", "Only auto-jump at ledges while sprinting", true
    ));
    private final BooleanSetting ignoreSneak = addSetting(new BooleanSetting(
            "Ignore Sneak", "Do not parkour-jump while sneaking", true
    ));

    private boolean pendingJumpPulse;
    private int cooldownTicks;

    public ParkourModule() {
        super("parkour", "Parkour", "Automatically jumps at the edge of blocks",
                Category.MOVEMENT, Bind.NONE, false);
    }

    public static boolean shouldJumpAtEdge(
            boolean onGround,
            boolean moving,
            boolean sprinting,
            boolean requireSprint,
            boolean sneaking,
            boolean skipSneak,
            boolean airAhead
    ) {
        if (!onGround || !moving || !airAhead) {
            return false;
        }
        if (requireSprint && !sprinting) {
            return false;
        }
        return !skipSneak || !sneaking;
    }

    public boolean consumeJumpPulse() {
        if (!isEnabled() || !pendingJumpPulse) {
            return false;
        }
        pendingJumpPulse = false;
        return true;
    }

    @Override
    protected void onDisable() {
        pendingJumpPulse = false;
        cooldownTicks = 0;
    }

    @Override
    public void onTick(Minecraft mc) {
        pendingJumpPulse = false;
        if (cooldownTicks > 0) {
            cooldownTicks--;
        }
        if (mc == null || mc.player == null || mc.level == null) {
            return;
        }
        LocalPlayer player = mc.player;
        ClientLevel level = mc.level;
        FreecamModule freecam = ModuleManager.getInstance().getFreecam();
        if (cooldownTicks > 0 || !player.isAlive() || player.isSpectator()
                || player.isInWater() || player.isFallFlying() || player.isPassenger()
                || player.getAbilities().flying || (freecam != null && freecam.isEnabled())) {
            return;
        }

        Vec3 vel = player.getDeltaMovement();
        double horizSpeed = Math.hypot(vel.x, vel.z);
        boolean moving = horizSpeed > 0.08 && player.input != null && player.input.getMoveVector().lengthSquared() > 0.01f;
        if (!moving) {
            return;
        }
        double dirX = vel.x / horizSpeed;
        double dirZ = vel.z / horizSpeed;
        double probe = edgeMargin.get();
        BlockPos aheadBelow = BlockPos.containing(
                player.getX() + dirX * probe,
                player.getY() - 0.5,
                player.getZ() + dirZ * probe
        );
        boolean airAhead = level.getBlockState(aheadBelow).getCollisionShape(level, aheadBelow).isEmpty();
        if (shouldJumpAtEdge(player.onGround(), true, player.isSprinting(), onlySprinting.get(),
                player.isShiftKeyDown(), ignoreSneak.get(), airAhead)) {
            pendingJumpPulse = true;
            cooldownTicks = 4;
        }
    }
}
