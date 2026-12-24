package dev.workutadlc.module.impl;

import dev.workutadlc.bind.Bind;
import dev.workutadlc.module.Category;
import dev.workutadlc.module.Module;
import dev.workutadlc.module.ModuleManager;
import dev.workutadlc.module.setting.BooleanSetting;
import dev.workutadlc.module.setting.ModeSetting;
import dev.workutadlc.module.setting.NumberSetting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * Movement module: prevents walking off block ledges via sneak hold or edge velocity clamping.
 */
public final class SafeWalkModule extends Module {
    private final ModeSetting mode = addSetting(new ModeSetting(
            "Mode", "Ledge prevention method", List.of("Sneak", "Edge"), "Sneak"
    ));
    private final NumberSetting edgeMargin = addSetting(new NumberSetting(
            "Edge Margin", "How close to a ledge edge protection triggers", 0.05, 0.35, 0.01, 0.14, "m"
    ));
    private final BooleanSetting onlyBackwards = addSetting(new BooleanSetting(
            "Only Backwards", "Only activate while moving backwards or sideways", false
    ));
    private final BooleanSetting onlyWithBlocks = addSetting(new BooleanSetting(
            "Only With Blocks", "Only activate while holding a placeable block", false
    ));
    private final BooleanSetting pitchCheck = addSetting(new BooleanSetting(
            "Pitch Check", "Only activate when looking down >= 35 degrees", false
    ));

    private boolean holdingSneak;
    private boolean clampEdge;

    public SafeWalkModule() {
        super("safe_walk", "SafeWalk", "Prevents walking off block edges via sneak or edge clamping",
                Category.MOVEMENT, Bind.NONE, false);
    }

    public static boolean isNearLedge(
            boolean airBelowCenter,
            boolean airAhead,
            double distFromBlockCenter,
            double margin
    ) {
        if (airBelowCenter && airAhead) {
            return true;
        }
        return airAhead && distFromBlockCenter >= (0.5 - Mth.clamp(margin, 0.04, 0.45));
    }

    public boolean shouldHoldSneak() {
        return isEnabled() && holdingSneak;
    }

    public boolean shouldClampEdge() {
        return isEnabled() && clampEdge;
    }

    @Override
    protected void onDisable() {
        holdingSneak = false;
        clampEdge = false;
    }

    @Override
    public void onTick(Minecraft mc) {
        if (mc == null || mc.player == null || mc.level == null) {
            holdingSneak = false;
            clampEdge = false;
            return;
        }
        LocalPlayer player = mc.player;
        ClientLevel level = mc.level;
        FreecamModule freecam = ModuleManager.getInstance().getFreecam();
        if (!player.isAlive() || player.isSpectator() || !player.onGround()
                || player.isFallFlying() || player.isPassenger() || player.getAbilities().flying
                || (freecam != null && freecam.isEnabled())) {
            holdingSneak = false;
            clampEdge = false;
            return;
        }

        if (onlyWithBlocks.get()
                && !(player.getMainHandItem().getItem() instanceof BlockItem)
                && !(player.getOffhandItem().getItem() instanceof BlockItem)) {
            holdingSneak = false;
            clampEdge = false;
            return;
        }
        if (pitchCheck.get() && player.getXRot() < 35.0f) {
            holdingSneak = false;
            clampEdge = false;
            return;
        }
        if (onlyBackwards.get() && player.input != null && player.input.getMoveVector().y > 0.1f) {
            holdingSneak = false;
            clampEdge = false;
            return;
        }

        Vec3 vel = player.getDeltaMovement();
        double horizSpeed = Math.hypot(vel.x, vel.z);
        double dirX = horizSpeed > 0.03 ? vel.x / horizSpeed : -Math.sin(Math.toRadians(player.getYRot()));
        double dirZ = horizSpeed > 0.03 ? vel.z / horizSpeed : Math.cos(Math.toRadians(player.getYRot()));

        BlockPos belowCenter = BlockPos.containing(player.getX(), player.getY() - 0.5, player.getZ());
        double lookAhead = 0.28 + edgeMargin.get();
        BlockPos belowAhead = BlockPos.containing(
                player.getX() + dirX * lookAhead,
                player.getY() - 0.5,
                player.getZ() + dirZ * lookAhead
        );
        boolean airBelowCenter = level.getBlockState(belowCenter).getCollisionShape(level, belowCenter).isEmpty();
        boolean airAhead = level.getBlockState(belowAhead).getCollisionShape(level, belowAhead).isEmpty();

        double fracX = player.getX() - (Math.floor(player.getX()) + 0.5);
        double fracZ = player.getZ() - (Math.floor(player.getZ()) + 0.5);
        double distFromCenter = Math.max(Math.abs(fracX), Math.abs(fracZ));
        boolean ledge = isNearLedge(airBelowCenter, airAhead, distFromCenter, edgeMargin.get());

        if (!ledge) {
            holdingSneak = false;
            clampEdge = false;
            return;
        }

        if (mode.is("Sneak")) {
            holdingSneak = true;
            clampEdge = false;
        } else {
            holdingSneak = false;
            clampEdge = true;
            if (horizSpeed > 0.04 && airAhead) {
                player.setDeltaMovement(vel.x * 0.25, vel.y, vel.z * 0.25);
            }
        }
    }
}
