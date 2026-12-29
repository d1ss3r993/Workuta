package dev.workutadlc.module.impl;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;

public final class CrystalCheck {
    public static void verify(LocalPlayer player, BlockPos base, boolean blocked) {
        double reach = player.blockInteractionRange();
        var hit = CrystalAuraModule.findVisibleHit(player, base, reach, false);
        var support = CrystalAuraModule.findVisibleHit(player, base.above(), reach, true);
        var crystal = new EndCrystal(player.level(), base.getX() + .5, base.getY() + 1, base.getZ() + .5);
        if ((hit == null) != blocked || (support == null) != blocked
                || CrystalAuraModule.hasOpenAttackPath(player, crystal) == blocked) {
            throw new AssertionError("Invalid crystal visibility, wall=" + blocked + ", hit=" + hit + ", support=" + support);
        }
        if (CrystalAuraModule.findVisibleHit(player, base, 1, false) != null)
            throw new AssertionError("Out-of-range block");
        if (blocked) return;
        float yaw = player.getYRot(), pitch = player.getXRot();
        try {
            float[] angle = CrystalAuraModule.computeLookAngles(player.getEyePosition(), hit.getLocation());
            player.setYRot(angle[0]);
            player.setXRot(angle[1]);
            if (!CrystalAuraModule.matchesBlockHit(player.raycastHitResult(1f, player),
                    player.getEyePosition(), reach, base, hit.getDirection())) {
                throw new AssertionError("Block face did not match Minecraft pick");
            }
        } finally {
            player.setYRot(yaw);
            player.setXRot(pitch);
        }
    }
}
