package dev.workutadlc.render;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.CompareOp;
import com.mojang.renderpearl.api.pipeline.DepthStencilState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.vertex.VertexFormat;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.oit.OitPipelineSet;
import net.minecraft.resources.Identifier;

public final class PulseRenderPipelines {
    public static final VertexFormat SDF_FORMAT = VertexFormat.builder(0)
            .addAttribute(DefaultVertexFormat.POSITION_SEMANTIC_NAME, GpuFormat.RGB32_FLOAT)
            .addAttribute(DefaultVertexFormat.COLOR_SEMANTIC_NAME, GpuFormat.RGBA8_UNORM)
            .addAttribute(DefaultVertexFormat.UV0_SEMANTIC_NAME, GpuFormat.RG32_FLOAT)
            .addAttribute(DefaultVertexFormat.UV1_SEMANTIC_NAME, GpuFormat.RG16_SINT)
            .addAttribute(DefaultVertexFormat.UV2_SEMANTIC_NAME, GpuFormat.RG16_SINT)
            .addAttribute(DefaultVertexFormat.UV3_SEMANTIC_NAME, GpuFormat.RG32_FLOAT)
            .addAttribute(DefaultVertexFormat.LINE_WIDTH_SEMANTIC_NAME, GpuFormat.R32_FLOAT)
            .build();

    public static final VertexFormat GLOW_FORMAT = VertexFormat.builder(0)
            .addAttribute(DefaultVertexFormat.POSITION_SEMANTIC_NAME, GpuFormat.RGB32_FLOAT)
            .addAttribute(DefaultVertexFormat.COLOR_SEMANTIC_NAME, GpuFormat.RGBA8_UNORM)
            .addAttribute(DefaultVertexFormat.UV0_SEMANTIC_NAME, GpuFormat.RG32_FLOAT)
            .addAttribute(DefaultVertexFormat.UV3_SEMANTIC_NAME, GpuFormat.RG32_FLOAT)
            .build();

    public static final RenderPipeline SDF_PIPELINE = RenderPipeline.builder()
            .withLocation(Identifier.fromNamespaceAndPath("workutadlc", "pipeline/sdf"))
            .withVertexShader(Identifier.fromNamespaceAndPath("workutadlc", "core/workutadlc_sdf"))
            .withFragmentShader(Identifier.fromNamespaceAndPath("workutadlc", "core/workutadlc_sdf"))
            .withBindGroupLayout(BindGroupLayouts.PROJECTION)
            .withBindGroupLayout(BindGroupLayouts.DYNAMIC_TRANSFORMS)
            .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
            .withCull(false)
            .withVertexBinding(0, SDF_FORMAT)
            .withPrimitiveTopology(PrimitiveTopology.QUADS)
            .build();

    public static final RenderPipeline GLASS_PIPELINE = RenderPipeline.builder()
            .withLocation(Identifier.fromNamespaceAndPath("workutadlc", "pipeline/glass"))
            .withVertexShader(Identifier.fromNamespaceAndPath("workutadlc", "core/workutadlc_sdf"))
            .withFragmentShader(Identifier.fromNamespaceAndPath("workutadlc", "core/workutadlc_glass"))
            .withBindGroupLayout(BindGroupLayouts.PROJECTION)
            .withBindGroupLayout(BindGroupLayouts.DYNAMIC_TRANSFORMS)
            .withBindGroupLayout(BindGroupLayouts.SAMPLER0)
            .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
            .withCull(false)
            .withVertexBinding(0, SDF_FORMAT)
            .withPrimitiveTopology(PrimitiveTopology.QUADS)
            .build();

    public static final RenderPipeline GLOW_PIPELINE = RenderPipeline.builder()
            .withLocation(Identifier.fromNamespaceAndPath("workutadlc", "pipeline/glow"))
            .withVertexShader(Identifier.fromNamespaceAndPath("workutadlc", "core/workutadlc_glow"))
            .withFragmentShader(Identifier.fromNamespaceAndPath("workutadlc", "core/workutadlc_glow"))
            .withBindGroupLayout(BindGroupLayouts.PROJECTION)
            .withBindGroupLayout(BindGroupLayouts.DYNAMIC_TRANSFORMS)
            .withColorTargetState(new ColorTargetState(BlendFunction.LIGHTNING))
            .withCull(false)
            .withVertexBinding(0, GLOW_FORMAT)
            .withPrimitiveTopology(PrimitiveTopology.QUADS)
            .build();

    public static final RenderPipeline ADDITIVE_MESH_PIPELINE = RenderPipeline.builder(RenderPipelines.GUI_SNIPPET)
            .withLocation(Identifier.fromNamespaceAndPath("workutadlc", "pipeline/additive_mesh"))
            .withColorTargetState(new ColorTargetState(BlendFunction.LIGHTNING))
            .withCull(false)
            .build();

