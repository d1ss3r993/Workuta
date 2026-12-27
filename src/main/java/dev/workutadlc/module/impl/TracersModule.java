package dev.workutadlc.module.impl;

import dev.workutadlc.bind.Bind;
import dev.workutadlc.friend.FriendManager;
import dev.workutadlc.module.Category;
import dev.workutadlc.module.Module;
import dev.workutadlc.module.setting.BooleanSetting;
import dev.workutadlc.module.setting.MultiSelectSetting;
import dev.workutadlc.module.setting.NumberSetting;
import dev.workutadlc.render.ColorUtil;
import dev.workutadlc.render.Draw3D;
import dev.workutadlc.render.EntityCache;
import dev.workutadlc.render.PulseDrawContext;
import dev.workutadlc.render.WorldProjection;
import dev.workutadlc.render.WorldRender3D;
import dev.workutadlc.theme.M3ColorScheme;
import dev.workutadlc.theme.M3ThemeManager;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.List;
import java.util.Set;

/**
 * Render module: draws 3D and X-Ray tracer lines toward players, friends, or hostile mobs.
 */
public final class TracersModule extends Module {
    private final MultiSelectSetting targets = addSetting(new MultiSelectSetting(
            "Targets", "Entity categories to trace",
            List.of("Players", "Friends", "Hostiles"),
            Set.of("Players", "Friends")
    ));
    private final NumberSetting range = addSetting(new NumberSetting(
            "Range", "Maximum tracer distance", 16.0, 256.0, 8.0, 128.0, "m"
    ));
    private final NumberSetting alpha = addSetting(new NumberSetting(
            "Alpha", "Tracer line opacity", 20.0, 100.0, 5.0, 75.0, "%"
    ));
    private final NumberSetting lineWidth = addSetting(new NumberSetting(
            "Line Width", "Tracer stroke thickness", 1.0, 3.0, 0.5, 1.5, "px"
    ));
    private final BooleanSetting stem = addSetting(new BooleanSetting(
            "Stem", "Draw vertical height stems through targets", false
    ));

    private final Vector3f lookScratch = new Vector3f();

    public TracersModule() {
        super("tracers", "Tracers", "Draws tracer lines to nearby players, friends and hostile mobs",
                Category.RENDER, Bind.NONE, false);
    }

    public static float computeDistanceAlpha(double dist, double maxRange, float baseAlpha) {
        if (maxRange <= 0.0 || dist > maxRange) {
            return 0.0f;
        }
        float fade = (float) Mth.clamp(1.0 - (dist / maxRange) * 0.45, 0.25, 1.0);
        return Mth.clamp(baseAlpha * fade, 0.05f, 1.0f);
    }

    private int resolveTargetColor(Entity e, Player self, M3ColorScheme scheme) {
        if (e == null || e == self || !e.isAlive() || e.isSpectator()) {
            return 0;
        }
        if (e instanceof Player p) {
            boolean isFriend = FriendManager.getInstance().isFriend(p);
            if (isFriend) {
                return targets.isSelected("Friends") ? 0xFF42F587 : 0;
            }
            return targets.isSelected("Players") ? scheme.primary() : 0;
        }
        if (targets.isSelected("Hostiles") && e instanceof Enemy) {
            return 0xFFFF9843;
        }
        return 0;
    }

