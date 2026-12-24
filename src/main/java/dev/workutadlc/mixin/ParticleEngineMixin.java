package dev.workutadlc.mixin;

import dev.workutadlc.module.ModuleManager;
import dev.workutadlc.module.impl.NoRenderModule;
import dev.workutadlc.render.VisualStealth;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Suppresses heavy crystal/explosion/flash particles when NoRender.Crystal Particles is selected.
 */
@Mixin(ParticleEngine.class)
public final class ParticleEngineMixin {
    @Inject(method = "createParticle", at = @At("HEAD"), cancellable = true)
    private void pulse$hideCrystalAndExplosionParticles(
            ParticleOptions options, double x, double y, double z,
            double xd, double yd, double zd,
            CallbackInfoReturnable<Particle> cir
    ) {
        if (options == null || VisualStealth.isWorldVisualSuppressed()) {
            return;
        }
        NoRenderModule noRender = ModuleManager.getInstance().getNoRender();
        if (noRender == null || !noRender.isEnabled() || !noRender.hideCrystalParticles()) {
            return;
        }
        var type = options.getType();
        if (type == ParticleTypes.EXPLOSION
                || type == ParticleTypes.EXPLOSION_EMITTER
                || type == ParticleTypes.FLASH
                || type == ParticleTypes.GUST_EMITTER_LARGE
                || type == ParticleTypes.GUST_EMITTER_SMALL) {
            cir.setReturnValue(null);
        }
    }
}
