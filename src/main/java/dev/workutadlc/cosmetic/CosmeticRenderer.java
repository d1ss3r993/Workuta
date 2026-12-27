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

    public static void submitSelection(PoseStack poseStack, SubmitNodeCollector collector, int light, int overlay, PlayerModel playerModel, List<Integer> selected,
                                       boolean helmet, boolean chestplate) {
        if (selected == null || selected.isEmpty()) {
            return;
        }
        boolean masked = CosmeticCatalog.hasMask(selected);
        for (int idx : selected) {
            CosmeticDef def = CosmeticCatalog.get(idx);
            if (def == null) continue;
            if ("watch".equals(def.type)) {
                WristWatch.attach(poseStack,collector,playerModel.rightArm,idx);
                continue;
            }
            if (def.texture == null) continue;
            GeoModel model = CosmeticCatalog.model(idx);
            if (model == null || model.topLevelBones.isEmpty()) continue;
            CosmeticAnimations.apply(idx, def, model);
            poseStack.pushPose();
            try {
                transformToPosition(def, playerModel, poseStack);
                poseStack.rotate((Quaternionfc)Axis.ZP.rotationDegrees(180.0f));
                float lift = masked ? def.bowlerLift(helmet) : 0;
                poseStack.translate(def.x, def.mountedY(helmet) + lift, def.mountedZ(chestplate));
                if (def.yaw != 0.0f) {
                    poseStack.rotate((Quaternionfc)Axis.YP.rotationDegrees(def.yaw));
                }
                if (def.pitch != 0.0f) {
                    poseStack.rotate((Quaternionfc)Axis.XP.rotationDegrees(def.pitch));
                }
                if (def.roll != 0.0f) {
                    poseStack.rotate((Quaternionfc)Axis.ZP.rotationDegrees(def.roll));
                }
                float scale = def.modelScale(helmet);
                if (scale != 1f) poseStack.scale(scale, scale, scale);
                collector.submitCustomGeometry(poseStack, RenderTypes.entityCutout(def.texture, false), (pose, vc) -> {
                    Matrix4f mat = new Matrix4f((Matrix4fc)pose.pose());
                    Matrix3f norm = new Matrix3f((Matrix3fc)pose.normal());
                    CubeVisitor draw = (cube, transform, normals) ->
                            drawCube(cube, transform, normals, vc, light, overlay, scale < 0);
                    for (GeoBone bone : model.topLevelBones) visitBone(bone, mat, norm, draw);
                });
            }
            finally {
                poseStack.popPose();
            }
        }
    }

    private static void transformToPosition(CosmeticDef def, PlayerModel model, PoseStack ps) {
        ModelPart anchor = switch (def.pos) {
            case HEAD -> model.head;
            case BODY -> model.body;
            case RIGHT_ARM -> model.rightArm;
            case LEFT_ARM -> model.leftArm;
            case RIGHT_LEG -> model.rightLeg;
            case LEFT_LEG -> model.leftLeg;
            case FREE, ABOVE_HEAD -> null;
        };
        if (anchor != null) transformToModelPart(anchor, ps);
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

    private interface CubeVisitor {
        void visit(GeoCube cube, Matrix4f mat, Matrix3f norm);
    }

    // Measure the unanimated model once, before the first frame mutates its bones.
    // Horizontal radius covers side views too. Heights are relative to the preview centre.
    static PreviewBounds measure(CosmeticDef def, GeoModel model) {
        if (model == null) return PreviewBounds.EMPTY;
        // Angel Wings use large transparent billboards. Only their inner feather region is visible.
        if (def.index == 22) return new PreviewBounds(1.95f, 1.7f);
        float originY = switch (def.pos) {
            case RIGHT_LEG, LEFT_LEG -> -.27f;
            case RIGHT_ARM, LEFT_ARM -> .355f;
            default -> .48f;
        };
        float arm = def.pos == AttachPos.RIGHT_ARM ? .3125f : def.pos == AttachPos.LEFT_ARM ? -.3125f : 0f;
        Matrix4f root = new Matrix4f().translation(def.x + arm, originY + def.mountedY(false), def.mountedZ(false))
                .rotateY((float)Math.toRadians(def.yaw)).rotateX((float)Math.toRadians(def.pitch))
                .rotateZ((float)Math.toRadians(def.roll)).scale(def.modelScale());
        class Bounds implements CubeVisitor {
            final Vector3f point = new Vector3f();
            float radius2, height;

            public void visit(GeoCube cube, Matrix4f mat, Matrix3f norm) {
                for (GeoQuad quad : cube.quads) {
                    if (quad == null) continue;
                    for (GeoVertex v : quad.vertices) {
                        mat.transformPosition(v.position.x, v.position.y, v.position.z, point);
                        radius2 = Math.max(radius2, point.x * point.x + point.z * point.z);
                        height = Math.max(height, Math.abs(point.y));
                    }
                }
            }
        }
        Bounds bounds = new Bounds();
        Matrix3f normal = new Matrix3f();
        for (GeoBone bone : model.topLevelBones) visitBone(bone, root, normal, bounds);
        // Buzz Neon has two nested 4-pixel extensions per wing at full span.
        float extension = def.index == 75 ? 8f / 16 : 0;
        return new PreviewBounds((float)Math.sqrt(bounds.radius2) + extension, bounds.height);
    }

    public record PreviewBounds(float radius, float height) {
        public static final PreviewBounds EMPTY = new PreviewBounds(0, 0);

        public PreviewBounds union(PreviewBounds other) {
            return new PreviewBounds(Math.max(radius, other.radius), Math.max(height, other.height));
        }

        public float fit(float width, float availableHeight) {
            float base = Math.min(width * .60f, availableHeight * .39f);
            if (base <= 0) return 1f;
            float size = Math.min(width * .455f / Math.max(radius, .5f),
                    availableHeight * .46f / Math.max(height, 1.02f));
            return Math.min(1f, size / base);
        }
    }

    private static void visitBone(GeoBone bone, Matrix4f parentMat, Matrix3f parentNorm, CubeVisitor visitor) {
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
            visitCube(cube, mat, norm, visitor);
        }
        for (GeoBone child : bone.childBones) {
            visitBone(child, mat, norm, visitor);
        }
    }

    private static void visitCube(GeoCube cube, Matrix4f boneMat, Matrix3f boneNorm, CubeVisitor visitor) {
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
        visitor.visit(cube, mat, norm);
    }

    private static void drawCube(GeoCube cube, Matrix4f mat, Matrix3f norm, VertexConsumer vc,
                                 int light, int overlay, boolean mirrored) {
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
                GeoVertex v = quad.vertices[mirrored ? 3 - i : i];
                vc.addVertex((Matrix4fc)mat, v.position.x, v.position.y, v.position.z).setColor(-1).setUv(v.textureU, v.textureV).setOverlay(overlay).setLight(light).setNormal(n.x, n.y, n.z);
            }
        }
    }
}

