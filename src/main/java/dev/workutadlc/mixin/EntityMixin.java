package dev.workutadlc.mixin;

import dev.workutadlc.friend.FriendManager;
import dev.workutadlc.module.ModuleManager;
import dev.workutadlc.module.PanicManager;
import dev.workutadlc.module.impl.EntityEspModule;
import dev.workutadlc.module.impl.HitBoxesModule;
import dev.workutadlc.module.impl.NoPushModule;
import dev.workutadlc.module.impl.NoSlowModule;
import dev.workutadlc.render.VisualStealth;
import dev.workutadlc.theme.M3ThemeManager;
import dev.workutadlc.util.SilentRotationManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Entity.class)
public final class EntityMixin {
    @Unique
    private boolean pulse$moveFixApplied;
    @Unique
    private float pulse$savedMoveYaw;
    @Unique
    private float pulse$savedMoveYawO;
    @Inject(method = "push(Lnet/minecraft/world/entity/Entity;)V", at = @At("HEAD"), cancellable = true)
    private void pulse$cancelEntityPush(Entity other, CallbackInfo ci) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null) {
            return;
        }
        boolean involvesLocal = ((Object) this == mc.player && other instanceof Avatar)
                || (other == mc.player && (Object) this instanceof Avatar);
        if (!involvesLocal) {
            return;
        }
        NoPushModule noPush = ModuleManager.getInstance().getNoPush();
        if (noPush != null && noPush.isEnabled() && noPush.isPlayers()) {
            ci.cancel();
        }
    }

    @Inject(method = "getTeamColor", at = @At("HEAD"), cancellable = true)
    private void pulse$overrideGlowColor(CallbackInfoReturnable<Integer> cir) {
        if (VisualStealth.isWorldVisualSuppressed()) {
            return;
        }
        EntityEspModule esp = ModuleManager.getInstance().getEntityEsp();
        Entity self = (Entity) (Object) this;
        if (esp != null && esp.isEnabled() && esp.shouldGlow(self)) {
            if (FriendManager.getInstance().isFriend(self)) {
                cir.setReturnValue(FriendManager.FRIEND_COLOR & 0x00FFFFFF);
                return;
            }
            if (esp.isThemeColor()) {
                cir.setReturnValue(M3ThemeManager.getInstance().getScheme().primary() & 0x00FFFFFF);
            }
        }
    }

    @Inject(method = "moveRelative", at = @At("HEAD"))
    private void pulse$applyMoveFixYaw(float speed, Vec3 movementInput, CallbackInfo ci) {
        if (!((Object) this instanceof LocalPlayer self)) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player != self) {
            return;
        }
        Float targetMoveYaw = SilentRotationManager.resolveMoveFixYaw(self);
        if (targetMoveYaw == null) {
            return;
        }
        pulse$savedMoveYaw = self.getYRot();
        pulse$savedMoveYawO = self.yRotO;
        self.setYRot(targetMoveYaw);
        self.yRotO = targetMoveYaw;
        pulse$moveFixApplied = true;
    }

    @Inject(method = "moveRelative", at = @At("RETURN"))
    private void pulse$restoreMoveFixYaw(float speed, Vec3 movementInput, CallbackInfo ci) {
        if (!pulse$moveFixApplied || !((Object) this instanceof LocalPlayer self)) {
            pulse$moveFixApplied = false;
            return;
        }
        self.setYRot(pulse$savedMoveYaw);
        self.yRotO = pulse$savedMoveYawO;
        pulse$moveFixApplied = false;
    }

    @Inject(method = "makeStuckInBlock", at = @At("HEAD"), cancellable = true)
    private void pulse$cancelSlowInBlock(BlockState state, Vec3 motionMultiplier, CallbackInfo ci) {
        if (!((Object) this instanceof LocalPlayer)) {
            return;
        }
        NoSlowModule noSlow = ModuleManager.getInstance().getNoSlow();
        if (noSlow != null && noSlow.shouldCancelStuckInBlock(state)) {
            ci.cancel();
        }
    }

    @Inject(method = "getPickRadius", at = @At("RETURN"), cancellable = true)
    private void pulse$expandHitboxPickRadius(CallbackInfoReturnable<Float> cir) {
        if (PanicManager.isPanicked()) {
            return;
        }
        HitBoxesModule hb = ModuleManager.getInstance().getHitBoxes();
        if (hb != null && hb.isEnabled()) {
            float extra = hb.getExtraPickRadius((Entity) (Object) this);
            if (extra > 0.0f) {
                cir.setReturnValue(cir.getReturnValueF() + extra);
            }
        }
    }
}
