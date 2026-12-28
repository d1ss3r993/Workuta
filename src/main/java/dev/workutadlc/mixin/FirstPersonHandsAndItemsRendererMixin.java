package dev.workutadlc.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.workutadlc.module.ModuleManager;
import dev.workutadlc.module.impl.ViewModelModule;
import dev.workutadlc.render.VisualStealth;
import net.minecraft.client.renderer.FirstPersonHandsAndItemsRenderer;
import net.minecraft.world.entity.HumanoidArm;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Applies custom ViewModel hand positioning, scale, equip drop prevention, and swing animations.
 */
@Mixin(FirstPersonHandsAndItemsRenderer.class)
public final class FirstPersonHandsAndItemsRendererMixin {
    @Inject(method="submitHandsWithItems",at=@At("HEAD"),cancellable=true)
    private void workuta$inspect(float partial,PoseStack pose,net.minecraft.client.renderer.SubmitNodeCollector collector,
            net.minecraft.client.renderer.state.level.PlayerRenderState player,
            net.minecraft.client.renderer.state.level.FirstPersonHandsAndItemsRenderState hands,CallbackInfo ci) {
        if(VisualStealth.isWorldVisualSuppressed()) return;
        var inspect=ModuleManager.getInstance().getInspect();
        if(inspect==null || !inspect.visible() || player.avatarRenderState==null) return;
        int watch=dev.workutadlc.cosmetic.CosmeticCatalog.ownWatch();
        if (watch < 0 || hands.handRenderSelection == null || hands.isScoping) return;
        if (inspect.submit(pose, collector, player.avatarRenderState)) ci.cancel();
    }

    @Inject(method = "applyItemArmTransform", at = @At("HEAD"), cancellable = true)
    private void pulse$applyHandOffsets(PoseStack poseStack, HumanoidArm arm, float equipProgress, CallbackInfo ci) {
        if (VisualStealth.isWorldVisualSuppressed()) {
            return;
        }
        ViewModelModule viewModel = ModuleManager.getInstance().getViewModel();
        if (viewModel != null && viewModel.isEnabled()) {
            viewModel.applyHandTransform(poseStack, arm, equipProgress);
            ci.cancel();
        }
    }

    @Inject(method = "swingArm", at = @At("HEAD"), cancellable = true)
    private void pulse$applyCustomSwing(float swingProgress, PoseStack poseStack, int armDir, HumanoidArm arm, CallbackInfo ci) {
        if (VisualStealth.isWorldVisualSuppressed()) {
            return;
        }
        ViewModelModule viewModel = ModuleManager.getInstance().getViewModel();
        if (viewModel != null && viewModel.isEnabled() && viewModel.applySwingTransform(poseStack, arm, swingProgress)) {
            ci.cancel();
        }
    }
}
