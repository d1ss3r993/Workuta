package dev.workutadlc.module.impl;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.workutadlc.render.VisualStealth;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * 3D cinematic "TCC Bus" ("Бусик ТЦК") kill effect:
 * keeps the defeated target visibly upright, drives in a 3D khaki van labeled "ТЦК",
 * sends out two animated khaki guys who grab & shove the target inside, slams the door, and drives away.
 */
public final class TccBusKillEffect {
    public static final double TOTAL_DURATION_SEC = 5.8;
    private static final double TARGET_OFFSET_Z = 2.35;

    public enum Phase {
        APPROACH,
        UNLOAD,
        GRAB,
        SHOVE,
        DOOR_SLAM,
        DRIVE_AWAY,
        DONE
    }

    public record TimelineFrame(
            Phase phase,
            double vanX,
            double vanPitchDeg,
            double vanBounceY,
            double wheelAngleRad,
            double doorOpen,
            boolean officersVisible,
            double officer1X,
            double officer1Z,
            double officer2X,
            double officer2Z,
            double officerStride,
            double officerArmPitchDeg,
            boolean targetVisible,
            double targetX,
            double targetY,
            double targetZ,
            double targetTiltDeg,
            double targetJitterDeg,
            float alpha
    ) {
    }

    private static final class ActiveBusScene {
        final int targetId;
        final Vec3 vanAnchor;
        final Vec3 driveDir;
        final Vec3 nearDir;
        final float vanYawDeg;
        final float targetBaseYawDeg;
        final float targetHeight;
        final LivingEntityRenderState snapshot;
        final long startedAtNanos;
        final boolean soundEnabled;
        final float soundVolume;
        Phase lastSoundPhase;
        int tickCounter;

        ActiveBusScene(
                int targetId,
                Vec3 vanAnchor,
                Vec3 driveDir,
                Vec3 nearDir,
                float vanYawDeg,
                float targetBaseYawDeg,
                float targetHeight,
                LivingEntityRenderState snapshot,
                boolean soundEnabled,
                float soundVolume
        ) {
            this.targetId = targetId;
            this.vanAnchor = vanAnchor;
            this.driveDir = driveDir;
            this.nearDir = nearDir;
            this.vanYawDeg = vanYawDeg;
            this.targetBaseYawDeg = targetBaseYawDeg;
            this.targetHeight = targetHeight;
            this.snapshot = snapshot;
            this.startedAtNanos = System.nanoTime();
            this.soundEnabled = soundEnabled;
            this.soundVolume = soundVolume;
        }
    }

    private static final CopyOnWriteArrayList<ActiveBusScene> SCENES = new CopyOnWriteArrayList<>();
    private static final Set<Integer> HIDDEN_ENTITY_IDS = ConcurrentHashMap.newKeySet();
    private static volatile boolean initialized;

    private TccBusKillEffect() {
    }

    public static synchronized void init() {
        if (initialized) {
            return;
        }
        try {
            LevelRenderEvents.COLLECT_SUBMITS.register(TccBusKillEffect::onCollectSubmits);
            initialized = true;
        } catch (Throwable ignored) {
            // Safe no-op in headless unit tests without Fabric client runtime
        }
    }

    public static boolean hasActiveEffects() {
        return !SCENES.isEmpty();
    }

    public static boolean shouldHideEntity(Entity entity) {
        if (VisualStealth.isWorldVisualSuppressed()) {
            return false;
        }
        return entity != null && HIDDEN_ENTITY_IDS.contains(entity.getId());
    }

    public static void clear() {
        SCENES.clear();
        HIDDEN_ENTITY_IDS.clear();
    }

    public static LivingEntityRenderState captureSnapshotSafe(Minecraft mc, LivingEntity target) {
        if (mc == null || target == null) {
            return null;
        }
        boolean wasInvisible = target.isInvisible();
        if (wasInvisible) {
            target.setInvisible(false);
        }
        try {
            return captureLivingSnapshot(mc.getEntityRenderDispatcher(), target);
        } catch (Throwable ignored) {
            return null;
        } finally {
            if (wasInvisible) {
                target.setInvisible(true);
            }
        }
    }

    public static void spawn(Minecraft mc, LivingEntity target, boolean soundEnabled, float volume) {
        if (target == null) {
            return;
        }
        spawn(mc, target, target.position(), target.getYRot(), null, soundEnabled, volume, true);
    }

    public static void spawn(
            Minecraft mc,
            LivingEntity target,
            Vec3 deathPos,
            float deathYawDeg,
            LivingEntityRenderState cachedSnapshot,
            boolean soundEnabled,
            float volume,
            boolean hideVanillaEntity
    ) {
        if (mc == null || target == null || mc.level == null) {
            return;
        }
        long nowNanos = System.nanoTime();
        for (ActiveBusScene existing : SCENES) {
            if (existing.targetId == target.getId() && (nowNanos - existing.startedAtNanos) < 1_500_000_000L) {
                return;
            }
        }
        while (SCENES.size() >= 4) {
            ActiveBusScene oldest = SCENES.removeFirst();
            if (oldest != null) {
                HIDDEN_ENTITY_IDS.remove(oldest.targetId);
            }
        }

        Vec3 targetPos = deathPos != null ? deathPos : target.position();
        Vec3 nearDir = new Vec3(0.0, 0.0, 1.0);
        if (mc.player != null) {
            Vec3 toPlayer = mc.player.position().subtract(targetPos);
            Vec3 flat = new Vec3(toPlayer.x, 0.0, toPlayer.z);
            if (flat.lengthSqr() > 1e-4) {
                nearDir = flat.normalize();
            }
        }
        // UP x nearDir => screen left-to-right from viewer's perspective
        Vec3 driveDir = new Vec3(0.0, 1.0, 0.0).cross(nearDir);
        if (driveDir.lengthSqr() < 1e-4) {
            driveDir = new Vec3(1.0, 0.0, 0.0);
        } else {
            driveDir = driveDir.normalize();
        }

        Vec3 vanAnchor = targetPos.subtract(nearDir.scale(TARGET_OFFSET_Z));
        float vanYawDeg = (float) Math.toDegrees(Math.atan2(-nearDir.x, nearDir.z));
        float targetBaseYaw = Float.isFinite(deathYawDeg) ? deathYawDeg : target.getYRot();

        LivingEntityRenderState snapshot = cachedSnapshot != null
                ? cachedSnapshot
                : captureSnapshotSafe(mc, target);
        ActiveBusScene scene = new ActiveBusScene(
                target.getId(),
                vanAnchor,
                driveDir,
                nearDir,
                vanYawDeg,
                targetBaseYaw,
                Math.max(1.2f, target.getBbHeight()),
                snapshot,
                soundEnabled,
                volume
        );
        if (hideVanillaEntity) {
            HIDDEN_ENTITY_IDS.add(target.getId());
        } else {
            HIDDEN_ENTITY_IDS.remove(target.getId());
        }
        SCENES.add(scene);

        if (soundEnabled && mc.level != null) {
            playLocal(mc, vanAnchor, SoundEvents.PISTON_EXTEND, volume * 0.75f, 0.55f);
        }
    }

