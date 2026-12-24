package dev.workutadlc.module.impl;

import dev.workutadlc.bind.Bind;
import dev.workutadlc.module.Category;
import dev.workutadlc.module.Module;
import dev.workutadlc.module.setting.BooleanSetting;
import dev.workutadlc.module.setting.ModeSetting;
import dev.workutadlc.module.setting.NumberSetting;
import dev.workutadlc.render.ColorUtil;
import dev.workutadlc.render.EntityCache;
import dev.workutadlc.render.PulseDrawContext;
import dev.workutadlc.render.anim.SpringAnimation;
import dev.workutadlc.theme.M3ColorScheme;
import dev.workutadlc.theme.M3ThemeManager;
import dev.workutadlc.util.HealthResolver;
import it.unimi.dsi.fastutil.ints.IntList;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * Render module: tactile crosshair HitMarker (Cross, Chevron, Ring Burst, Diamond) with crit & kill flash.
 */
public final class HitMarkerModule extends Module {
    private final ModeSetting style = addSetting(new ModeSetting(
            "Style", "Hitmarker shape around crosshair",
            List.of("Cross", "Chevron", "Ring Burst", "Diamond"), "Cross"
    ));
    private final NumberSetting size = addSetting(new NumberSetting(
            "Size", "Hitmarker spread radius", 4.0, 16.0, 0.5, 8.5, "dp"
    ));
    private final NumberSetting thickness = addSetting(new NumberSetting(
            "Thickness", "Hitmarker stroke thickness", 1.0, 3.5, 0.1, 1.8, "dp"
    ));
    private final BooleanSetting critColor = addSetting(new BooleanSetting(
            "Crit Color", "Highlight critical hits in error/tertiary flare color", true
    ));
    private final BooleanSetting killFlash = addSetting(new BooleanSetting(
            "Kill Flash", "Show golden-red burst & border flash when a target dies", true
    ));

    private long lastHitMs;
    private boolean lastHitCrit;
    private LivingEntity trackedTarget;
    private Vec3 trackedTargetLastPos;
    private float trackedTargetLastHp;
    private boolean trackedTargetWasSpectator;
    private ClientLevel lastLevel;
    private Vec3 lastSelfPos;
    private long lastKillMs;
    private final SpringAnimation popSpring = new SpringAnimation(0.0f, SpringAnimation.SPATIAL_FAST);
    private final SpringAnimation killFlashSpring = new SpringAnimation(0.0f, SpringAnimation.SPATIAL_DEFAULT);

    public HitMarkerModule() {
        super("hit_marker", "HitMarker", "Tactile Cross, Chevron, Ring & Diamond hitmarkers + kill flash",
                Category.RENDER, Bind.NONE, false);
    }

    public void onAttack(Player attacker, Entity target) {
        if (!isEnabled()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player != attacker) {
            return;
        }
        lastHitMs = System.currentTimeMillis();
        lastHitCrit = !attacker.onGround() && attacker.fallDistance > 0.0f;
        popSpring.snapTo(1.25f);
        popSpring.setTarget(0.0f);
        if (target instanceof LivingEntity living && living.isAlive() && !living.isSpectator()) {
            trackedTarget = living;
            trackedTargetLastPos = living.position();
            trackedTargetLastHp = HealthResolver.resolve(living).total();
            trackedTargetWasSpectator = false;
        }
    }

    public void onTargetKilled(int entityId) {
        if (!isEnabled() || !killFlash.get() || trackedTarget == null || trackedTarget.getId() != entityId) {
            return;
        }
        fireKillFlash();
        clearTrackedTarget();
    }

    public void onEntitiesRemoving(ClientLevel level, IntList entityIds) {
        if (!isEnabled() || !killFlash.get() || trackedTarget == null || entityIds == null || entityIds.isEmpty()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null || mc.level != level) {
            return;
        }
        long now = System.currentTimeMillis();
        if ((now - lastHitMs) >= 3500L) {
            return;
        }
        if (lastSelfPos != null && mc.player.position().distanceToSqr(lastSelfPos) > 12.0 * 12.0) {
            return;
        }
        if (trackedTargetLastPos != null && trackedTargetLastPos.distanceToSqr(mc.player.position()) <= 24.0 * 24.0
                && entityIds.contains(trackedTarget.getId())) {
            fireKillFlash();
            clearTrackedTarget();
        }
    }

    private void fireKillFlash() {
        lastKillMs = System.currentTimeMillis();
        killFlashSpring.snapTo(1.0f);
        killFlashSpring.setTarget(0.0f);
    }

    private void clearTrackedTarget() {
        trackedTarget = null;
        trackedTargetLastPos = null;
        trackedTargetLastHp = 0.0f;
        trackedTargetWasSpectator = false;
    }

