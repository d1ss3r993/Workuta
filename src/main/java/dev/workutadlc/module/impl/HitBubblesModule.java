package dev.workutadlc.module.impl;

import dev.workutadlc.bind.Bind;
import dev.workutadlc.module.Category;
import dev.workutadlc.module.Module;
import dev.workutadlc.module.setting.BooleanSetting;
import dev.workutadlc.module.setting.NumberSetting;
import dev.workutadlc.render.ColorUtil;
import dev.workutadlc.render.Draw3D;
import dev.workutadlc.render.HardwareProfile;
import dev.workutadlc.render.WorldRender3D;
import dev.workutadlc.theme.M3ColorScheme;
import dev.workutadlc.theme.M3ThemeManager;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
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
    private record Bubble(double x, double y, double z, double nx, double ny, double nz, long createdAtMs, boolean crit) {
    }

    private final NumberSetting duration = addSetting(new NumberSetting(
            "Duration", "Ring expansion lifetime", 0.4, 1.8, 0.05, 0.85, "s"
    ));
    private final NumberSetting maxSize = addSetting(new NumberSetting(
            "Max Size", "Maximum ring radius in world blocks", 0.5, 1.8, 0.1, 1.0, "m"
    ));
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
        synchronized (bubbles) {
            bubbles.add(new Bubble(hitPos.x, hitPos.y, hitPos.z, n.x, n.y, n.z, System.currentTimeMillis(), crit));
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

        ctx.collector().submitCustomGeometry(ctx.poseStack(), Draw3D.worldAdditive(), (pose, vc) -> {
            for (int i = 0, n = snapshot.size(); i < n; i++) {
                Bubble b = snapshot.get(i);
                float t = (now - b.createdAtMs()) / (float) lifeMs;
                float invT = 1.0f - t;
                float ease = 1.0f - invT * invT * invT;
                float alpha = invT * invT * modAlpha;
                if (alpha <= 0.02f) continue;

                int cPrimary = b.crit() ? scheme.tertiary() : scheme.primary();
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
}
