package dev.workutadlc.module.impl;

import dev.workutadlc.bind.Bind;
import dev.workutadlc.friend.FriendManager;
import dev.workutadlc.module.Category;
import dev.workutadlc.module.Module;
import dev.workutadlc.module.setting.BooleanSetting;
import dev.workutadlc.module.setting.ModeSetting;
import dev.workutadlc.module.setting.NumberSetting;
import dev.workutadlc.render.ColorUtil;
import dev.workutadlc.render.Draw3D;
import dev.workutadlc.render.EntityCache;
import dev.workutadlc.render.HardwareProfile;
import dev.workutadlc.render.WorldRender3D;
import dev.workutadlc.theme.M3ColorScheme;
import dev.workutadlc.theme.M3ThemeManager;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;

import java.util.List;

/**
 * Render module: true depth-tested 3D articulated Angel, Demon, Butterfly & Cyber wings
 * with translucent gradient feathers and glowing additive leading-edge rails.
 */
public final class WingsModule extends Module {
    private final ModeSetting style = addSetting(new ModeSetting(
            "Style", "Wing silhouette style",
            List.of("Angel", "Demon", "Butterfly", "Cyber", "Frost", "Sakura"), "Angel"
    ));
    private final NumberSetting scale = addSetting(new NumberSetting(
            "Scale", "Overall wing span multiplier", 0.6, 1.8, 0.05, 1.15, "x"
    ));
    private final NumberSetting flapSpeed = addSetting(new NumberSetting(
            "Flap Speed", "Wing flap animation speed", 0.3, 2.5, 0.1, 1.0, "x"
    ));
    private final BooleanSetting glow = addSetting(new BooleanSetting(
            "Glow", "Render luminous wing edge glow", true
    ));
    private final BooleanSetting otherPlayers = addSetting(new BooleanSetting(
            "Other Players", "Also show wings on other players", false
    ));

    private double phase;

    public WingsModule() {
        super("wings", "Wings",
                "True 3D depth-tested Angel, Demon, Butterfly & Cyber wings",
                Category.RENDER, Bind.NONE, false);
    }

    @Override
    public void onWorldRender(WorldRender3D.Context ctx) {
        float alpha = Mth.clamp(getToggleAnim().getValue(), 0.0f, 1.0f);
        if (alpha <= 0.02f || (!isEnabled() && alpha <= 0.03f)) {
            return;
        }
        Minecraft mc = ctx.mc();
        Camera camera = mc.gameRenderer != null ? mc.gameRenderer.mainCamera() : null;
        float partial = ctx.partialTicks();
        M3ColorScheme scheme = M3ThemeManager.getInstance().getScheme();
        phase = (phase + Math.clamp(ctx.dt(), 0f, .1f) * 2.6 * flapSpeed.get()) % (2 * Math.PI);
        String curStyle = style.get();
        double sc = scale.get();
        boolean bloom = glow.get() && HardwareProfile.getInstance().allowHeavyGlow();
        double cx = ctx.camX(), cy = ctx.camY(), cz = ctx.camZ();

        EntityCache cache = EntityCache.getInstance();
        List<? extends Player> players = cache.isValidFor(ctx.level()) ? cache.getPlayers() : ctx.level().players();
        for (int i = 0, n = players.size(); i < n; i++) {
            Player p = players.get(i);
            if (!p.isAlive() || p.isSpectator()) continue;
            if (p == mc.player && (camera == null || !camera.isDetached())) continue;
            if (p != mc.player && !otherPlayers.get() && !FriendManager.getInstance().isFriend(p)) continue;
            if (p != mc.player && mc.player.distanceTo(p) > 42.0f) continue;

            double px = Mth.lerp(partial, p.xo, p.getX()) - cx;
            double py = Mth.lerp(partial, p.yo, p.getY()) - cy;
            double pz = Mth.lerp(partial, p.zo, p.getZ()) - cz;
            float bodyYaw = Mth.rotLerp(partial, p.yBodyRotO, p.yBodyRot);
            double horizVel = Math.hypot(p.getX() - p.xo, p.getZ() - p.zo);
            double flap = Math.sin(phase) * (.72 + Math.min(.28, horizVel));

            renderPlayerWings3D(ctx, scheme, px, py, pz, bodyYaw, p.isCrouching(), sc, flap, curStyle, bloom, alpha);
        }
    }