    public static void tick(Minecraft mc) {
        if (mc == null || mc.level == null) {
            clear();
            return;
        }
        long now = System.nanoTime();
        for (ActiveBusScene scene : SCENES) {
            double elapsed = (now - scene.startedAtNanos) * 1e-9;
            if (elapsed >= TOTAL_DURATION_SEC) {
                SCENES.remove(scene);
                HIDDEN_ENTITY_IDS.remove(scene.targetId);
                continue;
            }
            TimelineFrame f = evaluateTimeline(elapsed);
            if (scene.soundEnabled && scene.lastSoundPhase != f.phase()) {
                scene.lastSoundPhase = f.phase();
                SoundEvent ev = switch (f.phase()) {
                    case UNLOAD -> SoundEvents.IRON_DOOR_OPEN;
                    case GRAB -> SoundEvents.PLAYER_ATTACK_SWEEP;
                    case SHOVE -> SoundEvents.PLAYER_ATTACK_KNOCKBACK;
                    case DOOR_SLAM -> SoundEvents.IRON_DOOR_CLOSE;
                    case DRIVE_AWAY -> SoundEvents.FIREWORK_ROCKET_LAUNCH;
                    default -> null;
                };
                float pitch = switch (f.phase()) {
                    case UNLOAD -> 0.90f;
                    case GRAB -> 0.85f;
                    case SHOVE -> 0.78f;
                    case DOOR_SLAM -> 0.72f;
                    case DRIVE_AWAY -> 0.48f;
                    default -> 1.0f;
                };
                if (ev != null) {
                    Vec3 soundPos = scene.vanAnchor.add(scene.driveDir.scale(f.vanX()));
                    playLocal(mc, soundPos, ev, scene.soundVolume * 0.9f, pitch);
                }
            }

            scene.tickCounter++;
            if (f.phase() == Phase.APPROACH || f.phase() == Phase.DRIVE_AWAY) {
                if (scene.tickCounter % 2 == 0) {
                    Vec3 exhaust = scene.vanAnchor.add(scene.driveDir.scale(f.vanX() - 2.35))
                            .add(0.0, 0.35, 0.0)
                            .add(scene.nearDir.scale(0.65));
                    mc.level.addParticle(ParticleTypes.SMOKE, exhaust.x, exhaust.y, exhaust.z,
                            -scene.driveDir.x * 0.08, 0.03, -scene.driveDir.z * 0.08);
                }
            } else if ((f.phase() == Phase.GRAB || f.phase() == Phase.SHOVE) && scene.tickCounter % 3 == 0) {
                Vec3 tgtWorld = scene.vanAnchor
                        .add(scene.driveDir.scale(f.targetX()))
                        .add(0.0, f.targetY() + 0.15, 0.0)
                        .add(scene.nearDir.scale(f.targetZ()));
                mc.level.addParticle(ParticleTypes.CLOUD, tgtWorld.x, tgtWorld.y, tgtWorld.z, 0.0, 0.03, 0.0);
            }
        }
    }

    public static TimelineFrame evaluateTimeline(double elapsedSec) {
        double t = Math.max(0.0, elapsedSec);
        if (t >= TOTAL_DURATION_SEC) {
            return new TimelineFrame(
                    Phase.DONE, 15.0, 0.0, 0.0, 0.0, 0.0,
                    false, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0,
                    false, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0f
            );
        }

        if (t < 1.25) {
            double u = t / 1.25;
            double inv = 1.0 - u;
            double ease = 1.0 - inv * inv * inv;
            double vanX = -12.0 + 12.0 * ease;
            double brake = u > 0.65 ? Math.sin(((u - 0.65) / 0.35) * Math.PI) : 0.0;
            double vanPitch = -brake * 3.8;
            double wheelAngle = -vanX / 0.36;
            double jitter = Math.sin(t * 14.0) * 6.0;
            return new TimelineFrame(
                    Phase.APPROACH, vanX, vanPitch, 0.0, wheelAngle, 0.0,
                    false, -0.35, 0.65, 0.15, 0.65, 0.0, 0.0,
                    true, 0.0, 0.0, TARGET_OFFSET_Z, 0.0, jitter, 1.0f
            );
        }

        if (t < 2.05) {
            double u = (t - 1.25) / 0.80;
            double doorOpen = smoothstep(0.0, 0.45, u);
            boolean officersVis = u >= 0.25;
            double runU = smoothstep(0.25, 1.0, u);
            double o1x = lerp(-0.35, -0.68, runU);
            double o1z = lerp(0.65, 2.28, runU);
            double o2x = lerp(0.15, 0.68, runU);
            double o2z = lerp(0.65, 2.28, runU);
            double jitter = Math.sin(t * 22.0) * 14.0;
            return new TimelineFrame(
                    Phase.UNLOAD, 0.0, 0.0, 0.0, 0.0, doorOpen,
                    officersVis, o1x, o1z, o2x, o2z, runU * 14.0, -25.0 * runU,
                    true, 0.0, 0.0, TARGET_OFFSET_Z, 0.0, jitter, 1.0f
            );
        }

        if (t < 2.95) {
            double u = (t - 2.05) / 0.90;
            double closeU = smoothstep(0.0, 0.55, u);
            double o1x = lerp(-0.68, -0.56, closeU);
            double o2x = lerp(0.68, 0.56, closeU);
            double armPitch = -85.0 + Math.sin(t * 18.0) * 12.0;
            double tx = Math.sin(t * 26.0) * 0.09;
            double ty = Math.abs(Math.sin(t * 16.0)) * 0.08;
            double tilt = Math.sin(t * 20.0) * 14.0;
            double jitter = Math.sin(t * 28.0) * 28.0;
            return new TimelineFrame(
                    Phase.GRAB, 0.0, 0.0, 0.0, 0.0, 1.0,
                    true, o1x, 2.30, o2x, 2.30, 0.0, armPitch,
                    true, tx, ty, TARGET_OFFSET_Z, tilt, jitter, 1.0f
            );
        }

        if (t < 4.05) {
            double u = (t - 2.95) / 1.10;
            double shoveU = smoothstep(0.0, 0.72, u);
            double tz = TARGET_OFFSET_Z - 2.10 * shoveU;
            double ty = Math.sin(shoveU * Math.PI) * 0.52;
            double tilt = shoveU * 68.0;
            boolean targetVis = u < 0.74;

            double o1x;
            double o1z;
            double o2x;
            double o2z;
            double armPitch;
            if (u <= 0.72) {
                double p = u / 0.72;
                o1x = lerp(-0.56, -0.48, p);
                o2x = lerp(0.56, 0.48, p);
                o1z = lerp(2.30, 1.15, p);
                o2z = o1z;
                armPitch = -98.0;
            } else {
                double p = (u - 0.72) / 0.28;
                o1x = lerp(-0.48, -0.30, p);
                o2x = lerp(0.48, 0.15, p);
                o1z = lerp(1.15, 0.35, p);
                o2z = o1z;
                armPitch = lerp(-98.0, -15.0, p);
            }
            boolean officersVis = u < 0.97;
            return new TimelineFrame(
                    Phase.SHOVE, 0.0, 0.0, 0.0, 0.0, 1.0,
                    officersVis, o1x, o1z, o2x, o2z, u * 16.0, armPitch,
                    targetVis, 0.0, ty, tz, tilt, 0.0, 1.0f
            );
        }

        if (t < 4.45) {
            double u = (t - 4.05) / 0.40;
            double doorOpen = 1.0 - smoothstep(0.0, 0.65, u);
            double bounce = u > 0.55 ? Math.sin(((u - 0.55) / 0.45) * Math.PI) * 0.06 : 0.0;
            return new TimelineFrame(
                    Phase.DOOR_SLAM, 0.0, 0.0, bounce, 0.0, doorOpen,
                    false, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0,
                    false, 0.0, 0.0, 0.0, 0.0, 0.0, 1.0f
            );
        }

        double u = (t - 4.45) / 1.35;
        double vanX = 15.0 * (u * u);
        double squat = Math.sin(Math.min(1.0, u * 2.5) * Math.PI) * 3.2;
        double wheelAngle = -vanX / 0.36;
        float alpha = u > 0.68 ? (float) Math.max(0.0, 1.0 - (u - 0.68) / 0.32) : 1.0f;
        return new TimelineFrame(
                Phase.DRIVE_AWAY, vanX, squat, 0.0, wheelAngle, 0.0,
                false, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0,
                false, 0.0, 0.0, 0.0, 0.0, 0.0, alpha
        );
    }

    private static double smoothstep(double edge0, double edge1, double x) {
        double t = Math.max(0.0, Math.min(1.0, (x - edge0) / (edge1 - edge0)));
        return t * t * (3.0 - 2.0 * t);
    }

    private static double lerp(double a, double b, double t) {
        return a + (b - a) * t;
    }

    // ---- 3D Scene Rendering ----

