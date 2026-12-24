package dev.workutadlc.module.impl;

import dev.workutadlc.bind.Bind;
import dev.workutadlc.gui.PulseLocalization;
import dev.workutadlc.module.Category;
import dev.workutadlc.module.Module;
import dev.workutadlc.module.setting.BooleanSetting;
import dev.workutadlc.module.setting.MultiSelectSetting;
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
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.entity.projectile.arrow.ThrownTrident;
import net.minecraft.world.entity.projectile.hurtingprojectile.Fireball;
import net.minecraft.world.entity.projectile.hurtingprojectile.windcharge.AbstractWindCharge;
import net.minecraft.world.entity.projectile.throwableitemprojectile.AbstractThrownPotion;
import net.minecraft.world.entity.projectile.throwableitemprojectile.Snowball;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownEgg;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownEnderpearl;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Render module (unified Trajectory + Predictions):
 * 1) Depth-tested 3D glowing spline & landing ring for held bows, crossbows, tridents, pearls, potions & wind charges
 *    (with vanilla -20° potion/XP pitch offset, velocity inheritance, and single-pass world+HUD caching).
 * 2) Tick-simulated 3D arcs, landing rings, owner tags, ETA & self-danger alerts for in-flight projectiles.
 */
public final class TrajectoriesModule extends Module {
    public record ProjectileSpec(float speed, double gravity, double drag, boolean splashPotion, float pitchOffsetDeg) {
    }

    private record SimulationResult(
            Vec3 eye, List<Vec3> path, Vec3 landing,
            float nx, float ny, float nz, boolean splashPotion, Entity hitEntity
    ) {
    }

    private record PredictedFlight(
            int entityId,
            String ruName,
            String enName,
            String ownerName,
            List<Vec3> path,
            Vec3 impact,
            float nx, float ny, float nz,
            int impactTicks,
            boolean dangerToSelf,
            boolean splashPotion,
            int accentType
    ) {
    }

    private static final class TrackedProjectile {
        Vec3 smoothedImpact;
        String resolvedOwner = "";
        long lastSeenMs;
    }

    private final MultiSelectSetting elements = addSetting(new MultiSelectSetting(
            "Elements", "Select Trajectories visual markers and bloom",
            List.of("Show Landing", "Show Distance", "Potion Radius", "Glow"),
            Set.of("Show Landing", "Show Distance", "Potion Radius", "Glow")
    ));
    private final BooleanSetting incoming = addSetting(new BooleanSetting(
            "Incoming", "Predict landing points of flying projectiles", true
    ));
    private final MultiSelectSetting projectiles = addSetting(new MultiSelectSetting(
            "Projectiles", "Select which airborne projectiles to predict",
            List.of("Pearls", "Potions", "Arrows", "Wind Charges"),
            Set.of("Pearls", "Potions", "Arrows", "Wind Charges")
    ));
    private final BooleanSetting showTimer = addSetting(new BooleanSetting(
            "Show Timer", "Display owner, estimated seconds & threat alert", true
    ));

    private final Vector3f camRight = new Vector3f();
    private final Vector3f camUp = new Vector3f();
    private final List<PredictedFlight> flightsCache = new ArrayList<>(16);
    private final Map<Integer, TrackedProjectile> tracked = new HashMap<>();
    private SimulationResult lastSim;
    private ClientLevel lastLevel;

    // Reusable scratch buffers to eliminate per-frame heap allocations
    private float[] scratchXs = new float[144];
    private float[] scratchYs = new float[144];
    private float[] scratchZs = new float[144];
    private float[] scratchHws = new float[144];
    private int[] scratchBodyCols = new int[144];
    private int[] scratchCoreCols = new int[144];

    public TrajectoriesModule() {
        super("trajectories", "Trajectories",
                "3D predictor for held throwables & incoming Pearls, Potions, Arrows & Wind Charges",
                Category.RENDER, Bind.NONE, false);
    }

    @Override
    protected void onDisable() {
        flightsCache.clear();
        tracked.clear();
        lastSim = null;
        lastLevel = null;
    }

