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
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Render module: depth-tested 3D luminous sword/attack slash ribbons
 * (Katana Slash, Cross Cleave, Energy Ring, Spiral Strike) rendered in world space.
 */
public final class SwingOrbitModule extends Module {
    private record SlashArc(double x, double y, double z, float yawDeg, float tiltSign, long spawnMs, String style) {
    }

    private final ModeSetting style = addSetting(new ModeSetting(
            "Style", "3D swing arc geometry",
            List.of("Katana Slash", "Cross Cleave", "Energy Ring", "Spiral Strike"), "Katana Slash"
    ));
    private final NumberSetting scale = addSetting(new NumberSetting(
            "Scale", "Slash arc radius multiplier", 0.6, 2.0, 0.1, 1.1, "x"
    ));
    private final NumberSetting duration = addSetting(new NumberSetting(
            "Duration", "Slash sweep lifetime", 0.15, 0.65, 0.03, 0.32, "s"
    ));
    private final BooleanSetting glow = addSetting(new BooleanSetting(
            "Glow", "Render luminous additive bloom around slash ribbon", true
    ));

    private final List<SlashArc> arcs = new ArrayList<>();
    private final Vector3f camRight = new Vector3f();
    private final Vector3f camUp = new Vector3f();
    private final float[] xsScratch = new float[64];
    private final float[] ysScratch = new float[64];
    private final float[] zsScratch = new float[64];
    private final float[] hwScratch = new float[64];
    private final int[] bodyColScratch = new int[64];
    private final int[] coreColScratch = new int[64];
    private boolean flipTilt;
    private boolean wasSwinging;

    public SwingOrbitModule() {
        super("swing_orbit", "SwingOrbit", "3D luminous Katana, Cross Cleave & Energy Ring slash ribbons",
                Category.RENDER, Bind.NONE, false);
    }

    @Override
    protected void onDisable() {
        arcs.clear();
        wasSwinging = false;
    }

    public void onAttack(Player attacker, Entity target) {
        if (!isEnabled()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player != attacker || target == null) {
            return;
        }
        spawnArc(target.getX(), target.getY() + target.getBbHeight() * 0.58, target.getZ(), attacker.getYRot());
    }

    @Override
    public void onTick(Minecraft mc) {
        if (mc == null || mc.player == null) {
            wasSwinging = false;
            return;
        }
        boolean swingingNow = mc.player.isSwinging();
        if (swingingNow && !wasSwinging) {
            Vec3 eye = mc.player.getEyePosition();
            Vec3 look = mc.player.getLookAngle();
            Vec3 front = eye.add(look.scale(1.65)).add(0.0, -0.25, 0.0);
            spawnArc(front.x, front.y, front.z, mc.player.getYRot());
        }
        wasSwinging = swingingNow;
    }

    private void spawnArc(double x, double y, double z, float yawDeg) {
        long now = System.currentTimeMillis();
        if (!arcs.isEmpty() && (now - arcs.getLast().spawnMs()) < 45L) {
            return;
        }
        flipTilt = !flipTilt;
        arcs.add(new SlashArc(x, y, z, yawDeg, flipTilt ? 1.0f : -1.0f, now, style.get()));
        if (arcs.size() > 12) {
            arcs.removeFirst();
        }
    }