    private static void onCollectSubmits(LevelRenderContext ctx) {
        if (SCENES.isEmpty() || VisualStealth.isWorldVisualSuppressed()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.level == null) {
            return;
        }
        CameraRenderState cam = ctx.levelState().cameraRenderState;
        Vec3 camPos = cam.pos;
        PoseStack poseStack = ctx.poseStack();
        SubmitNodeCollector collector = ctx.submitNodeCollector();
        EntityRenderDispatcher dispatcher = mc.getEntityRenderDispatcher();
        long now = System.nanoTime();

        for (ActiveBusScene scene : SCENES) {
            double elapsed = (now - scene.startedAtNanos) * 1e-9;
            TimelineFrame f = evaluateTimeline(elapsed);
            if (f.phase() == Phase.DONE || f.alpha() <= 0.01f) {
                continue;
            }

            // 1. Submit captured upright living target (struggling, then shoved inside)
            if (f.targetVisible() && scene.snapshot != null) {
                Vec3 worldTgt = scene.vanAnchor
                        .add(scene.driveDir.scale(f.targetX()))
                        .add(0.0, f.targetY(), 0.0)
                        .add(scene.nearDir.scale(f.targetZ()));
                scene.snapshot.deathTime = 0.0f;
                scene.snapshot.hasRedOverlay = false;
                scene.snapshot.isUpsideDown = false;
                scene.snapshot.pose = Pose.STANDING;
                float dynamicYaw = scene.targetBaseYawDeg + (float) f.targetJitterDeg();
                scene.snapshot.bodyRot = dynamicYaw;
                scene.snapshot.yRot = 0.0f;
                if (f.phase() == Phase.GRAB || f.phase() == Phase.SHOVE) {
                    scene.snapshot.walkAnimationPos = (float) (elapsed * 16.0);
                    scene.snapshot.walkAnimationSpeed = 1.0f;
                } else {
                    scene.snapshot.walkAnimationSpeed = 0.0f;
                }

                poseStack.pushPose();
                poseStack.translate(worldTgt.x - camPos.x, worldTgt.y - camPos.y, worldTgt.z - camPos.z);
                if (Math.abs(f.targetTiltDeg()) > 0.05) {
                    float pivotY = scene.targetHeight * 0.45f;
                    poseStack.translate(0.0f, pivotY, 0.0f);
                    poseStack.rotateDegrees(Axis.YP, -scene.vanYawDeg);
                    poseStack.rotateDegrees(Axis.XP, (float) -f.targetTiltDeg());
                    poseStack.rotateDegrees(Axis.YP, scene.vanYawDeg);
                    poseStack.translate(0.0f, -pivotY, 0.0f);
                }
                dispatcher.submit(scene.snapshot, cam, 0.0, 0.0, 0.0, poseStack, collector);
                poseStack.popPose();
            }

            // 2. Submit 3D khaki van, "ТЦК" badge & 2 khaki guys
            collector.submitCustomGeometry(poseStack, RenderTypes.debugQuads(), (pose, vc) -> {
                renderBusAndOfficers(pose, vc, scene, f, camPos, elapsed);
            });
        }
    }

    private static void renderBusAndOfficers(
            PoseStack.Pose pose,
            VertexConsumer vc,
            ActiveBusScene scene,
            TimelineFrame f,
            Vec3 camPos,
            double elapsed
    ) {
        Vec3 vanWorld = scene.vanAnchor
                .add(scene.driveDir.scale(f.vanX()))
                .add(0.0, f.vanBounceY(), 0.0);
        Vec3 vanRel = vanWorld.subtract(camPos);

        // Build local-to-camera helper honoring vanPitchDeg around van center
        LocalBasis vanBasis = new LocalBasis(vanRel, scene.driveDir, scene.nearDir, 0.0, 0.36, 0.0, f.vanPitchDeg());
        int a = Math.max(0, Math.min(255, Math.round(f.alpha() * 255.0f)));

        drawKhakiVan(pose, vc, vanBasis, f.wheelAngleRad(), f.doorOpen(), a, elapsed);

        if (f.officersVisible()) {
            LocalBasis offBasis = new LocalBasis(scene.vanAnchor.subtract(camPos), scene.driveDir, scene.nearDir, 0.0, 0.0, 0.0, 0.0);
            drawOfficer(pose, vc, offBasis, f.officer1X(), f.officer1Z(), f.officerStride(), f.officerArmPitchDeg(), a);
            drawOfficer(pose, vc, offBasis, f.officer2X(), f.officer2Z(), f.officerStride() + Math.PI, f.officerArmPitchDeg(), a);
        }
    }

