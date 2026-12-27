package dev.workutadlc.mixin;

import dev.workutadlc.module.ModuleManager;
import dev.workutadlc.module.PanicManager;
import dev.workutadlc.module.impl.EntityEspModule;
import dev.workutadlc.module.impl.FastPlaceModule;
import dev.workutadlc.module.impl.FreecamModule;
import dev.workutadlc.module.impl.NoFriendDamageModule;
import dev.workutadlc.render.VisualStealth;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.EntityHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Minecraft.class)
public final class MinecraftMixin {
    @Inject(method = "getGameProfile", at = @At("RETURN"), cancellable = true)
    private void workuta$profileName(CallbackInfoReturnable<com.mojang.authlib.GameProfile> result) {
        String alias = dev.workutadlc.gui.SessionNickname.alias(((Minecraft)(Object)this).getUser());
        var profile = result.getReturnValue();
        if (alias != null && profile != null && !alias.equals(profile.name()))
            result.setReturnValue(new com.mojang.authlib.GameProfile(profile.id(), alias, profile.properties()));
    }

    @Shadow
    private int rightClickDelay;
    @Inject(method = "shouldEntityAppearGlowing", at = @At("HEAD"), cancellable = true)
    private void pulse$forceEntityGlow(Entity entity, CallbackInfoReturnable<Boolean> cir) {
        if (entity == null || VisualStealth.isWorldVisualSuppressed()) {
            return;
        }
        EntityEspModule esp = ModuleManager.getInstance().getEntityEsp();
        if (esp != null && esp.isEnabled() && esp.shouldGlow(entity)) {
            cir.setReturnValue(true);
        }
    }

    @Inject(method = "startAttack", at = @At("HEAD"), cancellable = true)
    private void pulse$cancelAttackInFreecamOrFriend(CallbackInfoReturnable<Boolean> cir) {
        Minecraft self = (Minecraft) (Object) this;
        if (self.player == null || self.level == null) {
            return;
        }
        FreecamModule freecam = ModuleManager.getInstance().getFreecam();
        if (freecam != null && freecam.isEnabled()) {
            cir.setReturnValue(false);
            return;
        }
        if (self.hitResult instanceof EntityHitResult hit) {
            NoFriendDamageModule nfd = ModuleManager.getInstance().getNoFriendDamage();
            if (nfd != null && nfd.shouldBlockSwing(hit.getEntity())) {
                nfd.onAttackBlocked(hit.getEntity());
                cir.setReturnValue(false);
            }
        }
    }

    @Inject(method = "tick", at = @At("TAIL"))
    private void pulse$applyFastPlaceDelay(CallbackInfo ci) {
        if (PanicManager.isPanicked()) {
            return;
        }
        Minecraft self = (Minecraft) (Object) this;
        FastPlaceModule fp = ModuleManager.getInstance().getFastPlace();
        if (fp != null && fp.isEnabled() && self.player != null) {
            this.rightClickDelay = fp.applyDelay(self.player, this.rightClickDelay);
        }
    }
}
