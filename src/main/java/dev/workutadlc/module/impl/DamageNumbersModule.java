package dev.workutadlc.module.impl;

import dev.workutadlc.bind.Bind;
import dev.workutadlc.module.Category;
import dev.workutadlc.module.Module;
import dev.workutadlc.module.setting.BooleanSetting;
import dev.workutadlc.module.setting.NumberSetting;
import dev.workutadlc.render.ColorUtil;
import dev.workutadlc.render.EntityCache;
import dev.workutadlc.render.PulseDrawContext;
import dev.workutadlc.render.WorldProjection;
import dev.workutadlc.theme.M3ColorScheme;
import dev.workutadlc.theme.M3ThemeManager;
import dev.workutadlc.util.HealthResolver;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Render module: floating 3D-projected Material You damage & heal indicator pills.
 */
public final class DamageNumbersModule extends Module {
    private static final class Popup {
        double x, y, z;
        final double vx, vz;
        double vy;
        final String text;
        final boolean heal;
        final boolean heavy;
        final long createdAtMs;

        Popup(double x, double y, double z, String text, boolean heal, boolean heavy) {
            ThreadLocalRandom rng = ThreadLocalRandom.current();
            this.x = x;
            this.y = y;
            this.z = z;
            this.vx = rng.nextDouble(-0.45, 0.45);
            this.vy = rng.nextDouble(1.1, 1.7);
            this.vz = rng.nextDouble(-0.45, 0.45);
            this.text = text;
            this.heal = heal;
            this.heavy = heavy;
            this.createdAtMs = System.currentTimeMillis();
        }
    }

    private final BooleanSetting showHeals = addSetting(new BooleanSetting(
            "Show Heals", "Also show green/tertiary healing numbers", true
    ));
    private final NumberSetting duration = addSetting(new NumberSetting(
            "Duration", "Popup visibility time", 0.6, 2.0, 0.1, 1.1, "s"
    ));
    private final NumberSetting scale = addSetting(new NumberSetting(
            "Scale", "Floating pill size multiplier", 0.7, 1.5, 0.1, 1.0, "x"
    ));

    private record DrawPopup(float x, float y, float w, float h, float centerX, float centerY,
                             float fontSize, int bg, int fg, int shadowCol, float alpha, String text) {
    }

    private record EntitySnapshot(float hp, double x, double y, double z) {
    }

    private Map<Integer, EntitySnapshot> trackedHp = new HashMap<>();
    private Map<Integer, EntitySnapshot> nextHpBuf = new HashMap<>();
    private final List<Popup> popups = new ArrayList<>(36);
    private final List<DrawPopup> drawBuf = new ArrayList<>(36);

    public DamageNumbersModule() {
        super("damage_numbers", "DamageNumbers", "Floating Material You 3D damage & heal indicator pills",
                Category.RENDER, Bind.NONE, false);
    }

    @Override
    protected void onDisable() {
        trackedHp.clear();
        synchronized (popups) {
            popups.clear();
        }
    }

    @Override
    public void onTick(Minecraft mc) {
        if (mc == null || mc.level == null || mc.player == null) {
            trackedHp.clear();
            return;
        }
        nextHpBuf.clear();
        EntityCache cache = EntityCache.getInstance();
        Iterable<? extends Entity> entities = cache.isValidFor(mc.level)
                ? cache.getLiving()
                : mc.level.entitiesForRendering();
        for (Entity e : entities) {
            if (!(e instanceof LivingEntity living) || living == mc.player
                    || !living.isAlive() || living.isSpectator()) {
                continue;
            }
            if (mc.player.distanceTo(living) > 36.0f) {
                continue;
            }
            float curHp = HealthResolver.resolve(living).total();
            EntitySnapshot prev = trackedHp.get(living.getId());
            if (prev != null) {
                double dx = living.getX() - prev.x();
                double dy = living.getY() - prev.y();
                double dz = living.getZ() - prev.z();
                double movedSq = dx * dx + dy * dy + dz * dz;
                if (movedSq <= 10.0 * 10.0) {
                    float delta = prev.hp() - curHp;
                    if (delta >= 0.4f) {
                        boolean heavy = delta >= 6.0f;
                        String txt = String.format(Locale.ROOT, "-%.1f", delta);
                        addPopup(living.getX(), living.getY() + living.getBbHeight() + 0.15, living.getZ(), txt, false, heavy);
                    } else if (showHeals.get() && delta <= -0.5f) {
                        String txt = String.format(Locale.ROOT, "+%.1f", -delta);
                        addPopup(living.getX(), living.getY() + living.getBbHeight() + 0.15, living.getZ(), txt, true, false);
                    }
                }
            }
            nextHpBuf.put(living.getId(), new EntitySnapshot(curHp, living.getX(), living.getY(), living.getZ()));
        }
        Map<Integer, EntitySnapshot> swap = trackedHp;
        trackedHp = nextHpBuf;
        nextHpBuf = swap;
    }

