package dev.workutadlc.mixin;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.workutadlc.WorkutaDLCClient;
import dev.workutadlc.module.ModuleManager;
import dev.workutadlc.module.impl.NoRenderModule;
import dev.workutadlc.module.impl.ScreenshotProtectorModule;
import dev.workutadlc.render.VisualStealth;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Suppresses hurt camera tilt when NoRender HurtCam is active and coordinates ScreenshotProtector clean captures.
 */
@Mixin(GameRenderer.class)
public final class GameRendererMixin {
    @Shadow
    @Final
    private RenderTarget mainRenderTarget;

    @Inject(method = "bobHurt", at = @At("HEAD"), cancellable = true)
    private void pulse$cancelHurtCam(CameraRenderState cameraRenderState, PoseStack poseStack, CallbackInfo ci) {
        if (VisualStealth.isWorldVisualSuppressed()) {
            return;
        }
        NoRenderModule noRender = ModuleManager.getInstance().getNoRender();
        if (noRender != null && noRender.isEnabled() && noRender.hideHurtCam()) {
            ci.cancel();
        }
    }

    @Inject(method = "extract", at = @At("HEAD"))
    private void pulse$beforeExtract(CallbackInfo ci) {
        WorkutaDLCClient.tickFrame();
        ScreenshotProtectorModule.beginCleanFrameIfPending();
    }

    @Inject(method = "render", at = @At("RETURN"))
    private void pulse$finishCleanScreenshot(CallbackInfo ci) {
        ScreenshotProtectorModule.finishCleanFrameAndGrab(this.mainRenderTarget);
    }
}
