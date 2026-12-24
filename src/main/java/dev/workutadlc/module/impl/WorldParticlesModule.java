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
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Render module (Rockstar World particles + Fireflies unified):
 * depth-tested 3D Cubes, Crystals, Stars, Sakura, Snowflakes, Orbs, Embers, Hearts & Fireflies
 * drifting in true 3D world space with bloom halos, velocity-based trails & smooth fade lifecycle.
 */
public final class WorldParticlesModule extends Module {
    private static final class AmbientParticle {
        double x, y, z;
        double vx, vy, vz;
        double dvx, dvy, dvz;
        float phase;
        float age;
        float maxAge;
        float rotX, rotY, rotZ;
        float spinX, spinY, spinZ;
        float scale;
        float colorMix;
    }

    private final ModeSetting style = addSetting(new ModeSetting(
            "Style", "Ambient 3D particle geometry",
            List.of("Cubes", "Crystals", "Stars", "Sakura", "Snow", "Orbs", "Embers", "Hearts", "Fireflies"), "Cubes"
    ));
    private final NumberSetting amount = addSetting(new NumberSetting(
            "Amount", "Number of floating 3D world particles", 20.0, 140.0, 5.0, 65.0, ""
    ));
    private final NumberSetting range = addSetting(new NumberSetting(
            "Range", "Spawn sphere radius around player", 6.0, 24.0, 1.0, 14.0, "m"
    ));
    private final NumberSetting size = addSetting(new NumberSetting(
            "Size", "Particle size multiplier", 0.5, 2.0, 0.1, 1.0, "x"
    ));
    private final NumberSetting speed = addSetting(new NumberSetting(
            "Speed", "Motion & rotation speed multiplier", 0.3, 2.0, 0.1, 0.9, "x"
    ));
    private final BooleanSetting glow = addSetting(new BooleanSetting(
            "Glow", "Render luminous additive bloom core on particles", true
    ));
    private final BooleanSetting themeSync = addSetting(new BooleanSetting(
            "Theme Sync", "Tint particles using Material You theme colors", true
    ));

    private final List<AmbientParticle> particles = new ArrayList<>();
    private ClientLevel lastLevel;
    private Vec3 lastPlayerPos;
    private final Vector3f camRight = new Vector3f();
    private final Vector3f camUp = new Vector3f();
    private final Quaternionf rotQuat = new Quaternionf();

    public WorldParticlesModule() {
        super("world_particles", "WorldParticles",
                "3D Rockstar-style Cubes, Crystals, Stars, Sakura, Snow, Orbs & Fireflies in world space",
                Category.RENDER, Bind.NONE, false);
    }

    @Override
    protected void onDisable() {
        lastLevel = null;
        lastPlayerPos = null;
    }

    @Override
    public void onTick(Minecraft mc) {
        if (mc.level != lastLevel) {
            particles.clear();
            lastLevel = mc.level;
            lastPlayerPos = null;
        }
    }