    private void addPopup(double x, double y, double z, String text, boolean heal, boolean heavy) {
        synchronized (popups) {
            if (popups.size() >= 36) {
                popups.remove(0);
            }
            popups.add(new Popup(x, y, z, text, heal, heavy));
        }
    }

    @Override
    public void onHudRender(PulseDrawContext ctx, DeltaTracker deltaTracker, float dt) {
        if (!isEnabled()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.gameRenderer == null || mc.gui.screen() != null) {
            return;
        }

        Vec3 camPos = ctx.getCameraPos();
        Matrix4f viewProj = ctx.getViewProjMatrix();
        float lw = ctx.getLogicalWidth();
        float lh = ctx.getLogicalHeight();
        M3ColorScheme scheme = M3ThemeManager.getInstance().getScheme();
        long now = System.currentTimeMillis();
        long lifeMs = Math.max(400L, Math.round(duration.get() * 1000.0));
        float modAlpha = Math.max(0.0f, Math.min(1.0f, getToggleAnim().getValue()));
        float sc = scale.getFloat();

        drawBuf.clear();
        synchronized (popups) {
            if (popups.isEmpty()) {
                return;
            }
            for (int i = popups.size() - 1; i >= 0; i--) {
                Popup p = popups.get(i);
                long age = now - p.createdAtMs;
                if (age >= lifeMs) {
                    popups.remove(i);
                    continue;
                }
                p.x += p.vx * dt;
                p.y += p.vy * dt;
                p.z += p.vz * dt;
                p.vy -= 1.6 * dt;

                WorldProjection.Projected proj = WorldProjection.project(p.x, p.y, p.z, camPos, viewProj, lw, lh);
                if (!WorldProjection.isOnScreen(proj, lw, lh, 40f)) {
                    continue;
                }

                float t = age / (float) lifeMs;
                float fade = t < 0.15f ? t / 0.15f : (1.0f - (t - 0.15f) / 0.85f);
                float alpha = Math.max(0.0f, Math.min(1.0f, fade * modAlpha));
                float textScale = sc * (0.85f + 0.25f * (1.0f - t));

                int bg = p.heal ? scheme.tertiaryContainer()
                        : (p.heavy ? scheme.errorContainer() : scheme.primaryContainer());
                int fg = p.heal ? scheme.onTertiaryContainer()
                        : (p.heavy ? scheme.onErrorContainer() : scheme.onPrimaryContainer());

                float fontSize = 7.6f * textScale;
                float pw = ctx.measureBoldText(p.text, fontSize) + 8.0f;
                float ph = 12.0f * textScale;
                drawBuf.add(new DrawPopup(
                        proj.x() - pw * 0.5f, proj.y() - ph * 0.5f, pw, ph,
                        proj.x(), proj.y(), fontSize, bg, fg, scheme.shadow(), alpha, p.text
                ));
            }
        }
        if (drawBuf.isEmpty()) {
            return;
        }
        ctx.beginGlowBatch();
        for (int i = 0, n = drawBuf.size(); i < n; i++) {
            DrawPopup dp = drawBuf.get(i);
            ctx.drawGlowSprite(dp.centerX(), dp.centerY(), dp.w() * 0.85f, dp.h() * 1.15f,
                    ColorUtil.scaleAlpha(dp.bg(), 0.42f * dp.alpha()), 0.0f, 1.8f);
        }
        ctx.endGlowBatch();

        ctx.beginSdfBatch();
        for (int i = 0, n = drawBuf.size(); i < n; i++) {
            DrawPopup dp = drawBuf.get(i);
            ctx.drawElevationShadow(dp.x(), dp.y(), dp.w(), dp.h(), dp.h() * 0.5f, 1,
                    ColorUtil.scaleAlpha(dp.shadowCol(), dp.alpha()));
            ctx.fillPill(dp.x(), dp.y(), dp.w(), dp.h(), ColorUtil.scaleAlpha(dp.bg(), 0.92f * dp.alpha()));
        }
        ctx.endSdfBatch();

        ctx.beginTextBatch();
        for (int i = 0, n = drawBuf.size(); i < n; i++) {
            DrawPopup dp = drawBuf.get(i);
            ctx.drawCenteredText(dp.text(), dp.centerX(), dp.centerY(), dp.fontSize(),
                    ColorUtil.scaleAlpha(dp.fg(), dp.alpha()), true);
        }
        ctx.endTextBatch();
    }
}
