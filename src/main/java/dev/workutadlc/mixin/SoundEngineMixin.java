package dev.workutadlc.mixin;

import dev.workutadlc.module.ModuleManager;
import dev.workutadlc.module.PanicManager;
import dev.workutadlc.module.impl.AutoFishModule;
import dev.workutadlc.module.impl.NoRenderModule;
import dev.workutadlc.module.impl.SoundEspModule;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Forwards spatial world sound events to SoundESP and attenuates loud PvP/weather sounds via NoRender.
 */
@Mixin(SoundEngine.class)
public final class SoundEngineMixin {
    @Inject(method = "play", at = @At("HEAD"))
    private void pulse$trackSoundForEsp(SoundInstance sound, CallbackInfoReturnable<SoundEngine.PlayResult> cir) {
        if (PanicManager.isPanicked()) {
            return;
        }
        SoundEspModule soundEsp = ModuleManager.getInstance().getSoundEsp();
        if (soundEsp != null && soundEsp.isEnabled()) {
            soundEsp.onSoundPlayed(sound);
        }
        AutoFishModule autoFish = ModuleManager.getInstance().getAutoFish();
        if (autoFish != null && autoFish.isEnabled()) {
            autoFish.onSoundPlayed(sound);
        }
    }

    @Inject(
            method = "calculateVolume(Lnet/minecraft/client/resources/sounds/SoundInstance;)F",
            at = @At("RETURN"),
            cancellable = true
    )
    private void pulse$attenuateNoRenderSounds(SoundInstance sound, CallbackInfoReturnable<Float> cir) {
        if (sound == null || PanicManager.isPanicked()) {
            return;
        }
        NoRenderModule noRender = ModuleManager.getInstance().getNoRender();
        if (noRender != null && noRender.isEnabled()) {
            float mul = noRender.getSoundVolumeMultiplier(sound.getIdentifier());
            if (mul < 0.999f) {
                cir.setReturnValue(cir.getReturnValueF() * mul);
            }
        }
    }
}
