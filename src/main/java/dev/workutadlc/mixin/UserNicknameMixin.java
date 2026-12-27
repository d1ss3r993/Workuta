package dev.workutadlc.mixin;

import dev.workutadlc.gui.SessionNickname;
import net.minecraft.client.User;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(User.class)
public abstract class UserNicknameMixin {
    @Inject(method = "getName", at = @At("HEAD"), cancellable = true)
    private void workuta$nickname(CallbackInfoReturnable<String> result) {
        String alias = SessionNickname.alias((User)(Object)this);
        if (alias != null) result.setReturnValue(alias);
    }
}
