package dev.workutadlc.mixin;

import dev.workutadlc.module.ModuleManager;
import dev.workutadlc.module.impl.AspectRatioModule;
import dev.workutadlc.module.impl.FreeLookModule;
import dev.workutadlc.module.impl.FreecamModule;
import dev.workutadlc.module.impl.NoRenderModule;
import dev.workutadlc.module.impl.ZoomModule;
import dev.workutadlc.render.VisualStealth;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArgs;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.spongepowered.asm.mixin.injection.invoke.arg.Args;

@Mixin(Camera.class)
public abstract class CameraMixin {
    @Shadow
    private Entity entity;
    @Shadow
    private boolean detached;
    @Shadow
    private float eyeHeight;
    @Shadow
    private float eyeHeightOld;

    @Shadow
    protected abstract void setRotation(float yRot, float xRot);

    @Shadow
    protected abstract void setPosition(double x, double y, double z);

    @Shadow
    protected abstract void move(float forward, float up, float left);

    @Shadow
    private float getMaxZoom(float dist) {
        return dist;
    }

    @Inject(method = "alignWithEntity", at = @At("TAIL"))
    private void pulse$applyFreecamAndFreeLook(float partialTicks, CallbackInfo ci) {
        if (VisualStealth.isWorldVisualSuppressed()) {
            return;
        }
        var trainingEye = dev.workutadlc.neuro.Neuro.cameraPosition();
        if (trainingEye != null) {
            this.detached = true;
            this.setRotation(dev.workutadlc.neuro.Neuro.cameraYaw(), dev.workutadlc.neuro.Neuro.cameraPitch());
            this.setPosition(trainingEye.x, trainingEye.y, trainingEye.z);
            return;
        }
        FreecamModule freecam = ModuleManager.getInstance().getFreecam();
        if (freecam != null && freecam.isEnabled()) {
            this.detached = true;
            this.setRotation(freecam.getCamYaw(), freecam.getCamPitch());
            this.setPosition(freecam.getCamX(), freecam.getCamY(), freecam.getCamZ());
            return;
        }
        FreeLookModule freeLook = ModuleManager.getInstance().getFreeLook();
        if (freeLook != null && freeLook.isEnabled() && this.entity != null) {
            this.detached = true;
            double ex = Mth.lerp(partialTicks, this.entity.xo, this.entity.getX());
            double ey = Mth.lerp(partialTicks, this.entity.yo, this.entity.getY())
                    + Mth.lerp(partialTicks, this.eyeHeightOld, this.eyeHeight);
            double ez = Mth.lerp(partialTicks, this.entity.zo, this.entity.getZ());
            this.setPosition(ex, ey, ez);
            this.setRotation(freeLook.getYaw(), freeLook.getPitch());
            NoRenderModule nr = ModuleManager.getInstance().getNoRender();
            if (nr != null && nr.isEnabled() && nr.isCameraClip()) {
                this.move(-freeLook.getDistance(), 0.0f, 0.0f);
            } else {
                this.move(-this.getMaxZoom(freeLook.getDistance()), 0.0f, 0.0f);
            }
        }
    }

    @Inject(method = "calculateFov", at = @At("RETURN"), cancellable = true)
    private void pulse$modifyFov(float partialTicks, CallbackInfoReturnable<Float> cir) {
        if (VisualStealth.isWorldVisualSuppressed()) {
            return;
        }
        ZoomModule zoom = ModuleManager.getInstance().getZoom();
        if (zoom != null) {
            float modified = zoom.applyZoomToFov(cir.getReturnValue());
            cir.setReturnValue(modified);
        }
    }

    @Inject(method = "getMaxZoom", at = @At("HEAD"), cancellable = true)
    private void pulse$cameraClip(float startingDistance, CallbackInfoReturnable<Float> cir) {
        if (VisualStealth.isWorldVisualSuppressed()) {
            return;
        }
        FreeLookModule freeLook = ModuleManager.getInstance().getFreeLook();
        if (freeLook != null && freeLook.isEnabled()) {
            return;
        }
        NoRenderModule noRender = ModuleManager.getInstance().getNoRender();
        if (noRender != null && noRender.isEnabled() && noRender.isCameraClip()) {
            cir.setReturnValue(noRender.getCameraDistance());
        }
    }

    @ModifyArgs(
            method = "setupPerspective",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/Projection;setupPerspective(FFFFF)V"
            )
    )
    private void pulse$applyAspectRatio(Args args) {
        if (VisualStealth.isWorldVisualSuppressed()) {
            return;
        }
        AspectRatioModule aspect = ModuleManager.getInstance().getAspectRatio();
        if (aspect != null && aspect.isEnabled()) {
            float height = args.get(4);
            args.set(3, height * aspect.getRatio());
        }
    }

    @Inject(method = "extractRenderState", at = @At("TAIL"))
    private void pulse$clearBlindnessSkyBlock(
            CameraRenderState state, DeltaTracker deltaTracker, CallbackInfo ci
    ) {
        if (VisualStealth.isWorldVisualSuppressed()) {
            return;
        }
        NoRenderModule noRender = ModuleManager.getInstance().getNoRender();
        if (noRender != null && noRender.isEnabled() && noRender.hideBlindness()
                && state != null && state.entityRenderState != null) {
            state.entityRenderState.doesMobEffectBlockSky = false;
        }
    }
}