    @Override
    public void onWorldRender(WorldRender3D.Context ctx) {
        float alpha = Mth.clamp(getToggleAnim().getValue(), 0.0f, 1.0f);
        if (!isEnabled() && alpha <= 0.02f) {
            particles.clear();
            return;
        }
        if (alpha <= 0.02f) {
            return;
        }
        Minecraft mc = ctx.mc();
        Vec3 playerPos = mc.player.position();
        if (lastLevel != ctx.level() || (lastPlayerPos != null && playerPos.distanceToSqr(lastPlayerPos) > 1024.0)) {
            particles.clear();
        }
        lastLevel = ctx.level();
        lastPlayerPos = playerPos;

        int target = HardwareProfile.getInstance().scaleParticles(amount.getInt(), 12);
        double rad = range.get();
        double spd = speed.get();
        String curStyle = style.get();
        ThreadLocalRandom rng = ThreadLocalRandom.current();

        while (particles.size() < target) {
            AmbientParticle p = new AmbientParticle();
            respawn(p, playerPos, rad, curStyle, rng);
            // Stagger initial ages so particles don't all fade together
            p.age = rng.nextFloat() * p.maxAge * 0.65f;
            particles.add(p);
        }
        while (particles.size() > target) {
            particles.removeLast();
        }

        float dt = ctx.dt();
        double maxDistSq = (rad * 1.45) * (rad * 1.45);
        boolean isFirefly = "Fireflies".equals(curStyle);
        for (int i = 0; i < particles.size(); i++) {
            AmbientParticle p = particles.get(i);
            double waveX = Math.sin(p.phase * (isFirefly ? 1.7 : 1.0)) * (isFirefly ? 0.25 : 0.16);
            double waveY = isFirefly ? Math.cos(p.phase * 1.3) * 0.14 : 0.0;
            double waveZ = Math.cos(p.phase * (isFirefly ? 1.5 : 0.85)) * (isFirefly ? 0.25 : 0.16);
            p.dvx = (p.vx + waveX) * spd;
            p.dvy = (p.vy + waveY) * spd;
            p.dvz = (p.vz + waveZ) * spd;
            p.x += p.dvx * dt;
            p.y += p.dvy * dt;
            p.z += p.dvz * dt;
            p.phase += dt * (isFirefly ? 1.6f : 1.4f);
            p.age += dt;
            p.rotX += p.spinX * (float) spd * dt;
            p.rotY += p.spinY * (float) spd * dt;
            p.rotZ += p.spinZ * (float) spd * dt;

            double dx = p.x - playerPos.x;
            double dy = p.y - playerPos.y;
            double dz = p.z - playerPos.z;
            if (p.age >= p.maxAge || dx * dx + dy * dy + dz * dz > maxDistSq || dy < -5.0 || dy > rad * 1.15) {
                respawn(p, playerPos, rad, curStyle, rng);
            }
        }

        M3ColorScheme scheme = M3ThemeManager.getInstance().getScheme();
        double cx = ctx.camX(), cy = ctx.camY(), cz = ctx.camZ();
        float userSize = size.getFloat();
        boolean doGlow = glow.get() && HardwareProfile.getInstance().allowHeavyGlow();
        boolean useTheme = themeSync.get();
        ctx.fillCameraBasis(camRight, camUp);
        float rx = camRight.x, ry = camRight.y, rz = camRight.z;
        float ux = camUp.x, uy = camUp.y, uz = camUp.z;

        if ("Cubes".equals(curStyle)) {
            ctx.collector().submitCustomGeometry(ctx.poseStack(), RenderTypes.linesTranslucentNoDepthWrite(), (pose, vc) -> {
                for (int i = 0; i < particles.size(); i++) {
                    AmbientParticle p = particles.get(i);
                    float lifeFade = lifecycleFade(p, playerPos, rad);
                    if (lifeFade <= 0.04f) continue;
                    int col = ColorUtil.scaleAlpha(pickColor(scheme, curStyle, useTheme, p.colorMix), 0.90f * alpha * lifeFade);
                    rotQuat.identity().rotateXYZ(p.rotX, p.rotY, p.rotZ);
                    Draw3D.emitRotatedWireCube(pose, vc,
                            (float) (p.x - cx), (float) (p.y - cy), (float) (p.z - cz),
                            0.14f * p.scale * userSize, rotQuat, col, 1.35f, true);
                }
            });
            if (doGlow) {
                emitBillboardPass(ctx, playerPos, rad, alpha, userSize, scheme, curStyle, useTheme, Draw3D.BLOOM_TEX, 0.30f, 0.42f);
            }
        } else if ("Crystals".equals(curStyle)) {
            ctx.collector().submitCustomGeometry(ctx.poseStack(), RenderTypes.debugQuads(), (pose, vc) -> {
                for (int i = 0; i < particles.size(); i++) {
                    AmbientParticle p = particles.get(i);
                    float lifeFade = lifecycleFade(p, playerPos, rad);
                    if (lifeFade <= 0.04f) continue;
                    int col = ColorUtil.scaleAlpha(pickColor(scheme, curStyle, useTheme, p.colorMix), 0.88f * alpha * lifeFade);
                    rotQuat.identity().rotateXYZ(p.rotX, p.rotY, p.rotZ);
                    float s = 0.14f * p.scale * userSize;
                    Draw3D.emitOctahedronCrystal(pose, vc,
                            (float) (p.x - cx), (float) (p.y - cy), (float) (p.z - cz),
                            rotQuat, s * 0.65f, s * 1.45f, col);
                }
            });
            if (doGlow) {
                emitBillboardPass(ctx, playerPos, rad, alpha, userSize, scheme, curStyle, useTheme, Draw3D.BLOOM_TEX, 0.28f, 0.40f);
            }
        } else if ("Stars".equals(curStyle)) {
            emitBillboardPass(ctx, playerPos, rad, alpha, userSize, scheme, curStyle, useTheme, Draw3D.STAR_TEX, 0.22f, 0.92f);
            if (doGlow) {
                emitBillboardPass(ctx, playerPos, rad, alpha, userSize, scheme, curStyle, useTheme, Draw3D.BLOOM_TEX, 0.34f, 0.35f);
            }
        } else if ("Snow".equals(curStyle)) {
            emitBillboardPass(ctx, playerPos, rad, alpha, userSize, scheme, curStyle, useTheme, Draw3D.SNOWFLAKE_TEX, 0.20f, 0.90f);
        } else if ("Hearts".equals(curStyle)) {
            emitBillboardPass(ctx, playerPos, rad, alpha, userSize, scheme, curStyle, useTheme, Draw3D.BLOOM_TEX, 0.26f, 0.42f);
            ctx.collector().submitCustomGeometry(ctx.poseStack(), Draw3D.worldAdditive(), (pose, vc) -> {
                for (int i = 0; i < particles.size(); i++) {
                    AmbientParticle p = particles.get(i);
                    float lifeFade = lifecycleFade(p, playerPos, rad);
                    if (lifeFade <= 0.04f) continue;
                    float px = (float) (p.x - cx), py = (float) (p.y - cy), pz = (float) (p.z - cz);
                    float r = 0.095f * p.scale * userSize;
                    int col = ColorUtil.scaleAlpha(pickColor(scheme, curStyle, useTheme, p.colorMix), 0.90f * alpha * lifeFade);
                    Draw3D.emitQuad(pose, vc,
                            px - rx * r * 0.9f + ux * r * 0.35f, py - ry * r * 0.9f + uy * r * 0.35f, pz - rz * r * 0.9f + uz * r * 0.35f, col,
                            px + ux * r * 0.85f, py + uy * r * 0.85f, pz + uz * r * 0.85f, col,
                            px + rx * r * 0.9f + ux * r * 0.35f, py + ry * r * 0.9f + uy * r * 0.35f, pz + rz * r * 0.9f + uz * r * 0.35f, col,
                            px - ux * r * 1.0f, py - uy * r * 1.0f, pz - uz * r * 1.0f, col);
                }
            });
        } else {
            // Sakura, Orbs, Embers, Fireflies
            float coreScale = isFirefly ? 0.22f : ("Orbs".equals(curStyle) ? 0.24f : 0.19f);
            emitBillboardPass(ctx, playerPos, rad, alpha, userSize, scheme, curStyle, useTheme, Draw3D.BLOOM_TEX, coreScale, 0.90f);
            if (doGlow) {
                emitBillboardPass(ctx, playerPos, rad, alpha, userSize, scheme, curStyle, useTheme, Draw3D.BLOOM_TEX, coreScale * 1.8f, 0.28f);
            }
            // FPS-independent velocity-based luminous trails for Fireflies & Embers
            if (doGlow && (isFirefly || "Embers".equals(curStyle))) {
                ctx.collector().submitCustomGeometry(ctx.poseStack(), Draw3D.worldAdditive(), (pose, vc) -> {
                    for (int i = 0; i < particles.size(); i++) {
                        AmbientParticle p = particles.get(i);
                        float lifeFade = lifecycleFade(p, playerPos, rad);
                        if (lifeFade <= 0.04f) continue;
                        int c = pickColor(scheme, curStyle, useTheme, p.colorMix);
                        float fx = (float) (p.x - cx), fy = (float) (p.y - cy), fz = (float) (p.z - cz);
                        float tx = (float) (p.x - p.dvx * 0.22 - cx);
                        float ty = (float) (p.y - p.dvy * 0.22 - cy);
                        float tz = (float) (p.z - p.dvz * 0.22 - cz);
                        Draw3D.emitBeamRibbon(pose, vc, tx, ty, tz, fx, fy, fz,
                                0.008f * userSize, 0.035f * p.scale * userSize,
                                ColorUtil.withAlpha(c, 0), ColorUtil.scaleAlpha(c, 0.68f * alpha * lifeFade));
                    }
                });
            }
        }
    }

