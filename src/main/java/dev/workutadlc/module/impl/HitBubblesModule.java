package dev.workutadlc.module.impl;

import dev.workutadlc.bind.Bind;
import dev.workutadlc.module.Category;
import dev.workutadlc.module.Module;
import dev.workutadlc.module.setting.BooleanSetting;
import dev.workutadlc.module.setting.ModeSetting;
import dev.workutadlc.module.setting.NumberSetting;
import dev.workutadlc.render.ColorUtil;
import dev.workutadlc.render.Draw3D;
import dev.workutadlc.render.HardwareProfile;
import dev.workutadlc.render.WorldRender3D;
import dev.workutadlc.theme.M3ColorScheme;
import dev.workutadlc.theme.M3ThemeManager;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedList;
import java.util.List;

/**
 * Render module: true depth-tested 3D expanding additive impact rings & bloom flash when hitting entities.
 */
public final class HitBubblesModule extends Module {
    private record Bubble(
            double x, double y, double z,
            double baseX, double baseY, double baseZ,
            float yawRad, float height, float width,
            double nx, double ny, double nz,
            long createdAtMs, boolean crit
    ) {
    }

    private final ModeSetting mode = addSetting(new ModeSetting(
            "Mode", "Hit effect visual mode",
            List.of("Bubbles", "Sonar"), "Bubbles"
    ));
    private final NumberSetting duration = addSetting(new NumberSetting(
            "Duration", "Ring expansion lifetime", 0.4, 2.5, 0.05, 0.85, "s"
    ));
    private final NumberSetting maxSize = addSetting(new NumberSetting(
            "Max Size", "Maximum ring radius in world blocks", 0.5, 1.8, 0.1, 1.0, "m"
    ), () -> mode.is("Bubbles"));
    private final NumberSetting sonarRadius = addSetting(new NumberSetting(
            "Sonar Radius", "World sonar wave expansion radius", 2.0, 24.0, 0.5, 10.0, "m"
    ), () -> mode.is("Sonar"));
    private final BooleanSetting doubleRing = addSetting(new BooleanSetting(
            "Double Ring", "Draw inner echoing impact ring", true
    ));

    private final List<Bubble> bubbles = new LinkedList<>();
    private final List<Bubble> snapshotBuf = new ArrayList<>(16);
    private final Vector3f camRight = new Vector3f();
    private final Vector3f camUp = new Vector3f();

    public HitBubblesModule() {
        super("hit_bubbles", "HitBubbles", "Expanding 3D depth-tested Material You ripple bubbles on hits",
                Category.RENDER, Bind.NONE, false);
    }

    @Override
    protected void onDisable() {
        synchronized (bubbles) {
            bubbles.clear();
        }
    }

