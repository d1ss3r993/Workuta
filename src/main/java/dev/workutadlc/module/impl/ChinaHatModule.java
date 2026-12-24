package dev.workutadlc.module.impl;

import dev.workutadlc.bind.Bind;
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
 * Render module: true depth-tested 3D gradient cone / neon glass / golden crown hat above head.
 */
public final class ChinaHatModule extends Module {
    private final ModeSetting style = addSetting(new ModeSetting(
            "Style", "Hat silhouette & finish", List.of("Classic", "Neon Glass", "Crown"), "Classic"
    ));
    private final NumberSetting radius = addSetting(new NumberSetting(
            "Radius", "Cone rim radius", 0.45, 1.1, 0.05, 0.68, "m"
    ));
    private final NumberSetting height = addSetting(new NumberSetting(
            "Height", "Cone apex height", 0.2, 0.6, 0.02, 0.34, "m"
    ));
    private final BooleanSetting otherPlayers = addSetting(new BooleanSetting(
            "Other Players", "Show hat on other visible players", false
    ));
    private final BooleanSetting rotate = addSetting(new BooleanSetting(
            "Rotate", "Gently rotate gradient around the hat", true
    ));

    public ChinaHatModule() {
        super("china_hat", "ChinaHat", "True 3D depth-tested gradient cone & crown hat above head",
                Category.RENDER, Bind.NONE, false);
    }

    @Override
    public void onWorldRender(WorldRender3D.Context ctx) {
        float alpha = Mth.clamp(getToggleAnim().getValue(), 0.0f, 1.0f);
        if (alpha <= 0.02f || (!isEnabled() && alpha <= 0.03f)) {
            return;
        }

        Minecraft mc = ctx.mc();
        if (mc == null || mc.level == null || mc.player == null) {
            return;
        }
        Camera camera = mc.gameRenderer != null ? mc.gameRenderer.mainCamera() : null;
        float partial = ctx.partialTicks();
        M3ColorScheme scheme = M3ThemeManager.getInstance().getScheme();
        double rot = rotate.get() ? (ctx.nowMs() / 1000.0) * 1.45 : 0.0;
        String curStyle = style.get();
        float r = radius.getFloat();
        float h = height.getFloat();
        double cx = ctx.camX(), cy = ctx.camY(), cz = ctx.camZ();
        int segs = HardwareProfile.getInstance().scaleSegments(48, 28);
        EntityCache cache = EntityCache.getInstance();
        List<? extends Player> players = cache.isValidFor(ctx.level()) ? cache.getPlayers() : ctx.level().players();

        for (int i = 0, n = players.size(); i < n; i++) {
            Player p = players.get(i);
            if (!p.isAlive() || p.isSpectator()) continue;
            if (p == mc.player && (camera == null || !camera.isDetached())) continue;
            if (p != mc.player && !otherPlayers.get()) continue;
            if (p != mc.player && mc.player.distanceTo(p) > 48.0f) continue;

            float hx = (float) (Mth.lerp(partial, p.xo, p.getX()) - cx);
            float hy = (float) (Mth.lerp(partial, p.yo, p.getY()) - cy) + p.getBbHeight() + 0.03f;
            float hz = (float) (Mth.lerp(partial, p.zo, p.getZ()) - cz);

            if ("Crown".equals(curStyle)) {
                renderCrown3D(ctx, scheme, hx, hy + 0.04f, hz, r * 0.54f, h * 0.80f, rot, alpha);
            } else {
                renderCone3D(ctx, scheme, hx, hy, hz, r, h, rot, "Neon Glass".equals(curStyle), segs, alpha);
            }
        }
    }

