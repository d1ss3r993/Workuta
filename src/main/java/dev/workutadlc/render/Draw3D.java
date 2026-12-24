package dev.workutadlc.render;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.renderpearl.api.textures.FilterMode;
import dev.workutadlc.render.ColorUtil;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Low-allocation 3D geometry primitives for MC 26.3 RenderPearl {@link net.minecraft.client.renderer.rendertype.RenderTypes}.
 * All coordinates are camera-relative floats {@code (worldX - camX, worldY - camY, worldZ - camZ)}.
 */
public final class Draw3D {
    public static final Identifier BLOOM_TEX = Identifier.fromNamespaceAndPath("workutadlc", "textures/effect/bloom.png");
    public static final Identifier STAR_TEX = Identifier.fromNamespaceAndPath("workutadlc", "textures/effect/star.png");
    public static final Identifier RING_TEX = Identifier.fromNamespaceAndPath("workutadlc", "textures/effect/ring.png");
    public static final Identifier SNOWFLAKE_TEX = Identifier.fromNamespaceAndPath("workutadlc", "textures/effect/snowflake.png");

    public static final int FULL_BRIGHT = 0x00F000F0;

    private static final float SQRT_05 = 0.70710678f;
    private static volatile RenderType WORLD_ADDITIVE;
    private static final Map<Identifier, RenderType> WORLD_BILLBOARDS = new ConcurrentHashMap<>();

    private Draw3D() {
    }

    /**
     * Additive, double-sided (cull=false), depth-tested (no depth write) 3D RenderType
     * with OIT fallback so ribbons and rings never Z-fight or tear on overlapping quads.
     */
    public static RenderType worldAdditive() {
        RenderType rt = WORLD_ADDITIVE;
        if (rt == null) {
            rt = RenderType.create(
                    "workutadlc_world_additive",
                    RenderSetup.builder(PulseRenderPipelines.worldAdditivePipeline())
                            .setOitPipelines(PulseRenderPipelines.oitWorldAdditive())
                            .sortOnUpload()
                            .createRenderSetup()
            );
            WORLD_ADDITIVE = rt;
        }
        return rt;
    }

