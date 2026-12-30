package dev.workutadlc.mixin;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import dev.workutadlc.gui.HotbarRenderer;
import dev.workutadlc.module.ModuleManager;
import dev.workutadlc.module.impl.CrosshairModule;
import dev.workutadlc.module.impl.InterfaceModule;
import dev.workutadlc.module.impl.NoRenderModule;
import dev.workutadlc.render.VisualStealth;
import dev.workutadlc.render.PulseDrawContext;
import org.spongepowered.asm.mixin.Unique;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Cancels vanilla HUD overlays replaced or suppressed by Crosshair, PotionHUD, and NoRender.
 */
@Mixin(Hud.class)
public final class HudMixin {
    @Unique private PulseDrawContext workuta$hearts;

    @Inject(method = "extractHearts", at = @At("HEAD"))
    private void workuta$beginHearts(GuiGraphicsExtractor graphics, net.minecraft.world.entity.player.Player player,
            int x, int y, int spacing, int regen, float max, int hp, int display, int absorption, boolean blink, CallbackInfo ci) {
        workuta$hearts = null;
        if (VisualStealth.isHudSuppressed()) return;
        InterfaceModule ui = ModuleManager.getInstance().getInterfaceModule();
        if (ui != null && ui.usesCustomHotbar()) workuta$hearts = HotbarRenderer.beginHearts(graphics);
    }

