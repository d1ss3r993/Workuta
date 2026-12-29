package dev.workutadlc.mixin;

import dev.workutadlc.module.ModuleManager;
import dev.workutadlc.module.PanicManager;
import dev.workutadlc.module.impl.AutoAuthModule;
import dev.workutadlc.module.impl.AutoGGModule;
import dev.workutadlc.module.impl.ChatHelperModule;
import dev.workutadlc.module.impl.KillEffectModule;
import dev.workutadlc.module.impl.NameProtectModule;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.multiplayer.chat.GuiMessageSource;
import net.minecraft.client.multiplayer.chat.GuiMessageTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MessageSignature;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Expands chat history limit (100 -> 1000) and forwards incoming chat lines to ChatHelper.
 */
@Mixin(ChatComponent.class)
public abstract class ChatComponentMixin {
    @Shadow protected abstract int getWidth();
    @Shadow protected abstract int getLineHeight();
    @Shadow protected abstract double getScale();

    // Vanilla already counted the non-faded lines, including wrapped messages.
    @Inject(method = "forEachLine", at = @At("RETURN"))
    private void workuta$chatBounds(CallbackInfoReturnable<Integer> result) {
        float scale = (float)getScale();
        dev.workutadlc.gui.HudDragManager.getInstance().noteChat(getWidth() + 16 * scale,
                result.getReturnValueI() * getLineHeight() * scale);
    }

    @ModifyConstant(
            method = {"addMessageToQueue", "addMessageToDisplayQueue"},
            constant = @Constant(intValue = 100)
    )
    private int pulse$expandChatHistoryLimit(int original) {
        ChatHelperModule chatHelper = ModuleManager.getInstance().getChatHelper();
        return (chatHelper != null && chatHelper.isMoreHistoryEnabled()) ? 1000 : original;
    }

    @Inject(method = "addRecentChat", at = @At("HEAD"), cancellable = true)
    private void pulse$hidePanicChatHistory(String message, CallbackInfo ci) {
        if (PanicManager.isPanicChatCommand(message) || AutoAuthModule.isAuthChatCommand(message)) {
            ci.cancel();
        }
    }

    @Inject(
            method = "addMessage(Lnet/minecraft/network/chat/Component;Lnet/minecraft/network/chat/MessageSignature;Lnet/minecraft/client/multiplayer/chat/GuiMessageSource;Lnet/minecraft/client/multiplayer/chat/GuiMessageTag;)V",
            at = @At("HEAD")
    )
    private void pulse$onIncomingChat(
            Component message, MessageSignature signature, GuiMessageSource source, GuiMessageTag tag, CallbackInfo ci
    ) {
        if (PanicManager.isPanicked()) {
            return;
        }
        boolean isPlayer = source == GuiMessageSource.PLAYER;
        ModuleManager mm = ModuleManager.getInstance();
        ChatHelperModule chatHelper = mm.getChatHelper();
        if (chatHelper != null && chatHelper.isEnabled()) {
            chatHelper.onIncomingChat(message, isPlayer);
        }
        KillEffectModule killEffect = mm.getKillEffect();
        if (killEffect != null && killEffect.isEnabled()) {
            killEffect.onServerMessage(message, isPlayer);
        }
        AutoGGModule autoGg = mm.getAutoGg();
        if (autoGg != null && autoGg.isEnabled()) {
            autoGg.onServerMessage(message, isPlayer);
        }
        AutoAuthModule autoAuth = mm.getAutoAuth();
        if (autoAuth != null && autoAuth.isEnabled()) {
            autoAuth.onServerMessage(message, isPlayer);
        }
    }

    @ModifyVariable(
            method = "addMessage(Lnet/minecraft/network/chat/Component;Lnet/minecraft/network/chat/MessageSignature;Lnet/minecraft/client/multiplayer/chat/GuiMessageSource;Lnet/minecraft/client/multiplayer/chat/GuiMessageTag;)V",
            at = @At("HEAD"),
            argsOnly = true
    )
    private Component pulse$protectNamesInChat(Component message) {
        if (message == null || PanicManager.isPanicked()) {
            return message;
        }
        NameProtectModule nameProtect = ModuleManager.getInstance().getNameProtect();
        if (nameProtect != null && nameProtect.isEnabled()) {
            return nameProtect.protectChatComponent(message);
        }
        return message;
    }
}