    /**
     * Bilinear-filtered, clamped additive/translucent billboard RenderType (never nearest-neighbor pixelated).
     */
    public static RenderType worldBillboard(Identifier tex) {
        return WORLD_BILLBOARDS.computeIfAbsent(tex, id ->
                RenderType.create(
                        "workutadlc_billboard_" + id.getPath(),
                        RenderSetup.builder(RenderPipelines.EYES)
                                .setOitPipelines(RenderPipelines.OIT_EYES)
                                .withTexture("Sampler0", id, () -> RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR))
                                .sortOnUpload()
                                .createRenderSetup()
                )
        );
    }

    public static void emitQuad(
            PoseStack.Pose pose, VertexConsumer vc,
            float ax, float ay, float az, int ca,
            float bx, float by, float bz, int cb,
            float cx, float cy, float cz, int cc,
            float dx, float dy, float dz, int cd
    ) {
        vc.addVertex(pose, ax, ay, az).setColor(ca);
        vc.addVertex(pose, bx, by, bz).setColor(cb);
        vc.addVertex(pose, cx, cy, cz).setColor(cc);
        vc.addVertex(pose, dx, dy, dz).setColor(cd);
    }

    public static void emitDoubleSidedQuad(
            PoseStack.Pose pose, VertexConsumer vc,
            float ax, float ay, float az, int ca,
            float bx, float by, float bz, int cb,
            float cx, float cy, float cz, int cc,
            float dx, float dy, float dz, int cd
    ) {
        emitQuad(pose, vc, ax, ay, az, ca, bx, by, bz, cb, cx, cy, cz, cc, dx, dy, dz, cd);
        emitQuad(pose, vc, ax, ay, az, ca, dx, dy, dz, cd, cx, cy, cz, cc, bx, by, bz, cb);
    }

    /**
     * Emits a camera-facing textured billboard quad compatible with {@code RenderTypes.eyes(tex)}.
     */
    public static void emitBillboard(
            PoseStack.Pose pose, VertexConsumer vc,
            float cx, float cy, float cz,
            float rx, float ry, float rz,
            float ux, float uy, float uz,
            float radius, int argb, float rotRad
    ) {
        if ((argb >>> 24) == 0 || radius <= 0.0f) {
            return;
        }
        float c = rotRad != 0.0f ? (float) Math.cos(rotRad) : 1.0f;
        float s = rotRad != 0.0f ? (float) Math.sin(rotRad) : 0.0f;

        float arx = (rx * c + ux * s) * radius;
        float ary = (ry * c + uy * s) * radius;
        float arz = (rz * c + uz * s) * radius;

        float aux = (ux * c - rx * s) * radius;
        float auy = (uy * c - ry * s) * radius;
        float auz = (uz * c - rz * s) * radius;

        // Cross product for normal facing camera
        float nx = ry * uz - rz * uy;
        float ny = rz * ux - rx * uz;
        float nz = rx * uy - ry * ux;
        float nLen = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
        if (nLen > 1e-5f) {
            nx /= nLen;
            ny /= nLen;
            nz /= nLen;
        } else {
            nx = 0.0f;
            ny = 1.0f;
            nz = 0.0f;
        }

        float p0x = cx - arx - aux, p0y = cy - ary - auy, p0z = cz - arz - auz;
        float p1x = cx - arx + aux, p1y = cy - ary + auy, p1z = cz - arz + auz;
        float p2x = cx + arx + aux, p2y = cy + ary + auy, p2z = cz + arz + auz;
        float p3x = cx + arx - aux, p3y = cy + ary - auy, p3z = cz + arz - auz;

        vc.addVertex(pose, p0x, p0y, p0z).setColor(argb).setUv(0.0f, 1.0f)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(FULL_BRIGHT).setNormal(pose, nx, ny, nz);
        vc.addVertex(pose, p1x, p1y, p1z).setColor(argb).setUv(0.0f, 0.0f)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(FULL_BRIGHT).setNormal(pose, nx, ny, nz);
        vc.addVertex(pose, p2x, p2y, p2z).setColor(argb).setUv(1.0f, 0.0f)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(FULL_BRIGHT).setNormal(pose, nx, ny, nz);
        vc.addVertex(pose, p3x, p3y, p3z).setColor(argb).setUv(1.0f, 1.0f)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(FULL_BRIGHT).setNormal(pose, nx, ny, nz);
    }

    /**
     * Emits a pure vertex-colored additive bloom disc on {@code RenderTypes.lightning()}.
     */
    public static void emitAdditiveGlowDisc(
            PoseStack.Pose pose, VertexConsumer vc,
            float cx, float cy, float cz,
            float rx, float ry, float rz,
            float ux, float uy, float uz,
            float radius, int centerColor, int edgeColor, int sides
    ) {
        if ((centerColor >>> 24) == 0 || radius <= 0.0f || sides < 4) {
            return;
        }
        float step = (float) ((Math.PI * 2.0) / sides);
        for (int i = 0; i < sides; i++) {
            float a0 = i * step;
            float a1 = (i + 1) * step;
            float c0 = (float) Math.cos(a0) * radius;
            float s0 = (float) Math.sin(a0) * radius;
            float c1 = (float) Math.cos(a1) * radius;
            float s1 = (float) Math.sin(a1) * radius;
            float x0 = cx + rx * c0 + ux * s0;
            float y0 = cy + ry * c0 + uy * s0;
            float z0 = cz + rz * c0 + uz * s0;
            float x1 = cx + rx * c1 + ux * s1;
            float y1 = cy + ry * c1 + uy * s1;
            float z1 = cz + rz * c1 + uz * s1;
            emitDoubleSidedQuad(
                    pose, vc,
                    cx, cy, cz, centerColor,
                    x0, y0, z0, edgeColor,
                    x1, y1, z1, edgeColor,
                    cx, cy, cz, centerColor
            );
        }
    }

    /**
     * Emits a faceted 8-face dual-pyramid octahedron crystal oriented by {@code quat}
     * (Rockstar CrystalRenderer style), compatible with {@code RenderTypes.debugQuads()}.
     */
    public static void emitOctahedronCrystal(
            PoseStack.Pose pose, VertexConsumer vc,
            float cx, float cy, float cz,
            Quaternionf quat, float halfWidth, float halfHeight,
            int baseColor
    ) {
        if ((baseColor >>> 24) == 0) {
            return;
        }
        Vector3f tmp = new Vector3f();

        tmp.set(0.0f, halfHeight, 0.0f).rotate(quat).add(cx, cy, cz);
        float tx = tmp.x, ty = tmp.y, tz = tmp.z;

        tmp.set(0.0f, -halfHeight, 0.0f).rotate(quat).add(cx, cy, cz);
        float bx = tmp.x, by = tmp.y, bz = tmp.z;

        float[][] mid = new float[4][3];
        float[] mx = {halfWidth, 0.0f, -halfWidth, 0.0f};
        float[] mz = {0.0f, halfWidth, 0.0f, -halfWidth};
        for (int i = 0; i < 4; i++) {
            tmp.set(mx[i], 0.0f, mz[i]).rotate(quat).add(cx, cy, cz);
            mid[i][0] = tmp.x;
            mid[i][1] = tmp.y;
            mid[i][2] = tmp.z;
        }

        int brightTop = shadeColor(baseColor, 1.18f);
        int midCol = baseColor;
        int darkBot = shadeColor(baseColor, 0.62f);

        for (int i = 0; i < 4; i++) {
            int next = (i + 1) & 3;
            int upperShade = (i % 2 == 0) ? brightTop : shadeColor(baseColor, 0.96f);
            int lowerShade = (i % 2 == 0) ? shadeColor(baseColor, 0.80f) : darkBot;
            emitQuad(
                    pose, vc,
                    tx, ty, tz, upperShade,
                    mid[i][0], mid[i][1], mid[i][2], midCol,
                    mid[next][0], mid[next][1], mid[next][2], midCol,
                    tx, ty, tz, upperShade
            );
            emitQuad(
                    pose, vc,
                    bx, by, bz, darkBot,
                    mid[next][0], mid[next][1], mid[next][2], lowerShade,
                    mid[i][0], mid[i][1], mid[i][2], lowerShade,
                    bx, by, bz, darkBot
            );
        }
    }

    /**
     * Emits a translucent gradient box using {@code RenderTypes.debugQuads()}.
     */
    public static void emitBoxFilled(
            PoseStack.Pose pose, VertexConsumer vc,
            float x0, float y0, float z0,
            float x1, float y1, float z1,
            int bottomCol, int topCol
    ) {
        if (((bottomCol | topCol) >>> 24) == 0) {
            return;
        }
        emitQuad(pose, vc, x0, y1, z0, topCol, x0, y1, z1, topCol, x1, y1, z1, topCol, x1, y1, z0, topCol); // top
        emitQuad(pose, vc, x0, y0, z0, bottomCol, x1, y0, z0, bottomCol, x1, y0, z1, bottomCol, x0, y0, z1, bottomCol); // bottom
        emitQuad(pose, vc, x0, y0, z0, bottomCol, x0, y1, z0, topCol, x1, y1, z0, topCol, x1, y0, z0, bottomCol); // -Z
        emitQuad(pose, vc, x0, y0, z1, bottomCol, x1, y0, z1, bottomCol, x1, y1, z1, topCol, x0, y1, z1, topCol); // +Z
        emitQuad(pose, vc, x0, y0, z0, bottomCol, x0, y0, z1, bottomCol, x0, y1, z1, topCol, x0, y1, z0, topCol); // -X
        emitQuad(pose, vc, x1, y0, z0, bottomCol, x1, y1, z0, topCol, x1, y1, z1, topCol, x1, y0, z1, bottomCol); // +X
    }

    /**
     * Emits wireframe box (or corner brackets when {@code cornerFrac > 0 && cornerFrac < 0.5})
     * plus optional internal face diagonals for {@code RenderTypes.linesTranslucentNoDepthWrite()}.
     */
    public static void emitBoxWireframe(
            PoseStack.Pose pose, VertexConsumer vc,
            float x0, float y0, float z0,
            float x1, float y1, float z1,
            int bottomCol, int topCol,
            float lineWidth,
            boolean diagonals,
            float cornerFrac
    ) {
        if (((bottomCol | topCol) >>> 24) == 0) {
            return;
        }
        if (cornerFrac > 0.01f && cornerFrac < 0.49f) {
            float dx = (x1 - x0) * cornerFrac;
            float dy = (y1 - y0) * cornerFrac;
            float dz = (z1 - z0) * cornerFrac;
            // Bottom corners
            emitCorner(pose, vc, x0, y0, z0, dx, dy, dz, bottomCol, lineWidth);
            emitCorner(pose, vc, x1, y0, z0, -dx, dy, dz, bottomCol, lineWidth);
            emitCorner(pose, vc, x1, y0, z1, -dx, dy, -dz, bottomCol, lineWidth);
            emitCorner(pose, vc, x0, y0, z1, dx, dy, -dz, bottomCol, lineWidth);
            // Top corners
            emitCorner(pose, vc, x0, y1, z0, dx, -dy, dz, topCol, lineWidth);
            emitCorner(pose, vc, x1, y1, z0, -dx, -dy, dz, topCol, lineWidth);
            emitCorner(pose, vc, x1, y1, z1, -dx, -dy, -dz, topCol, lineWidth);
            emitCorner(pose, vc, x0, y1, z1, dx, -dy, -dz, topCol, lineWidth);
        } else {
            // Bottom ring
            emitLine(pose, vc, x0, y0, z0, x1, y0, z0, bottomCol, bottomCol, lineWidth);
            emitLine(pose, vc, x1, y0, z0, x1, y0, z1, bottomCol, bottomCol, lineWidth);
            emitLine(pose, vc, x1, y0, z1, x0, y0, z1, bottomCol, bottomCol, lineWidth);
            emitLine(pose, vc, x0, y0, z1, x0, y0, z0, bottomCol, bottomCol, lineWidth);
            // Top ring
            emitLine(pose, vc, x0, y1, z0, x1, y1, z0, topCol, topCol, lineWidth);
            emitLine(pose, vc, x1, y1, z0, x1, y1, z1, topCol, topCol, lineWidth);
            emitLine(pose, vc, x1, y1, z1, x0, y1, z1, topCol, topCol, lineWidth);
            emitLine(pose, vc, x0, y1, z1, x0, y1, z0, topCol, topCol, lineWidth);
            // Vertical pillars
            emitLine(pose, vc, x0, y0, z0, x0, y1, z0, bottomCol, topCol, lineWidth);
            emitLine(pose, vc, x1, y0, z0, x1, y1, z0, bottomCol, topCol, lineWidth);
            emitLine(pose, vc, x1, y0, z1, x1, y1, z1, bottomCol, topCol, lineWidth);
            emitLine(pose, vc, x0, y0, z1, x0, y1, z1, bottomCol, topCol, lineWidth);
        }

        if (diagonals) {
            int diagBot = ColorUtil.scaleAlpha(bottomCol, 0.55f);
            int diagTop = ColorUtil.scaleAlpha(topCol, 0.55f);
            emitLine(pose, vc, x0, y0, z0, x1, y1, z1, diagBot, diagTop, Math.max(0.8f, lineWidth * 0.75f));
            emitLine(pose, vc, x1, y0, z0, x0, y1, z1, diagBot, diagTop, Math.max(0.8f, lineWidth * 0.75f));
            emitLine(pose, vc, x0, y0, z1, x1, y1, z0, diagBot, diagTop, Math.max(0.8f, lineWidth * 0.75f));
            emitLine(pose, vc, x1, y0, z1, x0, y1, z0, diagBot, diagTop, Math.max(0.8f, lineWidth * 0.75f));
        }
    }

    private static void emitCorner(
            PoseStack.Pose pose, VertexConsumer vc,
            float x, float y, float z, float dx, float dy, float dz, int col, float lw
    ) {
        emitLine(pose, vc, x, y, z, x + dx, y, z, col, col, lw);
        emitLine(pose, vc, x, y, z, x, y + dy, z, col, col, lw);
        emitLine(pose, vc, x, y, z, x, y, z + dz, col, col, lw);
    }

    /**
     * Emits a 3D rotating cube with optional Rockstar internal diagonals on {@code LINES}.
     */
    public static void emitRotatedWireCube(
            PoseStack.Pose pose, VertexConsumer vc,
            float cx, float cy, float cz, float halfSize,
            Quaternionf quat, int col, float lineWidth, boolean diagonals
    ) {
        if ((col >>> 24) == 0 || halfSize <= 0.0f) {
            return;
        }
        Vector3f[] v = new Vector3f[8];
        for (int i = 0; i < 8; i++) {
            float sx = ((i & 1) == 0 ? -halfSize : halfSize);
            float sy = ((i & 2) == 0 ? -halfSize : halfSize);
            float sz = ((i & 4) == 0 ? -halfSize : halfSize);
            v[i] = new Vector3f(sx, sy, sz).rotate(quat).add(cx, cy, cz);
        }
        int[][] edges = {
                {0, 1}, {1, 3}, {3, 2}, {2, 0},
                {4, 5}, {5, 7}, {7, 6}, {6, 4},
                {0, 4}, {1, 5}, {2, 6}, {3, 7}
        };
        for (int[] e : edges) {
            Vector3f a = v[e[0]];
            Vector3f b = v[e[1]];
            emitLine(pose, vc, a.x, a.y, a.z, b.x, b.y, b.z, col, col, lineWidth);
        }
        if (diagonals) {
            int dCol = ColorUtil.scaleAlpha(col, 0.55f);
            float dlw = Math.max(0.8f, lineWidth * 0.72f);
            emitLine(pose, vc, v[0].x, v[0].y, v[0].z, v[7].x, v[7].y, v[7].z, dCol, dCol, dlw);
            emitLine(pose, vc, v[1].x, v[1].y, v[1].z, v[6].x, v[6].y, v[6].z, dCol, dCol, dlw);
            emitLine(pose, vc, v[2].x, v[2].y, v[2].z, v[5].x, v[5].y, v[5].z, dCol, dCol, dlw);
            emitLine(pose, vc, v[3].x, v[3].y, v[3].z, v[4].x, v[4].y, v[4].z, dCol, dCol, dlw);
        }
    }

    public static void emitGroundRing(
            PoseStack.Pose pose, VertexConsumer vc,
            float cx, float cy, float cz,
            float innerR, float outerR,
            int innerCol, int outerCol,
            int segments
    ) {
        if (outerR <= innerR || segments < 6 || ((innerCol | outerCol) >>> 24) == 0) {
            return;
        }
        float bandW = outerR - innerR;
        boolean outerFeather = (innerCol >>> 24) == 0 && (outerCol >>> 24) != 0;
        boolean innerFeather = (outerCol >>> 24) == 0 && (innerCol >>> 24) != 0;
        float aaOutR = outerR + bandW * 0.30f;
        float aaInR = Math.max(0.005f, innerR - bandW * 0.30f);
        int outerClear = ColorUtil.withAlpha(outerCol, 0);
        int innerClear = ColorUtil.withAlpha(innerCol, 0);

        float step = (float) ((Math.PI * 2.0) / segments);
        float pxIn = cx + innerR;
        float pzIn = cz;
        float pxOut = cx + outerR;
        float pzOut = cz;
        float pxAaOut = cx + aaOutR;
        float pzAaOut = cz;
        float pxAaIn = cx + aaInR;
        float pzAaIn = cz;
        for (int i = 1; i <= segments; i++) {
            float ang = i * step;
            float cos = (float) Math.cos(ang);
            float sin = (float) Math.sin(ang);
            float nxIn = cx + cos * innerR;
            float nzIn = cz + sin * innerR;
            float nxOut = cx + cos * outerR;
            float nzOut = cz + sin * outerR;
            emitQuad(
                    pose, vc,
                    pxIn, cy, pzIn, innerCol,
                    pxOut, cy, pzOut, outerCol,
                    nxOut, cy, nzOut, outerCol,
                    nxIn, cy, nzIn, innerCol
            );
            if (outerFeather) {
                float nxAaOut = cx + cos * aaOutR;
                float nzAaOut = cz + sin * aaOutR;
                emitQuad(
                        pose, vc,
                        pxOut, cy, pzOut, outerCol,
                        pxAaOut, cy, pzAaOut, outerClear,
                        nxAaOut, cy, nzAaOut, outerClear,
                        nxOut, cy, nzOut, outerCol
                );
                pxAaOut = nxAaOut;
                pzAaOut = nzAaOut;
            } else if (innerFeather) {
                float nxAaIn = cx + cos * aaInR;
                float nzAaIn = cz + sin * aaInR;
                emitQuad(
                        pose, vc,
                        pxAaIn, cy, pzAaIn, innerClear,
                        pxIn, cy, pzIn, innerCol,
                        nxIn, cy, nzIn, innerCol,
                        nxAaIn, cy, nzAaIn, innerClear
                );
                pxAaIn = nxAaIn;
                pzAaIn = nzAaIn;
            }
            pxIn = nxIn;
            pzIn = nzIn;
            pxOut = nxOut;
            pzOut = nzOut;
        }
    }

    public static void emitNormalAlignedRing(
            PoseStack.Pose pose, VertexConsumer vc,
            float cx, float cy, float cz,
            float nx, float ny, float nz,
            float innerR, float outerR,
            int innerCol, int outerCol,
            int segments
    ) {
        if (outerR <= innerR || segments < 6 || ((innerCol | outerCol) >>> 24) == 0) {
            return;
        }
        float nLen = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
        if (nLen < 1e-4f) {
            emitGroundRing(pose, vc, cx, cy, cz, innerR, outerR, innerCol, outerCol, segments);
            return;
        }
        nx /= nLen;
        ny /= nLen;
        nz /= nLen;

        // Pick non-collinear helper axis to construct orthonormal tangent basis (U, V)
        float hx = Math.abs(ny) < 0.9f ? 0.0f : 1.0f;
        float hy = Math.abs(ny) < 0.9f ? 1.0f : 0.0f;
        float hz = 0.0f;

        float ux = hy * nz - hz * ny;
        float uy = hz * nx - hx * nz;
        float uz = hx * ny - hy * nx;
        float uLen = Math.max(1e-5f, (float) Math.sqrt(ux * ux + uy * uy + uz * uz));
        ux /= uLen;
        uy /= uLen;
        uz /= uLen;

        float vx = ny * uz - nz * uy;
        float vy = nz * ux - nx * uz;
        float vz = nx * uy - ny * ux;

        float off = 0.008f;
        float bx = cx + nx * off;
        float by = cy + ny * off;
        float bz = cz + nz * off;

        float bandW = outerR - innerR;
        boolean outerFeather = (innerCol >>> 24) == 0 && (outerCol >>> 24) != 0;
        boolean innerFeather = (outerCol >>> 24) == 0 && (innerCol >>> 24) != 0;
        float aaOutR = outerR + bandW * 0.30f;
        float aaInR = Math.max(0.005f, innerR - bandW * 0.30f);
        int outerClear = ColorUtil.withAlpha(outerCol, 0);
        int innerClear = ColorUtil.withAlpha(innerCol, 0);

        float step = (float) ((Math.PI * 2.0) / segments);
        float pxIn = bx + ux * innerR, pyIn = by + uy * innerR, pzIn = bz + uz * innerR;
        float pxOut = bx + ux * outerR, pyOut = by + uy * outerR, pzOut = bz + uz * outerR;
        float pxAaOut = bx + ux * aaOutR, pyAaOut = by + uy * aaOutR, pzAaOut = bz + uz * aaOutR;
        float pxAaIn = bx + ux * aaInR, pyAaIn = by + uy * aaInR, pzAaIn = bz + uz * aaInR;

        for (int i = 1; i <= segments; i++) {
            float ang = i * step;
            float cos = (float) Math.cos(ang);
            float sin = (float) Math.sin(ang);
            float tx = ux * cos + vx * sin;
            float ty = uy * cos + vy * sin;
            float tz = uz * cos + vz * sin;
            float nxIn = bx + tx * innerR, nyIn = by + ty * innerR, nzIn = bz + tz * innerR;
            float nxOut = bx + tx * outerR, nyOut = by + ty * outerR, nzOut = bz + tz * outerR;
            emitQuad(
                    pose, vc,
                    pxIn, pyIn, pzIn, innerCol,
                    pxOut, pyOut, pzOut, outerCol,
                    nxOut, nyOut, nzOut, outerCol,
                    nxIn, nyIn, nzIn, innerCol
            );
            if (outerFeather) {
                float nxAaOut = bx + tx * aaOutR, nyAaOut = by + ty * aaOutR, nzAaOut = bz + tz * aaOutR;
                emitQuad(
                        pose, vc,
                        pxOut, pyOut, pzOut, outerCol,
                        pxAaOut, pyAaOut, pzAaOut, outerClear,
                        nxAaOut, nyAaOut, nzAaOut, outerClear,
                        nxOut, nyOut, nzOut, outerCol
                );
                pxAaOut = nxAaOut; pyAaOut = nyAaOut; pzAaOut = nzAaOut;
            } else if (innerFeather) {
                float nxAaIn = bx + tx * aaInR, nyAaIn = by + ty * aaInR, nzAaIn = bz + tz * aaInR;
                emitQuad(
                        pose, vc,
                        pxAaIn, pyAaIn, pzAaIn, innerClear,
                        pxIn, pyIn, pzIn, innerCol,
                        nxIn, nyIn, nzIn, innerCol,
                        nxAaIn, nyAaIn, nzAaIn, innerClear
                );
                pxAaIn = nxAaIn; pyAaIn = nyAaIn; pzAaIn = nzAaIn;
            }
            pxIn = nxIn; pyIn = nyIn; pzIn = nzIn;
            pxOut = nxOut; pyOut = nyOut; pzOut = nzOut;
        }
    }

    public static void emitLine(
            PoseStack.Pose pose, VertexConsumer vc,
            float x0, float y0, float z0,
            float x1, float y1, float z1,
            int c0, int c1, float lineWidth
    ) {
        if (((c0 | c1) >>> 24) == 0) {
            return;
        }
        float dx = x1 - x0;
        float dy = y1 - y0;
        float dz = z1 - z0;
        float len = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        float nx = len > 1e-5f ? dx / len : 0.0f;
        float ny = len > 1e-5f ? dy / len : 1.0f;
        float nz = len > 1e-5f ? dz / len : 0.0f;
        float lw = Math.max(0.5f, lineWidth);
        vc.addVertex(pose, x0, y0, z0).setColor(c0).setNormal(pose, nx, ny, nz).setLineWidth(lw);
        vc.addVertex(pose, x1, y1, z1).setColor(c1).setNormal(pose, nx, ny, nz).setLineWidth(lw);
    }

    /**
     * Emits a continuous, miter-joined 4-band feathered volumetric ribbon strip along a 3D polyline
     * with zero segment seams, zero overlapping bright joints, and smooth Gaussian-like edge fade.
     */
    public static void emitSmoothRibbonStrip(
            PoseStack.Pose pose, VertexConsumer vc,
            float[] xs, float[] ys, float[] zs,
            float[] halfWidths, int[] bodyCols, int[] coreCols,
            int count, boolean closed
    ) {
        if (count < 2) {
            return;
        }
        int steps = closed ? count : count - 1;
        boolean hasPrev = false;
        float psx = SQRT_05, psy = 0.0f, psz = SQRT_05;
        float fSx = 0.0f, fSy = 0.0f, fSz = 0.0f;

        float plxO = 0, plyO = 0, plzO = 0;
        float plxB = 0, plyB = 0, plzB = 0;
        float pcx = 0, pcy = 0, pcz = 0;
        float prxB = 0, pryB = 0, przB = 0;
        float prxO = 0, pryO = 0, przO = 0;
        int pClear = 0, pBody = 0, pCore = 0;

        for (int i = 0; i <= steps; i++) {
            int idx = i % count;
            int pIdx = closed ? (idx - 1 + count) % count : Math.max(0, idx - 1);
            int nIdx = closed ? (idx + 1) % count : Math.min(count - 1, idx + 1);

            float cx = xs[idx], cy = ys[idx], cz = zs[idx];
            float tx = xs[nIdx] - xs[pIdx];
            float ty = ys[nIdx] - ys[pIdx];
            float tz = zs[nIdx] - zs[pIdx];

            float sx, sy, sz;
            if (closed && i == steps) {
                sx = fSx;
                sy = fSy;
                sz = fSz;
            } else {
                sx = ty * (-cz) - tz * (-cy);
                sy = tz * (-cx) - tx * (-cz);
                sz = tx * (-cy) - ty * (-cx);
                float sLen = (float) Math.sqrt(sx * sx + sy * sy + sz * sz);
                if (sLen < 1e-5f) {
                    sx = psx;
                    sy = psy;
                    sz = psz;
                } else {
                    sx /= sLen;
                    sy /= sLen;
                    sz /= sLen;
                }
                if (hasPrev && (sx * psx + sy * psy + sz * psz) < 0.0f) {
                    sx = -sx;
                    sy = -sy;
                    sz = -sz;
                }
                if (i == 0) {
                    fSx = sx;
                    fSy = sy;
                    fSz = sz;
                }
            }
            psx = sx;
            psy = sy;
            psz = sz;

            float hw = halfWidths[idx];
            float bw = hw * 0.42f;
            float lxO = cx + sx * hw, lyO = cy + sy * hw, lzO = cz + sz * hw;
            float lxB = cx + sx * bw, lyB = cy + sy * bw, lzB = cz + sz * bw;
            float rxB = cx - sx * bw, ryB = cy - sy * bw, rzB = cz - sz * bw;
            float rxO = cx - sx * hw, ryO = cy - sy * hw, rzO = cz - sz * hw;

            int bodyCol = bodyCols[idx];
            int coreCol = coreCols[idx];
            int clearCol = ColorUtil.withAlpha(bodyCol, 0);

            if (hasPrev && (((pBody | bodyCol | pCore | coreCol) >>> 24) != 0)) {
                emitQuad(pose, vc, plxO, plyO, plzO, pClear, plxB, plyB, plzB, pBody, lxB, lyB, lzB, bodyCol, lxO, lyO, lzO, clearCol);
                emitQuad(pose, vc, plxB, plyB, plzB, pBody, pcx, pcy, pcz, pCore, cx, cy, cz, coreCol, lxB, lyB, lzB, bodyCol);
                emitQuad(pose, vc, pcx, pcy, pcz, pCore, prxB, pryB, przB, pBody, rxB, ryB, rzB, bodyCol, cx, cy, cz, coreCol);
                emitQuad(pose, vc, prxB, pryB, przB, pBody, prxO, pryO, przO, pClear, rxO, ryO, rzO, clearCol, rxB, ryB, rzB, bodyCol);
            }

            plxO = lxO; plyO = lyO; plzO = lzO;
            plxB = lxB; plyB = lyB; plzB = lzB;
            pcx = cx; pcy = cy; pcz = cz;
            prxB = rxB; pryB = ryB; przB = rzB;
            prxO = rxO; pryO = ryO; przO = rzO;
            pClear = clearCol;
            pBody = bodyCol;
            pCore = coreCol;
            hasPrev = true;
        }
    }

    /**
     * Emits a camera-facing feathered volumetric beam/ribbon segment between two camera-relative points.
     */
    public static void emitBeamRibbon(
            PoseStack.Pose pose, VertexConsumer vc,
            float x0, float y0, float z0,
            float x1, float y1, float z1,
            float halfW0, float halfW1,
            int c0, int c1
    ) {
        if (((c0 | c1) >>> 24) == 0) {
            return;
        }
        float dx = x1 - x0;
        float dy = y1 - y0;
        float dz = z1 - z0;
        float mx = (x0 + x1) * 0.5f;
        float my = (y0 + y1) * 0.5f;
        float mz = (z0 + z1) * 0.5f;
        // Side vector = normalize(segDir x toCamera), where toCamera from midpoint is (-mx, -my, -mz)
        float sx = dy * (-mz) - dz * (-my);
        float sy = dz * (-mx) - dx * (-mz);
        float sz = dx * (-my) - dy * (-mx);
        float sLen = (float) Math.sqrt(sx * sx + sy * sy + sz * sz);
        if (sLen < 1e-5f) {
            sx = SQRT_05;
            sy = 0.0f;
            sz = SQRT_05;
        } else {
            sx /= sLen;
            sy /= sLen;
            sz /= sLen;
        }
        int clear0 = ColorUtil.withAlpha(c0, 0);
        int clear1 = ColorUtil.withAlpha(c1, 0);
        emitQuad(
                pose, vc,
                x0 + sx * halfW0, y0 + sy * halfW0, z0 + sz * halfW0, clear0,
                x0, y0, z0, c0,
                x1, y1, z1, c1,
                x1 + sx * halfW1, y1 + sy * halfW1, z1 + sz * halfW1, clear1
        );
        emitQuad(
                pose, vc,
                x0, y0, z0, c0,
                x0 - sx * halfW0, y0 - sy * halfW0, z0 - sz * halfW0, clear0,
                x1 - sx * halfW1, y1 - sy * halfW1, z1 - sz * halfW1, clear1,
                x1, y1, z1, c1
        );
    }

    public static int shadeColor(int argb, float mul) {
        int a = (argb >>> 24) & 0xFF;
        int r = Mth.clamp(Math.round(((argb >>> 16) & 0xFF) * mul), 0, 255);
        int g = Mth.clamp(Math.round(((argb >>> 8) & 0xFF) * mul), 0, 255);
        int b = Mth.clamp(Math.round((argb & 0xFF) * mul), 0, 255);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }
}