    private static void drawKhakiVan(
            PoseStack.Pose pose,
            VertexConsumer vc,
            LocalBasis b,
            double wheelAngleRad,
            double doorOpen,
            int alpha,
            double elapsed
    ) {
        // Palette: authentic matte military khaki, rubber/steel trim, tinted glass & lights
        int khakiMain = withAlpha(0x5A663B, alpha);
        int khakiDark = withAlpha(0x46502D, alpha);
        int khakiRoof = withAlpha(0x697746, alpha);
        int camoDark = withAlpha(0x3B4426, alpha);
        int camoLight = withAlpha(0x717F4F, alpha);
        int seamDark = withAlpha(0x2F3620, alpha);
        int trim = withAlpha(0x23281A, alpha);
        int steel = withAlpha(0x474B44, alpha);
        int chrome = withAlpha(0x9BA39D, alpha);
        int bayDark = withAlpha(0x141811, alpha);
        int seatOlive = withAlpha(0x3E462D, alpha);
        int glass = withAlpha(0x18252E, Math.round(alpha * 0.92f));
        int glassSheen = withAlpha(0x4F6D80, Math.round(alpha * 0.42f));
        int mirrorGlass = withAlpha(0x7B95A6, alpha);
        int tire = withAlpha(0x1A1C19, alpha);
        int tireSide = withAlpha(0x262925, alpha);
        int rim = withAlpha(0x6C7268, alpha);
        int hub = withAlpha(0x343832, alpha);
        int headlight = withAlpha(0xFFF3B4, alpha);
        int blinker = withAlpha(0xFF9E22, alpha);
        int taillightRed = withAlpha(0xD92B2B, alpha);
        int reverseWhite = withAlpha(0xE8ECEF, alpha);
        boolean beaconFlash = ((int) (elapsed * 7.5) % 2) == 0;
        int beaconAmberL = withAlpha(beaconFlash ? 0xFFD54F : 0x8F4D00, alpha);
        int beaconAmberR = withAlpha(beaconFlash ? 0x8F4D00 : 0xFFD54F, alpha);

        // 1. Undercarriage chassis, front/rear axles, exhaust pipe & side step running board
        drawBox(pose, vc, b, -2.18, 0.28, -0.58, 2.18, 0.40, 0.58, bayDark, true);
        drawBox(pose, vc, b, -1.44, 0.30, -0.92, -1.32, 0.42, 0.92, trim, true);
        drawBox(pose, vc, b, 1.46, 0.30, -0.92, 1.58, 0.42, 0.92, trim, true);
        drawBox(pose, vc, b, -2.42, 0.24, 0.50, -1.85, 0.32, 0.58, steel, true);
        drawBox(pose, vc, b, -2.45, 0.23, 0.49, -2.38, 0.33, 0.59, chrome, false);
        drawBox(pose, vc, b, -0.74, 0.31, 0.96, 0.58, 0.38, 1.13, steel, true);

        // 2. Cargo interior bay, bulkhead divider, far-wall bench seat & dome lamp
        drawBox(pose, vc, b, -2.16, 0.44, -0.92, 0.98, 2.12, 0.92, bayDark, false);
        drawBox(pose, vc, b, -2.20, 0.42, -0.94, 1.00, 0.47, 0.94, seamDark, true);
        drawBox(pose, vc, b, -1.96, 0.47, -0.88, 0.72, 0.80, -0.46, seatOlive, true);
        drawBox(pose, vc, b, -1.96, 0.80, -0.90, 0.72, 1.24, -0.78, khakiDark, true);
        drawBox(pose, vc, b, 0.94, 0.46, -0.92, 1.04, 2.14, 0.92, khakiDark, true);
        drawBox(pose, vc, b, 0.93, 1.38, -0.45, 1.05, 1.84, 0.45, glass, false);
        if (doorOpen > 0.1) {
            drawBox(pose, vc, b, -0.35, 2.07, -0.18, 0.15, 2.12, 0.18, withAlpha(0xFFE082, alpha), false);
        }

        // 3. Main cargo walls + lower matte rocker molding + panel seams
        drawBox(pose, vc, b, -2.34, 0.44, -1.00, 1.08, 2.18, -0.90, khakiMain, true);
        drawBox(pose, vc, b, -2.34, 0.40, -1.015, 1.66, 0.58, -0.96, trim, true);
        // Near side (+Z) rear & center panels around sliding door opening (x in [-0.72, +0.58])
        drawBox(pose, vc, b, -2.34, 0.44, 0.90, -0.72, 2.18, 1.00, khakiMain, true);
        drawBox(pose, vc, b, 0.58, 0.44, 0.90, 1.08, 2.18, 1.00, khakiMain, true);
        drawBox(pose, vc, b, -2.34, 0.40, 0.96, -0.72, 0.58, 1.015, trim, true);
        drawBox(pose, vc, b, 0.58, 0.40, 0.96, 1.66, 0.58, 1.015, trim, true);
        drawBox(pose, vc, b, -0.72, 0.42, 0.88, 0.58, 0.48, 1.01, trim, true);
        drawBox(pose, vc, b, -0.72, 2.00, 0.88, 0.58, 2.18, 1.01, khakiMain, true);
        // Recessed horizontal body trim strip & wheel-arch flares + mudflaps
        drawBox(pose, vc, b, -2.35, 1.06, -1.018, -0.74, 1.12, -0.99, seamDark, false);
        drawBox(pose, vc, b, -2.35, 1.06, 0.99, -0.74, 1.12, 1.018, seamDark, false);
        drawWheelArch(pose, vc, b, -1.38, 1.0, trim);
        drawWheelArch(pose, vc, b, -1.38, -1.0, trim);
        drawWheelArch(pose, vc, b, 1.52, 1.0, trim);
        drawWheelArch(pose, vc, b, 1.52, -1.0, trim);

        // Multi-tone camo blotches (avoiding "ТЦК" decal zone)
        drawBox(pose, vc, b, -2.18, 0.72, 0.995, -1.48, 1.38, 1.012, camoDark, false);
        drawBox(pose, vc, b, -1.62, 1.44, 0.995, -0.86, 1.98, 1.012, camoLight, false);
        drawBox(pose, vc, b, -2.16, 0.74, -1.012, -1.42, 1.46, -0.995, camoDark, false);
        drawBox(pose, vc, b, 0.24, 0.76, -1.012, 0.96, 1.42, -0.995, camoLight, false);

        // 4. Chamfered roof, longitudinal ribs, steel roof rack, cargo box, antenna & dual strobe lightbar
        drawSlopedSection(pose, vc, b, -2.34, 1.16, 2.16, -2.24, 1.06, 2.28, -1.00, 1.00, khakiRoof, true);
        drawBox(pose, vc, b, -2.05, 2.27, -0.45, 0.85, 2.30, -0.35, khakiDark, true);
        drawBox(pose, vc, b, -2.05, 2.27, 0.35, 0.85, 2.30, 0.45, khakiDark, true);
        // Tubular steel roof rack + crossbars + olive equipment crate
        drawBox(pose, vc, b, -2.08, 2.29, -0.84, 0.74, 2.35, -0.78, trim, true);
        drawBox(pose, vc, b, -2.08, 2.29, 0.78, 0.74, 2.35, 0.84, trim, true);
        for (double rx : new double[]{-2.00, -1.10, -0.20, 0.68}) {
            drawBox(pose, vc, b, rx, 2.29, -0.84, rx + 0.06, 2.34, 0.84, trim, true);
        }
        drawBox(pose, vc, b, -1.85, 2.32, -0.58, -1.18, 2.58, 0.42, camoDark, true);
        drawBox(pose, vc, b, -1.86, 2.46, -0.59, -1.17, 2.50, 0.43, seamDark, false);
        // Whip radio antenna
        drawSlopedSection(pose, vc, b, -0.15, -0.11, 2.28, -0.48, -0.45, 2.86, -0.68, -0.65, trim, false);
        // Cab dual-strobe amber lightbar
        drawBox(pose, vc, b, 0.78, 2.27, -0.58, 1.02, 2.33, 0.58, steel, true);
        drawBox(pose, vc, b, 0.80, 2.32, -0.55, 1.00, 2.42, -0.18, beaconAmberL, false);
        drawBox(pose, vc, b, 0.80, 2.32, -0.18, 1.00, 2.41, 0.18, chrome, false);
        drawBox(pose, vc, b, 0.80, 2.32, 0.18, 1.00, 2.42, 0.55, beaconAmberR, false);

        // 5. True sloped VW/Sprinter cab, sloped hood, raked windshield, pillars, wipers & side mirrors
        drawSlopedSection(pose, vc, b, 1.04, 2.42, 0.44, 1.04, 2.34, 1.12, -0.98, 0.98, khakiMain, true);
        drawSlopedSection(pose, vc, b, 1.04, 2.34, 1.12, 1.04, 1.66, 1.36, -0.96, 0.96, khakiMain, true);
        drawBox(pose, vc, b, 1.72, 1.14, -0.56, 2.18, 1.37, 0.56, camoDark, true);
        // Upper cab sides + sun visor brow
        drawSlopedSection(pose, vc, b, 1.04, 1.70, 1.34, 1.04, 1.16, 2.16, -0.98, -0.84, khakiMain, true);
        drawSlopedSection(pose, vc, b, 1.04, 1.70, 1.34, 1.04, 1.16, 2.16, 0.84, 0.98, khakiMain, true);
        drawSlopedSection(pose, vc, b, 1.06, 1.18, 2.12, 1.04, 1.24, 2.20, -0.96, 0.96, khakiDark, true);
        // Raked windshield + reflection sheen + black windshield wipers
        drawSlopedSection(pose, vc, b, 1.62, 1.69, 1.36, 1.12, 1.20, 2.14, -0.84, 0.84, glass, false);
        drawSlopedSection(pose, vc, b, 1.65, 1.695, 1.44, 1.26, 1.31, 2.02, -0.55, -0.25, glassSheen, false);
        drawSlopedSection(pose, vc, b, 1.65, 1.695, 1.44, 1.26, 1.31, 2.02, 0.25, 0.55, glassSheen, false);
        drawSlopedSection(pose, vc, b, 1.68, 1.71, 1.36, 1.48, 1.51, 1.68, -0.62, -0.18, trim, false);
        drawSlopedSection(pose, vc, b, 1.68, 1.71, 1.36, 1.48, 1.51, 1.68, 0.14, 0.58, trim, false);

        // Angled front cab door windows (+Z and -Z), frames, handles & protruding wing mirrors
        drawAngledSideQuad(pose, vc, b, 1.10, 1.38, 1.66, 1.38, 1.20, 2.06, 1.10, 2.06, 0.985, true, glass);
        drawAngledSideQuad(pose, vc, b, 1.10, 1.38, 1.66, 1.38, 1.20, 2.06, 1.10, 2.06, -0.985, false, glass);
        drawAngledSideQuad(pose, vc, b, 1.24, 1.46, 1.38, 1.46, 1.22, 1.98, 1.14, 1.98, 0.992, true, glassSheen);
        drawBox(pose, vc, b, 1.03, 0.56, 0.98, 1.06, 2.10, 1.00, seamDark, false);
        drawBox(pose, vc, b, 1.03, 0.56, -1.00, 1.06, 2.10, -0.98, seamDark, false);
        drawBox(pose, vc, b, 1.14, 1.06, 0.99, 1.28, 1.14, 1.03, trim, false);
        drawBox(pose, vc, b, 1.14, 1.06, -1.03, 1.28, 1.14, -0.99, trim, false);
        drawWingMirror(pose, vc, b, 1.50, 1.42, 0.98, true, trim, mirrorGlass);
        drawWingMirror(pose, vc, b, 1.50, 1.42, -0.98, false, trim, mirrorGlass);

        // 6. Front bumper, bullbar ("кенгурятник"), 3-slat grille, dual headlights, fog lights & license plate
        drawSlopedSection(pose, vc, b, 2.26, 2.48, 0.34, 2.28, 2.45, 0.62, -1.03, 1.03, trim, true);
        drawBox(pose, vc, b, 2.34, 0.68, -0.50, 2.42, 1.02, 0.50, bayDark, false);
        for (double gy : new double[]{0.73, 0.83, 0.93}) {
            drawBox(pose, vc, b, 2.39, gy, -0.48, 2.43, gy + 0.045, 0.48, steel, true);
        }
        drawBox(pose, vc, b, 2.40, 0.78, -0.09, 2.44, 0.92, 0.09, chrome, false);
        // Dual headlights + amber corner turn signals + fog lights
        drawBox(pose, vc, b, 2.37, 0.72, -0.84, 2.43, 0.96, -0.54, headlight, false);
        drawBox(pose, vc, b, 2.37, 0.72, 0.54, 2.43, 0.96, 0.84, headlight, false);
        drawBox(pose, vc, b, 2.35, 0.72, -0.95, 2.42, 0.94, -0.84, blinker, false);
        drawBox(pose, vc, b, 2.35, 0.72, 0.84, 2.42, 0.94, 0.95, blinker, false);
        drawBox(pose, vc, b, 2.46, 0.41, -0.78, 2.49, 0.53, -0.56, headlight, false);
        drawBox(pose, vc, b, 2.46, 0.41, 0.56, 2.49, 0.53, 0.78, headlight, false);
        // Tubular steel bullbar wrapping the front nose
        drawBox(pose, vc, b, 2.46, 0.56, -0.62, 2.54, 0.64, 0.62, steel, true);
        drawBox(pose, vc, b, 2.47, 0.98, -0.56, 2.54, 1.05, 0.56, steel, true);
        drawBox(pose, vc, b, 2.47, 0.56, -0.54, 2.54, 1.04, -0.47, steel, true);
        drawBox(pose, vc, b, 2.47, 0.56, 0.47, 2.54, 1.04, 0.54, steel, true);
        drawLicensePlateFront(pose, vc, b, 2.49, 0.40, -0.24, 0.55, 0.24, alpha);

        // 7. Detailed rear doors, windows, wiper, 3-chamber taillights, step bumper & license plate
        drawBox(pose, vc, b, -2.38, 0.44, -1.00, -2.20, 2.18, 1.00, khakiDark, true);
        drawBox(pose, vc, b, -2.395, 0.46, -0.02, -2.37, 2.14, 0.02, seamDark, false);
        drawBox(pose, vc, b, -2.44, 0.33, -1.03, -2.32, 0.52, 1.03, trim, true);
        drawBox(pose, vc, b, -2.47, 0.29, -0.22, -2.36, 0.36, 0.22, steel, true);
        // Rear windows, hinges, handle, 3rd brake light & corner 3-chamber taillights
        drawBox(pose, vc, b, -2.395, 1.56, -0.78, -2.37, 2.02, -0.14, glass, false);
        drawBox(pose, vc, b, -2.395, 1.56, 0.14, -2.37, 2.02, 0.78, glass, false);
        drawBox(pose, vc, b, -2.405, 1.62, -0.46, -2.38, 1.94, -0.42, trim, false);
        drawBox(pose, vc, b, -2.405, 2.08, -0.24, -2.38, 2.15, 0.24, taillightRed, false);
        for (double hy : new double[]{0.76, 1.82}) {
            drawBox(pose, vc, b, -2.405, hy, -0.96, -2.37, hy + 0.09, -0.88, trim, false);
            drawBox(pose, vc, b, -2.405, hy, 0.88, -2.37, hy + 0.09, 0.96, trim, false);
        }
        drawBox(pose, vc, b, -2.405, 0.62, -0.94, -2.37, 0.84, -0.72, taillightRed, false);
        drawBox(pose, vc, b, -2.405, 0.84, -0.94, -2.37, 0.98, -0.72, blinker, false);
        drawBox(pose, vc, b, -2.405, 0.98, -0.94, -2.37, 1.08, -0.72, reverseWhite, false);
        drawBox(pose, vc, b, -2.405, 0.62, 0.72, -2.37, 0.84, 0.94, taillightRed, false);
        drawBox(pose, vc, b, -2.405, 0.84, 0.72, -2.37, 0.98, 0.94, blinker, false);
        drawBox(pose, vc, b, -2.405, 0.98, 0.72, -2.37, 1.08, 0.94, reverseWhite, false);
        drawLicensePlateRear(pose, vc, b, -2.398, 0.62, -0.24, 0.77, 0.24, alpha);

        // 8. 4 True 12-Sided Cylindrical Rotating 3D Wheels
        drawWheel(pose, vc, b, -1.38, 0.37, 0.91, wheelAngleRad, tire, tireSide, rim, hub);
        drawWheel(pose, vc, b, -1.38, 0.37, -0.91, wheelAngleRad, tire, tireSide, rim, hub);
        drawWheel(pose, vc, b, 1.52, 0.37, 0.91, wheelAngleRad, tire, tireSide, rim, hub);
        drawWheel(pose, vc, b, 1.52, 0.37, -0.91, wheelAngleRad, tire, tireSide, rim, hub);

        // 9. Exterior Sliding Track Rail & Animated Sliding Cargo Door (+Z)
        drawBox(pose, vc, b, -2.26, 1.24, 1.00, -0.72, 1.30, 1.04, steel, true);
        double slideX = -doorOpen * 1.18;
        drawBox(pose, vc, b, -0.72 + slideX, 0.46, 0.99, 0.58 + slideX, 2.02, 1.06, khakiDark, true);
        drawBox(pose, vc, b, -0.72 + slideX, 0.44, 0.99, 0.58 + slideX, 0.58, 1.07, trim, true);
        drawBox(pose, vc, b, -0.58 + slideX, 1.34, 1.055, 0.44 + slideX, 1.88, 1.075, glass, false);
        drawAngledSideQuad(pose, vc, b, -0.44 + slideX, 1.38, -0.26 + slideX, 1.38, 0.04 + slideX, 1.84, -0.14 + slideX, 1.84, 1.078, true, glassSheen);
        drawBox(pose, vc, b, 0.42 + slideX, 1.02, 1.06, 0.52 + slideX, 1.16, 1.10, trim, false);

        // 10. Crisp Angled "ТЦК" Label on Sliding Side Door (+Z), Far Side (-Z), and Rear (-X)
        int badgeBg = withAlpha(0x1E2416, alpha);
        int textWhite = withAlpha(0xF6F8EE, alpha);
        drawTccLabelSide(pose, vc, b, -0.56 + slideX, 0.68, 1.07, 0.44 + slideX, 1.24, true, badgeBg, textWhite);
        drawTccLabelSide(pose, vc, b, -1.32, 0.98, -1.018, 0.16, 1.66, false, badgeBg, textWhite);
        drawTccLabelRear(pose, vc, b, -2.402, 0.90, -0.54, 1.44, 0.54, badgeBg, textWhite);
    }

