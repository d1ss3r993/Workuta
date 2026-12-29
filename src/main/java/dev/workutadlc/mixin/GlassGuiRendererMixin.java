package dev.workutadlc.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import dev.workutadlc.render.GlassDrawRange;
import dev.workutadlc.render.GlassPanel;
import dev.workutadlc.render.PulseRenderPipelines;
import java.util.List;
import java.util.function.Supplier;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Shadow;
import net.minecraft.client.gui.render.GuiRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GuiRenderer.class)
public final class GlassGuiRendererMixin {
    @Shadow @Final private List<?> draws;

    @WrapMethod(method = "executeDrawRange")
    private void workutadlc$drawWithBackdrop(Supplier<String> name, RenderTarget target,
                                        GpuBufferSlice transforms, int start, int end,
                                        Operation<Void> original) {
        if (!GlassPanel.requested() || GlassPanel.useWorldSnapshot(target)) {
            original.call(name, target, transforms, start, end);
            return;
        }
        GlassDrawRange.submit(start, end,
                i -> ((GuiDrawAccessor) draws.get(i)).workutadlc$getPipeline() == PulseRenderPipelines.GLASS_PIPELINE,
                (from, to) -> original.call(name, target, transforms, from, to),
                () -> GlassPanel.capture(target));
    }

    @Inject(method = "render", at = @At("RETURN"))
    private void workutadlc$finishGlass(CallbackInfo ci) { GlassPanel.endFrame(); }

    @Inject(method = "close", at = @At("HEAD"))
    private void workutadlc$releaseGlass(CallbackInfo ci) { GlassPanel.release(); }
}
