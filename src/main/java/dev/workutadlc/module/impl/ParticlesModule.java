package dev.workutadlc.module.impl;

import dev.workutadlc.bind.Bind;
import dev.workutadlc.module.Category;
import dev.workutadlc.module.Module;
import dev.workutadlc.module.setting.ModeSetting;
import dev.workutadlc.module.setting.MultiSelectSetting;
import dev.workutadlc.module.setting.NumberSetting;
import dev.workutadlc.render.ColorUtil;
import dev.workutadlc.render.GlowBatchRenderState;
import dev.workutadlc.render.HardwareProfile;
import dev.workutadlc.render.PulseDrawContext;
import dev.workutadlc.render.WorldProjection;
import dev.workutadlc.theme.M3ColorScheme;
import dev.workutadlc.theme.M3ThemeManager;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import java.util.Iterator;
import java.util.LinkedList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Render module: 10-shape Material You particle system with hit bursts, ambient fireflies, movement trails, and block bounce.
 */
public final class ParticlesModule extends Module {
    private static final String[] CONCRETE_SHAPES = {
            "Orbs", "Stars", "Hearts", "Lightning", "Snowflakes", "Sakura", "Diamonds", "Rings", "Swirls"
    };

    private static final class WorldParticle {
        double x, y, z;
        double vx, vy, vz;
        final long createdAtMs;
        final long lifeMs;
        final int accentSlot;
        final int shapeIndex;
        final float rotation;
        final float spinSpeed;
        final boolean affectedByGravity;