    private static void drawWheelArch(
            PoseStack.Pose pose, VertexConsumer vc, LocalBasis b,
            double cx, double sideZ, int trimCol
    ) {
        double zIn = sideZ > 0 ? 0.97 : -1.07;
        double zOut = sideZ > 0 ? 1.07 : -0.97;
        drawBox(pose, vc, b, cx - 0.44, 0.36, zIn, cx - 0.36, 0.72, zOut, trimCol, true);
        drawBox(pose, vc, b, cx + 0.36, 0.36, zIn, cx + 0.44, 0.72, zOut, trimCol, true);
        drawBox(pose, vc, b, cx - 0.38, 0.70, zIn, cx + 0.38, 0.80, zOut, trimCol, true);
        // Rubber mudflap behind wheel
        drawBox(pose, vc, b, cx - 0.48, 0.14, zIn, cx - 0.41, 0.38, zOut, trimCol, false);
    }

    private static void drawWingMirror(
            PoseStack.Pose pose, VertexConsumer vc, LocalBasis b,
            double x, double y, double sideZ, boolean nearSide, int trimCol, int mirrorCol
    ) {
        double sign = nearSide ? 1.0 : -1.0;
        double z0 = sideZ;
        double zArm = sideZ + sign * 0.14;
        double zHousing = sideZ + sign * 0.24;
        drawBox(pose, vc, b, x, y + 0.04, Math.min(z0, zArm), x + 0.05, y + 0.08, Math.max(z0, zArm), trimCol, false);
        drawBox(pose, vc, b, x, y - 0.08, Math.min(z0, zArm), x + 0.05, y - 0.04, Math.max(z0, zArm), trimCol, false);
        drawBox(pose, vc, b, x - 0.05, y - 0.14, Math.min(zArm, zHousing), x + 0.08, y + 0.14, Math.max(zArm, zHousing), trimCol, true);
        drawBox(pose, vc, b, x - 0.06, y - 0.11, Math.min(zArm, zHousing) + 0.01, x - 0.045, y + 0.11, Math.max(zArm, zHousing) - 0.01, mirrorCol, false);
    }

