package dev.workutadlc.mixin;

import dev.workutadlc.module.ModuleManager;
import dev.workutadlc.module.impl.NoRenderModule;
import dev.workutadlc.render.VisualStealth;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Suppresses block break & crack particles when NoRender.Block Break is enabled.
 */
@Mixin(ClientLevel.class)
public final class ClientLevelMixin {
    @Inject(method = "setBlocksDirty", at = @At("HEAD"))
    private void workuta$surfaceChanged(BlockPos pos, BlockState before, BlockState after, CallbackInfo ci) {
        var ambience = ModuleManager.getInstance().getAmbience();
        if (ambience != null) ambience.invalidateSurface((ClientLevel)(Object)this, pos);
    }

    @Inject(method = "onChunkLoaded", at = @At("HEAD"))
    private void workuta$refreshChunk(net.minecraft.world.level.ChunkPos pos, CallbackInfo ci) {
        var ambience = ModuleManager.getInstance().getAmbience();
        if (ambience != null) ambience.forgetSurface((ClientLevel)(Object)this, pos);
    }

    @Inject(method = "unload", at = @At("HEAD"))
    private void workuta$dropChunk(net.minecraft.world.level.chunk.LevelChunk chunk, CallbackInfo ci) {
        var ambience = ModuleManager.getInstance().getAmbience();
        if (ambience != null) ambience.forgetSurface((ClientLevel)(Object)this, chunk.getPos());
    }

    @Inject(method = "addDestroyBlockEffect", at = @At("HEAD"), cancellable = true)
    private void pulse$hideDestroyParticles(BlockPos pos, BlockState state, CallbackInfo ci) {
        if (VisualStealth.isWorldVisualSuppressed()) {
            return;
        }
        NoRenderModule noRender = ModuleManager.getInstance().getNoRender();
        if (noRender != null && noRender.isEnabled() && noRender.hideBlockBreak()) {
            ci.cancel();
        }
    }

    @Inject(method = "addBreakingParticles", at = @At("HEAD"), cancellable = true)
    private void pulse$hideBreakingParticles(BlockPos pos, Direction direction, BlockState state, CallbackInfo ci) {
        if (VisualStealth.isWorldVisualSuppressed()) {
            return;
        }
        NoRenderModule noRender = ModuleManager.getInstance().getNoRender();
        if (noRender != null && noRender.isEnabled() && noRender.hideBlockBreak()) {
            ci.cancel();
        }
    }
}