    private void emitBillboardPass(
            WorldRender3D.Context ctx, Vec3 playerPos, double rad, float alpha, float userSize,
            M3ColorScheme scheme, String style, boolean useTheme,
            Identifier tex, float radiusBase, float opacityMul
    ) {
        double cx = ctx.camX(), cy = ctx.camY(), cz = ctx.camZ();
        float rx = camRight.x, ry = camRight.y, rz = camRight.z;
        float ux = camUp.x, uy = camUp.y, uz = camUp.z;
        boolean spinTex = tex == Draw3D.STAR_TEX || tex == Draw3D.SNOWFLAKE_TEX;
        boolean isFirefly = "Fireflies".equals(style);

        ctx.collector().submitCustomGeometry(ctx.poseStack(), Draw3D.worldBillboard(tex), (pose, vc) -> {
            for (int i = 0; i < particles.size(); i++) {
                AmbientParticle p = particles.get(i);
                float lifeFade = lifecycleFade(p, playerPos, rad);
                if (lifeFade <= 0.04f) continue;
                float twinkle = isFirefly
                        ? (0.65f + 0.35f * (float) Math.sin(p.phase * 3.1f))
                        : (0.72f + 0.28f * (float) Math.sin(p.phase * 2.2f));
                int col = ColorUtil.scaleAlpha(pickColor(scheme, style, useTheme, p.colorMix),
                        opacityMul * twinkle * lifeFade * alpha);
                float r = radiusBase * p.scale * userSize * (isFirefly ? (0.85f + 0.2f * twinkle) : 1.0f);
                Draw3D.emitBillboard(pose, vc,
                        (float) (p.x - cx), (float) (p.y - cy), (float) (p.z - cz),
                        rx, ry, rz, ux, uy, uz, r, col, spinTex ? p.rotZ : 0.0f);
            }
        });
    }

