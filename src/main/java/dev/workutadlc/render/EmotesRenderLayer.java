package dev.workutadlc.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.workutadlc.module.ModuleManager;
import dev.workutadlc.module.impl.EmotesModule;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.HumanoidArm;

/**
 * Renders genuine Z-buffered blocky Minecraft-style 3D voxel props attached to the local player:
 * - Coca-Cola bottle in right hand (Газява / Всё сразу)
 * - Kirieshki foil snack bag in left hand + crunchy golden crouton in right hand (Кирики / Всё сразу)
 * - Riding 3D Pitbike with rotating knobby wheels, forks, handlebars & revving muffler (Питбайк пердит / Всё сразу)
 */
public final class EmotesRenderLayer extends RenderLayer<AvatarRenderState, PlayerModel> {
    private static final Identifier WHITE_TEXTURE =
            Identifier.fromNamespaceAndPath("workutadlc", "textures/entity/emote_white.png");
    private static final RenderType LAYER_RENDER_TYPE = RenderTypes.entitySolid(WHITE_TEXTURE);

    public EmotesRenderLayer(RenderLayerParent<AvatarRenderState, PlayerModel> parent) {
        super(parent);
    }

    @Override
    public void submit(
            PoseStack poseStack,
            SubmitNodeCollector collector,
            int packedLight,
            AvatarRenderState state,
            float yRot,
            float xRot
    ) {
        EmotesModule emotes = ModuleManager.getInstance().getEmotes();
        if (emotes == null || !emotes.isRenderableForLocalPlayer(state)) {
            return;
        }
        String active = emotes.getActiveEmote();
        boolean isCombo = EmotesModule.EMOTE_COMBO.equals(active);
        boolean hasCola = isCombo || EmotesModule.EMOTE_COLA.equals(active);
        boolean hasKiriki = isCombo || EmotesModule.EMOTE_KIRIKI.equals(active);
        boolean hasPitbike = isCombo || EmotesModule.EMOTE_PITBIKE.equals(active);

        if (hasPitbike) {
            submitPitbike(
                    poseStack, collector, packedLight,
                    emotes.getPitbikeWheelAngle(),
                    emotes.getPitbikeLeanRad(),
                    emotes.getPitbikeVibrationY(),
                    emotes.isPitbikeBackfiring()
            );
        }

        if (hasCola && emotes.isHoldingColaNow()) {
            submitColaInRightHand(poseStack, collector, packedLight, state, emotes.getColaBottleTiltRad());
        }

        if (hasKiriki) {
            submitKirikiPackInLeftHand(poseStack, collector, packedLight, state);
            if (emotes.isHoldingCroutonNow()) {
                submitCroutonInRightHand(poseStack, collector, packedLight, state);
            }
        }

        if (emotes.isPeeStreamActiveNow()) {
            submitPeeStream(poseStack, collector, packedLight, emotes.getAnimTimeSec(), emotes.getPeeProgress());
        }
    }

