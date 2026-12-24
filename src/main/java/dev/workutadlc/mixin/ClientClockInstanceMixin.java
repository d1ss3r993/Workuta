package dev.workutadlc.mixin;

import dev.workutadlc.module.ModuleManager;
import dev.workutadlc.module.impl.AmbienceModule;
import dev.workutadlc.render.VisualStealth;
import net.minecraft.client.ClientClockManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Overrides client clock ticks when Ambience Time visual preset is active.
 */
@Mixin(ClientClockManager.ClientClockInstance.class)
public final class ClientClockInstanceMixin {
    @Inject(method = "totalTicks", at = @At("RETURN"), cancellable = true)
    private void pulse$overrideWorldTime(CallbackInfoReturnable<Long> cir) {
        if (VisualStealth.isWorldVisualSuppressed()) {
            return;
        }
        ModuleManager mm = ModuleManager.getInstance();
        AmbienceModule ambience = mm.getAmbience();
        if (ambience != null && ambience.isEnabled() && ambience.isTimeEnabled()) {
            cir.setReturnValue(ambience.getTimeTicks());
        }
    }
}