    private static void drawLicensePlateFront(
            PoseStack.Pose pose, VertexConsumer vc, LocalBasis b,
            double xPlane, double y0, double z0, double y1, double z1, int alpha
    ) {
        drawBox(pose, vc, b, xPlane - 0.015, y0, z0, xPlane, y1, z1, withAlpha(0xEAECEF, alpha), false);
        drawBox(pose, vc, b, xPlane - 0.005, y0 + 0.02, z0 + 0.07, xPlane + 0.008, y1 - 0.02, z1 - 0.02, withAlpha(0x141618, alpha), false);
        drawBox(pose, vc, b, xPlane - 0.005, y0 + 0.06, z0 + 0.02, xPlane + 0.008, y1 - 0.02, z0 + 0.06, withAlpha(0x1E6BD6, alpha), false);
        drawBox(pose, vc, b, xPlane - 0.005, y0 + 0.02, z0 + 0.02, xPlane + 0.008, y0 + 0.06, z0 + 0.06, withAlpha(0xF5C400, alpha), false);
    }

    private static void drawLicensePlateRear(
            PoseStack.Pose pose, VertexConsumer vc, LocalBasis b,
            double xPlane, double y0, double z0, double y1, double z1, int alpha
    ) {
        drawBox(pose, vc, b, xPlane, y0, z0, xPlane + 0.015, y1, z1, withAlpha(0xEAECEF, alpha), false);
        drawBox(pose, vc, b, xPlane - 0.008, y0 + 0.02, z0 + 0.02, xPlane + 0.005, y1 - 0.02, z1 - 0.07, withAlpha(0x141618, alpha), false);
        drawBox(pose, vc, b, xPlane - 0.008, y0 + 0.06, z1 - 0.06, xPlane + 0.005, y1 - 0.02, z1 - 0.02, withAlpha(0x1E6BD6, alpha), false);
        drawBox(pose, vc, b, xPlane - 0.008, y0 + 0.02, z1 - 0.06, xPlane + 0.005, y0 + 0.06, z1 - 0.02, withAlpha(0xF5C400, alpha), false);
    }

    private static void drawWheel(
            PoseStack.Pose pose, VertexConsumer vc, LocalBasis b,
            double cx, double cy, double cz, double angleRad,
            int tireCol, int sideCol, int rimCol, int hubCol
    ) {
        drawCylinderZ(pose, vc, b, cx, cy, cz, 0.37, 0.14, 12, angleRad, tireCol, sideCol);
        drawCylinderZ(pose, vc, b, cx, cy, cz, 0.22, 0.155, 12, angleRad, rimCol, rimCol);
        drawCylinderZ(pose, vc, b, cx, cy, cz, 0.08, 0.172, 8, angleRad, hubCol, hubCol);
        double deg = Math.toDegrees(angleRad);
        for (int i = 0; i < 5; i++) {
            drawRotatedBox(pose, vc, b, cx, cy, cz, deg + i * 72.0, 0.0,
                    -0.025, 0.05, -0.165, 0.025, 0.21, 0.165, hubCol);
        }
    }

    private static void drawCylinderZ(
            PoseStack.Pose pose, VertexConsumer vc, LocalBasis b,
            double cx, double cy, double cz, double radius, double halfWidth, int segments,
            double phaseRad, int treadCol, int capCol
    ) {
        for (int i = 0; i < segments; i++) {
            double a0 = phaseRad + i * (Math.PI * 2.0 / segments);
            double a1 = phaseRad + (i + 1) * (Math.PI * 2.0 / segments);
            double x0 = cx + Math.cos(a0) * radius;
            double y0 = cy + Math.sin(a0) * radius;
            double x1 = cx + Math.cos(a1) * radius;
            double y1 = cy + Math.sin(a1) * radius;

            Vec3 cNear = b.toCam(cx, cy, cz + halfWidth);
            Vec3 cFar = b.toCam(cx, cy, cz - halfWidth);
            Vec3 p0n = b.toCam(x0, y0, cz + halfWidth);
            Vec3 p1n = b.toCam(x1, y1, cz + halfWidth);
            Vec3 p0f = b.toCam(x0, y0, cz - halfWidth);
            Vec3 p1f = b.toCam(x1, y1, cz - halfWidth);

            quad(pose, vc, p0f, p0n, p1n, p1f, treadCol);
            quad(pose, vc, cNear, p0n, p1n, cNear, capCol);
            quad(pose, vc, cFar, p1f, p0f, cFar, shadeColor(capCol, 0.85f));
        }
    }

    private static void drawOfficer(
            PoseStack.Pose pose, VertexConsumer vc, LocalBasis b,
            double ox, double oz, double stridePhase, double armPitchDeg, int alpha
    ) {
        int khakiSuit = withAlpha(0x556238, alpha);
        int vestDark = withAlpha(0x363F24, alpha);
        int pouch = withAlpha(0x495430, alpha);
        int boots = withAlpha(0x1B1E18, alpha);
        int belt = withAlpha(0x161814, alpha);
        int buckle = withAlpha(0x8E948C, alpha);
        int cap = withAlpha(0x46522E, alpha);
        int skin = withAlpha(0xD8AF8B, alpha);
        int shades = withAlpha(0x121519, alpha);

        double legSwing = Math.sin(stridePhase) * 32.0;
        // Left & right legs + knee pads + tactical boots
        drawRotatedBox(pose, vc, b, ox - 0.11, 0.76, oz, 0.0, legSwing,
                -0.09, -0.54, -0.09, 0.09, 0.0, 0.09, khakiSuit);
        drawRotatedBox(pose, vc, b, ox - 0.11, 0.76, oz, 0.0, legSwing,
                -0.08, -0.44, 0.07, 0.08, -0.32, 0.11, vestDark);
        drawRotatedBox(pose, vc, b, ox - 0.11, 0.76, oz, 0.0, legSwing,
                -0.10, -0.76, -0.11, 0.10, -0.54, 0.12, boots);

        drawRotatedBox(pose, vc, b, ox + 0.11, 0.76, oz, 0.0, -legSwing,
                -0.09, -0.54, -0.09, 0.09, 0.0, 0.09, khakiSuit);
        drawRotatedBox(pose, vc, b, ox + 0.11, 0.76, oz, 0.0, -legSwing,
                -0.08, -0.44, 0.07, 0.08, -0.32, 0.11, vestDark);
        drawRotatedBox(pose, vc, b, ox + 0.11, 0.76, oz, 0.0, -legSwing,
                -0.10, -0.76, -0.11, 0.10, -0.54, 0.12, boots);

        // Torso, plate-carrier vest, mag pouches & utility belt
        drawBox(pose, vc, b, ox - 0.23, 0.76, oz - 0.13, ox + 0.23, 1.46, oz + 0.13, khakiSuit, true);
        drawBox(pose, vc, b, ox - 0.245, 0.90, oz - 0.15, ox + 0.245, 1.40, oz + 0.15, vestDark, true);
        drawBox(pose, vc, b, ox - 0.24, 0.76, oz - 0.145, ox + 0.24, 0.85, oz + 0.145, belt, false);
        drawBox(pose, vc, b, ox - 0.05, 0.77, oz + 0.142, ox + 0.05, 0.84, oz + 0.16, buckle, false);
        for (double px : new double[]{-0.14, 0.0, 0.14}) {
            drawBox(pose, vc, b, ox + px - 0.05, 0.94, oz + 0.14, ox + px + 0.05, 1.12, oz + 0.18, pouch, true);
        }

        // Arms swinging / grabbing forward toward target (+Z)
        drawRotatedBox(pose, vc, b, ox - 0.31, 1.38, oz, 0.0, armPitchDeg,
                -0.08, -0.52, -0.08, 0.08, 0.04, 0.08, khakiSuit);
        drawRotatedBox(pose, vc, b, ox - 0.31, 1.38, oz, 0.0, armPitchDeg,
                -0.075, -0.62, -0.075, 0.075, -0.52, 0.075, skin);

        drawRotatedBox(pose, vc, b, ox + 0.31, 1.38, oz, 0.0, armPitchDeg * 0.92,
                -0.08, -0.52, -0.08, 0.08, 0.04, 0.08, khakiSuit);
        drawRotatedBox(pose, vc, b, ox + 0.31, 1.38, oz, 0.0, armPitchDeg * 0.92,
                -0.075, -0.62, -0.075, 0.075, -0.52, 0.075, skin);

        // Head, collar, military cap with visor & sunglasses
        drawBox(pose, vc, b, ox - 0.17, 1.47, oz - 0.17, ox + 0.17, 1.82, oz + 0.17, skin, true);
        drawBox(pose, vc, b, ox - 0.16, 1.66, oz + 0.165, ox + 0.16, 1.73, oz + 0.188, shades, false);
        drawBox(pose, vc, b, ox - 0.19, 1.78, oz - 0.19, ox + 0.19, 1.92, oz + 0.19, cap, true);
        drawBox(pose, vc, b, ox - 0.18, 1.76, oz + 0.16, ox + 0.18, 1.81, oz + 0.29, cap, true);
    }

