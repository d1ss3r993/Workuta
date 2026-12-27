package dev.workutadlc.mixin;

import dev.workutadlc.module.ModuleManager;
import dev.workutadlc.module.impl.AmbienceModule;
import dev.workutadlc.module.impl.NoRenderModule;
import dev.workutadlc.render.VisualStealth;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.WeatherEffectRenderer;
import net.minecraft.client.renderer.state.level.WeatherRenderState;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Cancels weather precipitation rendering when NoRender.Weather or Ambience.Weather=Clear is active.
 */
@Mixin(WeatherEffectRenderer.class)
public final class WeatherEffectRendererMixin {
    @Inject(method = "extractRenderState", at = @At("HEAD"), cancellable = true)
    private void pulse$hideWeather(ClientLevel level, float partialTicks, Vec3 camPos, WeatherRenderState state, CallbackInfo ci) {
        if (VisualStealth.isWorldVisualSuppressed()) {
            return;
        }
        NoRenderModule noRender = ModuleManager.getInstance().getNoRender();
        AmbienceModule ambience = ModuleManager.getInstance().getAmbience();
        var rain=ModuleManager.getInstance().getRainCore();
        if ((rain!=null && rain.active()) || (noRender != null && noRender.isEnabled() && noRender.hideWeather())
                || (ambience != null && ambience.shouldClearWeather())) {
            if (state != null) {
                state.reset();
            }
            ci.cancel();
        }
    }
}
