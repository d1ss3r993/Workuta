package dev.workutadlc.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.workutadlc.module.impl.OptimizationModule;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(HumanoidArmorLayer.class)
abstract class HumanoidArmorLayerMixin {
    @Inject(method = "submit(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;"
            + "ILnet/minecraft/client/renderer/entity/state/HumanoidRenderState;FF)V",
            at = @At("HEAD"), cancellable = true)
    private void workuta$skipDistant(PoseStack pose, SubmitNodeCollector collector, int light,
            HumanoidRenderState state, float yaw, float pitch, CallbackInfo ci) {
        if (OptimizationModule.skip(state,OptimizationModule.Layer.ARMOR)) ci.cancel();
    }
}