        WorldParticle(double x, double y, double z, double vx, double vy, double vz,
                      long lifeMs, int accentSlot, int shapeIndex, float rotation, float spinSpeed, boolean gravity) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.vx = vx;
            this.vy = vy;
            this.vz = vz;
            this.createdAtMs = System.currentTimeMillis();
            this.lifeMs = lifeMs;
            this.accentSlot = accentSlot;
            this.shapeIndex = shapeIndex;
            this.rotation = rotation;
            this.spinSpeed = spinSpeed;
            this.affectedByGravity = gravity;
        }
    }

    private final ModeSetting shape = addSetting(new ModeSetting(
            "Shape", "Particle silhouette",
            List.of("Mixed", "Orbs", "Stars", "Hearts", "Lightning", "Snowflakes", "Sakura", "Diamonds", "Rings", "Swirls"),
            "Mixed"
    ));
    private final NumberSetting particleSize = addSetting(new NumberSetting(
            "Size", "Particle visual size multiplier", 0.6, 2.0, 0.1, 1.0, "x"
    ));
    private final NumberSetting count = addSetting(new NumberSetting(
            "Count", "Particle count & max active particle limit", 10.0, 250.0, 5.0, 50.0, ""
    ));
    private final MultiSelectSetting effects = addSetting(new MultiSelectSetting(
            "Effects", "Select active particle behaviors and visual effects",
            List.of("Hit Burst", "Ambient", "Move Trail", "Gravity", "Bounce", "Glow"),
            Set.of("Hit Burst", "Ambient", "Gravity", "Bounce", "Glow")
    ));
    private final NumberSetting hitCount = addSetting(new NumberSetting(
            "Hit Count", "Particles spawned per hit", 2.0, 60.0, 2.0, 16.0, ""
    ), () -> effects.isSelected("Hit Burst"));

    private record ProjP(float x, float y, float r, float rot, String shape, int col, int hiCol, float alpha) {
    }

    private final List<WorldParticle> particles = new LinkedList<>();
    private final List<ProjP> drawListBuf = new java.util.ArrayList<>(128);
    private int trailCounter = 0;

    public ParticlesModule() {
        super("particles", "Particles", "10-shape Material You hit bursts, fireflies & move sparkles",
                Category.RENDER, Bind.NONE, false);
    }

    public ModeSetting getShapeSetting() {
        return shape;
    }

    public NumberSetting getCountSetting() {
        return count;
    }

    public int getMaxParticleLimit() {
        return Math.max(count.getInt(), hitCount.getInt());
    }

    @Override
    protected void onDisable() {
        synchronized (particles) {
            particles.clear();
        }
    }

    public void onAttack(Player attacker, Entity target) {
        if (!isEnabled() || !effects.isSelected("Hit Burst") || target == null) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player != attacker) {
            return;
        }
        double cx = target.getX();
        double cy = target.getY() + target.getBbHeight() * 0.55;
        double cz = target.getZ();
        ThreadLocalRandom rng = ThreadLocalRandom.current();
        int count = hitCount.getInt();

        synchronized (particles) {
            for (int i = 0; i < count; i++) {
                double ang = rng.nextDouble(0.0, Math.PI * 2.0);
                double spd = rng.nextDouble(1.4, 3.8);
                double vy = rng.nextDouble(0.7, 3.0);
                particles.add(new WorldParticle(
                        cx, cy, cz,
                        Math.cos(ang) * spd, vy, Math.sin(ang) * spd,
                        rng.nextLong(700L, 1250L),
                        i % 3,
                        rng.nextInt(CONCRETE_SHAPES.length),
                        (float) rng.nextDouble(0.0, Math.PI * 2.0),
                        (float) rng.nextDouble(-2.5, 2.5),
                        effects.isSelected("Gravity")
                ));
            }
            trimLimit();
        }
    }

    @Override
    public void onTick(Minecraft mc) {
        if (mc == null || mc.player == null || mc.level == null) {
            synchronized (particles) {
                particles.clear();
            }
            return;
        }
        ThreadLocalRandom rng = ThreadLocalRandom.current();
        synchronized (particles) {
            int limit = getMaxParticleLimit();
            if (effects.isSelected("Ambient")) {
                long fireflies = 0L;
                for (WorldParticle p : particles) {
                    if (!p.affectedByGravity) {
                        fireflies++;
                    }
                }
                int targetAmbient = count.getInt();
                while (fireflies < targetAmbient && particles.size() < limit) {
                    double dx = rng.nextDouble(-11.0, 11.0);
                    double dy = rng.nextDouble(-1.2, 5.5);
                    double dz = rng.nextDouble(-11.0, 11.0);
                    particles.add(new WorldParticle(
                            mc.player.getX() + dx, mc.player.getY() + dy, mc.player.getZ() + dz,
                            rng.nextDouble(-0.35, 0.35), rng.nextDouble(0.06, 0.28), rng.nextDouble(-0.35, 0.35),
                            rng.nextLong(2200L, 4200L),
                            rng.nextInt(3),
                            rng.nextInt(CONCRETE_SHAPES.length),
                            (float) rng.nextDouble(0.0, Math.PI * 2.0),
                            (float) rng.nextDouble(-1.2, 1.2),
                            false
                    ));
                    fireflies++;
                }
            }

            if (effects.isSelected("Move Trail") && (mc.player.isSprinting() || !mc.player.onGround())) {
                trailCounter++;
                if (trailCounter % 2 == 0) {
                    int trailBurst = Math.max(1, count.getInt() / 60);
                    for (int i = 0; i < trailBurst; i++) {
                        particles.add(new WorldParticle(
                                mc.player.getX() + rng.nextDouble(-0.3, 0.3),
                                mc.player.getY() + 0.12,
                                mc.player.getZ() + rng.nextDouble(-0.3, 0.3),
                                rng.nextDouble(-0.3, 0.3), rng.nextDouble(0.15, 0.55), rng.nextDouble(-0.3, 0.3),
                                rng.nextLong(550L, 900L),
                                rng.nextInt(3),
                                rng.nextInt(CONCRETE_SHAPES.length),
                                (float) rng.nextDouble(0.0, Math.PI * 2.0),
                                (float) rng.nextDouble(-2.0, 2.0),
                                false
                        ));
                    }
                }
            }
            trimLimit();
        }
    }

    private void trimLimit() {
        int limit = HardwareProfile.getInstance().scaleParticles(getMaxParticleLimit(), 16);
        while (particles.size() > limit) {
            particles.removeFirst();
        }
    }

    private final BlockPos.MutableBlockPos mutableBlockPos = new BlockPos.MutableBlockPos();

    @Override
    public void onHudRender(PulseDrawContext ctx, DeltaTracker deltaTracker, float dt) {
        if (!isEnabled()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.gameRenderer == null || mc.gui.screen() != null || mc.level == null) {
            return;
        }

        Vec3 camPos = ctx.getCameraPos();
        Matrix4f viewProj = ctx.getViewProjMatrix();
        float lw = ctx.getLogicalWidth();
        float lh = ctx.getLogicalHeight();
        M3ColorScheme scheme = M3ThemeManager.getInstance().getScheme();
        long now = System.currentTimeMillis();
        float modAlpha = Math.max(0.0f, Math.min(1.0f, getToggleAnim().getValue()));
        String selected = shape.get();
        boolean mixed = selected.equals("Mixed");
        float userScale = particleSize.getFloat();

        synchronized (particles) {
            if (particles.isEmpty()) {
                return;
            }

            boolean doGlow = effects.isSelected("Glow") && HardwareProfile.getInstance().allowHeavyGlow();
            drawListBuf.clear();
            List<ProjP> drawList = drawListBuf;

            Iterator<WorldParticle> it = particles.iterator();
            while (it.hasNext()) {
                WorldParticle p = it.next();
                long age = now - p.createdAtMs;
                if (age >= p.lifeMs) {
                    it.remove();
                    continue;
                }
                double phase = p.createdAtMs*.014 + age*.0024;
                double sway = p.affectedByGravity ? 0 : .16;
                double nextX = p.x + (p.vx + sway*Math.sin(phase)) * dt;
                double nextY = p.y + p.vy * dt;
                double nextZ = p.z + (p.vz + sway*Math.cos(phase)) * dt;

                if (p.affectedByGravity && effects.isSelected("Bounce")) {
                    mutableBlockPos.set(Mth.floor(nextX), Mth.floor(nextY), Mth.floor(nextZ));
                    if (p.vy < 0 && !mc.level.getBlockState(mutableBlockPos).getCollisionShape(mc.level, mutableBlockPos).isEmpty()) {
                        p.vy = Math.abs(p.vy) * 0.55;
                        p.vx *= 0.80;
                        p.vz *= 0.80;
                        nextY = p.y;
                    }
                }
                p.x = nextX;
                p.y = nextY;
                p.z = nextZ;

                if (p.affectedByGravity) {
                    p.vy -= 5.8 * dt;
                    double drag = Math.exp(-1.8 * dt);
                    p.vx *= drag;
                    p.vz *= drag;
                }

                WorldProjection.Projected proj = WorldProjection.project(p.x, p.y, p.z, camPos, viewProj, lw, lh);
                if (!WorldProjection.isOnScreen(proj, lw, lh, 36f)) {
                    continue;
                }

                float lifeRatio = age / (float) p.lifeMs;
                float fade = lifeRatio < 0.14f
                        ? lifeRatio / 0.14f
                        : (1.0f - (lifeRatio - 0.14f) / 0.86f);
                float alpha = Math.max(0.0f, Math.min(1.0f, fade * modAlpha));
                if (alpha <= 0.02f) {
                    continue;
                }
                int col = switch (p.accentSlot) {
                    case 1 -> scheme.tertiary();
                    case 2 -> scheme.secondary();
                    default -> scheme.primary();
                };

                float r = WorldProjection.perspectiveSize(proj.distance(), 3.6f * userScale, 1.4f, 8.0f) * (0.6f + 0.4f * fade);
                float rot = p.rotation + (age / 1000.0f) * p.spinSpeed;
                String drawShape = mixed ? CONCRETE_SHAPES[p.shapeIndex] : selected;
                drawList.add(new ProjP(proj.x(), proj.y(), r, rot, drawShape, col, scheme.onPrimary(), alpha));
            }

            if (drawList.isEmpty()) {
                return;
            }

            // Pass 1: 100% per-pixel GPU-anti-aliased glow & SDF shapes (1 batched draw call!)
            ctx.beginGlowBatch();
            for (int i = 0, n = drawList.size(); i < n; i++) {
                ProjP dp = drawList.get(i);
                float glowAlpha = dp.alpha();
                if (doGlow && !"Orbs".equals(dp.shape())) {
                    ctx.drawGlowOrb(dp.x(), dp.y(), dp.r() * 2.25f,
                            ColorUtil.scaleAlpha(dp.col(), 0.28f * glowAlpha), 1.8f);
                }
                switch (dp.shape()) {
                    case "Stars" -> ctx.drawGlowSpriteRotated(dp.x(), dp.y(), dp.r() * 1.95f, dp.r() * 1.95f, dp.rot(),
                            ColorUtil.scaleAlpha(dp.col(), 0.92f * glowAlpha), GlowBatchRenderState.MODE_STAR, 1.6f);
                    case "Hearts" -> ctx.drawGlowSpriteRotated(dp.x(), dp.y(), dp.r() * 1.65f, dp.r() * 1.65f, 0.0f,
                            ColorUtil.scaleAlpha(dp.col(), 0.92f * glowAlpha), GlowBatchRenderState.MODE_HEART, 1.5f);
                    case "Snowflakes" -> ctx.drawGlowSpriteRotated(dp.x(), dp.y(), dp.r() * 1.80f, dp.r() * 1.80f, dp.rot(),
                            ColorUtil.scaleAlpha(dp.col(), 0.92f * glowAlpha), GlowBatchRenderState.MODE_SNOWFLAKE, 1.6f);
                    case "Sakura" -> ctx.drawGlowSpriteRotated(dp.x(), dp.y(), dp.r() * 1.65f, dp.r() * 1.65f, dp.rot(),
                            ColorUtil.scaleAlpha(dp.col(), 0.92f * glowAlpha), GlowBatchRenderState.MODE_SAKURA, 1.5f);
                    case "Diamonds" -> ctx.drawGlowSpriteRotated(dp.x(), dp.y(), dp.r() * 1.45f, dp.r() * 1.75f, dp.rot(),
                            ColorUtil.scaleAlpha(dp.col(), 0.92f * glowAlpha), GlowBatchRenderState.MODE_DIAMOND, 1.7f);
                    case "Rings" -> ctx.drawGlowSpriteRotated(dp.x(), dp.y(), dp.r() * 1.55f, dp.r() * 1.55f, 0.0f,
                            ColorUtil.scaleAlpha(dp.col(), 0.92f * glowAlpha), GlowBatchRenderState.MODE_RING, 1.9f);
                    case "Swirls" -> ctx.drawGlowSpriteRotated(dp.x(), dp.y(), dp.r() * 1.60f, dp.r() * 1.60f, dp.rot(),
                            ColorUtil.scaleAlpha(dp.col(), 0.92f * glowAlpha), GlowBatchRenderState.MODE_SWIRL, 1.8f);
                    case "Lightning" -> ctx.drawGlowOrb(dp.x(), dp.y(), dp.r() * 1.8f,
                            ColorUtil.scaleAlpha(dp.col(), 0.55f * glowAlpha), 2.0f);
                    default -> ctx.drawGlowOrb(dp.x(), dp.y(), dp.r() * (doGlow ? 2.1f : 1.35f),
                            ColorUtil.scaleAlpha(dp.col(), 0.85f * glowAlpha), 2.2f);
                }
            }
            ctx.endGlowBatch();

            // Pass 2: Smooth GPU-SDF lightning bolts (only when Lightning shape is spawned)
            boolean hasLightning = false;
            for (int i = 0, n = drawList.size(); i < n; i++) {
                if ("Lightning".equals(drawList.get(i).shape())) {
                    hasLightning = true;
                    break;
                }
            }
            if (hasLightning) {
                ctx.beginSdfBatch();
                for (int i = 0, n = drawList.size(); i < n; i++) {
                    ProjP dp = drawList.get(i);
                    if (!"Lightning".equals(dp.shape())) continue;
                    float x = dp.x(), y = dp.y(), r = dp.r();
                    float t = Math.max(1.1f, r * 0.34f);
                    int main = ColorUtil.scaleAlpha(dp.col(), 0.94f * dp.alpha());
                    int hi = ColorUtil.scaleAlpha(dp.hiCol(), 0.88f * dp.alpha());
                    ctx.drawLine(x + r * 0.30f, y - r * 1.15f, x - r * 0.45f, y + r * 0.05f, t, main);
                    ctx.drawLine(x - r * 0.45f, y + r * 0.05f, x + r * 0.30f, y + r * 0.05f, t, main);
                    ctx.drawLine(x + r * 0.30f, y + r * 0.05f, x - r * 0.30f, y + r * 1.15f, t, hi);
                }
                ctx.endSdfBatch();
            }
        }
    }
}
