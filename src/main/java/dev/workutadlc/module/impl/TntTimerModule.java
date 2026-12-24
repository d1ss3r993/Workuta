package dev.workutadlc.module.impl;

import dev.workutadlc.bind.Bind;
import dev.workutadlc.module.Category;
import dev.workutadlc.module.Module;
import dev.workutadlc.module.setting.BooleanSetting;
import dev.workutadlc.module.setting.NumberSetting;
import dev.workutadlc.render.ColorUtil;
import dev.workutadlc.render.Draw3D;
import dev.workutadlc.render.EntityCache;
import dev.workutadlc.render.HardwareProfile;
import dev.workutadlc.render.PulseDrawContext;
import dev.workutadlc.render.WorldProjection;
import dev.workutadlc.render.WorldRender3D;
import dev.workutadlc.theme.M3ColorScheme;
import dev.workutadlc.theme.M3ThemeManager;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Render module (Rockstar TNTTimer inspired + upgraded):
 * displays precise detonation countdown pills & 3D blast-radius warning rings
 * for primed TNT and igniting Creepers, shifting smoothly Emerald -> Amber -> Crimson.
 */
public final class TntTimerModule extends Module {
    private final BooleanSetting creepers = addSetting(new BooleanSetting(
            "Creepers", "Also track swelling / igniting Creepers", true
    ));
    private final BooleanSetting blastRing = addSetting(new BooleanSetting(
            "Blast Ring", "Render 3D blast danger radius ring on the ground", true
    ));
    private final NumberSetting maxDistance = addSetting(new NumberSetting(
            "Max Distance", "Maximum distance to display TNT & Creeper timers", 8.0, 64.0, 4.0, 36.0, "m"
    ));
    private final BooleanSetting glow = addSetting(new BooleanSetting(
            "Glow", "Render additive crimson warning halo near detonation", true
    ));

    private record ExplosiveInfo(
            double x, double y, double z, float remainingSec, float ratioRemaining, float dangerRadius
    ) {
    }

    private record Tag(float x, float y, float w, float h, String txt, int col, float ratio) {
    }

    private final List<ExplosiveInfo> buf = new ArrayList<>(16);
    private final List<Tag> tagsBuf = new ArrayList<>(16);

    public TntTimerModule() {
        super("tnt_timer", "TNTTimer", "Detonation countdown bar & 3D blast radius ring for TNT & Creepers",
                Category.RENDER, Bind.NONE, false);
    }

    public static int fuseColorForRatio(float ratioRemaining) {
        float r = Mth.clamp(ratioRemaining, 0.0f, 1.0f);
        if (r > 0.5f) {
            return ColorUtil.lerp(0xFFF59E0B, 0xFF22C55E, (r - 0.5f) * 2.0f);
        }
        return ColorUtil.lerp(0xFFEF4444, 0xFFF59E0B, r * 2.0f);
    }

    private void collectExplosives(Minecraft mc, float partial) {
        buf.clear();
        double maxD = maxDistance.get();
        double maxDSq = maxD * maxD;
        boolean trackCreepers = creepers.get();
        EntityCache cache = EntityCache.getInstance();
        Iterable<? extends Entity> entities = cache.isValidFor(mc.level)
                ? cache.getExplosives()
                : mc.level.entitiesForRendering();

        for (Entity e : entities) {
            if (!e.isAlive()) continue;
            if (mc.player.distanceToSqr(e) > maxDSq) continue;

            if (e instanceof PrimedTnt tnt) {
                int fuseTicks = Math.max(0, tnt.getFuse());
                float sec = fuseTicks / 20.0f;
                float ratio = Mth.clamp(fuseTicks / 80.0f, 0.0f, 1.0f);
                buf.add(new ExplosiveInfo(
                        Mth.lerp(partial, tnt.xo, tnt.getX()),
                        Mth.lerp(partial, tnt.yo, tnt.getY()),
                        Mth.lerp(partial, tnt.zo, tnt.getZ()),
                        sec, ratio, 4.5f
                ));
            } else if (trackCreepers && e instanceof Creeper cr && cr.getSwellDir() > 0) {
                float swell = Mth.clamp(cr.getSwelling(partial), 0.0f, 1.0f);
                float ratio = 1.0f - swell;
                float sec = ratio * 1.5f;
                buf.add(new ExplosiveInfo(
                        Mth.lerp(partial, cr.xo, cr.getX()),
                        Mth.lerp(partial, cr.yo, cr.getY()),
                        Mth.lerp(partial, cr.zo, cr.getZ()),
                        sec, ratio, cr.isPowered() ? 6.5f : 3.8f
                ));
            }
        }
    }