    private static float lifecycleFade(AmbientParticle p, Vec3 playerPos, double rad) {
        double dx = p.x - playerPos.x;
        double dy = p.y - playerPos.y;
        double dz = p.z - playerPos.z;
        double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
        float distFade = Mth.clamp(1.0f - (float) (dist / (rad * 1.25)), 0.0f, 1.0f);
        float spawnIn = Mth.clamp(p.age / 0.45f, 0.0f, 1.0f);
        float despawnOut = Mth.clamp((p.maxAge - p.age) / 0.65f, 0.0f, 1.0f);
        return distFade * spawnIn * despawnOut;
    }

    private static int pickColor(M3ColorScheme scheme, String style, boolean useTheme, float mix) {
        if (useTheme) {
            return ColorUtil.lerp(scheme.primary(), scheme.tertiary(), mix);
        }
        return switch (style) {
            case "Sakura" -> ColorUtil.lerp(0xFFFBCFE8, 0xFFF472B6, mix);
            case "Snow" -> ColorUtil.lerp(0xFFFFFFFF, 0xFFBAE6FD, mix * 0.5f);
            case "Hearts" -> ColorUtil.lerp(0xFFFB7185, 0xFFE11D48, mix);
            case "Embers" -> ColorUtil.lerp(0xFFFDE047, 0xFFFF6D00, mix);
            case "Fireflies" -> ColorUtil.lerp(0xFFA3E635, 0xFFFACC15, mix);
            default -> ColorUtil.lerp(scheme.primary(), scheme.tertiary(), mix);
        };
    }

    private static void respawn(AmbientParticle p, Vec3 center, double radius, String style, ThreadLocalRandom rng) {
        double angle = rng.nextDouble(0.0, Math.PI * 2.0);
        double dist = radius * Math.sqrt(rng.nextDouble(0.05, 1.0));
        p.x = center.x + Math.cos(angle) * dist;
        p.z = center.z + Math.sin(angle) * dist;
        if ("Snow".equals(style) || "Sakura".equals(style)) {
            p.y = center.y + rng.nextDouble(2.0, radius * 0.95);
            p.vx = rng.nextDouble(-0.42, 0.42);
            p.vy = -rng.nextDouble(0.55, 1.25);
            p.vz = rng.nextDouble(-0.42, 0.42);
        } else if ("Embers".equals(style)) {
            p.y = center.y + rng.nextDouble(-1.5, radius * 0.45);
            p.vx = rng.nextDouble(-0.35, 0.35);
            p.vy = rng.nextDouble(0.55, 1.35);
            p.vz = rng.nextDouble(-0.35, 0.35);
        } else if ("Fireflies".equals(style)) {
            p.y = center.y + rng.nextDouble(-1.2, radius * 0.8);
            p.vx = rng.nextDouble(-0.45, 0.45);
            p.vy = rng.nextDouble(-0.18, 0.28);
            p.vz = rng.nextDouble(-0.45, 0.45);
        } else {
            p.y = center.y + rng.nextDouble(-1.5, radius * 0.85);
            p.vx = rng.nextDouble(-0.38, 0.38);
            p.vy = rng.nextDouble(-0.14, 0.26);
            p.vz = rng.nextDouble(-0.38, 0.38);
        }
        p.dvx = p.vx;
        p.dvy = p.vy;
        p.dvz = p.vz;
        p.phase = rng.nextFloat() * 6.283f;
        p.age = 0.0f;
        p.maxAge = (float) rng.nextDouble(4.5, 9.5);
        p.rotX = rng.nextFloat() * 6.283f;
        p.rotY = rng.nextFloat() * 6.283f;
        p.rotZ = rng.nextFloat() * 6.283f;
        p.spinX = (float) rng.nextDouble(-1.6, 1.6);
        p.spinY = (float) rng.nextDouble(-1.8, 1.8);
        p.spinZ = (float) rng.nextDouble(-1.6, 1.6);
        p.scale = (float) rng.nextDouble(0.75, 1.35);
        p.colorMix = rng.nextFloat();
    }
}