    @WrapWithCondition(method = "extractHeart", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;blitSprite(Lcom/mojang/renderpearl/api/pipeline/RenderPipeline;Lnet/minecraft/resources/Identifier;IIII)V"))
    private boolean workuta$heart(GuiGraphicsExtractor graphics, RenderPipeline pipeline, Identifier sprite,
                                  int x, int y, int width, int height) {
        return workuta$hearts == null || !HotbarRenderer.drawHeart(workuta$hearts, sprite, x, y);
    }

    @Inject(method = "extractHearts", at = @At("RETURN"))
    private void workuta$endHearts(CallbackInfo ci) {
        if (workuta$hearts != null) {
            workuta$hearts.endSdfBatch();
            workuta$hearts = null;
        }
    }

    @WrapWithCondition(method = "extractItemHotbar", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;blitSprite(Lcom/mojang/renderpearl/api/pipeline/RenderPipeline;Lnet/minecraft/resources/Identifier;IIII)V"))
    private boolean workuta$hotbar(GuiGraphicsExtractor graphics, RenderPipeline pipeline, Identifier sprite,
                                    int x, int y, int width, int height) {
        if (VisualStealth.isHudSuppressed()) return true;
        InterfaceModule ui = ModuleManager.getInstance().getInterfaceModule();
        return ui == null || !ui.usesCustomHotbar() || !HotbarRenderer.replace(graphics, sprite, x, y);
    }

    @Inject(method = "extractCrosshair", at = @At("HEAD"), cancellable = true)
    private void pulse$hideCrosshair(GuiGraphicsExtractor extractor, DeltaTracker deltaTracker, CallbackInfo ci) {
        if (VisualStealth.isHudSuppressed()) {
            return;
        }
        CrosshairModule crosshair = ModuleManager.getInstance().getCrosshair();
        if ((crosshair != null && crosshair.isEnabled()) || dev.workutadlc.module.impl.InspectModule.coversCrosshair()) {
            ci.cancel();
        }
    }

    @Inject(method = "extractEffects", at = @At("HEAD"), cancellable = true)
    private void pulse$hideVanillaEffects(GuiGraphicsExtractor extractor, DeltaTracker deltaTracker, CallbackInfo ci) {
        if (VisualStealth.isHudSuppressed()) {
            return;
        }
        InterfaceModule ui = ModuleManager.getInstance().getInterfaceModule();
        if (ui != null && ui.shouldHideVanillaEffects()) {
            ci.cancel();
        }
    }

    private boolean workuta$bossBarPushed;

    @Inject(method = "extractBossOverlay", at = @At("HEAD"), cancellable = true)
    private void pulse$hideBossBar(GuiGraphicsExtractor extractor, DeltaTracker deltaTracker, CallbackInfo ci) {
        workuta$bossBarPushed = false;
        if (VisualStealth.isWorldVisualSuppressed()) {
            return;
        }
        NoRenderModule noRender = ModuleManager.getInstance().getNoRender();
        if (noRender != null && noRender.isEnabled() && noRender.hideBossBar()) {
            ci.cancel();
            return;
        }
        InterfaceModule ui = ModuleManager.getInstance().getInterfaceModule();
        if (ui != null) {
            float shiftY = ui.getBossBarShiftGuiY(Minecraft.getInstance());
            if (shiftY > 0.5f) {
                extractor.pose().pushMatrix();
                extractor.pose().translate(0.0f, shiftY);
                workuta$bossBarPushed = true;
            }
        }
    }

    @Inject(method = "extractBossOverlay", at = @At("RETURN"))
    private void pulse$popBossBarOffset(GuiGraphicsExtractor extractor, DeltaTracker deltaTracker, CallbackInfo ci) {
        if (workuta$bossBarPushed) {
            extractor.pose().popMatrix();
            workuta$bossBarPushed = false;
        }
    }

    @Inject(method = "extractPortalOverlay", at = @At("HEAD"), cancellable = true)
    private void pulse$hidePortal(GuiGraphicsExtractor extractor, float portalIntensity, CallbackInfo ci) {
        if (VisualStealth.isWorldVisualSuppressed()) {
            return;
        }
        NoRenderModule noRender = ModuleManager.getInstance().getNoRender();
        if (noRender != null && noRender.isEnabled() && noRender.hidePortal()) {
            ci.cancel();
        }
    }

    @Inject(method = "extractConfusionOverlay", at = @At("HEAD"), cancellable = true)
    private void pulse$hideNausea(GuiGraphicsExtractor extractor, float spinningEffectIntensity, CallbackInfo ci) {
        if (VisualStealth.isWorldVisualSuppressed()) {
            return;
        }
        NoRenderModule noRender = ModuleManager.getInstance().getNoRender();
        if (noRender != null && noRender.isEnabled() && noRender.hideNausea()) {
            ci.cancel();
        }
    }

    @Inject(method = "extractVignette", at = @At("HEAD"), cancellable = true)
    private void pulse$hideVignette(GuiGraphicsExtractor extractor, Entity entity, CallbackInfo ci) {
        if (VisualStealth.isWorldVisualSuppressed()) {
            return;
        }
        NoRenderModule noRender = ModuleManager.getInstance().getNoRender();
        if (noRender != null && noRender.isEnabled() && noRender.hideVignette()) {
            ci.cancel();
        }
    }

    @Inject(method = "extractScoreboardSidebar", at = @At("HEAD"), cancellable = true)
    private void pulse$hideScoreboard(GuiGraphicsExtractor extractor, DeltaTracker deltaTracker, CallbackInfo ci) {
        if (VisualStealth.isWorldVisualSuppressed()) {
            return;
        }
        NoRenderModule noRender = ModuleManager.getInstance().getNoRender();
        if (noRender != null && noRender.isEnabled() && noRender.hideScoreboard()) {
            ci.cancel();
        }
    }

    @Inject(method = "extractTextureOverlay", at = @At("HEAD"), cancellable = true)
    private void pulse$hidePumpkinAndFrostOverlay(GuiGraphicsExtractor extractor, Identifier texture, float alpha, CallbackInfo ci) {
        if (VisualStealth.isWorldVisualSuppressed() || texture == null) {
            return;
        }
        String path = texture.getPath();
        if (!path.contains("pumpkinblur") && !path.contains("powder_snow_outline")) {
            return;
        }
        NoRenderModule noRender = ModuleManager.getInstance().getNoRender();
        if (noRender != null && noRender.isEnabled() && noRender.hidePumpkin()) {
            ci.cancel();
        }
    }
}
