// Adapted from the supplied Warecode 26.3 Cosmetics component.
package dev.workutadlc.cosmetic;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import java.util.List;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import org.joml.Matrix3f;
import org.joml.Matrix3fc;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Quaternionfc;
import org.joml.Vector3f;
import dev.workutadlc.cosmetic.AttachPos;
import dev.workutadlc.cosmetic.CosmeticAnimations;
import dev.workutadlc.cosmetic.CosmeticCatalog;
import dev.workutadlc.cosmetic.CosmeticDef;
import dev.workutadlc.cosmetic.geo.GeoBone;
import dev.workutadlc.cosmetic.geo.GeoCube;
import dev.workutadlc.cosmetic.geo.GeoModel;
import dev.workutadlc.cosmetic.geo.GeoQuad;
import dev.workutadlc.cosmetic.geo.GeoVertex;

public final class CosmeticRenderer {
    private static final float RAD_TO_DEG = 57.295776f;

    private CosmeticRenderer() {
    }

    public static void submitSelection(PoseStack poseStack, SubmitNodeCollector collector, int light, int overlay, PlayerModel playerModel, List<Integer> selected) {
        if (selected == null || selected.isEmpty()) {
            return;
        }
        for (int idx : selected) {
            CosmeticDef def = CosmeticCatalog.get(idx);
            if (def == null || def.texture == null) continue;
            GeoModel model = CosmeticCatalog.model(idx);
            if (model == null || model.topLevelBones.isEmpty()) continue;
            CosmeticAnimations.apply(idx, def, model);
            poseStack.pushPose();
            try {
                float yOffset = CosmeticRenderer.transformToPosition(def, playerModel, poseStack);
                poseStack.rotate((Quaternionfc)Axis.ZP.rotationDegrees(180.0f));
                poseStack.translate(def.x, yOffset, def.z);
                if (def.yaw != 0.0f) {
                    poseStack.rotate((Quaternionfc)Axis.YP.rotationDegrees(def.yaw));
                }
                if (def.pitch != 0.0f) {
                    poseStack.rotate((Quaternionfc)Axis.XP.rotationDegrees(def.pitch));
                }
                if (def.roll != 0.0f) {
                    poseStack.rotate((Quaternionfc)Axis.ZP.rotationDegrees(def.roll));
                }
                float absScale = Math.abs(def.scale);
                if (absScale < 0.01f) {
                    absScale = 1.0f;
                }
                if (absScale != 1.0f) {
                    poseStack.scale(absScale, absScale, absScale);
                }
                collector.submitCustomGeometry(poseStack, RenderTypes.entityCutout(def.texture, false), (pose, vc) -> {
                    Matrix4f mat = new Matrix4f((Matrix4fc)pose.pose());
                    Matrix3f norm = new Matrix3f((Matrix3fc)pose.normal());
                    for (GeoBone bone : model.topLevelBones) {
                        CosmeticRenderer.renderBone(bone, mat, norm, vc, light, overlay);
                    }
                });
            }
            finally {
                poseStack.popPose();
            }
        }
    }

    private static float transformToPosition(CosmeticDef def, PlayerModel model, PoseStack ps) {
        return switch (def.pos) {
            case AttachPos.HEAD -> {
                CosmeticRenderer.transformToModelPart(model.head, ps);
                // Negative-scale authored hats were shifted upward when flipped; keep them upright on the head.
                if (def.scale < 0.0f) {
                    yield 0.5f + Math.max(0.0f, def.y);
                }
                yield def.y + 0.5f;
            }
            case AttachPos.ABOVE_HEAD -> def.y + 0.75f;
            case AttachPos.BODY -> {
                CosmeticRenderer.transformToModelPart(model.body, ps);
                yield def.y - 0.3f;
            }
            case AttachPos.RIGHT_ARM -> {
                CosmeticRenderer.transformToModelPart(model.rightArm, ps);
                yield def.y - 0.25f;
            }
            case AttachPos.LEFT_ARM -> {
                CosmeticRenderer.transformToModelPart(model.leftArm, ps);
                yield def.y - 0.25f;
            }
            case AttachPos.RIGHT_LEG -> {
                CosmeticRenderer.transformToModelPart(model.rightLeg, ps);
                yield def.y - 0.35f;
            }
            case AttachPos.LEFT_LEG -> {
                CosmeticRenderer.transformToModelPart(model.leftLeg, ps);
                yield def.y - 0.35f;
            }
            case AttachPos.FREE -> def.y;
        };
    }