    private static void renderPlayerWings3D(
            WorldRender3D.Context ctx, M3ColorScheme scheme,
            double px, double py, double pz, float bodyYawDeg, boolean crouching,
            double scale, double flap, String style, boolean bloom, float alpha
    ) {
        double rad = Math.toRadians(bodyYawDeg);
        double fwdX = -Math.sin(rad);
        double fwdZ = Math.cos(rad);
        double rightX = -Math.cos(rad);
        double rightZ = -Math.sin(rad);

        double shoulderY = py + (crouching ? 1.12 : 1.32);
        double backOff = crouching ? -0.21 : -0.145;
        double rootX = px + fwdX * backOff;
        double rootZ = pz + fwdZ * backOff;

        int segs = Math.min(30, HardwareProfile.getInstance().scaleSegments(24, 14));
        int colRoot, colMid, colTip;
        switch (style) {
            case "Demon" -> {
                colRoot = ColorUtil.lerp(scheme.error(), 0xFF7F1D1D, 0.35f);
                colMid = scheme.error();
                colTip = ColorUtil.lerp(scheme.tertiary(), 0xFFFF6D00, 0.50f);
            }
            case "Butterfly" -> {
                colRoot = scheme.secondary();
                colMid = scheme.primary();
                colTip = scheme.tertiary();
            }
            case "Cyber" -> {
                colRoot = scheme.primaryContainer();
                colMid = scheme.primary();
                colTip = ColorUtil.lerp(scheme.tertiary(), 0xFFFFFFFF, 0.30f);
            }
            case "Frost" -> {
                colRoot=0xff4b6bd3; colMid=0xff82ddff; colTip=0xfff6ffff;
            }
            case "Sakura" -> {
                colRoot=0xff7c4184; colMid=0xffff9ac2; colTip=0xffffeedc;
            }
            default -> {
                colRoot = ColorUtil.lerp(0xFFF8FAFC, scheme.primary(), 0.20f);
                colMid = ColorUtil.lerp(scheme.primary(), 0xFFFFFFFF, 0.25f);
                colTip = ColorUtil.lerp(scheme.tertiary(), 0xFFFFFFFF, 0.15f);
            }
        }

        double[] spanArr = new double[segs + 1];
        double[] sweepArr = new double[segs + 1];
        double[] upArr = new double[segs + 1];
        double[] downArr = new double[segs + 1];

        for (int i = 0; i <= segs; i++) {
            double u = (double) i / segs;
            // The hinge stays on the back at every scale and flap angle.
            double fold = flap * u;
            double span = .095 + u * 1.16 * scale;
            double sweepBack = -scale * u * (.26 + .18 * flap + .11 * Math.sin(Math.PI * u));

            double topH, botH;
            switch (style) {
                case "Demon" -> {
                    double horn = Math.sin(u * Math.PI) * 0.38 - u * 0.12;
                    double scallop = Math.abs(Math.sin(u * Math.PI * 3.0)) * 0.18;
                    topH = (0.12 + horn * 0.65 + fold * 0.18) * scale;
                    botH = (-0.36 - (1.0 - u) * 0.24 + scallop) * scale;
                }
                case "Butterfly" -> {
                    double upperLobe = Math.sin(u * Math.PI) * 0.68;
                    double lowerLobe = Math.sin(Math.pow(u, 0.75) * Math.PI) * 0.56;
                    topH = (0.04 + upperLobe + fold * 0.22) * scale;
                    botH = (-0.06 - lowerLobe + fold * 0.12) * scale;
                }
                case "Cyber" -> {
                    double blade = u < 0.75 ? u * 0.52 : (1.0 - u) * 0.75 + 0.20;
                    topH = (0.08 + blade + fold * 0.15) * scale;
                    botH = (-0.18 - u * 0.14 + (i % 2 == 0 ? 0.05 : -0.05)) * scale;
                }
                case "Frost" -> {
                    span+=u*u*.18*scale;
                    topH=(.09+.78*u+.21*fold)*scale;
                    botH=topH-(.17+.54*Math.sin(u*Math.PI)+.32*(i%3==0?1:0))*scale;
                }
                case "Sakura" -> {
                    double petal=Math.pow(Math.abs(Math.sin(u*Math.PI*3)),.46);
                    topH=(.08+.25*u+.36*petal+.19*fold)*scale;
                    botH=(-.06-.24*petal-.22*Math.sin(Math.PI*u)+.1*fold)*scale;
                }
                default -> { // Angel
                    double arch = Math.sin(u * Math.PI * 0.86) * 0.52 - u * u * 0.18;
                    topH = (0.10 + arch + fold * 0.18) * scale;
                    double feathers = (i % 2 == 0 ? .0 : .10) * Math.sin(Math.PI*u);
                    botH = topH - (.10 + .54 * Math.sin(Math.PI * Math.pow(u,.82)) + feathers) * scale;
                }
            }
            spanArr[i] = span;
            sweepArr[i] = sweepBack;
            double open = Math.min(1, u * 5);
            upArr[i] = .06 + (topH - .06) * open;
            downArr[i] = -.12 + (botH + .12) * open;
        }

        ctx.collector().submitCustomGeometry(ctx.poseStack(), RenderTypes.debugQuads(), (pose, vc) -> {
            for (int side = -1; side <= 1; side += 2) {
                for (int i = 0; i < segs; i++) {
                    float u0 = (float) i / segs;
                    float u1 = (float) (i + 1) / segs;
                    int cTop0 = ColorUtil.scaleAlpha(ColorUtil.lerp(colRoot, colMid, u0), 0.78f * alpha);
                    int cTop1 = ColorUtil.scaleAlpha(ColorUtil.lerp(colRoot, colMid, u1), 0.78f * alpha);
                    int cBot0 = ColorUtil.scaleAlpha(ColorUtil.lerp(colMid, colTip, u0), (0.38f + 0.18f * (1.0f - u0)) * alpha);
                    int cBot1 = ColorUtil.scaleAlpha(ColorUtil.lerp(colMid, colTip, u1), (0.38f + 0.18f * (1.0f - u1)) * alpha);

                    float tx0 = (float) (rootX + rightX * (side * spanArr[i]) + fwdX * sweepArr[i]);
                    float ty0 = (float) (shoulderY + upArr[i]);
                    float tz0 = (float) (rootZ + rightZ * (side * spanArr[i]) + fwdZ * sweepArr[i]);

                    float bx0 = (float) (rootX + rightX * (side * spanArr[i]) + fwdX * (sweepArr[i] * 0.92));
                    float by0 = (float) (shoulderY + downArr[i]);
                    float bz0 = (float) (rootZ + rightZ * (side * spanArr[i]) + fwdZ * (sweepArr[i] * 0.92));

                    float tx1 = (float) (rootX + rightX * (side * spanArr[i + 1]) + fwdX * sweepArr[i + 1]);
                    float ty1 = (float) (shoulderY + upArr[i + 1]);
                    float tz1 = (float) (rootZ + rightZ * (side * spanArr[i + 1]) + fwdZ * sweepArr[i + 1]);

                    float bx1 = (float) (rootX + rightX * (side * spanArr[i + 1]) + fwdX * (sweepArr[i + 1] * 0.92));
                    float by1 = (float) (shoulderY + downArr[i + 1]);
                    float bz1 = (float) (rootZ + rightZ * (side * spanArr[i + 1]) + fwdZ * (sweepArr[i + 1] * 0.92));

                    Draw3D.emitDoubleSidedQuad(pose, vc,
                            tx0, ty0, tz0, cTop0,
                            bx0, by0, bz0, cBot0,
                            bx1, by1, bz1, cBot1,
                            tx1, ty1, tz1, cTop1);
                }
            }
        });

        ctx.collector().submitCustomGeometry(ctx.poseStack(), Draw3D.worldAdditive(), (pose, vc) -> {
            float rimThick = bloom ? 0.034f : 0.020f;
            int n = segs + 1;
            float[] xs = new float[n];
            float[] ys = new float[n];
            float[] zs = new float[n];
            float[] hws = new float[n];
            int[] bodyCols = new int[n];
            int[] coreCols = new int[n];
            for (int side = -1; side <= 1; side += 2) {
                for (int i = 0; i <= segs; i++) {
                    float u = (float) i / segs;
                    int rCol = ColorUtil.lerp(colMid, colTip, u);
                    xs[i] = (float) (rootX + rightX * (side * spanArr[i]) + fwdX * sweepArr[i]);
                    ys[i] = (float) (shoulderY + upArr[i]);
                    zs[i] = (float) (rootZ + rightZ * (side * spanArr[i]) + fwdZ * sweepArr[i]);
                    hws[i] = rimThick * (0.55f + 0.45f * (float) Math.sin(u * Math.PI));
                    bodyCols[i] = ColorUtil.scaleAlpha(rCol, 0.86f * alpha);
                    coreCols[i] = ColorUtil.scaleAlpha(ColorUtil.lerp(rCol, 0xFFFFFFFF, 0.42f), 0.94f * alpha);
                }
                Draw3D.emitSmoothRibbonStrip(pose, vc, xs, ys, zs, hws, bodyCols, coreCols, n, false);
            }
        });
    }
}