    public static final RenderPipeline CUSTOM_SKY_PIPELINE = RenderPipeline.builder()
            .withLocation(Identifier.fromNamespaceAndPath("workutadlc", "pipeline/custom_sky"))
            .withVertexShader(Identifier.fromNamespaceAndPath("workutadlc", "core/workutadlc_sky"))
            .withFragmentShader(Identifier.fromNamespaceAndPath("workutadlc", "core/workutadlc_sky"))
            .withBindGroupLayout(BindGroupLayouts.PROJECTION)
            .withBindGroupLayout(BindGroupLayouts.DYNAMIC_TRANSFORMS)
            .withBindGroupLayout(BindGroupLayouts.SAMPLER0)
            .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
            .withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL, false))
            .withCull(false)
            .withVertexBinding(0, DefaultVertexFormat.POSITION_TEX_COLOR)
            .withPrimitiveTopology(PrimitiveTopology.QUADS)
            .build();

    public static final RenderPipeline CUSTOM_SKY_BAKE_PIPELINE = RenderPipeline.builder()
            .withLocation(Identifier.fromNamespaceAndPath("workutadlc", "pipeline/custom_sky_bake"))
            .withVertexShader(Identifier.fromNamespaceAndPath("workutadlc", "core/workutadlc_sky_bake"))
            .withFragmentShader(Identifier.fromNamespaceAndPath("workutadlc", "core/workutadlc_sky_bake"))
            .withBindGroupLayout(BindGroupLayouts.DYNAMIC_TRANSFORMS)
            .withColorTargetState(ColorTargetState.DEFAULT)
            .withCull(false)
            .withVertexBinding(0, DefaultVertexFormat.POSITION_TEX)
            .withPrimitiveTopology(PrimitiveTopology.QUADS)
            .build();

    public static final RenderPipeline TEXT_PIPELINE = RenderPipeline.builder()
            .withLocation(Identifier.fromNamespaceAndPath("workutadlc", "pipeline/text"))
            .withVertexShader(Identifier.fromNamespaceAndPath("workutadlc", "core/workutadlc_text"))
            .withFragmentShader(Identifier.fromNamespaceAndPath("workutadlc", "core/workutadlc_text"))
            .withBindGroupLayout(BindGroupLayouts.PROJECTION)
            .withBindGroupLayout(BindGroupLayouts.DYNAMIC_TRANSFORMS)
            .withBindGroupLayout(BindGroupLayouts.SAMPLER0)
            .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
            .withCull(false)
            .withVertexBinding(0, DefaultVertexFormat.POSITION_TEX_COLOR)
            .withPrimitiveTopology(PrimitiveTopology.QUADS)
            .build();

    public static final RenderPipeline RIPPLE_PIPELINE = RenderPipeline.builder()
            .withLocation(Identifier.fromNamespaceAndPath("workutadlc", "pipeline/ripple"))
            .withVertexShader(Identifier.fromNamespaceAndPath("workutadlc", "core/workutadlc_ripple"))
            .withFragmentShader(Identifier.fromNamespaceAndPath("workutadlc", "core/workutadlc_ripple"))
            .withBindGroupLayout(BindGroupLayouts.PROJECTION)
            .withBindGroupLayout(BindGroupLayouts.DYNAMIC_TRANSFORMS)
            .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
            .withCull(false)
            .withVertexBinding(0, SDF_FORMAT)
            .withPrimitiveTopology(PrimitiveTopology.QUADS)
            .build();

    public static final RenderPipeline RING_SECTOR_PIPELINE = RenderPipeline.builder()
            .withLocation(Identifier.fromNamespaceAndPath("workutadlc", "pipeline/ring_sector"))
            .withVertexShader(Identifier.fromNamespaceAndPath("workutadlc", "core/workutadlc_ring_sector"))
            .withFragmentShader(Identifier.fromNamespaceAndPath("workutadlc", "core/workutadlc_ring_sector"))
            .withBindGroupLayout(BindGroupLayouts.PROJECTION)
            .withBindGroupLayout(BindGroupLayouts.DYNAMIC_TRANSFORMS)
            .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
            .withCull(false)
            .withVertexBinding(0, SDF_FORMAT)
            .withPrimitiveTopology(PrimitiveTopology.QUADS)
            .build();

    private static final class WorldAdditiveHolder {
        private static final RenderPipeline PIPELINE = RenderPipeline.builder(RenderPipelines.LIGHTNING_SNIPPET)
                .withLocation(Identifier.fromNamespaceAndPath("workutadlc", "pipeline/world_additive"))
                .withColorTargetState(new ColorTargetState(BlendFunction.LIGHTNING))
                .withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL, false))
                .withCull(false)
                .build();

        private static final OitPipelineSet OIT = OitPipelineSet.builder(
                "workutadlc_world_additive",
                RenderPipeline.builder(RenderPipelines.LIGHTNING_SNIPPET)
                        .withShaderDefine("OIT_ADDITIVE")
                        .withCull(false)
        ).build();
    }

    public static RenderPipeline worldAdditivePipeline() {
        return WorldAdditiveHolder.PIPELINE;
    }

    public static OitPipelineSet oitWorldAdditive() {
        return WorldAdditiveHolder.OIT;
    }

    private PulseRenderPipelines() {
    }
}
