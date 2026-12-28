package dev.workutadlc.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.workutadlc.module.ModuleManager;
import dev.workutadlc.module.impl.EmotesModule;
import dev.workutadlc.module.impl.NameTagsModule;
import dev.workutadlc.render.EmotesRenderLayer;
import dev.workutadlc.render.VisualStealth;
import dev.workutadlc.util.SilentRotationManager;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Registers the blocky 3D Emotes render layer on AvatarRenderer and elevates the player's
 * render offset when seated on the visual Pitbike emote.
 */
@Mixin(AvatarRenderer.class)
public final class AvatarRendererMixin {
    @Inject(method="renderRightHand",at=@At("TAIL"))
    private void workuta$watch(PoseStack pose, SubmitNodeCollector collector, int light,
            net.minecraft.resources.Identifier texture, boolean sleeve, CallbackInfo ci) {
        if (VisualStealth.isWorldVisualSuppressed()) return;
        int watch=dev.workutadlc.cosmetic.CosmeticCatalog.ownWatch();
        if (watch < 0) return;
        var model=((AvatarRenderer<?>)(Object)this).getModel();
        var inspect = ModuleManager.getInstance().getInspect();
        dev.workutadlc.cosmetic.WristWatch.attach(pose,collector,model.rightArm,watch,
                inspect != null && inspect.visible());
    }

    @Inject(method = "<init>", at = @At("TAIL"))
    private void pulse$attachEmotesLayer(EntityRendererProvider.Context ctx, boolean slim, CallbackInfo ci) {
        AvatarRenderer<?> self = (AvatarRenderer<?>) (Object) this;
        ((LivingEntityRendererAccessor) self).pulse$addLayer(new EmotesRenderLayer(self));
        ((LivingEntityRendererAccessor) self).pulse$addLayer(new dev.workutadlc.cosmetic.CosmeticLayer(self));
    }

    @Inject(
            method = "getRenderOffset(Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;)Lnet/minecraft/world/phys/Vec3;",
            at = @At("RETURN"),
            cancellable = true
    )
    private void pulse$applyEmoteSeatOffset(AvatarRenderState state, CallbackInfoReturnable<Vec3> cir) {
        EmotesModule emotes = ModuleManager.getInstance().getEmotes();
        if (emotes == null || !emotes.isEnabled()) {
            return;
        }
        double dy = emotes.getSeatRenderOffsetY(state);
        if (Math.abs(dy) > 1e-4) {
            Vec3 base = cir.getReturnValue();
            cir.setReturnValue(base != null ? base.add(0.0, dy, 0.0) : new Vec3(0.0, dy, 0.0));
        }
    }

    @Inject(
            method = "shouldShowName(Lnet/minecraft/world/entity/Avatar;D)Z",
            at = @At("HEAD"),
            cancellable = true
    )
    private void pulse$hideVanillaAvatarNameFlag(
            Avatar entity, double squaredDistance, CallbackInfoReturnable<Boolean> cir
    ) {
        NameTagsModule nameTags = ModuleManager.getInstance().getNameTags();
        if (NameTagsModule.shouldHideVanillaNameTag(
                nameTags != null && nameTags.isEnabled(),
                VisualStealth.isWorldVisualSuppressed(),
                true
        )) {
            cir.setReturnValue(false);
        }
    }

    @Inject(
            method = "submitNameDisplay(Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private void pulse$cancelVanillaAvatarNameDisplay(
            AvatarRenderState state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState cameraState,
            CallbackInfo ci
    ) {
        NameTagsModule nameTags = ModuleManager.getInstance().getNameTags();
        if (NameTagsModule.shouldHideVanillaNameTag(
                nameTags != null && nameTags.isEnabled(),
                VisualStealth.isWorldVisualSuppressed(),
                true
        )) {
            ci.cancel();
        }
    }

    @Inject(
            method = "extractRenderState(Lnet/minecraft/world/entity/Avatar;Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;F)V",
            at = @At("TAIL")
    )
    private void pulse$applySilentThirdPersonVisual(
            net.minecraft.world.entity.Avatar entity,
            AvatarRenderState state,
            float partialTicks,
            CallbackInfo ci
    ) {
        net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
        if (mc == null || entity != mc.player || state == null) {
            return;
        }
        if (VisualStealth.isWorldVisualSuppressed() || !SilentRotationManager.isVisualActive()) {
            return;
        }
        float[] rot = SilentRotationManager.interpolateVisual(partialTicks);
        float silentYaw = rot[0];
        float silentPitch = rot[1];
        if (state.isFallFlying) {
            state.bodyRot = silentYaw;
            state.yRot = 0.0f;
            state.xRot = silentPitch;
            state.shouldApplyFlyingYRot = false;
            state.flyingYRot = 0.0f;
            return;
        }
        float diff = SilentRotationManager.wrapDegrees(silentYaw - state.bodyRot);
        if (Math.abs(diff) > 45.0f) {
            state.bodyRot += diff - Math.signum(diff) * 45.0f;
        }
        state.yRot = SilentRotationManager.wrapDegrees(silentYaw - state.bodyRot);
        state.xRot = silentPitch;
    }
}