    @Override
    public void onWorldRender(WorldRender3D.Context ctx) {
        if (!isEnabled() || !blastRing.get()) {
            return;
        }
        float modAlpha = Mth.clamp(getToggleAnim().getValue(), 0.0f, 1.0f);
        if (modAlpha <= 0.02f) {
            return;
        }
        collectExplosives(ctx.mc(), ctx.partialTicks());
        if (buf.isEmpty()) {
            return;
        }

        double cx = ctx.camX(), cy = ctx.camY(), cz = ctx.camZ();
        int segs = HardwareProfile.getInstance().scaleSegments(48, 28);
        float pulseWave = 0.85f + 0.15f * (float) Math.sin(ctx.nowMs() / 85.0);

        ctx.collector().submitCustomGeometry(ctx.poseStack(), Draw3D.worldAdditive(), (pose, vc) -> {
            for (int i = 0; i < buf.size(); i++) {
                ExplosiveInfo ex = buf.get(i);
                int col = fuseColorForRatio(ex.ratioRemaining());
                float r = ex.dangerRadius() * (0.94f + 0.06f * pulseWave);
                float rx = (float) (ex.x() - cx);
                float ry = (float) (ex.y() + 0.04 - cy);
                float rz = (float) (ex.z() - cz);
                Draw3D.emitGroundRing(pose, vc, rx, ry, rz,
                        Math.max(0.2f, r - 0.55f), r,
                        ColorUtil.withAlpha(col, 0),
                        ColorUtil.scaleAlpha(col, 0.72f * pulseWave * modAlpha),
                        segs);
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
        float modAlpha = Mth.clamp(getToggleAnim().getValue(), 0.0f, 1.0f);
        if (modAlpha <= 0.02f) {
            return;
        }
        collectExplosives(mc, deltaTracker.getGameTimeDeltaPartialTick(true));
        if (buf.isEmpty()) {
            return;
        }

        Vec3 camPos = ctx.getCameraPos();
        Matrix4f viewProj = ctx.getViewProjMatrix();
        float lw = ctx.getLogicalWidth();
        float lh = ctx.getLogicalHeight();
        M3ColorScheme scheme = M3ThemeManager.getInstance().getScheme();
        boolean bloom = glow.get() && HardwareProfile.getInstance().allowHeavyGlow();

        tagsBuf.clear();
        for (int i = 0; i < buf.size(); i++) {
            ExplosiveInfo ex = buf.get(i);
            WorldProjection.Projected p = WorldProjection.project(ex.x(), ex.y() + 1.25, ex.z(), camPos, viewProj, lw, lh);
            if (!WorldProjection.isOnScreen(p, lw, lh, 48.0f)) continue;
            String txt = String.format(Locale.ROOT, "%.1fs", ex.remainingSec());
            float pw = Math.max(32.0f, ctx.measureBoldText(txt, 7.6f) + 12.0f);
            tagsBuf.add(new Tag(p.x(), p.y(), pw, 15.0f, txt, fuseColorForRatio(ex.ratioRemaining()), ex.ratioRemaining()));
        }
        if (tagsBuf.isEmpty()) {
            return;
        }

        if (bloom) {
            ctx.beginGlowBatch();
            for (int i = 0, n = tagsBuf.size(); i < n; i++) {
                Tag tag = tagsBuf.get(i);
                ctx.drawGlowSprite(tag.x(), tag.y(), tag.w() * 0.78f, tag.h() * 1.25f,
                        ColorUtil.scaleAlpha(tag.col(), (0.28f + 0.25f * (1.0f - tag.ratio())) * modAlpha), 0.0f, 1.8f);
            }
            ctx.endGlowBatch();
        }

        ctx.beginSdfBatch();
        for (int i = 0, n = tagsBuf.size(); i < n; i++) {
            Tag tag = tagsBuf.get(i);
            float px = tag.x() - tag.w() * 0.5f;
            float py = tag.y() - tag.h() * 0.5f;
            ctx.fillRoundedRect(px, py, tag.w(), tag.h(), 5.5f, ColorUtil.scaleAlpha(scheme.surfaceContainerHigh(), 0.90f * modAlpha));
            ctx.strokeRoundedRect(px, py, tag.w(), tag.h(), 5.5f, 0.95f, ColorUtil.scaleAlpha(tag.col(), 0.92f * modAlpha));
            float barW = tag.w() - 6.0f;
            ctx.fillPill(px + 3.0f, py + tag.h() - 3.6f, barW, 2.0f, ColorUtil.scaleAlpha(scheme.surfaceContainerHighest(), 0.8f * modAlpha));
            ctx.fillPill(px + 3.0f, py + tag.h() - 3.6f, barW * tag.ratio(), 2.0f, ColorUtil.scaleAlpha(tag.col(), 0.96f * modAlpha));
        }
        ctx.endSdfBatch();

        ctx.beginTextBatch();
        for (int i = 0, n = tagsBuf.size(); i < n; i++) {
            Tag tag = tagsBuf.get(i);
            ctx.drawCenteredText(tag.txt(), tag.x(), tag.y() - 1.5f, 7.6f,
                    ColorUtil.scaleAlpha(tag.col(), modAlpha), true);
        }
        ctx.endTextBatch();
    }
}