    private void submitColaInRightHand(
            PoseStack poseStack,
            SubmitNodeCollector collector,
            int packedLight,
            AvatarRenderState state,
            float bottleTiltRad
    ) {
        poseStack.pushPose();
        this.getParentModel().translateToHand(state, HumanoidArm.RIGHT, poseStack);
        poseStack.rotateDegrees(Axis.XP, -90.0f);
        poseStack.rotateDegrees(Axis.YP, 180.0f);
        poseStack.translate(1.0f / 16.0f, 2.0f / 16.0f, -10.0f / 16.0f);
        poseStack.rotate(Axis.XP, bottleTiltRad);

        collector.submitCustomGeometry(poseStack, LAYER_RENDER_TYPE, (pose, vc) -> {
            if (EmoteMesh.COLA.ensureLoaded()) {
                EmoteMesh.COLA.emit(pose, vc, packedLight);
                return;
            }
            // Lower dark cola base
            addCenteredBox(pose, vc, packedLight, 0.0f, 0.01f, 0.0f, 0.145f, 0.16f, 0.145f, 0xFF280A06);
            // Glossy highlight strip on front-left edge
            addCenteredBox(pose, vc, packedLight, -0.055f, 0.06f, 0.055f, 0.025f, 0.22f, 0.025f, 0xFF6B2B22);
            // Bright red Coca-Cola label band
            addCenteredBox(pose, vc, packedLight, 0.0f, 0.105f, 0.0f, 0.154f, 0.095f, 0.154f, 0xFFE51923);
            // White Coca-Cola script ribbon accent
            addCenteredBox(pose, vc, packedLight, 0.0f, 0.108f, 0.0f, 0.160f, 0.024f, 0.160f, 0xFFFFFFFF);
            // Tapered shoulder & bottleneck
            addCenteredBox(pose, vc, packedLight, 0.0f, 0.185f, 0.0f, 0.115f, 0.065f, 0.115f, 0xFF3A100A);
            addCenteredBox(pose, vc, packedLight, 0.0f, 0.245f, 0.0f, 0.075f, 0.075f, 0.075f, 0xFF47150E);
            // Bright red bottle cap
            addCenteredBox(pose, vc, packedLight, 0.0f, 0.295f, 0.0f, 0.090f, 0.038f, 0.090f, 0xFFDC2626);
        });
        poseStack.popPose();
    }

    private void submitKirikiPackInLeftHand(
            PoseStack poseStack,
            SubmitNodeCollector collector,
            int packedLight,
            AvatarRenderState state
    ) {
        poseStack.pushPose();
        this.getParentModel().translateToHand(state, HumanoidArm.LEFT, poseStack);
        poseStack.rotateDegrees(Axis.XP, -90.0f);
        poseStack.rotateDegrees(Axis.YP, 180.0f);
        poseStack.translate(-1.0f / 16.0f, 2.0f / 16.0f, -10.0f / 16.0f);
        poseStack.rotateDegrees(Axis.ZP, 18.0f);
        poseStack.rotateDegrees(Axis.YP, -20.0f);

        collector.submitCustomGeometry(poseStack, LAYER_RENDER_TYPE, (pose, vc) -> {
            // Bright orange Kirieshki foil bag
            addCenteredBox(pose, vc, packedLight, 0.0f, 0.07f, 0.0f, 0.21f, 0.25f, 0.095f, 0xFFEA580C);
            // Dark banner & yellow accent stripes
            addCenteredBox(pose, vc, packedLight, 0.0f, 0.08f, 0.0f, 0.218f, 0.075f, 0.102f, 0xFF1E293B);
            addCenteredBox(pose, vc, packedLight, 0.0f, 0.03f, 0.0f, 0.216f, 0.025f, 0.100f, 0xFFFACC15);
            // Silver crimped bottom seal & opened top rim
            addCenteredBox(pose, vc, packedLight, 0.0f, -0.062f, 0.0f, 0.222f, 0.026f, 0.055f, 0xFFE2E8F0);
            addCenteredBox(pose, vc, packedLight, 0.0f, 0.200f, 0.042f, 0.220f, 0.024f, 0.020f, 0xFFE2E8F0);
            addCenteredBox(pose, vc, packedLight, 0.0f, 0.200f, -0.042f, 0.220f, 0.024f, 0.020f, 0xFFE2E8F0);
            // Dark open interior + 3 blocky golden croutons peeking out of the bag
            addCenteredBox(pose, vc, packedLight, 0.0f, 0.192f, 0.0f, 0.17f, 0.018f, 0.06f, 0xFF451A03);
            addCenteredBox(pose, vc, packedLight, -0.045f, 0.212f, 0.0f, 0.055f, 0.040f, 0.045f, 0xFFF59E0B);
            addCenteredBox(pose, vc, packedLight, 0.025f, 0.218f, 0.01f, 0.050f, 0.045f, 0.040f, 0xFFFBBF24);
        });
        poseStack.popPose();
    }