    private void ensureScratchCapacity(int n) {
        if (scratchXs.length < n) {
            int cap = Math.max(n, 160);
            scratchXs = new float[cap];
            scratchYs = new float[cap];
            scratchZs = new float[cap];
            scratchHws = new float[cap];
            scratchBodyCols = new int[cap];
            scratchCoreCols = new int[cap];
        }
    }

    public static Vec3 stepProjectileVelocity(Vec3 vel, double drag, double gravity) {
        return new Vec3(vel.x * drag, vel.y * drag - gravity, vel.z * drag);
    }

    public static Vec3 computeInitialThrowVelocity(float yawDeg, float pitchDeg, ProjectileSpec spec, Vec3 shooterVel, boolean shooterOnGround) {
        float adjustedPitch = pitchDeg + spec.pitchOffsetDeg();
        double yawRad = Math.toRadians(yawDeg);
        double pitchRad = Math.toRadians(adjustedPitch);
        Vec3 dir = new Vec3(
                -Math.sin(yawRad) * Math.cos(pitchRad),
                -Math.sin(pitchRad),
                Math.cos(yawRad) * Math.cos(pitchRad)
        ).normalize();
        Vec3 vel = dir.scale(spec.speed());
        if (shooterVel != null && spec.gravity() > 0.0) {
            // Vanilla Projectile.shootFromRotation inherits shooter velocity (Y only when airborne)
            vel = vel.add(shooterVel.x, shooterOnGround ? 0.0 : shooterVel.y, shooterVel.z);
        }
        return vel;
    }

    public static ProjectileSpec resolveSpecForItem(Item item, float bowPower, boolean crossbowCharged) {
        if (item == Items.BOW) {
            if (bowPower < 0.1f) {
                return null;
            }
            return new ProjectileSpec(bowPower * 3.0f, 0.05, 0.99, false, 0.0f);
        }
        if (item == Items.CROSSBOW) {
            if (!crossbowCharged) {
                return null;
            }
            return new ProjectileSpec(3.15f, 0.05, 0.99, false, 0.0f);
        }
        if (item == Items.TRIDENT) {
            return new ProjectileSpec(2.5f, 0.05, 0.99, false, 0.0f);
        }
        if (item == Items.ENDER_PEARL || item == Items.SNOWBALL || item == Items.EGG) {
            return new ProjectileSpec(1.5f, 0.03, 0.99, false, 0.0f);
        }
        if (item == Items.WIND_CHARGE) {
            return new ProjectileSpec(1.5f, 0.0, 1.0, false, 0.0f);
        }
        if (item == Items.SPLASH_POTION || item == Items.LINGERING_POTION) {
            return new ProjectileSpec(0.5f, 0.05, 0.99, true, -20.0f);
        }
        if (item == Items.EXPERIENCE_BOTTLE) {
            return new ProjectileSpec(0.7f, 0.07, 0.99, false, -20.0f);
        }
        return null;
    }

