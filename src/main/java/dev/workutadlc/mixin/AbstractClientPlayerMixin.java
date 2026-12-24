package dev.workutadlc.mixin;

import dev.workutadlc.module.ModuleManager;
import dev.workutadlc.module.impl.NoRenderModule;
import dev.workutadlc.render.VisualStealth;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Locks dynamic FOV changes (sprint, bow, speed, flying) when NoRender.Dynamic FOV is enabled.
 */
@Mixin(AbstractClientPlayer.class)
public final class AbstractClientPlayerMixin {
    @Inject(method = "getFieldOfViewModifier", at = @At("HEAD"), cancellable = true)
    private void pulse$freezeDynamicFov(boolean isFirstPerson, float fovEffectScale, CallbackInfoReturnable<Float> cir) {
        if (VisualStealth.isWorldVisualSuppressed()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || (Object) this != mc.player) {
            return;
        }
        NoRenderModule noRender = ModuleManager.getInstance().getNoRender();
        if (noRender != null && noRender.isEnabled() && noRender.hideDynamicFov()) {
            cir.setReturnValue(1.0f);
        }
    }
}