    private void submitCroutonInRightHand(
            PoseStack poseStack,
            SubmitNodeCollector collector,
            int packedLight,
            AvatarRenderState state
    ) {
        poseStack.pushPose();
        this.getParentModel().translateToHand(state, HumanoidArm.RIGHT, poseStack);
        poseStack.rotateDegrees(Axis.XP, -90.0f);
        poseStack.rotateDegrees(Axis.YP, 180.0f);
        poseStack.translate(1.0f / 16.0f, 2.0f / 16.0f, -10.0f / 16.0f);
        poseStack.rotateDegrees(Axis.YP, 25.0f);

        collector.submitCustomGeometry(poseStack, LAYER_RENDER_TYPE, (pose, vc) -> {
            // Chunky blocky toasted crouton (golden body + darker baked crust top)
            addCenteredBox(pose, vc, packedLight, 0.0f, 0.025f, 0.0f, 0.10f, 0.068f, 0.085f, 0xFFF59E0B);
            addCenteredBox(pose, vc, packedLight, 0.0f, 0.055f, 0.0f, 0.104f, 0.018f, 0.088f, 0xFFB45309);
        });
        poseStack.popPose();
    }

    private void submitPitbike(
            PoseStack poseStack,
            SubmitNodeCollector collector,
            int packedLight,
            float wheelAngleRad,
            float leanRad,
            float vibY,
            boolean backfire
    ) {
        poseStack.pushPose();
        // Model coordinates here: origin is 1.501 above ground, +Y points DOWN, -Z points FORWARD
        poseStack.translate(0.0f, vibY, 0.0f);
        poseStack.rotate(Axis.ZP, leanRad);

        if (EmoteMesh.PITBIKE.ensureLoaded()) {
            collector.submitCustomGeometry(poseStack, LAYER_RENDER_TYPE, (pose, vc) -> {
                EmoteMesh.PITBIKE.emit(pose, vc, packedLight);
                if (backfire) {
                    addCenteredBox(pose, vc, packedLight, -0.17f, 0.96f, 0.77f, 0.08f, 0.08f, 0.10f, 0xFFFF6D00);
                    addCenteredBox(pose, vc, packedLight, -0.17f, 0.96f, 0.83f, 0.05f, 0.05f, 0.07f, 0xFFFDE047);
                }
            });
            poseStack.popPose();
            return;
        }

        // Fallback: Front & Rear rotating blocky wheels
        submitBlockyWheel(poseStack, collector, packedLight, 0.0f, 1.24f, -0.64f, wheelAngleRad, 0.27f, 0.12f);
        submitBlockyWheel(poseStack, collector, packedLight, 0.0f, 1.25f, 0.58f, wheelAngleRad, 0.26f, 0.135f);

        collector.submitCustomGeometry(poseStack, LAYER_RENDER_TYPE, (pose, vc) -> {
            // Dual rear swingarm (left & right) connecting rear axle to engine frame
            addCenteredBox(pose, vc, packedLight, -0.095f, 1.21f, 0.34f, 0.045f, 0.065f, 0.54f, 0xFF334155);
            addCenteredBox(pose, vc, packedLight, 0.095f, 1.21f, 0.34f, 0.045f, 0.065f, 0.54f, 0xFF334155);

            // Central dark-steel frame cradle & rear subframe
            addCenteredBox(pose, vc, packedLight, 0.0f, 1.04f, -0.10f, 0.18f, 0.08f, 0.62f, 0xFF1F2937);
            addCenteredBox(pose, vc, packedLight, 0.0f, 0.85f, -0.36f, 0.12f, 0.34f, 0.12f, 0xFF334155);
            addCenteredBox(pose, vc, packedLight, 0.0f, 0.90f, 0.24f, 0.16f, 0.07f, 0.42f, 0xFF334155);

            // Ribbed silver 2-stroke engine block & cylinder head
            addCenteredBox(pose, vc, packedLight, 0.0f, 1.13f, -0.06f, 0.24f, 0.20f, 0.26f, 0xFF64748B);
            addCenteredBox(pose, vc, packedLight, 0.0f, 1.00f, -0.16f, 0.18f, 0.14f, 0.16f, 0xFF94A3B8);

            // Rear shock absorber (yellow spring + dark shaft)
            addCenteredBox(pose, vc, packedLight, 0.0f, 1.03f, 0.18f, 0.07f, 0.20f, 0.07f, 0xFFEAB308);

            // Red blocky fuel tank & front side fairings
            addCenteredBox(pose, vc, packedLight, 0.0f, 0.77f, -0.22f, 0.26f, 0.19f, 0.36f, 0xFFDC2626);
            addCenteredBox(pose, vc, packedLight, 0.0f, 0.70f, -0.20f, 0.16f, 0.06f, 0.14f, 0xFF18181B); // tank cap
            addCenteredBox(pose, vc, packedLight, -0.16f, 0.86f, -0.26f, 0.05f, 0.15f, 0.22f, 0xFFEF4444);
            addCenteredBox(pose, vc, packedLight, 0.16f, 0.86f, -0.26f, 0.05f, 0.15f, 0.22f, 0xFFEF4444);

            // Stepped black motocross saddle under player's hips
            addCenteredBox(pose, vc, packedLight, 0.0f, 0.75f, 0.18f, 0.22f, 0.11f, 0.56f, 0xFF18181B);
            addCenteredBox(pose, vc, packedLight, 0.0f, 0.72f, 0.42f, 0.21f, 0.06f, 0.14f, 0xFF27272A);

            // Red front & rear motocross fenders
            addCenteredBox(pose, vc, packedLight, 0.0f, 0.88f, -0.60f, 0.16f, 0.05f, 0.36f, 0xFFDC2626);
            addCenteredBox(pose, vc, packedLight, 0.0f, 0.78f, 0.56f, 0.17f, 0.05f, 0.32f, 0xFFDC2626);

            // Gold inverted front forks
            addCenteredBox(pose, vc, packedLight, -0.11f, 0.94f, -0.53f, 0.06f, 0.62f, 0.06f, 0xFFF59E0B);
            addCenteredBox(pose, vc, packedLight, 0.11f, 0.94f, -0.53f, 0.06f, 0.62f, 0.06f, 0xFFF59E0B);
            addCenteredBox(pose, vc, packedLight, 0.0f, 0.66f, -0.49f, 0.28f, 0.05f, 0.09f, 0xFF1E293B); // triple clamp

            // Front white number plate & glowing LED headlight block
            addCenteredBox(pose, vc, packedLight, 0.0f, 0.72f, -0.56f, 0.22f, 0.19f, 0.05f, 0xFFFFFFFF);
            addCenteredBox(pose, vc, packedLight, 0.0f, 0.73f, -0.59f, 0.14f, 0.10f, 0.03f, 0xFFFEF08A);

            // Wide motocross handlebars + grips + central pad
            addCenteredBox(pose, vc, packedLight, 0.0f, 0.54f, -0.44f, 0.68f, 0.05f, 0.05f, 0xFFCBD5E1);
            addCenteredBox(pose, vc, packedLight, -0.34f, 0.54f, -0.44f, 0.16f, 0.07f, 0.07f, 0xFFE11D48); // right throttle grip (-X in model)
            addCenteredBox(pose, vc, packedLight, 0.34f, 0.54f, -0.44f, 0.16f, 0.07f, 0.07f, 0xFF18181B);  // left grip (+X in model)
            addCenteredBox(pose, vc, packedLight, 0.0f, 0.52f, -0.45f, 0.18f, 0.08f, 0.08f, 0xFF1E293B);

            // Rear-right chrome exhaust header & muffler (-X = right side of bike facing -Z)
            addCenteredBox(pose, vc, packedLight, -0.15f, 1.07f, 0.18f, 0.05f, 0.05f, 0.46f, 0xFF94A3B8);
            addCenteredBox(pose, vc, packedLight, -0.17f, 0.96f, 0.54f, 0.09f, 0.10f, 0.32f, 0xFFCBD5E1);
            addCenteredBox(pose, vc, packedLight, -0.17f, 0.96f, 0.71f, 0.07f, 0.08f, 0.03f, 0xFF1F2937);
            if (backfire) {
                addCenteredBox(pose, vc, packedLight, -0.17f, 0.96f, 0.77f, 0.08f, 0.08f, 0.10f, 0xFFFF6D00);
                addCenteredBox(pose, vc, packedLight, -0.17f, 0.96f, 0.83f, 0.05f, 0.05f, 0.07f, 0xFFFDE047);
            }
        });
        poseStack.popPose();
    }

