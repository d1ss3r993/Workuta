package dev.workutadlc.mixin;

import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import dev.workutadlc.module.ModuleManager;
import dev.workutadlc.module.impl.AmbienceModule;
import dev.workutadlc.render.VisualStealth;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.renderer.CloudRenderer;
import net.minecraft.client.renderer.oit.OitRenderPassProvider;
import net.minecraft.client.renderer.oit.OitStage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Suppresses vanilla blocky clouds whenever Ambience's custom procedural GPU skybox is active.
 */
@Mixin(CloudRenderer.class)
public final class CloudRendererMixin {
    @Unique
    private static boolean pulse$shouldHideVanillaClouds() {
        if (VisualStealth.isWorldVisualSuppressed()) {
            return false;
        }
        AmbienceModule ambience = ModuleManager.getInstance().getAmbience();
        return ambience != null && ambience.isCustomSkyShaderActive();
    }

    @Inject(
            method = "render(Lnet/minecraft/client/CloudStatus;Lcom/mojang/renderpearl/api/commands/RenderPass;)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private void pulse$hideClouds(CloudStatus status, RenderPass pass, CallbackInfo ci) {
        if (pulse$shouldHideVanillaClouds()) {
            ci.cancel();
        }
    }

    @Inject(
            method = "renderOit(Lnet/minecraft/client/CloudStatus;Lnet/minecraft/client/renderer/oit/OitStage;Lcom/mojang/renderpearl/api/textures/GpuTextureView;Lnet/minecraft/client/renderer/oit/OitRenderPassProvider$Parameters;)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private void pulse$hideCloudsOit(
            CloudStatus status,
            OitStage stage,
            GpuTextureView textureView,
            OitRenderPassProvider.Parameters params,
            CallbackInfo ci
    ) {
        if (pulse$shouldHideVanillaClouds()) {
            ci.cancel();
        }
    }
}
