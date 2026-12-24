package dev.workutadlc.mixin;

import com.mojang.blaze3d.platform.InputConstants;
import dev.workutadlc.bind.BindManager;
import dev.workutadlc.friend.FriendManager;
import dev.workutadlc.module.ModuleManager;
import dev.workutadlc.module.PanicManager;
import dev.workutadlc.module.impl.AutoSwapModule;
import dev.workutadlc.module.impl.EmotesModule;
import dev.workutadlc.module.impl.FreeLookModule;
import dev.workutadlc.module.impl.FreecamModule;
import dev.workutadlc.module.impl.MiddleClickFunctionModule;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.input.MouseButtonInfo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MouseHandler.class)
public final class MouseHandlerMixin {
    @Shadow
    private double accumulatedDX;

    @Shadow
    private double accumulatedDY;

    @Inject(method = "onButton", at = @At("HEAD"), cancellable = true)
    private void pulse$onMouseButton(long window, MouseButtonInfo buttonInfo, int action, CallbackInfo ci) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.getWindow() == null || window == 0L || window != mc.getWindow().handle()) {
            return;
        }
        ModuleManager mm = ModuleManager.getInstance();
        AutoSwapModule swap = mm.getAutoSwap();
        if (swap != null && swap.handleWheelMouseButton(buttonInfo.button(), action)) {
            if (action == 0) {
                BindManager.getInstance().onMouseButton(buttonInfo.button(), action, buttonInfo.modifiers());
            }
            ci.cancel();
            return;
        }
        EmotesModule emotes = mm.getEmotes();
        if (emotes != null && emotes.handleWheelMouseButton(buttonInfo.button(), action)) {
            if (action == 0) {
                BindManager.getInstance().onMouseButton(buttonInfo.button(), action, buttonInfo.modifiers());
            }
            ci.cancel();
            return;
        }
        MiddleClickFunctionModule mcf = mm.getMiddleClickFunction();
        if (mcf != null && mcf.shouldConsumeMouseButton(buttonInfo.button(), action, buttonInfo.modifiers())) {
            BindManager.getInstance().onMouseButton(buttonInfo.button(), action, buttonInfo.modifiers());
            ci.cancel();
            return;
        }
        if (action == 1 && buttonInfo.button() == InputConstants.MOUSE_BUTTON_MIDDLE
                && !PanicManager.isPanicked()
                && FriendManager.getInstance().handleMiddleClick()) {
            ci.cancel();
            return;
        }
        BindManager.getInstance().onMouseButton(buttonInfo.button(), action, buttonInfo.modifiers());
    }

    @Inject(method = "turnPlayer", at = @At("HEAD"), cancellable = true)
    private void pulse$interceptMouseTurn(double movementTime, CallbackInfo ci) {
        ModuleManager mm = ModuleManager.getInstance();
        AutoSwapModule swap = mm.getAutoSwap();
        if (swap != null && swap.isWheelOpen()) {
            swap.onMouseDelta(this.accumulatedDX, this.accumulatedDY);
            this.accumulatedDX = 0.0;
            this.accumulatedDY = 0.0;
            ci.cancel();
            return;
        }
        EmotesModule emotes = mm.getEmotes();
        if (emotes != null && emotes.isWheelOpen()) {
            emotes.onMouseDelta(this.accumulatedDX, this.accumulatedDY);
            this.accumulatedDX = 0.0;
            this.accumulatedDY = 0.0;
            ci.cancel();
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        double sens = mc != null && mc.options != null ? mc.options.sensitivity().get() : 0.5;
        if (dev.workutadlc.neuro.Neuro.turnCamera(this.accumulatedDX, this.accumulatedDY, sens)) {
            this.accumulatedDX = 0.0;
            this.accumulatedDY = 0.0;
            ci.cancel();
            return;
        }
        FreecamModule freecam = mm.getFreecam();
        if (freecam != null && freecam.isEnabled()) {
            freecam.onMouseDelta(this.accumulatedDX, this.accumulatedDY, sens);
            this.accumulatedDX = 0.0;
            this.accumulatedDY = 0.0;
            ci.cancel();
            return;
        }
        FreeLookModule freeLook = mm.getFreeLook();
        if (freeLook != null && freeLook.isEnabled()) {
            freeLook.onMouseDelta(this.accumulatedDX, this.accumulatedDY, sens);
            this.accumulatedDX = 0.0;
            this.accumulatedDY = 0.0;
            ci.cancel();
        }
    }
}