    private void submitBlockyWheel(
            PoseStack poseStack,
            SubmitNodeCollector collector,
            int packedLight,
            float cx, float cy, float cz,
            float angleRad,
            float radius,
            float width
    ) {
        poseStack.pushPose();
        poseStack.translate(cx, cy, cz);
        poseStack.rotate(Axis.XP, angleRad);
        collector.submitCustomGeometry(poseStack, LAYER_RENDER_TYPE, (pose, vc) -> {
            float rimR = radius * 0.62f;
            float tireThick = radius - rimR;
            // 4 chunky orthogonal blocky tire segments around perimeter
            addCenteredBox(pose, vc, packedLight, 0.0f, -(rimR + tireThick * 0.5f), 0.0f, width, tireThick, radius * 1.48f, 0xFF18181B);
            addCenteredBox(pose, vc, packedLight, 0.0f, (rimR + tireThick * 0.5f), 0.0f, width, tireThick, radius * 1.48f, 0xFF18181B);
            addCenteredBox(pose, vc, packedLight, 0.0f, 0.0f, -(rimR + tireThick * 0.5f), width, radius * 1.48f, tireThick, 0xFF18181B);
            addCenteredBox(pose, vc, packedLight, 0.0f, 0.0f, (rimR + tireThick * 0.5f), width, radius * 1.48f, tireThick, 0xFF18181B);

            // Inner metallic rim square + spinning spokes cross + brake hub
            addCenteredBox(pose, vc, packedLight, 0.0f, 0.0f, 0.0f, width * 0.68f, rimR * 1.55f, 0.04f, 0xFFE2E8F0);
            addCenteredBox(pose, vc, packedLight, 0.0f, 0.0f, 0.0f, width * 0.68f, 0.04f, rimR * 1.55f, 0xFFE2E8F0);
            addCenteredBox(pose, vc, packedLight, 0.0f, 0.0f, 0.0f, width + 0.02f, 0.09f, 0.09f, 0xFF64748B);
        });
        poseStack.popPose();
    }

