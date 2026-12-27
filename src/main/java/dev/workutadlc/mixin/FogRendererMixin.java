package dev.workutadlc.mixin;

import dev.workutadlc.module.ModuleManager;
import dev.workutadlc.module.impl.AmbienceModule;
import dev.workutadlc.module.impl.NoRenderModule;
import dev.workutadlc.render.VisualStealth;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.fog.FogData;
import net.minecraft.client.renderer.fog.FogRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(FogRenderer.class)
public final class FogRendererMixin {
    @Inject(method = "setupFog", at = @At("RETURN"))
    private void pulse$customizeFog(
            Camera camera, int renderDistanceChunks, DeltaTracker deltaTracker,
            float darkenWorldAmount, ClientLevel level, CallbackInfoReturnable<FogData> cir
    ) {
        if (VisualStealth.isWorldVisualSuppressed()) {
            return;
        }
        FogData data = cir.getReturnValue();
        if (data == null) {
            return;
        }
        NoRenderModule noRender = ModuleManager.getInstance().getNoRender();
        if (noRender != null && noRender.isEnabled() && noRender.hideFog()) {
            data.environmentalStart = 1024.0f;
            data.environmentalEnd = 2048.0f;
            data.renderDistanceStart = 1024.0f;
            data.renderDistanceEnd = 2048.0f;
            data.skyEnd = 2048.0f;
            data.cloudEnd = 2048.0f;
            return;
        }
        AmbienceModule ambience = ModuleManager.getInstance().getAmbience();
        if (ambience != null && ambience.isEnabled() && ambience.isFogEnabled()) {
            ambience.applyFog(data, camera);
            return;
        }
        var optimization = ModuleManager.getInstance().getOptimization();
        if (optimization != null && optimization.isEnabled() && optimization.distantChunks() > 0
                && camera.getFluidInCamera() == net.minecraft.world.level.material.FogType.NONE) {
            // Leave environmental fog (weather and status effects) intact.
            float boundary = renderDistanceChunks * 16f;
            data.renderDistanceStart = Math.min(data.renderDistanceStart, boundary * 0.75f);
            data.renderDistanceEnd = Math.max(data.renderDistanceEnd, boundary + 44f);
        }
    }
}
