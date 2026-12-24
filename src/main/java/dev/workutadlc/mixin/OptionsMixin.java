package dev.workutadlc.mixin;

import dev.workutadlc.gui.WorkutaDLCMainMenuScreen;
import dev.workutadlc.gui.PulseClickGuiScreen;
import dev.workutadlc.render.VisualStealth;
import dev.workutadlc.theme.M3ThemeManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Options.class)
public final class OptionsMixin {
    @Inject(method = "getMenuBackgroundBlurriness", at = @At("HEAD"), cancellable = true)
    private void pulse$overrideMenuBlurStrength(CallbackInfoReturnable<Integer> cir) {
        if (VisualStealth.isClickGuiSuppressed()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.gui != null
                && (mc.gui.screen() instanceof WorkutaDLCMainMenuScreen || mc.gui.screen() instanceof PulseClickGuiScreen)) {
            M3ThemeManager theme = M3ThemeManager.getInstance();
            cir.setReturnValue(theme.isBlurEnabled() ? theme.getBlurStrength() : 0);
        }
    }
}