    @Override
    public void onWorldRender(WorldRender3D.Context ctx) {
        if (arcs.isEmpty()) {
            return;
        }
        float modAlpha = Mth.clamp(getToggleAnim().getValue(), 0.0f, 1.0f);
        if (modAlpha <= 0.02f) {
            return;
        }
        M3ColorScheme scheme = M3ThemeManager.getInstance().getScheme();
        long now = ctx.nowMs();
        long lifeMs = Math.max(120L, Math.round(duration.get() * 1000.0));
        double radBase = 0.85 * scale.get();
        boolean bloom = glow.get() && HardwareProfile.getInstance().allowHeavyGlow();
        int segs = Math.min(xsScratch.length - 1, HardwareProfile.getInstance().scaleSegments(56, 32));
        double cx = ctx.camX(), cy = ctx.camY(), cz = ctx.camZ();

        Iterator<SlashArc> it = arcs.iterator();
        while (it.hasNext()) {
            if ((now - it.next().spawnMs()) >= lifeMs) {
                it.remove();
            }
        }
        if (arcs.isEmpty()) {
            return;
        }

        ctx.collector().submitCustomGeometry(ctx.poseStack(), Draw3D.worldAdditive(), (pose, vc) -> {
            for (SlashArc arc : arcs) {
                float p = (now - arc.spawnMs()) / (float) lifeMs;
                float fade = (1.0f - p * p) * modAlpha;
                if ("Cross Cleave".equals(arc.style())) {
                    emitSlashPass3D(pose, vc, scheme, cx, cy, cz, arc, p, fade, radBase, 1.0f, bloom, segs);
                    emitSlashPass3D(pose, vc, scheme, cx, cy, cz, arc, p, fade, radBase, -1.0f, bloom, segs);
                } else {
                    emitSlashPass3D(pose, vc, scheme, cx, cy, cz, arc, p, fade, radBase, arc.tiltSign(), bloom, segs);
                }
            }
        });

        if (bloom) {
            ctx.fillCameraBasis(camRight, camUp);
            ctx.collector().submitCustomGeometry(ctx.poseStack(), Draw3D.worldBillboard(Draw3D.STAR_TEX), (pose, vc) -> {
                for (SlashArc arc : arcs) {
                    float p = (now - arc.spawnMs()) / (float) lifeMs;
                    float fade = (1.0f - p) * modAlpha;
                    if (fade <= 0.04f) continue;
                    float easeP = 1.0f - (float) Math.pow(1.0f - p, 2.2);
                    double yawRad = Math.toRadians(arc.yawDeg());
                    double rightX = -Math.cos(yawRad), rightZ = -Math.sin(yawRad);
                    double fwdX = -Math.sin(yawRad), fwdZ = Math.cos(yawRad);
                    boolean fullRing = "Energy Ring".equals(arc.style());
                    double spanDeg = fullRing ? 360.0 : 145.0;
                    double startDeg = -spanDeg * 0.5 + easeP * 40.0;
                    double aTip = Math.toRadians(startDeg + spanDeg * Math.min(1.0f, easeP * 1.35f));
                    double curR = radBase * (fullRing ? (0.45 + 0.90 * easeP) : (0.85 + 0.35 * easeP));
                    double lx = Math.sin(aTip) * curR;
                    double lz = Math.cos(aTip) * curR * 0.65;
                    double ly = fullRing ? 0.0 : Math.sin(aTip) * curR * 0.42 * arc.tiltSign();

                    float tx = (float) (arc.x() + rightX * lx + fwdX * lz - cx);
                    float ty = (float) (arc.y() + ly - cy);
                    float tz = (float) (arc.z() + rightZ * lx + fwdZ * lz - cz);
                    Draw3D.emitBillboard(pose, vc, tx, ty, tz,
                            camRight.x, camRight.y, camRight.z, camUp.x, camUp.y, camUp.z,
                            0.26f, ColorUtil.scaleAlpha(ColorUtil.lerp(scheme.tertiary(), 0xFFFFFFFF, 0.38f), 0.90f * fade), p * 3.0f);
                }
            });
        }
    }

    private void emitSlashPass3D(
            com.mojang.blaze3d.vertex.PoseStack.Pose pose,
            com.mojang.blaze3d.vertex.VertexConsumer vc,
            M3ColorScheme scheme,
            double cx, double cy, double cz,
            SlashArc arc, float prog, float fade, double rad, float tilt, boolean bloom, int segs
    ) {
        double yawRad = Math.toRadians(arc.yawDeg());
        double rightX = -Math.cos(yawRad);
        double rightZ = -Math.sin(yawRad);
        double fwdX = -Math.sin(yawRad);
        double fwdZ = Math.cos(yawRad);

        float easeP = 1.0f - (float) Math.pow(1.0f - prog, 2.2);
        boolean fullRing = "Energy Ring".equals(arc.style());
        boolean spiral = "Spiral Strike".equals(arc.style());
        double spanDeg = fullRing ? 360.0 : (spiral ? 260.0 : 145.0);
        double startDeg = -spanDeg * 0.5 + easeP * (fullRing ? 90.0 : 40.0);
        double curRadius = rad * (fullRing ? (0.45 + 0.90 * easeP) : (0.85 + 0.35 * easeP));

        for (int i = 0; i <= segs; i++) {
            float u = i / (float) segs;
            double a = Math.toRadians(startDeg + spanDeg * u);
            double localR = spiral ? curRadius * (0.45 + 0.75 * u) : curRadius;
            double lx = Math.sin(a) * localR;
            double lz = Math.cos(a) * localR * 0.65;
            double ly = fullRing ? 0.0 : (Math.sin(a) * localR * 0.42 * tilt + (spiral ? (u - 0.5) * 0.45 : 0.0));

            xsScratch[i] = (float) (arc.x() + rightX * lx + fwdX * lz - cx);
            ysScratch[i] = (float) (arc.y() + ly - cy);
            zsScratch[i] = (float) (arc.z() + rightZ * lx + fwdZ * lz - cz);

            float taper = (float) Math.pow(Math.sin(u * Math.PI), 1.35);
            hwScratch[i] = (0.018f + 0.092f * taper) * (bloom ? 1.35f : 0.88f);
            int c = ColorUtil.lerp(scheme.primary(), scheme.tertiary(), u);
            bodyColScratch[i] = ColorUtil.scaleAlpha(c, 0.78f * fade * (0.25f + 0.75f * taper));
            coreColScratch[i] = ColorUtil.scaleAlpha(ColorUtil.lerp(c, 0xFFFFFFFF, 0.55f), 0.92f * fade * taper);
        }
        Draw3D.emitSmoothRibbonStrip(pose, vc, xsScratch, ysScratch, zsScratch, hwScratch,
                bodyColScratch, coreColScratch, segs + 1, fullRing);
    }
}
