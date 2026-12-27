package dev.workutadlc.mixin;

import dev.workutadlc.bind.Bind;
import dev.workutadlc.bind.BindManager;
import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.KeyEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(KeyboardHandler.class)
public final class KeyboardHandlerMixin {
    @Inject(method = "keyPress", at = @At("HEAD"), cancellable = true)
    private void pulse$onKeyPress(long window, int action, KeyEvent event, CallbackInfo ci) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.getWindow() == null || window == 0L || window != mc.getWindow().handle()) {
            return;
        }
        if (event.key() == com.mojang.blaze3d.platform.InputConstants.KEY_ESCAPE && action == 1
                && mc.gui != null && mc.gui.screen() == null) {
            var emotes = dev.workutadlc.module.ModuleManager.getInstance().getEmotes();
            if (emotes != null && emotes.cancelEmote()) {
                ci.cancel();
                return;
            }
        }
        BindManager.getInstance().onKeyEvent(event.key(), action, Bind.fromInputModifiers(event.modifiers()));
    }
}
