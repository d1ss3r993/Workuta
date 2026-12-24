package dev.workutadlc.mixin;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.CompiledRenderPipeline;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.textures.AddressMode;
import com.mojang.renderpearl.api.textures.FilterMode;
import dev.workutadlc.module.ModuleManager;
import dev.workutadlc.module.impl.AmbienceModule;
import dev.workutadlc.render.PulseRenderPipelines;
import dev.workutadlc.render.VisualStealth;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SkyRenderer;
import net.minecraft.client.renderer.state.level.SkyRenderState;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Optional;
import java.util.OptionalDouble;

/**
 * Customizes vanilla SkyRenderState AND renders WorkutaDLC's procedural GPU skybox shaders
 * (Nebula, Aurora, Caustic, Sunset, Cyber Void) via a 30 Hz cached equirectangular GPU texture.
 */
@Mixin(SkyRenderer.class)
public final class SkyRendererMixin {
    @Shadow
    @Final
    private RenderTarget renderTarget;

    @Shadow
    @Final
    private GpuBuffer endSkyBuffer;

    @Unique
    private final Vector4f pulse$skyColorMod = new Vector4f();
    @Unique
    private final Vector3f pulse$skyModelOffset = new Vector3f();
    @Unique
    private final Matrix4f pulse$skyPackedTexMat = new Matrix4f();
    @Unique
    private final Matrix4f pulse$identityMat = new Matrix4f();
    @Unique
    private TextureTarget pulse$skyCacheTarget;
    @Unique
    private GpuBuffer pulse$skyQuadBuffer;
    @Unique
    private int pulse$skyCacheW;
    @Unique
    private int pulse$skyCacheH;
    @Unique
    private int pulse$skyCacheHash;
    @Unique
    private long pulse$lastSkyBakeNanos;

    @Inject(method = "extractRenderState", at = @At("RETURN"))
    private void pulse$customizeSky(ClientLevel level, float partialTicks, Camera camera, SkyRenderState state, CallbackInfo ci) {
        if (VisualStealth.isWorldVisualSuppressed()) {
            return;
        }
        AmbienceModule ambience = ModuleManager.getInstance().getAmbience();
        if (ambience != null && ambience.isEnabled() && ambience.isSkyEnabled()) {
            ambience.applySky(state);
        }
    }

    @Inject(method = "render", at = @At("HEAD"), cancellable = true)
    private void pulse$renderProceduralSky(GpuBufferSlice fogSlice, SkyRenderState state, CallbackInfo ci) {
        if (VisualStealth.isWorldVisualSuppressed()) {
            return;
        }
        AmbienceModule ambience = ModuleManager.getInstance().getAmbience();
        if (ambience == null || !ambience.isCustomSkyShaderActive()) {
            if (pulse$skyCacheTarget != null) {
                pulse$releaseSkyCache();
            }
            return;
        }
        if (renderTarget == null || endSkyBuffer == null || renderTarget.getColorTextureView() == null) {
            return;
        }
        CompiledRenderPipeline compiled = RenderSystem.getCompiledPipelineNullable(PulseRenderPipelines.CUSTOM_SKY_PIPELINE);
        CompiledRenderPipeline compiledBake = RenderSystem.getCompiledPipelineNullable(PulseRenderPipelines.CUSTOM_SKY_BAKE_PIPELINE);
        if (compiled == null || compiledBake == null) {
            return;
        }

        ambience.populateSkyUniforms(pulse$skyColorMod, pulse$skyModelOffset, pulse$skyPackedTexMat);

        int targetW = ambience.getSkyCacheWidth();
        int targetH = ambience.getSkyCacheHeight();
        int cfgHash = ambience.getSkyBakeConfigHash();
        long nowNanos = System.nanoTime();
        long intervalNanos = ambience.getSkyCacheIntervalNanos();

        if (AmbienceModule.shouldRebakeSkyCache(
                pulse$skyCacheTarget != null,
                pulse$skyCacheW,
                pulse$skyCacheH,
                targetW,
                targetH,
                pulse$skyCacheHash,
                cfgHash,
                nowNanos - pulse$lastSkyBakeNanos,
                intervalNanos
        )) {
            pulse$ensureSkyCacheResources(targetW, targetH);
            if (pulse$skyCacheTarget != null && pulse$skyCacheTarget.getColorTextureView() != null && pulse$skyQuadBuffer != null) {
                GpuBufferSlice bakeSlice = RenderSystem.getDynamicUniforms().writeTransform(
                        pulse$identityMat,
                        pulse$skyColorMod,
                        pulse$skyModelOffset,
                        pulse$skyPackedTexMat
                );
                RenderSystem.AutoStorageIndexBuffer quadIdx = RenderSystem.getSequentialBuffer(PrimitiveTopology.QUADS);
                GpuBuffer quadIndexBuf = quadIdx.getBuffer(6);

                try (RenderPass bakePass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(
                        () -> "WorkutaDLC Procedural Sky Bake",
                        pulse$skyCacheTarget.getColorTextureView(),
                        Optional.empty()
                )) {
                    bakePass.setPipeline(compiledBake);
                    bakePass.setUniform("DynamicTransforms", bakeSlice);
                    bakePass.setVertexBuffer(0, pulse$skyQuadBuffer.slice());
                    bakePass.setIndexBuffer(quadIndexBuf, quadIdx.type());
                    bakePass.drawIndexed(6, 1, 0, 0, 0);
                }
                pulse$skyCacheW = targetW;
                pulse$skyCacheH = targetH;
                pulse$skyCacheHash = cfgHash;
                pulse$lastSkyBakeNanos = nowNanos;
            }
        }

        if (pulse$skyCacheTarget == null || pulse$skyCacheTarget.getColorTextureView() == null) {
            return;
        }

        RenderSystem.setShaderFog(fogSlice);
        GpuBufferSlice transformSlice = RenderSystem.getDynamicUniforms().writeTransform(
                RenderSystem.getModelViewMatrixCopy(),
                pulse$skyColorMod,
                pulse$skyModelOffset,
                pulse$skyPackedTexMat
        );

        RenderSystem.AutoStorageIndexBuffer seqBuf = RenderSystem.getSequentialBuffer(PrimitiveTopology.QUADS);
        GpuBuffer indexBuf = seqBuf.getBuffer(36);

        try (RenderPass pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(
                () -> "WorkutaDLC Procedural Sky",
                renderTarget.getColorTextureView(),
                Optional.empty(),
                renderTarget.getDepthTextureView(),
                OptionalDouble.empty()
        )) {
            pass.setPipeline(compiled);
            RenderSystem.bindDefaultUniforms(pass);
            pass.setUniform("DynamicTransforms", transformSlice);
            pass.setUniform(
                    "Sampler0",
                    pulse$skyCacheTarget.getColorTextureView(),
                    RenderSystem.getSamplerCache().getSampler(
                            AddressMode.REPEAT, AddressMode.CLAMP_TO_EDGE, FilterMode.LINEAR, FilterMode.LINEAR, false
                    )
            );
            pass.setVertexBuffer(0, endSkyBuffer.slice());
            pass.setIndexBuffer(indexBuf, seqBuf.type());
            pass.drawIndexed(36, 1, 0, 0, 0);
        }
        ci.cancel();
    }

