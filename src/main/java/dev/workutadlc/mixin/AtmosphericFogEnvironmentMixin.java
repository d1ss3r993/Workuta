package dev.workutadlc.mixin;

import dev.workutadlc.module.ModuleManager;
import dev.workutadlc.module.impl.AmbienceModule;
import dev.workutadlc.module.impl.NoRenderModule;
import dev.workutadlc.render.VisualStealth;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.fog.environment.AtmosphericFogEnvironment;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Prevents vanilla rain/thunderstorm weather from thickening or darkening world fog
 * when Ambience Fog, Clear Weather, or NoRender Weather/Fog is active.
 */
@Mixin(AtmosphericFogEnvironment.class)
public abstract class AtmosphericFogEnvironmentMixin {
    @Shadow
    private float rainFogMultiplier;

    @Inject(method = "updateRainFogState", at = @At("TAIL"))
    private void pulse$preventRainFogIntensification(
            Camera camera, ClientLevel level, DeltaTracker deltaTracker, CallbackInfo ci
    ) {
        if (VisualStealth.isWorldVisualSuppressed()) {
            return;
        }
        ModuleManager mm = ModuleManager.getInstance();
        AmbienceModule ambience = mm.getAmbience();
        NoRenderModule noRender = mm.getNoRender();
        boolean suppressRainFog = (ambience != null && ambience.isEnabled()
                && (ambience.isFogEnabled() || ambience.shouldClearWeather()))
                || (noRender != null && noRender.isEnabled()
                && (noRender.hideFog() || noRender.hideWeather()));
        if (suppressRainFog) {
            this.rainFogMultiplier = 0.0f;
        }
    }
}