    private static ProjectileSpec resolveSpec(LocalPlayer player, ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return null;
        }
        Item item = stack.getItem();
        float bowPower = 1.0f;
        if (item == Items.BOW && player.isUsingItem() && player.getUseItem() == stack) {
            bowPower = BowItem.getPowerForTime(player.getTicksUsingItem());
        }
        boolean crossbowCharged = item == Items.CROSSBOW && CrossbowItem.isCharged(stack);
        return resolveSpecForItem(item, bowPower, crossbowCharged);
    }

    private static SimulationResult simulateHeld(Minecraft mc, LocalPlayer player, float partial) {
        ProjectileSpec spec = resolveSpec(player, player.getMainHandItem());
        if (spec == null) {
            spec = resolveSpec(player, player.getOffhandItem());
        }
        if (spec == null) {
            return null;
        }

        float yawDeg = player.getViewYRot(partial);
        float pitchDeg = player.getViewXRot(partial);
        float yawRad = (float) Math.toRadians(yawDeg);
        Vec3 eye = player.getEyePosition(partial);
        Vec3 pos = eye.add(-Math.cos(yawRad) * 0.16, -0.10, -Math.sin(yawRad) * 0.16);
        Vec3 vel = computeInitialThrowVelocity(yawDeg, pitchDeg, spec, player.getDeltaMovement(), player.onGround());

        List<Vec3> path = new ArrayList<>(80);
        path.add(pos);
        Vec3 landing = null;
        float nx = 0.0f, ny = 1.0f, nz = 0.0f;
        Entity hitEntity = null;

        for (int step = 0; step < 140; step++) {
            Vec3 next = pos.add(vel);
            BlockHitResult blockHit = mc.level.clip(new ClipContext(
                    pos, next, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player
            ));
            Vec3 segEnd = blockHit.getType() != HitResult.Type.MISS ? blockHit.getLocation() : next;

            // Bounded entity collision lookup along segment (avoids full world iteration per ray step)
            double bestSq = pos.distanceToSqr(segEnd);
            AABB segBox = new AABB(pos, segEnd).inflate(0.45);
            List<Entity> candidates = mc.level.getEntities(player, segBox,
                    e -> e instanceof LivingEntity && e.isAlive() && !e.isSpectator());
            for (int i = 0; i < candidates.size(); i++) {
                Entity e = candidates.get(i);
                AABB eb = e.getBoundingBox().inflate(0.30);
                var hitOpt = eb.clip(pos, segEnd);
                if (hitOpt.isPresent()) {
                    double dSq = pos.distanceToSqr(hitOpt.get());
                    if (dSq < bestSq) {
                        bestSq = dSq;
                        segEnd = hitOpt.get();
                        hitEntity = e;
                    }
                }
            }

            if (hitEntity != null) {
                landing = segEnd;
                Vec3 back = pos.subtract(segEnd);
                if (back.lengthSqr() > 1e-5) {
                    Vec3 bn = back.normalize();
                    nx = (float) bn.x; ny = (float) bn.y; nz = (float) bn.z;
                }
                path.add(landing);
                break;
            }
            if (blockHit.getType() != HitResult.Type.MISS) {
                landing = blockHit.getLocation();
                var d = blockHit.getDirection().getUnitVec3i();
                nx = d.getX(); ny = d.getY(); nz = d.getZ();
                path.add(landing);
                break;
            }
            path.add(next);
            pos = next;
            vel = stepProjectileVelocity(vel, spec.drag(), spec.gravity());
            if (pos.y < mc.level.getMinY() - 16) {
                break;
            }
        }
        return path.size() >= 2 ? new SimulationResult(eye, path, landing, nx, ny, nz, spec.splashPotion(), hitEntity) : null;
    }

    private static String inferOwnerFromNearbyPlayers(Minecraft mc, Entity projectile, Vec3 vel) {
        if (mc.level == null || vel.lengthSqr() < 1e-6) {
            return "";
        }
        Vec3 projPos = projectile.position();
        Vec3 velDir = vel.normalize();
        Avatar best = null;
        double bestScore = Double.NEGATIVE_INFINITY;
        AABB search = new AABB(projPos, projPos).inflate(4.5);
        List<Entity> nearby = mc.level.getEntities(projectile, search,
                cand -> cand instanceof Avatar p && p.isAlive() && !p.isSpectator());
        for (int i = 0; i < nearby.size(); i++) {
            Avatar player = (Avatar) nearby.get(i);
            Vec3 eye = player.getEyePosition();
            double dSq = eye.distanceToSqr(projPos);
            if (dSq > 4.5 * 4.5) {
                continue;
            }
            double dot = player.getLookAngle().dot(velDir);
            if (dot < 0.30) {
                continue;
            }
            double score = dot * 3.0 - Math.sqrt(dSq) * 0.45;
            if (score > bestScore) {
                bestScore = score;
                best = player;
            }
        }
        return best != null ? best.getName().getString() : "";
    }

    @Override
    public void onTick(Minecraft mc) {
        if (mc.level != lastLevel) {
            flightsCache.clear();
            tracked.clear();
            lastSim = null;
            lastLevel = mc.level;
        }
        flightsCache.clear();
        if (!incoming.get() || mc.level == null || mc.player == null) {
            tracked.clear();
            return;
        }

        long nowMs = System.currentTimeMillis();
        Vec3 selfPos = mc.player.position();
        boolean doPearls = projectiles.isSelected("Pearls");
        boolean doPotions = projectiles.isSelected("Potions");
        boolean doArrows = projectiles.isSelected("Arrows");
        boolean doWind = projectiles.isSelected("Wind Charges");
        if (!doPearls && !doPotions && !doArrows && !doWind) {
            tracked.clear();
            return;
        }

        EntityCache cache = EntityCache.getInstance();
        Iterable<? extends Entity> projectilesIter = cache.isValidFor(mc.level)
                ? cache.getProjectiles()
                : mc.level.entitiesForRendering();
        for (Entity e : projectilesIter) {
            if (!e.isAlive() || e.isRemoved()) continue;
            String ru = null, en = null;
            double grav = 0.03, drag = 0.99;
            int type = 0;
            boolean potion = false;

            if (e instanceof ThrownEnderpearl && doPearls) {
                ru = "Перка"; en = "Pearl"; grav = 0.03; drag = 0.99; type = 0;
            } else if (e instanceof AbstractThrownPotion && doPotions) {
                ru = "Зелье"; en = "Potion"; grav = 0.05; drag = 0.99; type = 1; potion = true;
            } else if (e instanceof ThrownTrident && doArrows && e.getDeltaMovement().lengthSqr() > 0.004) {
                ru = "Трезубец"; en = "Trident"; grav = 0.05; drag = 0.99; type = 2;
            } else if (e instanceof AbstractArrow && doArrows && e.getDeltaMovement().lengthSqr() > 0.004) {
                ru = "Стрела"; en = "Arrow"; grav = 0.05; drag = 0.99; type = 2;
            } else if (e instanceof AbstractWindCharge && doWind) {
                ru = "Ветер"; en = "Wind"; grav = 0.0; drag = 1.0; type = 3;
            } else if ((e instanceof Snowball || e instanceof ThrownEgg) && doArrows) {
                ru = "Снаряд"; en = "Thrown"; grav = 0.03; drag = 0.99; type = 2;
            } else if (e instanceof Fireball && doWind) {
                ru = "Огн. шар"; en = "Fireball"; grav = 0.0; drag = 1.0; type = 1;
            }
            if (ru == null) continue;

            Vec3 pos = e.position();
            Vec3 vel = e.getDeltaMovement();
            List<Vec3> path = new ArrayList<>(64);
            path.add(pos);
            Vec3 rawImpact = null;
            float nx = 0.0f, ny = 1.0f, nz = 0.0f;
            int impactTicks = 0;

            for (int tick = 1; tick <= 100; tick++) {
                Vec3 next = pos.add(vel);
                BlockHitResult hit = mc.level.clip(new ClipContext(
                        pos, next, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mc.player));
                if (hit.getType() != HitResult.Type.MISS) {
                    rawImpact = hit.getLocation();
                    var d = hit.getDirection().getUnitVec3i();
                    nx = d.getX(); ny = d.getY(); nz = d.getZ();
                    path.add(rawImpact);
                    impactTicks = tick;
                    break;
                }
                path.add(next);
                pos = next;
                vel = stepProjectileVelocity(vel, drag, grav);
                if (vel.lengthSqr() < 1e-5 || pos.y < mc.level.getMinY() - 16) {
                    break;
                }
            }
            if (path.size() < 2) continue;

            TrackedProjectile state = tracked.computeIfAbsent(e.getId(), _ -> new TrackedProjectile());
            state.lastSeenMs = nowMs;

            Vec3 impact = rawImpact;
            if (rawImpact != null) {
                if (state.smoothedImpact == null || state.smoothedImpact.distanceToSqr(rawImpact) > 36.0) {
                    state.smoothedImpact = rawImpact;
                } else {
                    state.smoothedImpact = state.smoothedImpact.lerp(rawImpact, 0.55);
                }
                impact = state.smoothedImpact;
            }

            if (state.resolvedOwner.isEmpty()) {
                String ownerName = "";
                if (e instanceof Projectile proj) {
                    Entity owner = proj.getOwner();
                    if (owner != null) {
                        String n = owner.getName().getString();
                        if (n != null && !n.isBlank()) {
                            ownerName = n;
                        }
                    }
                }
                if (ownerName.isEmpty() && e.tickCount <= 6) {
                    ownerName = inferOwnerFromNearbyPlayers(mc, e, e.getDeltaMovement());
                }
                state.resolvedOwner = ownerName;
            }

            boolean enemyDanger = !state.resolvedOwner.isEmpty()
                    && !state.resolvedOwner.equalsIgnoreCase(mc.player.getName().getString())
                    && impact != null
                    && impact.distanceToSqr(selfPos) <= 20.25;
            flightsCache.add(new PredictedFlight(
                    e.getId(), ru, en, state.resolvedOwner, path, impact, nx, ny, nz, impactTicks, enemyDanger, potion, type
            ));
        }

        tracked.values().removeIf(tp -> (nowMs - tp.lastSeenMs) > 800L);
    }

    private static int accentColor(M3ColorScheme scheme, PredictedFlight f) {
        if (f.dangerToSelf()) {
            return scheme.error();
        }
        return switch (f.accentType()) {
            case 1 -> scheme.tertiary();
            case 2 -> scheme.secondary();
            case 3 -> ColorUtil.lerp(scheme.primary(), 0xFFFFFFFF, 0.35f);
            default -> scheme.primary();
        };
    }

    @Override
    public void onWorldRender(WorldRender3D.Context ctx) {
        float alpha = Mth.clamp(getToggleAnim().getValue(), 0.0f, 1.0f);
        if (!isEnabled() && alpha <= 0.02f) {
            lastSim = null;
            return;
        }
        if (alpha <= 0.02f) {
            return;
        }

        Minecraft mc = ctx.mc();
        lastSim = simulateHeld(mc, mc.player, ctx.partialTicks());

        M3ColorScheme scheme = M3ThemeManager.getInstance().getScheme();
        boolean bloom = elements.isSelected("Glow") && HardwareProfile.getInstance().allowHeavyGlow();
        boolean landingOn = elements.isSelected("Show Landing");
        boolean potionRadOn = elements.isSelected("Potion Radius");
        double cx = ctx.camX(), cy = ctx.camY(), cz = ctx.camZ();
        int segs = HardwareProfile.getInstance().scaleSegments(48, 28);
        int predSegs = HardwareProfile.getInstance().scaleSegments(36, 20);
        boolean hasIncoming = incoming.get() && !flightsCache.isEmpty();

        if (lastSim != null || hasIncoming) {
            ctx.collector().submitCustomGeometry(ctx.poseStack(), Draw3D.worldAdditive(), (pose, vc) -> {
                // 1) Held throwable trajectory
                if (lastSim != null) {
                    List<Vec3> path = lastSim.path();
                    int n = path.size();
                    if (n >= 2) {
                        ensureScratchCapacity(n);
                        float hw = bloom ? 0.020f : 0.013f;
                        for (int i = 0; i < n; i++) {
                            Vec3 pt = path.get(i);
                            float t = i / (float) (n - 1);
                            int col = ColorUtil.lerp(scheme.primary(), scheme.tertiary(), t);
                            scratchXs[i] = (float) (pt.x - cx);
                            scratchYs[i] = (float) (pt.y - cy);
                            scratchZs[i] = (float) (pt.z - cz);
                            scratchHws[i] = hw;
                            scratchBodyCols[i] = ColorUtil.scaleAlpha(col, 0.88f * alpha);
                            scratchCoreCols[i] = ColorUtil.scaleAlpha(ColorUtil.lerp(col, 0xFFFFFFFF, 0.40f), 0.94f * alpha);
                        }
                        Draw3D.emitSmoothRibbonStrip(pose, vc, scratchXs, scratchYs, scratchZs,
                                scratchHws, scratchBodyCols, scratchCoreCols, n, false);
                    }

                    if (lastSim.landing() != null && landingOn) {
                        float lx = (float) (lastSim.landing().x - cx);
                        float ly = (float) (lastSim.landing().y - cy);
                        float lz = (float) (lastSim.landing().z - cz);
                        float pulse = 0.20f + 0.03f * (float) Math.sin(ctx.nowMs() / 160.0);
                        int ringCol = lastSim.hitEntity() != null ? scheme.error() : scheme.tertiary();
                        Draw3D.emitNormalAlignedRing(pose, vc, lx, ly, lz, lastSim.nx(), lastSim.ny(), lastSim.nz(),
                                Math.max(0.05f, pulse - 0.06f), pulse,
                                ColorUtil.withAlpha(ringCol, 0),
                                ColorUtil.scaleAlpha(ringCol, 0.95f * alpha), segs);
                        if (lastSim.splashPotion() && potionRadOn) {
                            Draw3D.emitNormalAlignedRing(pose, vc, lx, ly, lz, lastSim.nx(), lastSim.ny(), lastSim.nz(),
                                    3.65f, 4.0f,
                                    ColorUtil.withAlpha(scheme.tertiary(), 0),
                                    ColorUtil.scaleAlpha(scheme.tertiary(), 0.55f * alpha), segs + 8);
                        }
                    }
                }

                // 2) In-flight projectile predictions
                if (hasIncoming && mc.level != null) {
                    float partial = ctx.partialTicks();
                    for (int fi = 0; fi < flightsCache.size(); fi++) {
                        PredictedFlight f = flightsCache.get(fi);
                        int accent = accentColor(scheme, f);
                        List<Vec3> path = f.path();
                        Entity ent = mc.level.getEntity(f.entityId());
                        int offset = ent != null ? 1 : 0;
                        int n = path.size() + offset;
                        if (n >= 2) {
                            ensureScratchCapacity(n);
                            if (ent != null) {
                                Vec3 rp = ent.getPosition(partial);
                                scratchXs[0] = (float) (rp.x - cx);
                                scratchYs[0] = (float) (rp.y - cy);
                                scratchZs[0] = (float) (rp.z - cz);
                                scratchHws[0] = 0.011f;
                                scratchBodyCols[0] = ColorUtil.scaleAlpha(accent, 0.65f * alpha);
                                scratchCoreCols[0] = ColorUtil.scaleAlpha(ColorUtil.lerp(accent, 0xFFFFFFFF, 0.45f), 0.78f * alpha);
                            }
                            for (int i = 0; i < path.size(); i++) {
                                int idx = i + offset;
                                Vec3 pt = path.get(i);
                                float t = idx / (float) (n - 1);
                                int col = ColorUtil.lerp(accent, 0xFFFFFFFF, t * 0.25f);
                                scratchXs[idx] = (float) (pt.x - cx);
                                scratchYs[idx] = (float) (pt.y - cy);
                                scratchZs[idx] = (float) (pt.z - cz);
                                scratchHws[idx] = 0.011f + 0.008f * t;
                                scratchBodyCols[idx] = ColorUtil.scaleAlpha(col, 0.80f * alpha);
                                scratchCoreCols[idx] = ColorUtil.scaleAlpha(ColorUtil.lerp(col, 0xFFFFFFFF, 0.45f), 0.90f * alpha);
                            }
                            Draw3D.emitSmoothRibbonStrip(pose, vc, scratchXs, scratchYs, scratchZs,
                                    scratchHws, scratchBodyCols, scratchCoreCols, n, false);
                        }

                        if (f.impact() != null) {
                            float pulse = 0.21f + (f.dangerToSelf()
                                    ? 0.04f * (float) Math.sin(ctx.nowMs() / 110.0)
                                    : 0.025f * (float) Math.sin(ctx.nowMs() / 190.0));
                            float lx = (float) (f.impact().x - cx);
                            float ly = (float) (f.impact().y - cy);
                            float lz = (float) (f.impact().z - cz);
                            Draw3D.emitNormalAlignedRing(pose, vc, lx, ly, lz, f.nx(), f.ny(), f.nz(),
                                    Math.max(0.05f, pulse - 0.06f), pulse,
                                    ColorUtil.withAlpha(accent, 0),
                                    ColorUtil.scaleAlpha(accent, 0.92f * alpha), predSegs);
                            if (f.splashPotion()) {
                                Draw3D.emitNormalAlignedRing(pose, vc, lx, ly, lz, f.nx(), f.ny(), f.nz(),
                                        3.82f, 4.0f,
                                        ColorUtil.withAlpha(accent, 0),
                                        ColorUtil.scaleAlpha(accent, 0.36f * alpha), predSegs + 6);
                            }
                        }
                    }
                }
            });
        }

        boolean needsHeldBloom = lastSim != null && lastSim.landing() != null && landingOn && bloom;
        if (needsHeldBloom || hasIncoming) {
            ctx.fillCameraBasis(camRight, camUp);
            ctx.collector().submitCustomGeometry(ctx.poseStack(), Draw3D.worldBillboard(Draw3D.BLOOM_TEX), (pose, vc) -> {
                if (needsHeldBloom) {
                    Draw3D.emitBillboard(pose, vc,
                            (float) (lastSim.landing().x - cx), (float) (lastSim.landing().y - cy), (float) (lastSim.landing().z - cz),
                            camRight.x, camRight.y, camRight.z, camUp.x, camUp.y, camUp.z,
                            0.24f, ColorUtil.scaleAlpha(lastSim.hitEntity() != null ? scheme.error() : scheme.tertiary(), 0.65f * alpha), 0.0f);
                }
                if (hasIncoming) {
                    for (int i = 0; i < flightsCache.size(); i++) {
                        PredictedFlight f = flightsCache.get(i);
                        if (f.impact() == null) continue;
                        int accent = accentColor(scheme, f);
                        Draw3D.emitBillboard(pose, vc,
                                (float) (f.impact().x - cx), (float) (f.impact().y - cy), (float) (f.impact().z - cz),
                                camRight.x, camRight.y, camRight.z, camUp.x, camUp.y, camUp.z,
                                f.dangerToSelf() ? 0.28f : 0.20f, ColorUtil.scaleAlpha(accent, 0.56f * alpha), 0.0f);
                    }
                }
            });
        }

        if (lastSim != null && lastSim.hitEntity() != null) {
            Entity target = lastSim.hitEntity();
            double ix = Mth.lerp(ctx.partialTicks(), target.xo, target.getX()) - target.getX() - cx;
            double iy = Mth.lerp(ctx.partialTicks(), target.yo, target.getY()) - target.getY() - cy;
            double iz = Mth.lerp(ctx.partialTicks(), target.zo, target.getZ()) - target.getZ() - cz;
            AABB box = target.getBoundingBox().move(ix, iy, iz).inflate(0.06);
            int errCol = ColorUtil.scaleAlpha(scheme.error(), 0.94f * alpha);
            ctx.collector().submitCustomGeometry(ctx.poseStack(), RenderTypes.linesTranslucentNoDepthWrite(), (pose, vc) ->
                    Draw3D.emitBoxWireframe(pose, vc,
                            (float) box.minX, (float) box.minY, (float) box.minZ,
                            (float) box.maxX, (float) box.maxY, (float) box.maxZ,
                            errCol, errCol, 2.0f, true, 0.0f)
            );
        }
    }

    @Override
    public void onHudRender(PulseDrawContext ctx, DeltaTracker deltaTracker, float dt) {
        float alpha = Mth.clamp(getToggleAnim().getValue(), 0.0f, 1.0f);
        if (!isEnabled() && alpha <= 0.02f) {
            return;
        }
        if (alpha <= 0.02f) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || mc.gameRenderer == null || (mc.gui != null && mc.gui.screen() != null)) {
            return;
        }

        Vec3 camPos = ctx.getCameraPos();
        Matrix4f viewProj = ctx.getViewProjMatrix();
        float lw = ctx.getLogicalWidth();
        float lh = ctx.getLogicalHeight();
        M3ColorScheme scheme = M3ThemeManager.getInstance().getScheme();

        // 1) Held throwable distance pill (reusing lastSim from onWorldRender - zero double simulation)
        if (elements.isSelected("Show Distance") && lastSim != null && lastSim.landing() != null) {
            WorldProjection.Projected center = WorldProjection.project(
                    lastSim.landing().x, lastSim.landing().y + 0.12, lastSim.landing().z, camPos, viewProj, lw, lh);
            if (WorldProjection.isOnScreen(center, lw, lh, 48.0f)) {
                double d = lastSim.eye().distanceTo(lastSim.landing());
                String label = lastSim.hitEntity() != null
                        ? String.format(Locale.ROOT, "%.1fm • HIT", d)
                        : String.format(Locale.ROOT, "%.1fm", d);
                float pw = ctx.measureBoldText(label, 6.6f) + 8.0f;
                float ph = 11.0f;
                float px = center.x() - pw * 0.5f;
                float py = center.y() - ph - 4.0f;
                ctx.drawElevationShadow(px, py, pw, ph, 5.5f, 1, ColorUtil.scaleAlpha(scheme.shadow(), alpha));
                ctx.fillPill(px, py, pw, ph, ColorUtil.scaleAlpha(scheme.surfaceContainerHighest(), 0.90f * alpha));
                ctx.strokePill(px, py, pw, ph, 0.75f, ColorUtil.scaleAlpha(
                        lastSim.hitEntity() != null ? scheme.error() : scheme.tertiary(), 0.85f * alpha));
                ctx.drawCenteredText(label, px + pw * 0.5f, py + ph * 0.5f, 6.6f,
                        ColorUtil.scaleAlpha(lastSim.hitEntity() != null ? scheme.error() : scheme.onSurface(), alpha), true);
            }
        }

        // 2) Incoming projectile timer/owner/danger pills
        if (incoming.get() && showTimer.get() && !flightsCache.isEmpty()) {
            float partial = deltaTracker.getGameTimeDeltaPartialTick(true);
            for (int i = 0; i < flightsCache.size(); i++) {
                PredictedFlight f = flightsCache.get(i);
                if (f.impact() == null) continue;
                WorldProjection.Projected impProj = WorldProjection.project(
                        f.impact().x, f.impact().y + 0.12, f.impact().z, camPos, viewProj, lw, lh);
                if (!WorldProjection.isOnScreen(impProj, lw, lh, 40.0f)) continue;

                float etaSec = Math.max(0.0f, (f.impactTicks() - partial) / 20.0f);
                int accent = accentColor(scheme, f);
                String name = PulseLocalization.ui(f.ruName(), f.enName());
                String text = f.ownerName().isEmpty()
                        ? String.format(Locale.ROOT, "%s • %.1fs", name, etaSec)
                        : String.format(Locale.ROOT, "%s • %s • %.1fs", name, f.ownerName(), etaSec);
                float fontSize = 6.4f;
                float pw = ctx.measureBoldText(text, fontSize) + 8.0f;
                float ph = 11.0f;
                float px = impProj.x() - pw * 0.5f;
                float py = impProj.y() - ph - 4.0f;
                if (f.dangerToSelf()) {
                    ctx.drawGlowSprite(impProj.x(), py + ph * 0.5f, pw * 0.65f, ph * 1.1f,
                            ColorUtil.scaleAlpha(scheme.error(), 0.28f * alpha), 0.0f, 1.4f);
                }
                ctx.fillPill(px, py, pw, ph, ColorUtil.scaleAlpha(scheme.surfaceContainerHigh(), 0.88f * alpha));
                ctx.strokePill(px, py, pw, ph, f.dangerToSelf() ? 0.95f : 0.70f, ColorUtil.scaleAlpha(accent, 0.86f * alpha));
                ctx.drawCenteredText(text, px + pw * 0.5f, py + ph * 0.5f, fontSize,
                        ColorUtil.scaleAlpha(f.dangerToSelf() ? scheme.error() : scheme.onSurface(), alpha), true);
            }
        }
    }
}