    private void submitPeeStream(
            PoseStack poseStack,
            SubmitNodeCollector collector,
            int packedLight,
            float animTime,
            float progress
    ) {
        poseStack.pushPose();
        collector.submitCustomGeometry(poseStack, LAYER_RENDER_TYPE, (pose, vc) -> {
            int segs = 14;
            float flowPhase = animTime * 7.5f;
            float swayAmplitude = (float) Math.sin(animTime * 2.4f) * 0.04f;
            float endZ = -1.10f;
            float endY = 1.49f;
            float startY = 0.76f;
            float startZ = -0.16f;

            for (int i = 0; i < segs; i++) {
                float u = (i + 0.5f) / segs;
                float z = startZ + (endZ - startZ) * u;
                float y = startY + (endY - startY) * (u * u);
                float x = swayAmplitude * u;
                float pulse = 0.85f + 0.28f * (float) Math.sin(flowPhase - i * 0.9f);
                float thick = (0.036f + 0.012f * u) * pulse;
                int col = (i % 3 == 0) ? 0xFFFDE047 : (i % 3 == 1 ? 0xFFFACC15 : 0xFFEAB308);
                addCenteredBox(pose, vc, packedLight, x, y, z, thick, thick, 0.095f, col);
            }

            float puddleRadius = 0.16f + 0.40f * Math.max(0.0f, Math.min(1.0f, progress));
            float puddleX = swayAmplitude * 0.85f;
            addCenteredBox(pose, vc, packedLight, puddleX, 1.492f, endZ, puddleRadius, 0.014f, puddleRadius, 0xFFEAB308);
            addCenteredBox(pose, vc, packedLight, puddleX, 1.488f, endZ, puddleRadius * 0.58f, 0.010f, puddleRadius * 0.58f, 0xFFFDE047);
        });
        poseStack.popPose();
    }