    @Override
    public void onWorldRender(WorldRender3D.Context ctx) {
        if (!isEnabled() || ctx.mc() == null || ctx.level() == null || ctx.mc().player == null) {
            return;
        }
        float modAlpha = Math.max(0.0f, Math.min(1.0f, getToggleAnim().getValue()));
        if (modAlpha <= 0.02f) {
            return;
        }
        Player self = ctx.mc().player;
        double maxDist = range.get();
        double maxDistSq = maxDist * maxDist;
        float baseAlpha = (alpha.getFloat() / 100.0f) * modAlpha;
        float lw = lineWidth.getFloat();
        float pt = ctx.partialTicks();
        double cx = ctx.camX();
        double cy = ctx.camY();
        double cz = ctx.camZ();

        if (ctx.cameraState() != null && ctx.cameraState().orientation != null) {
            lookScratch.set(0.0f, 0.0f, -1.0f).rotate(ctx.cameraState().orientation);
        } else {
            Vec3 look = self.getLookAngle();
            lookScratch.set((float) look.x, (float) look.y, (float) look.z);
        }
        float ox = lookScratch.x * 0.4f;
        float oy = lookScratch.y * 0.4f;
        float oz = lookScratch.z * 0.4f;

        M3ColorScheme scheme = M3ThemeManager.getInstance().getScheme();
        EntityCache cache = EntityCache.getInstance();
        Iterable<? extends Entity> entities = cache.isValidFor(ctx.level()) ? cache.getLiving() : ctx.level().entitiesForRendering();
        boolean drawStem = stem.get();

        ctx.collector().submitCustomGeometry(ctx.poseStack(), RenderTypes.linesTranslucentNoDepthWrite(), (pose, vc) -> {
            for (Entity e : entities) {
                int baseCol = resolveTargetColor(e, self, scheme);
                if (baseCol == 0) {
                    continue;
                }
                double dSq = self.distanceToSqr(e);
                if (dSq > maxDistSq) {
                    continue;
                }
                double ex = Mth.lerp(pt, e.xo, e.getX());
                double ey = Mth.lerp(pt, e.yo, e.getY());
                double ez = Mth.lerp(pt, e.zo, e.getZ());
                float a = computeDistanceAlpha(Math.sqrt(dSq), maxDist, baseAlpha);
                int col = ColorUtil.scaleAlpha(baseCol, a);
                float tx = (float) (ex - cx);
                float tyMid = (float) (ey + e.getBbHeight() * 0.5 - cy);
                float tz = (float) (ez - cz);
                Draw3D.emitLine(pose, vc, ox, oy, oz, tx, tyMid, tz, ColorUtil.scaleAlpha(col,.24f), col, lw);
                if (drawStem) {
                    Draw3D.emitLine(pose, vc, tx, (float) (ey - cy), tz, tx, (float) (ey + e.getBbHeight() - cy), tz, ColorUtil.scaleAlpha(col,.24f), col, lw);
                }
            }
        });
    }

    @Override
    public void onHudRender(PulseDrawContext ctx, DeltaTracker deltaTracker, float dt) {
        if (!isEnabled()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || mc.gameRenderer == null || mc.gui.screen() != null) {
            return;
        }
        float modAlpha = Math.max(0.0f, Math.min(1.0f, getToggleAnim().getValue()));
        if (modAlpha <= 0.02f) {
            return;
        }

        Vec3 camPos = ctx.getCameraPos();
        Matrix4f viewProj = ctx.getViewProjMatrix();
        float lw = ctx.getLogicalWidth();
        float lh = ctx.getLogicalHeight();
        float midX = lw * 0.5f;
        float midY = lh * 0.5f;
        double maxDist = range.get();
        double maxDistSq = maxDist * maxDist;
        float baseAlpha = (alpha.getFloat() / 100.0f) * 0.65f * modAlpha;
        float widthPx = lineWidth.getFloat();
        float pt = deltaTracker.getGameTimeDeltaPartialTick(true);

        M3ColorScheme scheme = M3ThemeManager.getInstance().getScheme();
        EntityCache cache = EntityCache.getInstance();
        Iterable<? extends Entity> entities = cache.isValidFor(mc.level) ? cache.getLiving() : mc.level.entitiesForRendering();

        ctx.beginMeshBatch();
        for (Entity e : entities) {
            int baseCol = resolveTargetColor(e, mc.player, scheme);
            if (baseCol == 0) {
                continue;
            }
            double dSq = mc.player.distanceToSqr(e);
            if (dSq > maxDistSq) {
                continue;
            }
            double ex = Mth.lerp(pt, e.xo, e.getX());
            double ey = Mth.lerp(pt, e.yo, e.getY()) + e.getBbHeight() * 0.5;
            double ez = Mth.lerp(pt, e.zo, e.getZ());
            WorldProjection.Projected cp = WorldProjection.project(ex, ey, ez, camPos, viewProj, lw, lh);
            if (cp != null && cp.w() > 0.02f) {
                float a = computeDistanceAlpha(Math.sqrt(dSq), maxDist, baseAlpha);
                float dx=cp.x()-midX,dy=cp.y()-midY;
                float length=(float)Math.hypot(dx,dy);
                if(length<=14) continue;
                float gap=12/length;
                int endpoint=ColorUtil.scaleAlpha(baseCol,a);
                ctx.drawLine(midX+dx*gap,midY+dy*gap,cp.x(),cp.y(),widthPx,ColorUtil.scaleAlpha(baseCol,a*.74f));
                ctx.fillPill(cp.x()-2,cp.y()-2,4,4,endpoint);
            }
        }
        ctx.endMeshBatch();
    }
}