    public void onAttack(Player attacker, Entity target) {
        if (!isEnabled() || target == null) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player != attacker || mc.gameRenderer == null) {
            return;
        }
        Vec3 hitPos = new Vec3(target.getX(), target.getY() + target.getBbHeight() * 0.55, target.getZ());
        Vec3 camPos = mc.gameRenderer.mainCamera().position();
        Vec3 n = camPos.subtract(hitPos);
        if (n.lengthSqr() < 1e-4) {
            n = new Vec3(0, 0, 1);
        } else {
            n = n.normalize();
        }
        boolean crit = !attacker.onGround() && attacker.fallDistance > 0.05;
        float yawDeg = target instanceof LivingEntity living ? living.yBodyRot : target.getYRot();
        float yawRad = (float) Math.toRadians(-yawDeg);
        float entH = Math.max(0.6f, target.getBbHeight());
        float entW = Math.max(0.4f, target.getBbWidth());
        synchronized (bubbles) {
            bubbles.add(new Bubble(
                    hitPos.x, hitPos.y, hitPos.z,
                    target.getX(), target.getY(), target.getZ(),
                    yawRad, entH, entW,
                    n.x, n.y, n.z,
                    System.currentTimeMillis(), crit
            ));
            if (bubbles.size() > 16) {
                bubbles.removeFirst();
            }
        }
    }

    @Override
    public void onWorldRender(WorldRender3D.Context ctx) {
        float modAlpha = Mth.clamp(getToggleAnim().getValue(), 0.0f, 1.0f);
        if (modAlpha <= 0.02f) {
            return;
        }

        M3ColorScheme scheme = M3ThemeManager.getInstance().getScheme();
        long now = ctx.nowMs();
        long lifeMs = Math.max(250L, Math.round(duration.get() * 1000.0));
        float maxR = maxSize.getFloat();
        boolean twoRings = doubleRing.get();
        int segs = HardwareProfile.getInstance().scaleSegments(48, 28);
        double cx = ctx.camX(), cy = ctx.camY(), cz = ctx.camZ();

        snapshotBuf.clear();
        synchronized (bubbles) {
            if (bubbles.isEmpty()) {
                return;
            }
            Iterator<Bubble> it = bubbles.iterator();
            while (it.hasNext()) {
                Bubble b = it.next();
                if (now - b.createdAtMs() >= lifeMs) {
                    it.remove();
                } else {
                    snapshotBuf.add(b);
                }
            }
        }
        if (snapshotBuf.isEmpty()) {
            return;
        }
        List<Bubble> snapshot = snapshotBuf;

        boolean isSonar = mode.is("Sonar");
        float maxSonarR = sonarRadius.getFloat();

        ctx.collector().submitCustomGeometry(ctx.poseStack(), Draw3D.worldAdditive(), (pose, vc) -> {
            for (int i = 0, n = snapshot.size(); i < n; i++) {
                Bubble b = snapshot.get(i);
                float t = (now - b.createdAtMs()) / (float) lifeMs;
                float invT = 1.0f - t;
                float ease = 1.0f - invT * invT * invT;
                float alpha = invT * invT * modAlpha;
                if (alpha <= 0.02f) continue;

                int cPrimary = b.crit() ? scheme.tertiary() : scheme.primary();
                if (isSonar) {
                    float gx = (float) (b.baseX() - cx);
                    float gy = (float) (b.baseY() - cy);
                    float gz = (float) (b.baseZ() - cz);
                    float ghostAlpha = Math.min(1.0f, invT * 1.15f) * modAlpha;
                    emitSonarGhost(pose, vc, gx, gy, gz, b.yawRad(), b.height(), b.width(),
                            cPrimary, scheme.secondary(), ghostAlpha);

                    float waveR = Math.max(0.25f, maxSonarR * ease);
                    float waveBand = Math.min(1.1f, 0.45f + waveR * 0.08f);
                    emitSonarWave(pose, vc, gx, gy + 0.08f, gz, waveR, waveBand, 0.55f * invT + 0.12f,
                            cPrimary, scheme.secondary(), alpha, segs);

                    if (twoRings && t > 0.14f) {
                        float t2 = Mth.clamp((t - 0.14f) / 0.86f, 0.0f, 1.0f);
                        float inv2 = 1.0f - t2;
                        float ease2 = 1.0f - inv2 * inv2 * inv2;
                        float echoR = Math.max(0.2f, maxSonarR * 0.78f * ease2);
                        emitSonarWave(pose, vc, gx, gy + 0.08f, gz, echoR, waveBand * 0.75f, 0.35f * inv2 + 0.08f,
                                scheme.secondary(), cPrimary, inv2 * inv2 * modAlpha * 0.75f, segs);
                    }
                    continue;
                }

                float outerR = Math.max(0.08f, maxR * (0.14f + 0.86f * ease));
                float bx = (float) (b.x() - cx);
                float by = (float) (b.y() - cy);
                float bz = (float) (b.z() - cz);

                Draw3D.emitNormalAlignedRing(pose, vc, bx, by, bz,
                        (float) b.nx(), (float) b.ny(), (float) b.nz(),
                        Math.max(0.02f, outerR - 0.14f), outerR,
                        ColorUtil.withAlpha(cPrimary, 0),
                        ColorUtil.scaleAlpha(cPrimary, 0.92f * alpha),
                        segs);

                if (twoRings && t < 0.82f) {
                    float invInner = 1.0f - t / 0.82f;
                    float innerEase = 1.0f - invInner * invInner;
                    float innerR = Math.max(0.06f, maxR * 0.64f * innerEase);
                    Draw3D.emitNormalAlignedRing(pose, vc, bx, by, bz,
                            (float) b.nx(), (float) b.ny(), (float) b.nz(),
                            Math.max(0.01f, innerR - 0.09f), innerR,
                            ColorUtil.withAlpha(scheme.secondary(), 0),
                            ColorUtil.scaleAlpha(scheme.secondary(), 0.78f * alpha),
                            segs);
                }
            }
        });

        ctx.fillCameraBasis(camRight, camUp);
        ctx.collector().submitCustomGeometry(ctx.poseStack(), Draw3D.worldBillboard(Draw3D.BLOOM_TEX), (pose, vc) -> {
            for (int i = 0, n = snapshot.size(); i < n; i++) {
                Bubble b = snapshot.get(i);
                float t = (now - b.createdAtMs()) / (float) lifeMs;
                if (t > 0.35f) continue;
                float flash = (1.0f - t / 0.35f) * modAlpha;
                int cPrimary = b.crit() ? scheme.tertiary() : scheme.primary();
                Draw3D.emitBillboard(pose, vc,
                        (float) (b.x() - cx), (float) (b.y() - cy), (float) (b.z() - cz),
                        camRight.x, camRight.y, camRight.z, camUp.x, camUp.y, camUp.z,
                        maxR * (0.28f + 0.45f * t),
                        ColorUtil.scaleAlpha(ColorUtil.lerp(cPrimary, 0xFFFFFFFF, 0.45f), 0.75f * flash),
                        0.0f);
            }
        });
    }

    /**
     * Emits a translucent additive glow-chams silhouette imprint of the hit player (head, torso, arms, legs).
     */
    private static void emitSonarGhost(
            PoseStack.Pose pose, VertexConsumer vc,
            float ox, float oy, float oz, float yawRad,
            float height, float width,
            int primary, int secondary, float alpha
    ) {
        if (alpha <= 0.02f) {
            return;
        }
        float hScale = height / 1.8f;
        float wScale = Math.max(0.65f, width / 0.6f);
        float cosY = (float) Math.cos(yawRad);
        float sinY = (float) Math.sin(yawRad);

        int coreCol = ColorUtil.scaleAlpha(primary, 0.24f * alpha);
        int topCol = ColorUtil.scaleAlpha(ColorUtil.lerp(primary, 0xFFFFFFFF, 0.35f), 0.38f * alpha);
        int shellCol = ColorUtil.scaleAlpha(secondary, 0.14f * alpha);

        // Head
        emitRotatedBox(pose, vc, ox, oy, oz, cosY, sinY,
                0.0f, 1.35f * hScale, 0.0f,
                0.24f * wScale, 0.24f * hScale, 0.24f * wScale, topCol, coreCol);
        // Torso
        emitRotatedBox(pose, vc, ox, oy, oz, cosY, sinY,
                0.0f, 0.72f * hScale, 0.0f,
                0.24f * wScale, 0.36f * hScale, 0.12f * wScale, topCol, coreCol);
        // Left & Right Arms
        emitRotatedBox(pose, vc, ox, oy, oz, cosY, sinY,
                -0.36f * wScale, 0.72f * hScale, 0.0f,
                0.11f * wScale, 0.35f * hScale, 0.11f * wScale, coreCol, shellCol);
        emitRotatedBox(pose, vc, ox, oy, oz, cosY, sinY,
                0.36f * wScale, 0.72f * hScale, 0.0f,
                0.11f * wScale, 0.35f * hScale, 0.11f * wScale, coreCol, shellCol);
        // Left & Right Legs
        emitRotatedBox(pose, vc, ox, oy, oz, cosY, sinY,
                -0.12f * wScale, 0.0f, 0.0f,
                0.11f * wScale, 0.36f * hScale, 0.11f * wScale, coreCol, shellCol);
        emitRotatedBox(pose, vc, ox, oy, oz, cosY, sinY,
                0.12f * wScale, 0.0f, 0.0f,
                0.11f * wScale, 0.36f * hScale, 0.11f * wScale, coreCol, shellCol);

        // Outer soft glow shell around full silhouette
        emitRotatedBox(pose, vc, ox, oy, oz, cosY, sinY,
                0.0f, 0.0f, 0.0f,
                0.32f * wScale, 0.92f * hScale, 0.24f * wScale,
                ColorUtil.scaleAlpha(secondary, 0.10f * alpha),
                ColorUtil.scaleAlpha(primary, 0.04f * alpha));
    }

    private static void emitRotatedBox(
            PoseStack.Pose pose, VertexConsumer vc,
            float ox, float oy, float oz, float cosY, float sinY,
            float lx, float lyBottom, float lz,
            float hx, float hyHalf, float hz,
            int topColor, int botColor
    ) {
        float y0 = oy + lyBottom;
        float y1 = oy + lyBottom + hyHalf * 2.0f;

        float x00 = ox + (lx - hx) * cosY - (lz - hz) * sinY;
        float z00 = oz + (lx - hx) * sinY + (lz - hz) * cosY;
        float x10 = ox + (lx + hx) * cosY - (lz - hz) * sinY;
        float z10 = oz + (lx + hx) * sinY + (lz - hz) * cosY;
        float x11 = ox + (lx + hx) * cosY - (lz + hz) * sinY;
        float z11 = oz + (lx + hx) * sinY + (lz + hz) * cosY;
        float x01 = ox + (lx - hx) * cosY - (lz + hz) * sinY;
        float z01 = oz + (lx - hx) * sinY + (lz + hz) * cosY;

        // 4 vertical sides
        Draw3D.emitDoubleSidedQuad(pose, vc, x00, y0, z00, botColor, x10, y0, z10, botColor, x10, y1, z10, topColor, x00, y1, z00, topColor);
        Draw3D.emitDoubleSidedQuad(pose, vc, x10, y0, z10, botColor, x11, y0, z11, botColor, x11, y1, z11, topColor, x10, y1, z10, topColor);
        Draw3D.emitDoubleSidedQuad(pose, vc, x11, y0, z11, botColor, x01, y0, z01, botColor, x01, y1, z01, topColor, x11, y1, z11, topColor);
        Draw3D.emitDoubleSidedQuad(pose, vc, x01, y0, z01, botColor, x00, y0, z00, botColor, x00, y1, z00, topColor, x01, y1, z01, topColor);
        // Top & bottom caps
        Draw3D.emitDoubleSidedQuad(pose, vc, x00, y1, z00, topColor, x10, y1, z10, topColor, x11, y1, z11, topColor, x01, y1, z01, topColor);
        Draw3D.emitDoubleSidedQuad(pose, vc, x00, y0, z00, botColor, x01, y0, z01, botColor, x11, y0, z11, botColor, x10, y0, z10, botColor);
    }

    /**
     * Emits an expanding horizontal world sonar ring with a soft vertical additive glow skirt.
     */
    private static void emitSonarWave(
            PoseStack.Pose pose, VertexConsumer vc,
            float cx, float cy, float cz,
            float outerR, float bandW, float skirtH,
            int primary, int secondary, float alpha, int segs
    ) {
        if (alpha <= 0.02f || outerR <= 0.05f) {
            return;
        }
        float innerR = Math.max(0.02f, outerR - bandW);
        int cClear = ColorUtil.withAlpha(secondary, 0);
        int cEdge = ColorUtil.scaleAlpha(primary, 0.92f * alpha);
        int cTopClear = ColorUtil.withAlpha(primary, 0);
        int cBaseGlow = ColorUtil.scaleAlpha(ColorUtil.lerp(primary, 0xFFFFFFFF, 0.35f), 0.52f * alpha);

        float prevCos = 1.0f;
        float prevSin = 0.0f;
        for (int i = 1; i <= segs; i++) {
            double a = (Math.PI * 2.0 * i) / segs;
            float cos = (float) Math.cos(a);
            float sin = (float) Math.sin(a);

            float ix0 = cx + prevCos * innerR;
            float iz0 = cz + prevSin * innerR;
            float ox0 = cx + prevCos * outerR;
            float oz0 = cz + prevSin * outerR;
            float ix1 = cx + cos * innerR;
            float iz1 = cz + sin * innerR;
            float ox1 = cx + cos * outerR;
            float oz1 = cz + sin * outerR;

            // Ground-hugging glowing band
            Draw3D.emitDoubleSidedQuad(pose, vc,
                    ix0, cy, iz0, cClear,
                    ox0, cy, oz0, cEdge,
                    ox1, cy, oz1, cEdge,
                    ix1, cy, iz1, cClear);
            // Vertical sonar rim skirt rising smoothly off the ground
            Draw3D.emitDoubleSidedQuad(pose, vc,
                    ox0, cy, oz0, cBaseGlow,
                    ox1, cy, oz1, cBaseGlow,
                    ox1, cy + skirtH, oz1, cTopClear,
                    ox0, cy + skirtH, oz0, cTopClear);

            prevCos = cos;
            prevSin = sin;
        }
    }
}