    @Override
    protected void onDisable() {
        clearTrackedTarget();
        lastLevel = null;
        lastSelfPos = null;
        lastHitMs = 0L;
        lastKillMs = 0L;
        popSpring.snapTo(0.0f);
        killFlashSpring.snapTo(0.0f);
    }

    @Override
    public void onTick(Minecraft mc) {
        if (mc == null || mc.level == null || mc.player == null) {
            clearTrackedTarget();
            lastLevel = null;
            lastSelfPos = null;
            return;
        }
        if (lastLevel != mc.level) {
            clearTrackedTarget();
            lastLevel = mc.level;
            lastSelfPos = mc.player.position();
            return;
        }
        boolean localTeleported = lastSelfPos != null && mc.player.position().distanceToSqr(lastSelfPos) > 12.0 * 12.0;
        lastSelfPos = mc.player.position();
        if (localTeleported) {
            clearTrackedTarget();
            return;
        }

        if (trackedTarget != null) {
            long now = System.currentTimeMillis();
            long ageMs = now - lastHitMs;
            if (ageMs > 4500L) {
                clearTrackedTarget();
                return;
            }
            boolean inLevel = mc.level.getEntity(trackedTarget.getId()) == trackedTarget;
            boolean dying = !trackedTarget.isAlive() || trackedTarget.getHealth() <= 0.0f || trackedTarget.deathTime > 0;
            boolean vanishedNearby = !inLevel
                    && ageMs < 3500L
                    && trackedTargetLastPos != null
                    && trackedTargetLastPos.distanceToSqr(mc.player.position()) <= 24.0 * 24.0;
            boolean teleportOrSpecKill = false;
            if (inLevel && !dying) {
                float curHp = HealthResolver.resolve(trackedTarget).total();
                float maxHp = Math.max(20.0f, trackedTarget.getMaxHealth());
                double jumpDistSq = trackedTargetLastPos != null
                        ? trackedTargetLastPos.distanceToSqr(trackedTarget.position())
                        : 0.0;
                boolean nowSpec = !trackedTargetWasSpectator && trackedTarget.isSpectator();
                boolean hasLoot = trackedTargetLastPos != null && jumpDistSq >= 14.0 * 14.0 && hasNearbyLoot(mc.level, trackedTargetLastPos);
                teleportOrSpecKill = KillEffectModule.shouldTriggerTeleportKill(
                        ageMs < 3500L,
                        jumpDistSq,
                        trackedTargetLastHp,
                        curHp,
                        maxHp,
                        nowSpec,
                        trackedTarget.isInvisible(),
                        hasLoot,
                        ageMs
                );
                trackedTargetLastPos = trackedTarget.position();
                trackedTargetLastHp = curHp;
                trackedTargetWasSpectator = trackedTarget.isSpectator();
            }

            if (dying || vanishedNearby || teleportOrSpecKill) {
                if (killFlash.get() && ageMs < 3500L) {
                    fireKillFlash();
                }
                clearTrackedTarget();
            }
        }
    }

    private static boolean hasNearbyLoot(ClientLevel level, Vec3 center) {
        double rSq = 4.5 * 4.5;
        EntityCache cache = EntityCache.getInstance();
        Iterable<? extends Entity> items = cache.isValidFor(level)
                ? cache.getItems()
                : level.entitiesForRendering();
        for (Entity e : items) {
            if (e instanceof ItemEntity item && item.isAlive() && item.position().distanceToSqr(center) <= rSq) {
                return true;
            }
        }
        return false;
    }