    /** Draws dark plaque + crisp angled vector "ТЦК" text on the van's left (+Z) or right (-Z) side. */
    private static void drawTccLabelSide(
            PoseStack.Pose pose, VertexConsumer vc, LocalBasis b,
            double x0, double y0, double zPlane, double x1, double y1, boolean nearSide,
            int bgCol, int fgCol
    ) {
        double pad = 0.03;
        drawSideRect(pose, vc, b, x0, y0, x1, y1, zPlane, nearSide, bgCol);
        double gx0 = x0 + pad;
        double gx1 = x1 - pad;
        double gy0 = y0 + pad * 1.4;
        double gy1 = y1 - pad;
        double zFg = zPlane + (nearSide ? 0.008 : -0.008);

        for (double[] q : tccGlyphQuads()) {
            double u0 = nearSide ? q[0] : (1.0 - q[0]);
            double u1 = nearSide ? q[2] : (1.0 - q[2]);
            double u2 = nearSide ? q[4] : (1.0 - q[4]);
            double u3 = nearSide ? q[6] : (1.0 - q[6]);
            drawAngledSideQuad(
                    pose, vc, b,
                    lerp(gx0, gx1, u0), lerp(gy0, gy1, q[1]),
                    lerp(gx0, gx1, u1), lerp(gy0, gy1, q[3]),
                    lerp(gx0, gx1, u2), lerp(gy0, gy1, q[5]),
                    lerp(gx0, gx1, u3), lerp(gy0, gy1, q[7]),
                    zFg, nearSide, fgCol
            );
        }
    }

    /** Draws dark plaque + crisp angled vector "ТЦК" text on the van's rear panel (-X). */
    private static void drawTccLabelRear(
            PoseStack.Pose pose, VertexConsumer vc, LocalBasis b,
            double xPlane, double y0, double z0, double y1, double z1,
            int bgCol, int fgCol
    ) {
        drawRearRect(pose, vc, b, xPlane, y0, z0, y1, z1, bgCol);
        double gz0 = z0 + 0.04;
        double gz1 = z1 - 0.04;
        double gy0 = y0 + 0.05;
        double gy1 = y1 - 0.04;
        double xFg = xPlane - 0.008;

        for (double[] q : tccGlyphQuads()) {
            drawAngledRearQuad(
                    pose, vc, b,
                    lerp(gz0, gz1, 1.0 - q[0]), lerp(gy0, gy1, q[1]),
                    lerp(gz0, gz1, 1.0 - q[2]), lerp(gy0, gy1, q[3]),
                    lerp(gz0, gz1, 1.0 - q[4]), lerp(gy0, gy1, q[5]),
                    lerp(gz0, gz1, 1.0 - q[6]), lerp(gy0, gy1, q[7]),
                    xFg, fgCol
            );
        }
    }

    /** Quads (u0,v0, u1,v1, u2,v2, u3,v3) forming crisp "Т Ц К" with smooth angled K strokes. */
    private static List<double[]> tccGlyphQuads() {
        return List.of(
                // "Т": top crossbar + vertical stem
                rectQ(0.02, 0.78, 0.28, 0.96),
                rectQ(0.115, 0.14, 0.185, 0.96),

                // "Ц": left bar, right bar, bottom bar, right descender tail
                rectQ(0.35, 0.14, 0.415, 0.96),
                rectQ(0.535, 0.14, 0.60, 0.96),
                rectQ(0.35, 0.14, 0.64, 0.30),
                rectQ(0.575, 0.00, 0.64, 0.30),

                // "К": vertical stem + smooth diagonal upper & lower arms
                rectQ(0.70, 0.14, 0.765, 0.96),
                new double[]{0.76, 0.50, 0.89, 0.96, 0.96, 0.96, 0.82, 0.50},
                new double[]{0.76, 0.58, 0.82, 0.58, 0.96, 0.14, 0.89, 0.14}
        );
    }

    private static double[] rectQ(double u0, double v0, double u1, double v1) {
        return new double[]{u0, v0, u1, v0, u1, v1, u0, v1};
    }

    // ---- Low-level 3D Quad Geometry Helpers ----

    private static void drawSlopedSection(
            PoseStack.Pose pose, VertexConsumer vc, LocalBasis b,
            double xBotBack, double xBotFront, double yBot,
            double xTopBack, double xTopFront, double yTop,
            double z0, double z1,
            int baseColor, boolean shaded
    ) {
        Vec3 p000 = b.toCam(xBotBack, yBot, z0);
        Vec3 p100 = b.toCam(xBotFront, yBot, z0);
        Vec3 p010 = b.toCam(xTopBack, yTop, z0);
        Vec3 p110 = b.toCam(xTopFront, yTop, z0);
        Vec3 p001 = b.toCam(xBotBack, yBot, z1);
        Vec3 p101 = b.toCam(xBotFront, yBot, z1);
        Vec3 p011 = b.toCam(xTopBack, yTop, z1);
        Vec3 p111 = b.toCam(xTopFront, yTop, z1);
        emitBoxQuads(pose, vc, p000, p100, p010, p110, p001, p101, p011, p111, baseColor, shaded);
    }

    private static void drawAngledSideQuad(
            PoseStack.Pose pose, VertexConsumer vc, LocalBasis b,
            double ax, double ay, double bx, double by, double cx, double cy, double dx, double dy,
            double zPlane, boolean nearSide, int col
    ) {
        Vec3 p0 = b.toCam(ax, ay, zPlane);
        Vec3 p1 = b.toCam(bx, by, zPlane);
        Vec3 p2 = b.toCam(cx, cy, zPlane);
        Vec3 p3 = b.toCam(dx, dy, zPlane);
        if (nearSide) {
            quad(pose, vc, p0, p1, p2, p3, col);
        } else {
            quad(pose, vc, p1, p0, p3, p2, col);
        }
    }

    private static void drawAngledRearQuad(
            PoseStack.Pose pose, VertexConsumer vc, LocalBasis b,
            double az, double ay, double bz, double by, double cz, double cy, double dz, double dy,
            double xPlane, int col
    ) {
        Vec3 p0 = b.toCam(xPlane, ay, az);
        Vec3 p1 = b.toCam(xPlane, by, bz);
        Vec3 p2 = b.toCam(xPlane, cy, cz);
        Vec3 p3 = b.toCam(xPlane, dy, dz);
        quad(pose, vc, p0, p1, p2, p3, col);
    }

