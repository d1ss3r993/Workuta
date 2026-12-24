package dev.workutadlc.mixin;

import dev.workutadlc.module.ModuleManager;
import dev.workutadlc.module.PanicManager;
import dev.workutadlc.module.impl.TimerModule;
import net.minecraft.client.DeltaTracker;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Scales deltaTicks via TimerModule without touching vanilla TPS targets.
 */
@Mixin(DeltaTracker.Timer.class)
public final class DeltaTrackerTimerMixin {
    @Shadow
    private float deltaTicks;

    @Inject(
            method = "advanceGameTime",
            at = @At(
                    value = "FIELD",
                    target = "Lnet/minecraft/client/DeltaTracker$Timer;deltaTicks:F",
                    opcode = Opcodes.PUTFIELD,
                    shift = At.Shift.AFTER
            )
    )
    private void pulse$scaleTimerDeltaTicks(long millis, CallbackInfoReturnable<Integer> cir) {
        if (PanicManager.isPanicked()) {
            return;
        }
        TimerModule timer = ModuleManager.getInstance().getTimer();
        if (timer != null && timer.isEnabled()) {
            float mul = timer.getEffectiveMultiplier();
            if (mul != 1.0f) {
                this.deltaTicks *= mul;
            }
        }
    }
}