    @Override
    public void onHudRender(PulseDrawContext ctx, DeltaTracker deltaTracker, float dt) {
        if (!isEnabled()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.gui.screen() != null) {
            return;
        }
        long now = System.currentTimeMillis();
        float pop = Mth.clamp(popSpring.update(dt), 0.0f, 1.4f);
        float killF = Mth.clamp(killFlashSpring.update(dt), 0.0f, 1.0f);

        long hitAge = now - lastHitMs;
        float hitAlpha = lastHitMs > 0L ? 1.0f - Mth.clamp(hitAge / 280.0f, 0.0f, 1.0f) : 0.0f;
        float lw = ctx.getLogicalWidth();
        float lh = ctx.getLogicalHeight();
        M3ColorScheme scheme = M3ThemeManager.getInstance().getScheme();

        if (killFlash.get() && killF > 0.02f && (now - lastKillMs) < 650L) {
            int kfCol = ColorUtil.scaleAlpha(scheme.error(), 0.22f * killF);
            int kfClear = kfCol & 0x00FFFFFF;
            float edge = 18.0f + killF * 16.0f;
            ctx.fillRoundedRectGradientV(0.0f, 0.0f, lw, edge, 0.0f, kfCol, kfClear);
            ctx.fillRoundedRectGradientV(0.0f, lh - edge, lw, edge, 0.0f, kfClear, kfCol);
            ctx.fillRoundedRectGradientH(0.0f, 0.0f, edge, lh, 0.0f, kfCol, kfClear);
            ctx.fillRoundedRectGradientH(lw - edge, 0.0f, edge, lh, 0.0f, kfClear, kfCol);
        }

        if (hitAlpha <= 0.02f) {
            return;
        }

        float cx = lw * 0.5f;
        float cy = lh * 0.5f;
        float rad = size.getFloat() * (0.75f + 0.45f * pop);
        float thick = thickness.getFloat();
        int col = (lastHitCrit && critColor.get())
                ? ColorUtil.lerp(scheme.tertiary(), scheme.error(), 0.55f)
                : scheme.primary();
        int cGlow = ColorUtil.scaleAlpha(col, 0.34f * hitAlpha);
        int cMain = ColorUtil.scaleAlpha(col, 0.96f * hitAlpha);

        ctx.beginGlowBatch();
        ctx.drawGlowOrb(cx, cy, rad * 1.35f, ColorUtil.scaleAlpha(col, 0.26f * hitAlpha), 1.9f);
        if ("Ring Burst".equals(style.get())) {
            ctx.drawGlowRing(cx, cy, rad * 1.15f, ColorUtil.scaleAlpha(col, 0.65f * hitAlpha), 2.4f);
        } else if (lastHitCrit) {
            ctx.drawGlowStar(cx, cy, rad * 1.25f, ColorUtil.scaleAlpha(scheme.tertiary(), 0.55f * hitAlpha), 1.8f);
        }
        ctx.endGlowBatch();

        ctx.beginAdditiveMeshBatch();
        switch (style.get()) {
            case "Chevron" -> {
                float gap = rad * 0.48f;
                float leg = rad * 0.52f;
                drawMirroredTick(ctx, cx, cy, -gap, 0.0f, -gap - leg, -leg * 0.8f, thick, cGlow, cMain);
                drawMirroredTick(ctx, cx, cy, -gap, 0.0f, -gap - leg, leg * 0.8f, thick, cGlow, cMain);
                drawMirroredTick(ctx, cx, cy, gap, 0.0f, gap + leg, -leg * 0.8f, thick, cGlow, cMain);
                drawMirroredTick(ctx, cx, cy, gap, 0.0f, gap + leg, leg * 0.8f, thick, cGlow, cMain);
            }
            case "Ring Burst" -> {
                ctx.endAdditiveMeshBatch();
                ctx.strokeCircle(cx, cy, rad, thick * 2.1f, cGlow);
                ctx.strokeCircle(cx, cy, rad, thick, cMain);
                for (int i = 0; i < 4; i++) {
                    double a = Math.PI * 0.25 + i * Math.PI * 0.5;
                    ctx.fillCircle(cx + (float) Math.cos(a) * rad, cy + (float) Math.sin(a) * rad,
                            thick * 0.9f, ColorUtil.scaleAlpha(scheme.onPrimary(), hitAlpha));
                }
                return;
            }
            case "Diamond" -> {
                drawMirroredTick(ctx, cx, cy, 0.0f, -rad, rad, 0.0f, thick, cGlow, cMain);
                drawMirroredTick(ctx, cx, cy, rad, 0.0f, 0.0f, rad, thick, cGlow, cMain);
                drawMirroredTick(ctx, cx, cy, 0.0f, rad, -rad, 0.0f, thick, cGlow, cMain);
                drawMirroredTick(ctx, cx, cy, -rad, 0.0f, 0.0f, -rad, thick, cGlow, cMain);
            }
            default -> { // Cross
                float inner = Math.max(2.5f, rad * 0.35f);
                for (int sx = -1; sx <= 1; sx += 2) {
                    for (int sy = -1; sy <= 1; sy += 2) {
                        drawMirroredTick(ctx, cx, cy,
                                sx * inner, sy * inner, sx * rad, sy * rad,
                                thick, cGlow, cMain);
                    }
                }
            }
        }
        ctx.endAdditiveMeshBatch();
    }

    private static void drawMirroredTick(
            PulseDrawContext ctx, float cx, float cy,
            float dx0, float dy0, float dx1, float dy1,
            float thick, int glowCol, int mainCol
    ) {
        ctx.drawLine(cx + dx0, cy + dy0, cx + dx1, cy + dy1, thick * 2.2f, glowCol);
        ctx.drawLine(cx + dx0, cy + dy0, cx + dx1, cy + dy1, thick, mainCol);
    }
}