    private record LocalBasis(
            Vec3 originRelCam,
            Vec3 driveDir,
            Vec3 nearDir,
            double pivX,
            double pivY,
            double pivZ,
            double pitchZDeg
    ) {
        Vec3 toCam(double lx, double ly, double lz) {
            double rx = lx;
            double ry = ly;
            if (Math.abs(pitchZDeg) > 1e-4) {
                double rad = Math.toRadians(pitchZDeg);
                double c = Math.cos(rad);
                double s = Math.sin(rad);
                double dx = lx - pivX;
                double dy = ly - pivY;
                rx = pivX + dx * c - dy * s;
                ry = pivY + dx * s + dy * c;
            }
            return new Vec3(
                    originRelCam.x + driveDir.x * rx + nearDir.x * lz,
                    originRelCam.y + ry,
                    originRelCam.z + driveDir.z * rx + nearDir.z * lz
            );
        }
    }

    private static void drawRotatedBox(
            PoseStack.Pose pose, VertexConsumer vc, LocalBasis b,
            double cx, double cy, double cz,
            double rotZDeg, double rotXDeg,
            double x0, double y0, double z0, double x1, double y1, double z1,
            int baseColor
    ) {
        double rz = Math.toRadians(rotZDeg);
        double czr = Math.cos(rz);
        double szr = Math.sin(rz);
        double rx = Math.toRadians(rotXDeg);
        double cxr = Math.cos(rx);
        double sxr = Math.sin(rx);

        Vec3 p000 = rotPt(b, cx, cy, cz, czr, szr, cxr, sxr, x0, y0, z0);
        Vec3 p100 = rotPt(b, cx, cy, cz, czr, szr, cxr, sxr, x1, y0, z0);
        Vec3 p010 = rotPt(b, cx, cy, cz, czr, szr, cxr, sxr, x0, y1, z0);
        Vec3 p110 = rotPt(b, cx, cy, cz, czr, szr, cxr, sxr, x1, y1, z0);
        Vec3 p001 = rotPt(b, cx, cy, cz, czr, szr, cxr, sxr, x0, y0, z1);
        Vec3 p101 = rotPt(b, cx, cy, cz, czr, szr, cxr, sxr, x1, y0, z1);
        Vec3 p011 = rotPt(b, cx, cy, cz, czr, szr, cxr, sxr, x0, y1, z1);
        Vec3 p111 = rotPt(b, cx, cy, cz, czr, szr, cxr, sxr, x1, y1, z1);

        emitBoxQuads(pose, vc, p000, p100, p010, p110, p001, p101, p011, p111, baseColor, true);
    }

    private static Vec3 rotPt(
            LocalBasis b, double cx, double cy, double cz,
            double czr, double szr, double cxr, double sxr,
            double x, double y, double z
    ) {
        // Pitch/swing around local X axis (limbs toward/away +Z), then spin around local Z axis (wheels)
        double y1 = y * cxr - z * sxr;
        double z1 = y * sxr + z * cxr;
        double x2 = x * czr - y1 * szr;
        double y2 = x * szr + y1 * czr;
        return b.toCam(cx + x2, cy + y2, cz + z1);
    }

    private static void drawBox(
            PoseStack.Pose pose, VertexConsumer vc, LocalBasis b,
            double x0, double y0, double z0, double x1, double y1, double z1,
            int baseColor, boolean shaded
    ) {
        Vec3 p000 = b.toCam(x0, y0, z0);
        Vec3 p100 = b.toCam(x1, y0, z0);
        Vec3 p010 = b.toCam(x0, y1, z0);
        Vec3 p110 = b.toCam(x1, y1, z0);
        Vec3 p001 = b.toCam(x0, y0, z1);
        Vec3 p101 = b.toCam(x1, y0, z1);
        Vec3 p011 = b.toCam(x0, y1, z1);
        Vec3 p111 = b.toCam(x1, y1, z1);
        emitBoxQuads(pose, vc, p000, p100, p010, p110, p001, p101, p011, p111, baseColor, shaded);
    }

    private static void emitBoxQuads(
            PoseStack.Pose pose, VertexConsumer vc,
            Vec3 p000, Vec3 p100, Vec3 p010, Vec3 p110,
            Vec3 p001, Vec3 p101, Vec3 p011, Vec3 p111,
            int baseColor, boolean shaded
    ) {
        int topCol = shaded ? shadeColor(baseColor, 1.05f) : baseColor;
        int botCol = shaded ? shadeColor(baseColor, 0.62f) : baseColor;
        int frontCol = shaded ? shadeColor(baseColor, 0.94f) : baseColor;
        int backCol = shaded ? shadeColor(baseColor, 0.82f) : baseColor;
        int sideNear = shaded ? shadeColor(baseColor, 0.96f) : baseColor;
        int sideFar = shaded ? shadeColor(baseColor, 0.80f) : baseColor;

        quad(pose, vc, p010, p011, p111, p110, topCol);     // +Y top
        quad(pose, vc, p000, p100, p101, p001, botCol);     // -Y bottom
        quad(pose, vc, p001, p101, p111, p011, sideNear);   // +Z near
        quad(pose, vc, p100, p000, p010, p110, sideFar);    // -Z far
        quad(pose, vc, p101, p100, p110, p111, frontCol);   // +X front
        quad(pose, vc, p000, p001, p011, p010, backCol);    // -X rear
    }

    private static void drawSideRect(
            PoseStack.Pose pose, VertexConsumer vc, LocalBasis b,
            double x0, double y0, double x1, double y1, double zPlane, boolean nearSide, int col
    ) {
        Vec3 a = b.toCam(x0, y0, zPlane);
        Vec3 c = b.toCam(x1, y0, zPlane);
        Vec3 d = b.toCam(x1, y1, zPlane);
        Vec3 e = b.toCam(x0, y1, zPlane);
        if (nearSide) {
            quad(pose, vc, a, c, d, e, col);
        } else {
            quad(pose, vc, c, a, e, d, col);
        }
    }

    private static void drawRearRect(
            PoseStack.Pose pose, VertexConsumer vc, LocalBasis b,
            double xPlane, double y0, double z0, double y1, double z1, int col
    ) {
        Vec3 a = b.toCam(xPlane, y0, z0);
        Vec3 c = b.toCam(xPlane, y0, z1);
        Vec3 d = b.toCam(xPlane, y1, z1);
        Vec3 e = b.toCam(xPlane, y1, z0);
        quad(pose, vc, a, c, d, e, col);
    }

    private static void quad(
            PoseStack.Pose pose, VertexConsumer vc,
            Vec3 a, Vec3 b, Vec3 c, Vec3 d, int argb
    ) {
        vc.addVertex(pose, (float) a.x, (float) a.y, (float) a.z).setColor(argb);
        vc.addVertex(pose, (float) b.x, (float) b.y, (float) b.z).setColor(argb);
        vc.addVertex(pose, (float) c.x, (float) c.y, (float) c.z).setColor(argb);
        vc.addVertex(pose, (float) d.x, (float) d.y, (float) d.z).setColor(argb);
    }

    private static int withAlpha(int rgb, int alpha) {
        return ((alpha & 0xFF) << 24) | (rgb & 0x00FFFFFF);
    }

    private static int shadeColor(int argb, float mul) {
        int a = (argb >>> 24) & 0xFF;
        int r = Math.max(0, Math.min(255, Math.round(((argb >>> 16) & 0xFF) * mul)));
        int g = Math.max(0, Math.min(255, Math.round(((argb >>> 8) & 0xFF) * mul)));
        int b = Math.max(0, Math.min(255, Math.round((argb & 0xFF) * mul)));
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    private static LivingEntityRenderState captureLivingSnapshot(EntityRenderDispatcher dispatcher, LivingEntity target) {
        try {
            EntityRenderState raw = dispatcher.extractEntity(target, 1.0f);
            if (raw instanceof LivingEntityRenderState state) {
                state.scoreText = null;
                state.leashStates = null;
                state.shadowPieces.clear();
                state.deathTime = 0.0f;
                state.hasRedOverlay = false;
                state.isUpsideDown = false;
                state.displayFireAnimation = false;
                state.pose = Pose.STANDING;
                return state;
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static void playLocal(Minecraft mc, Vec3 pos, SoundEvent ev, float volume, float pitch) {
        if (mc.level != null && ev != null && volume > 0.01f) {
            mc.level.playLocalSound(pos.x, pos.y, pos.z, ev, SoundSource.PLAYERS, volume, pitch, false);
        }
    }
}