    private static void renderCone3D(
            WorldRender3D.Context ctx, M3ColorScheme scheme,
            float hx, float hy, float hz, float radius, float height,
            double rotOffset, boolean neonGlass, int segs, float alpha
    ) {
        float rimY = hy;
        float apexY = hy + height;
        int apexCol = ColorUtil.scaleAlpha(ColorUtil.lerp(scheme.primary(), 0xFFFFFFFF, neonGlass ? 0.30f : 0.14f),
                (neonGlass ? 0.56f : 0.90f) * alpha);

        ctx.collector().submitCustomGeometry(ctx.poseStack(), RenderTypes.debugQuads(), (pose, vc) -> {
            double step = (Math.PI * 2.0) / segs;
            for (int i = 0; i < segs; i++) {
                double a0 = i * step + rotOffset;
                double a1 = (i + 1) * step + rotOffset;
                float u0 = (float) (0.5 + 0.5 * Math.sin(i * step * 2.0));
                float u1 = (float) (0.5 + 0.5 * Math.sin((i + 1) * step * 2.0));
                int rim0 = ColorUtil.scaleAlpha(ColorUtil.lerp(scheme.primary(), scheme.tertiary(), u0),
                        (neonGlass ? 0.45f : 0.88f) * alpha);
                int rim1 = ColorUtil.scaleAlpha(ColorUtil.lerp(scheme.primary(), scheme.tertiary(), u1),
                        (neonGlass ? 0.45f : 0.88f) * alpha);
                float x0 = hx + (float) Math.cos(a0) * radius;
                float z0 = hz + (float) Math.sin(a0) * radius;
                float x1 = hx + (float) Math.cos(a1) * radius;
                float z1 = hz + (float) Math.sin(a1) * radius;

                Draw3D.emitDoubleSidedQuad(pose, vc,
                        hx, apexY, hz, apexCol,
                        x0, rimY, z0, rim0,
                        x1, rimY, z1, rim1,
                        hx, apexY, hz, apexCol);
            }
        });

        ctx.collector().submitCustomGeometry(ctx.poseStack(), Draw3D.worldAdditive(), (pose, vc) -> {
            int n = Math.min(segs, 56);
            float[] xs = new float[n];
            float[] ys = new float[n];
            float[] zs = new float[n];
            float[] hws = new float[n];
            int[] bodyCols = new int[n];
            int[] coreCols = new int[n];
            double step = (Math.PI * 2.0) / n;
            float rimThick = neonGlass ? 0.038f : 0.026f;
            for (int i = 0; i < n; i++) {
                double a = i * step + rotOffset;
                float u = (float) (0.5 + 0.5 * Math.sin(i * step * 2.0));
                int col = ColorUtil.lerp(scheme.primary(), scheme.tertiary(), u);
                xs[i] = hx + (float) Math.cos(a) * radius;
                ys[i] = rimY;
                zs[i] = hz + (float) Math.sin(a) * radius;
                hws[i] = rimThick;
                bodyCols[i] = ColorUtil.scaleAlpha(col, (neonGlass ? 0.88f : 0.65f) * alpha);
                coreCols[i] = ColorUtil.scaleAlpha(ColorUtil.lerp(col, 0xFFFFFFFF, 0.40f), (neonGlass ? 0.94f : 0.72f) * alpha);
            }
            Draw3D.emitSmoothRibbonStrip(pose, vc, xs, ys, zs, hws, bodyCols, coreCols, n, true);
        });
    }

    private static void renderCrown3D(
            WorldRender3D.Context ctx, M3ColorScheme scheme,
            float hx, float hy, float hz, float radius, float height,
            double rotOffset, float alpha
    ) {
        int points = 8;
        int goldBright = ColorUtil.scaleAlpha(ColorUtil.lerp(0xFFFDE047, scheme.tertiary(), 0.22f), 0.94f * alpha);
        int goldMid = ColorUtil.scaleAlpha(ColorUtil.lerp(0xFFF59E0B, scheme.primary(), 0.28f), 0.88f * alpha);
        int goldDark = ColorUtil.scaleAlpha(0xFFB45309, 0.86f * alpha);

        ctx.collector().submitCustomGeometry(ctx.poseStack(), RenderTypes.debugQuads(), (pose, vc) -> {
            double step = (Math.PI * 2.0) / points;
            for (int i = 0; i < points; i++) {
                double a0 = rotOffset + i * step;
                double a1 = rotOffset + (i + 1) * step;
                double aMid = (a0 + a1) * 0.5;
                float x0 = hx + (float) Math.cos(a0) * radius;
                float z0 = hz + (float) Math.sin(a0) * radius;
                float x1 = hx + (float) Math.cos(a1) * radius;
                float z1 = hz + (float) Math.sin(a1) * radius;
                float xp = hx + (float) Math.cos(aMid) * (radius * 1.07f);
                float zp = hz + (float) Math.sin(aMid) * (radius * 1.07f);

                Draw3D.emitDoubleSidedQuad(pose, vc,
                        x0, hy, z0, goldDark,
                        x1, hy, z1, goldDark,
                        xp, hy + height * 0.92f, zp, goldBright,
                        x0, hy, z0, goldDark);
                Draw3D.emitDoubleSidedQuad(pose, vc,
                        x0, hy, z0, goldMid,
                        x1, hy, z1, goldMid,
                        x1, hy + height * 0.24f, z1, goldDark,
                        x0, hy + height * 0.24f, z0, goldDark);
            }
        });
    }
}