    @Inject(method = "close", at = @At("TAIL"))
    private void pulse$closeSkyCache(CallbackInfo ci) {
        pulse$releaseSkyCache();
    }

    @Unique
    private void pulse$ensureSkyCacheResources(int width, int height) {
        if (pulse$skyCacheTarget == null) {
            pulse$skyCacheTarget = new TextureTarget("WorkutaDLC Sky Cache", width, height, GpuFormat.RGBA8_UNORM, null);
        } else if (pulse$skyCacheTarget.width != width || pulse$skyCacheTarget.height != height) {
            pulse$skyCacheTarget.resize(width, height);
        }
        if (pulse$skyQuadBuffer == null || pulse$skyQuadBuffer.isClosed()) {
            try (ByteBufferBuilder builder = ByteBufferBuilder.exactlySized(4 * DefaultVertexFormat.POSITION_TEX.getVertexSize())) {
                BufferBuilder bb = new BufferBuilder(builder, PrimitiveTopology.QUADS, DefaultVertexFormat.POSITION_TEX);
                bb.addVertex(-1.0f, -1.0f, 0.0f).setUv(0.0f, 0.0f);
                bb.addVertex(1.0f, -1.0f, 0.0f).setUv(1.0f, 0.0f);
                bb.addVertex(1.0f, 1.0f, 0.0f).setUv(1.0f, 1.0f);
                bb.addVertex(-1.0f, 1.0f, 0.0f).setUv(0.0f, 1.0f);
                try (MeshData mesh = bb.buildOrThrow()) {
                    pulse$skyQuadBuffer = RenderSystem.getDevice().createBuffer(
                            () -> "WorkutaDLC Sky Quad", GpuBuffer.USAGE_VERTEX, mesh.vertexBuffer());
                }
            }
        }
    }

    @Unique
    private void pulse$releaseSkyCache() {
        if (pulse$skyCacheTarget != null) {
            pulse$skyCacheTarget.destroyBuffers();
            pulse$skyCacheTarget = null;
        }
        if (pulse$skyQuadBuffer != null) {
            if (!pulse$skyQuadBuffer.isClosed()) {
                pulse$skyQuadBuffer.close();
            }
            pulse$skyQuadBuffer = null;
        }
        pulse$skyCacheW = 0;
        pulse$skyCacheH = 0;
        pulse$skyCacheHash = 0;
        pulse$lastSkyBakeNanos = 0L;
    }
}
