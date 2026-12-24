package dev.workutadlc.mixin;

import dev.workutadlc.module.ModuleManager;
import dev.workutadlc.module.impl.NoWebModule;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.InsideBlockEffectApplier;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.WebBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Intercepts vanilla cobweb slowdown so NoWeb can cancel or mutate it per-position.
 */
@Mixin(WebBlock.class)
public class WebBlockMixin {
    @Redirect(
            method = "entityInside",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/entity/Entity;makeStuckInBlock(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/phys/Vec3;)V"
            )
    )
    private void pulse$noWebSlowdown(
            Entity entity, BlockState state, Vec3 slowdown,
            BlockState blockState, Level level, BlockPos position, Entity affectedEntity,
            InsideBlockEffectApplier effects, boolean isPrecise
    ) {
        if (entity instanceof LocalPlayer player) {
            NoWebModule noWeb = ModuleManager.getInstance().getNoWeb();
            if (noWeb != null && noWeb.isEnabled() && noWeb.onStuckInWeb(player, position)) {
                return;
            }
        }
        entity.makeStuckInBlock(state, slowdown);
    }
}
