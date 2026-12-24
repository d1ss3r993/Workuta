package dev.workutadlc.mixin;

import dev.workutadlc.module.ModuleManager;
import dev.workutadlc.module.impl.EmotesModule;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Applies client-side visual Emotes limb poses onto the local PlayerModel.
 */
@Mixin(PlayerModel.class)
public final class PlayerModelMixin {
    @Inject(method = "setupAnim(Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;)V", at = @At("TAIL"))
    private void pulse$applyEmotesPose(AvatarRenderState state, CallbackInfo ci) {
        EmotesModule emotes = ModuleManager.getInstance().getEmotes();
        if (emotes != null && emotes.isEnabled()) {
            emotes.applyPlayerModelPose((PlayerModel) (Object) this, state);
        }
    }
}