    private static void addCenteredBox(
            PoseStack.Pose pose,
            VertexConsumer vc,
            int packedLight,
            float cx, float cy, float cz,
            float sx, float sy, float sz,
            int argb
    ) {
        float hx = sx * 0.5f;
        float hy = sy * 0.5f;
        float hz = sz * 0.5f;
        addBox(pose, vc, packedLight, cx - hx, cy - hy, cz - hz, cx + hx, cy + hy, cz + hz, argb);
    }

    private static void addBox(
            PoseStack.Pose pose,
            VertexConsumer vc,
            int packedLight,
            float x0, float y0, float z0,
            float x1, float y1, float z1,
            int argb
    ) {
        int a = (argb >>> 24) & 0xFF;
        int r = (argb >>> 16) & 0xFF;
        int g = (argb >>> 8) & 0xFF;
        int b = argb & 0xFF;

        int cTop = argb;
        int cBot = packShade(a, r, g, b, 0.68f);
        int cNS = packShade(a, r, g, b, 0.90f);
        int cEW = packShade(a, r, g, b, 0.80f);

        // -Y (top in inverted player model space)
        quad(pose, vc, packedLight, cTop, 0, -1, 0, x1, y0, z1, x0, y0, z1, x0, y0, z0, x1, y0, z0);
        // +Y (bottom)
        quad(pose, vc, packedLight, cBot, 0, 1, 0, x0, y1, z1, x1, y1, z1, x1, y1, z0, x0, y1, z0);
        // -Z (front)
        quad(pose, vc, packedLight, cNS, 0, 0, -1, x0, y1, z0, x1, y1, z0, x1, y0, z0, x0, y0, z0);
        // +Z (back)
        quad(pose, vc, packedLight, cNS, 0, 0, 1, x1, y1, z1, x0, y1, z1, x0, y0, z1, x1, y0, z1);
        // -X (right)
        quad(pose, vc, packedLight, cEW, -1, 0, 0, x0, y1, z1, x0, y1, z0, x0, y0, z0, x0, y0, z1);
        // +X (left)
        quad(pose, vc, packedLight, cEW, 1, 0, 0, x1, y1, z0, x1, y1, z1, x1, y0, z1, x1, y0, z0);
    }

    private static int packShade(int a, int r, int g, int b, float mul) {
        return (a << 24)
                | (Math.min(255, Math.round(r * mul)) << 16)
                | (Math.min(255, Math.round(g * mul)) << 8)
                | Math.min(255, Math.round(b * mul));
    }

    private static void quad(
            PoseStack.Pose pose,
            VertexConsumer vc,
            int packedLight,
            int argb,
            float nx, float ny, float nz,
            float x0, float y0, float z0,
            float x1, float y1, float z1,
            float x2, float y2, float z2,
            float x3, float y3, float z3
    ) {
        vertex(pose, vc, x0, y0, z0, argb, 0.0f, 0.0f, packedLight, nx, ny, nz);
        vertex(pose, vc, x1, y1, z1, argb, 1.0f, 0.0f, packedLight, nx, ny, nz);
        vertex(pose, vc, x2, y2, z2, argb, 1.0f, 1.0f, packedLight, nx, ny, nz);
        vertex(pose, vc, x3, y3, z3, argb, 0.0f, 1.0f, packedLight, nx, ny, nz);
    }

    private static void vertex(
            PoseStack.Pose pose,
            VertexConsumer vc,
            float x, float y, float z,
            int argb,
            float u, float v,
            int packedLight,
            float nx, float ny, float nz
    ) {
        vc.addVertex(pose, x, y, z)
                .setColor(argb)
                .setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(packedLight)
                .setNormal(pose, nx, ny, nz);
    }
}
