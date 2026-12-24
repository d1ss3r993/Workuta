package dev.workutadlc.mixin;

import dev.workutadlc.module.ModuleManager;
import dev.workutadlc.module.impl.AmbienceModule;
import dev.workutadlc.module.impl.FullbrightModule;
import dev.workutadlc.module.impl.NoRenderModule;
import dev.workutadlc.render.VisualStealth;
import net.minecraft.client.renderer.LightmapRenderStateExtractor;
import net.minecraft.client.renderer.state.LightmapRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LightmapRenderStateExtractor.class)
public final class LightmapRenderStateExtractorMixin {
    @Shadow
    private boolean needsUpdate;

    @Unique
    private boolean pulse$wasStealthSuppressed;
    @Unique
    private int pulse$lastAmbienceSig = Integer.MIN_VALUE;
    @Unique
    private int pulse$lastFullbrightSig = Integer.MIN_VALUE;
    @Unique
    private boolean pulse$lastHideBlindness;

    @Inject(method = "extract", at = @At("HEAD"))
    private void pulse$beforeExtract(LightmapRenderState state, float partialTicks, CallbackInfo ci) {
        boolean suppressed = VisualStealth.isWorldVisualSuppressed();
        if (suppressed != this.pulse$wasStealthSuppressed) {
            this.pulse$wasStealthSuppressed = suppressed;
            this.needsUpdate = true;
            if (suppressed) {
                return;
            }
        }
        if (suppressed) {
            return;
        }
        ModuleManager mm = ModuleManager.getInstance();
        FullbrightModule fb = mm.getFullbright();
        AmbienceModule ambience = mm.getAmbience();
        NoRenderModule noRender = mm.getNoRender();

        int fbSig = fb != null ? fb.getLightmapSignature() : 0;
        int ambSig = ambience != null ? ambience.getWorldColorSignature() : 0;
        boolean hideBlind = noRender != null && noRender.isEnabled() && noRender.hideBlindness();

        if (fbSig != this.pulse$lastFullbrightSig
                || ambSig != this.pulse$lastAmbienceSig
                || hideBlind != this.pulse$lastHideBlindness) {
            this.pulse$lastFullbrightSig = fbSig;
            this.pulse$lastAmbienceSig = ambSig;
            this.pulse$lastHideBlindness = hideBlind;
            this.needsUpdate = true;
        }
    }

    @Inject(method = "extract", at = @At("RETURN"))
    private void pulse$afterExtract(LightmapRenderState state, float partialTicks, CallbackInfo ci) {
        if (state == null || !state.needsUpdate || VisualStealth.isWorldVisualSuppressed()) {
            return;
        }
        ModuleManager mm = ModuleManager.getInstance();
        FullbrightModule fb = mm.getFullbright();
        if (fb != null && fb.isEnabled()) {
            if (fb.isGammaMode()) {
                state.brightness = fb.getBrightnessValue();
            } else {
                state.nightVisionEffectIntensity = 1.0f;
            }
            state.darknessEffectScale = 0.0f;
        }
        NoRenderModule noRender = mm.getNoRender();
        if (noRender != null && noRender.isEnabled() && noRender.hideBlindness()) {
            state.darknessEffectScale = 0.0f;
        }
        AmbienceModule ambience = mm.getAmbience();
        if (ambience != null && ambience.isEnabled() && ambience.isWorldColorEnabled()) {
            ambience.applyWorldLightmap(state);
        }
    }
}
