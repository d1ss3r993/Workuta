package dev.workutadlc.mixin;

import dev.workutadlc.module.ModuleManager;
import dev.workutadlc.module.impl.NoRenderModule;
import dev.workutadlc.render.VisualStealth;
import net.minecraft.client.renderer.fog.environment.MobEffectFogEnvironment;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.material.FogType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Disables Blindness and Darkness fog environments when NoRender -> Blindness is enabled.
 */
@Mixin(MobEffectFogEnvironment.class)
public abstract class MobEffectFogEnvironmentMixin {
    @Inject(method = "isApplicable", at = @At("HEAD"), cancellable = true)
    private void pulse$disableBlindnessFog(FogType fogType, Entity entity, CallbackInfoReturnable<Boolean> cir) {
        if (VisualStealth.isWorldVisualSuppressed()) {
            return;
        }
        NoRenderModule noRender = ModuleManager.getInstance().getNoRender();
        if (noRender != null && noRender.isEnabled() && noRender.hideBlindness()) {
            cir.setReturnValue(false);
        }
    }
}