    private static void transformToModelPart(ModelPart p, PoseStack ps) {
        ps.translate(p.x * 0.0625f, p.y * 0.0625f, p.z * 0.0625f);
        if (p.zRot != 0.0f) {
            ps.rotate((Quaternionfc)Axis.ZP.rotationDegrees(p.zRot * 57.295776f));
        }
        if (p.yRot != 0.0f) {
            ps.rotate((Quaternionfc)Axis.YP.rotationDegrees(p.yRot * 57.295776f));
        }
        if (p.xRot != 0.0f) {
            ps.rotate((Quaternionfc)Axis.XP.rotationDegrees(p.xRot * 57.295776f));
        }
    }

    private static void renderBone(GeoBone bone, Matrix4f parentMat, Matrix3f parentNorm, VertexConsumer vc, int light, int overlay) {
        boolean hasPivot;
        if (bone.isHidden) {
            return;
        }
        Matrix4f mat = new Matrix4f((Matrix4fc)parentMat);
        Matrix3f norm = new Matrix3f((Matrix3fc)parentNorm);
        if (bone.getPositionX() != 0.0f || bone.getPositionY() != 0.0f || bone.getPositionZ() != 0.0f) {
            mat.translate(-bone.getPositionX() / 16.0f, bone.getPositionY() / 16.0f, bone.getPositionZ() / 16.0f);
        }
        float px = bone.getPivotX() / 16.0f;
        float py = bone.getPivotY() / 16.0f;
        float pz = bone.getPivotZ() / 16.0f;
        boolean bl = hasPivot = px != 0.0f || py != 0.0f || pz != 0.0f;
        if (hasPivot) {
            mat.translate(px, py, pz);
        }
        if (bone.getRotationZ() != 0.0f) {
            mat.rotateZ(bone.getRotationZ());
            norm.rotateZ(bone.getRotationZ());
        }
        if (bone.getRotationY() != 0.0f) {
            mat.rotateY(bone.getRotationY());
            norm.rotateY(bone.getRotationY());
        }
        if (bone.getRotationX() != 0.0f) {
            mat.rotateX(bone.getRotationX());
            norm.rotateX(bone.getRotationX());
        }
        if (bone.getScaleX() != 1.0f || bone.getScaleY() != 1.0f || bone.getScaleZ() != 1.0f) {
            mat.scale(bone.getScaleX(), bone.getScaleY(), bone.getScaleZ());
        }
        if (hasPivot) {
            mat.translate(-px, -py, -pz);
        }
        for (GeoCube cube : bone.childCubes) {
            CosmeticRenderer.renderCube(cube, mat, norm, vc, light, overlay);
        }
        for (GeoBone child : bone.childBones) {
            CosmeticRenderer.renderBone(child, mat, norm, vc, light, overlay);
        }
    }

    private static void renderCube(GeoCube cube, Matrix4f boneMat, Matrix3f boneNorm, VertexConsumer vc, int light, int overlay) {
        boolean hasPivot;
        Matrix4f mat = new Matrix4f((Matrix4fc)boneMat);
        Matrix3f norm = new Matrix3f((Matrix3fc)boneNorm);
        float px = cube.pivot.getX() / 16.0f;
        float py = cube.pivot.getY() / 16.0f;
        float pz = cube.pivot.getZ() / 16.0f;
        boolean bl = hasPivot = px != 0.0f || py != 0.0f || pz != 0.0f;
        if (hasPivot) {
            mat.translate(px, py, pz);
        }
        if (cube.rotation.getZ() != 0.0f) {
            mat.rotateZ(cube.rotation.getZ());
            norm.rotateZ(cube.rotation.getZ());
        }
        if (cube.rotation.getY() != 0.0f) {
            mat.rotateY(cube.rotation.getY());
            norm.rotateY(cube.rotation.getY());
        }
        if (cube.rotation.getX() != 0.0f) {
            mat.rotateX(cube.rotation.getX());
            norm.rotateX(cube.rotation.getX());
        }
        if (hasPivot) {
            mat.translate(-px, -py, -pz);
        }
        Vector3f n = new Vector3f();
        for (GeoQuad quad : cube.quads) {
            if (quad == null || quad.vertices.length < 4) continue;
            n.set(quad.normal.getX(), quad.normal.getY(), quad.normal.getZ()).mul((Matrix3fc)norm);
            if ((cube.size.y == 0.0f || cube.size.z == 0.0f) && n.x < 0.0f) {
                n.x = -n.x;
            }
            if ((cube.size.x == 0.0f || cube.size.z == 0.0f) && n.y < 0.0f) {
                n.y = -n.y;
            }
            if ((cube.size.x == 0.0f || cube.size.y == 0.0f) && n.z < 0.0f) {
                n.z = -n.z;
            }
            for (int i = 0; i < 4; ++i) {
                GeoVertex v = quad.vertices[i];
                vc.addVertex((Matrix4fc)mat, v.position.x, v.position.y, v.position.z).setColor(-1).setUv(v.textureU, v.textureV).setOverlay(overlay).setLight(light).setNormal(n.x, n.y, n.z);
            }
        }
    }
}

