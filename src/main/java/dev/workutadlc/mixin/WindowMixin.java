package dev.workutadlc.mixin;

import com.mojang.blaze3d.platform.Window;
import dev.workutadlc.bind.BindManager;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Window.class)
public final class WindowMixin {
    @Inject(method = "onFocus", at = @At("TAIL"))
    private void pulse$onWindowFocus(boolean focused, CallbackInfo ci) {
        BindManager.getInstance().onWindowFocusChanged(focused);
        if (focused) {
            Minecraft mc = Minecraft.getInstance();
            if (mc != null) {
                mc.invalidateSurfaceConfiguration();
            }
        }
    }
}
