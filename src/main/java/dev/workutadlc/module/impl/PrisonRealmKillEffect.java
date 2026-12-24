package dev.workutadlc.module.impl;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.workutadlc.render.ColorUtil;
import dev.workutadlc.render.Draw3D;
import dev.workutadlc.render.VisualStealth;
import dev.workutadlc.theme.M3ColorScheme;
import dev.workutadlc.theme.M3ThemeManager;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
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
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * High-contrast 3D "Prison Realm" (Тюремное царство / Göumonkyō) kill effect:
 * renders an articulated 6-face ivory-bone & obsidian Prison Realm cube with detailed tracking eyes,
 * high-contrast crimson-magenta cursed seal rings, hexagram runes, spiralling chains binding
 * the upright victim, vortex absorption, violent snap-shut, and heavy gravity slam.
 */
public final class PrisonRealmKillEffect {
    public static final double TOTAL_DURATION_SEC = 5.4;

    public enum Phase {
        SUMMON,
        BIND,
        SEAL,
        SLAM,
        SETTLE,
        DONE
    }

    public record TimelineFrame(
            Phase phase,
            double cubeY,
            double cubeScale,
            double faceExpand,
            double eyeOpen,
            double cubeYawDeg,
            double cubeTiltDeg,
            double sealRadius,
            double tendrilProgress,
            boolean targetVisible,
            double targetLiftY,
            double targetScale,
            double targetSpinDeg,
            double slamShock,
            float alpha
    ) {
    }

    private static final class ActivePrisonScene {
        final int targetId;
        final Vec3 anchor;
        final float targetBaseYawDeg;
        final LivingEntityRenderState snapshot;
        final long startedAtNanos;
        final boolean soundEnabled;
        final float soundVolume;
        final boolean useThemeColor;
        final boolean starBurst;
        Phase lastSoundPhase;
        int tickCounter;

        ActivePrisonScene(
                int targetId,
                Vec3 anchor,
                float targetBaseYawDeg,
                LivingEntityRenderState snapshot,
                boolean soundEnabled,
                float soundVolume,
                boolean useThemeColor,
                boolean starBurst
        ) {
            this.targetId = targetId;
            this.anchor = anchor;
            this.targetBaseYawDeg = targetBaseYawDeg;
            this.snapshot = snapshot;
            this.startedAtNanos = System.nanoTime();
            this.soundEnabled = soundEnabled;
            this.soundVolume = soundVolume;
            this.useThemeColor = useThemeColor;
            this.starBurst = starBurst;
        }
    }

    private static final CopyOnWriteArrayList<ActivePrisonScene> SCENES = new CopyOnWriteArrayList<>();
    private static final Set<Integer> HIDDEN_ENTITY_IDS = ConcurrentHashMap.newKeySet();
    private static volatile boolean initialized;

    private static final int CHAIN_COUNT = 6;
    private static final int CHAIN_SAMPLES = 18;
    private static final float[] CX = new float[CHAIN_SAMPLES];
    private static final float[] CY = new float[CHAIN_SAMPLES];
    private static final float[] CZ = new float[CHAIN_SAMPLES];
    private static final float[] CHW = new float[CHAIN_SAMPLES];
    private static final int[] CBODY = new int[CHAIN_SAMPLES];
    private static final int[] CCORE = new int[CHAIN_SAMPLES];

    private PrisonRealmKillEffect() {
    }

    public static synchronized void init() {
        if (initialized) {
            return;
        }
        try {
            LevelRenderEvents.COLLECT_SUBMITS.register(PrisonRealmKillEffect::onCollectSubmits);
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

    public static void spawn(
            Minecraft mc,
            LivingEntity target,
            Vec3 deathPos,
            float deathYawDeg,
            LivingEntityRenderState cachedSnapshot,
            boolean soundEnabled,
            float volume,
            boolean useThemeColor,
            boolean starBurst,
            boolean hideVanillaEntity
    ) {
        if (mc == null || target == null || mc.level == null) {
            return;
        }
        long nowNanos = System.nanoTime();
        for (ActivePrisonScene existing : SCENES) {
            if (existing.targetId == target.getId() && (nowNanos - existing.startedAtNanos) < 1_500_000_000L) {
                return;
            }
        }
        while (SCENES.size() >= 4) {
            ActivePrisonScene oldest = SCENES.removeFirst();
            if (oldest != null) {
                HIDDEN_ENTITY_IDS.remove(oldest.targetId);
            }
        }

        Vec3 anchor = deathPos != null ? deathPos : target.position();
        float baseYaw = Float.isFinite(deathYawDeg) ? deathYawDeg : target.getYRot();
        LivingEntityRenderState snapshot = cachedSnapshot != null
                ? cachedSnapshot
                : TccBusKillEffect.captureSnapshotSafe(mc, target);

        ActivePrisonScene scene = new ActivePrisonScene(
                target.getId(),
                anchor,
                baseYaw,
                snapshot,
                soundEnabled,
                volume,
                useThemeColor,
                starBurst
        );
        if (hideVanillaEntity) {
            HIDDEN_ENTITY_IDS.add(target.getId());
        } else {
            HIDDEN_ENTITY_IDS.remove(target.getId());
        }
        SCENES.add(scene);

        if (soundEnabled && mc.level != null) {
            playLocal(mc, anchor, SoundEvents.RESPAWN_ANCHOR_CHARGE, volume * 0.90f, 0.58f);
        }
    }

    public static void tick(Minecraft mc) {
        if (mc == null || mc.level == null) {
            clear();
            return;
        }
        long now = System.nanoTime();
        for (ActivePrisonScene scene : SCENES) {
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
                    case BIND -> SoundEvents.CHAIN_PLACE;
                    case SEAL -> SoundEvents.BEACON_DEACTIVATE;
                    case SLAM -> SoundEvents.ANVIL_LAND;
                    case SETTLE -> SoundEvents.RESPAWN_ANCHOR_DEPLETE.value();
                    default -> null;
                };
                float pitch = switch (f.phase()) {
                    case BIND -> 0.65f;
                    case SEAL -> 0.55f;
                    case SLAM -> 0.62f;
                    case SETTLE -> 0.50f;
                    default -> 1.0f;
                };
                if (ev != null) {
                    playLocal(mc, scene.anchor, ev, scene.soundVolume * 0.92f, pitch);
                }
                if (f.phase() == Phase.SLAM) {
                    playLocal(mc, scene.anchor, SoundEvents.BELL_RESONATE, scene.soundVolume * 0.72f, 0.45f);
                }
            }

            scene.tickCounter++;
            if (scene.tickCounter % 2 == 0) {
                if (f.phase() == Phase.BIND || f.phase() == Phase.SEAL) {
                    double angle = elapsed * 6.5;
                    double r = Math.max(0.35, 1.35 * (1.0 - Math.max(0.0, (elapsed - 2.05) / 1.2)));
                    mc.level.addParticle(
                            ParticleTypes.WITCH,
                            scene.anchor.x + Math.cos(angle) * r,
                            scene.anchor.y + f.targetLiftY() + 0.5,
                            scene.anchor.z + Math.sin(angle) * r,
                            0.0, 0.04, 0.0
                    );
                } else if (f.phase() == Phase.SLAM && f.slamShock() > 0.25) {
                    mc.level.addParticle(
                            ParticleTypes.CRIMSON_SPORE,
                            scene.anchor.x,
                            scene.anchor.y + 0.3,
                            scene.anchor.z,
                            0.0, 0.06, 0.0
                    );
                }
            }
        }
    }

    /**
     * Pure deterministic animation evaluator for Prison Realm phases (also covered by unit tests).
     */
    public static TimelineFrame evaluateTimeline(double elapsedSec) {
        double t = Math.max(0.0, elapsedSec);
        if (t >= TOTAL_DURATION_SEC) {
            return new TimelineFrame(
                    Phase.DONE, 0.42, 0.0, 0.0, 0.0, 0.0, 0.0,
                    0.0, 0.0, false, 0.0, 0.0, 0.0, 0.0, 0.0f
            );
        }

        // Phase 1: SUMMON (0.00 - 0.85s) — Ground seal expands, cube drops in, eyes snap open
        if (t < 0.85) {
            double u = t / 0.85;
            double inv = 1.0 - u;
            double ease = 1.0 - inv * inv * inv;
            double cubeY = lerp(2.65, 1.25, ease);
            double cubeScale = smoothstep(0.0, 0.25, u) * 0.92;
            double eyeOpen = smoothstep(0.35, 0.85, u);
            double yaw = u * 45.0;
            double sealRadius = 2.65 * ease;
            return new TimelineFrame(
                    Phase.SUMMON, cubeY, cubeScale, 0.0, eyeOpen, yaw, 8.0 * (1.0 - ease),
                    sealRadius, 0.0, true, 0.08 * ease, 1.0, 0.0, 0.0, 1.0f
            );
        }

        // Phase 2: BIND (0.85 - 2.05s) — 6 cube faces split open; cursed chains coil around victim
        if (t < 2.05) {
            double u = (t - 0.85) / 1.20;
            double openU = smoothstep(0.0, 0.65, u);
            double cubeY = 1.25 + Math.sin(t * 3.5) * 0.05;
            double faceExpand = openU * 1.05;
            double yaw = 45.0 + u * 85.0;
            double tilt = Math.sin(u * Math.PI) * 14.0;
            double sealRadius = 2.65 + Math.sin(u * Math.PI * 2.0) * 0.12;
            double tendril = smoothstep(0.05, 0.85, u);
            double targetLift = 0.08 + 0.36 * smoothstep(0.15, 0.95, u);
            double targetSpin = Math.sin(t * 20.0) * 16.0;
            return new TimelineFrame(
                    Phase.BIND, cubeY, 0.95, faceExpand, 1.0, yaw, tilt,
                    sealRadius, tendril, true, targetLift, 1.0, targetSpin, 0.0, 1.0f
            );
        }

        // Phase 3: SEAL (2.05 - 3.25s) — Vortex implosion pulls & shrinks victim into cube core
        if (t < 3.25) {
            double u = (t - 2.05) / 1.20;
            double pullU = smoothstep(0.0, 0.92, u);
            double cubeY = lerp(1.25, 1.15, pullU);
            double faceExpand = lerp(1.05, 0.58, smoothstep(0.45, 1.0, u));
            double yaw = 130.0 + (u * u) * 290.0;
            double tilt = 12.0 * Math.cos(u * Math.PI);
            double sealRadius = lerp(2.65, 1.85, u);
            double targetLift = lerp(0.44, 1.08, pullU);
            double targetScale = Math.max(0.04, 1.0 - Math.pow(pullU, 0.78) * 0.96);
            boolean targetVis = u < 0.93;
            double targetSpin = u * 480.0;
            return new TimelineFrame(
                    Phase.SEAL, cubeY, 0.98, faceExpand, 1.0, yaw, tilt,
                    sealRadius, 1.0 - u * 0.45, targetVis, targetLift, targetScale, targetSpin, 0.0, 1.0f
            );
        }

        // Phase 4: SLAM (3.25 - 4.10s) — Faces snap violently shut & drop heavily to cracked seal
        if (t < 4.10) {
            double u = (t - 3.25) / 0.85;
            double snapU = smoothstep(0.0, 0.28, u);
            double faceExpand = lerp(0.58, 0.0, snapU);
            double dropU = smoothstep(0.28, 0.72, u);
            double bounce = u > 0.72 ? Math.abs(Math.sin(((u - 0.72) / 0.28) * Math.PI)) * 0.14 : 0.0;
            double cubeY = lerp(1.15, 0.42, dropU * dropU) + bounce;
            double eyeOpen = 0.25 + 0.75 * smoothstep(0.35, 0.80, u);
            double slamShock = u >= 0.25 ? Math.max(0.0, 1.0 - (u - 0.25) / 0.65) : (1.0 - snapU * 0.4);
            double sealRadius = lerp(1.85, 3.15, Math.min(1.0, Math.max(0.0, (u - 0.25) / 0.65)));
            return new TimelineFrame(
                    Phase.SLAM, cubeY, 1.0, faceExpand, eyeOpen, 420.0 + u * 30.0, 0.0,
                    sealRadius, 0.0, false, 0.0, 0.0, 0.0, slamShock, 1.0f
            );
        }

        // Phase 5: SETTLE (4.10 - 5.40s) — Sealed Prison Realm glares, blinks, and fades out cleanly
        double u = (t - 4.10) / 1.30;
        double blink = (u > 0.35 && u < 0.52) ? 1.0 - Math.sin(((u - 0.35) / 0.17) * Math.PI) * 0.9 : 1.0;
        float alpha = u > 0.50 ? (float) Math.max(0.0, 1.0 - (u - 0.50) / 0.50) : 1.0f;
        return new TimelineFrame(
                Phase.SETTLE, 0.42, 1.0, 0.0, blink, 450.0, 0.0,
                3.15, 0.0, false, 0.0, 0.0, 0.0, 0.0, alpha
        );
    }

    // ---- 3D Rendering ----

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
        M3ColorScheme scheme = M3ThemeManager.getInstance().getScheme();

        Vector3f camRight = new Vector3f(1.0f, 0.0f, 0.0f);
        Vector3f camUp = new Vector3f(0.0f, 1.0f, 0.0f);
        if (cam.orientation != null) {
            camRight.rotate(cam.orientation);
            camUp.rotate(cam.orientation);
        }

        for (ActivePrisonScene scene : SCENES) {
            double elapsed = (now - scene.startedAtNanos) * 1e-9;
            TimelineFrame f = evaluateTimeline(elapsed);
            if (f.phase() == Phase.DONE || f.alpha() <= 0.01f) {
                continue;
            }

            // 1. Captured living entity suspended inside seal & pulled into the cube singularity
            if (f.targetVisible() && scene.snapshot != null) {
                scene.snapshot.deathTime = 0.0f;
                scene.snapshot.hasRedOverlay = false;
                scene.snapshot.isUpsideDown = false;
                scene.snapshot.pose = Pose.STANDING;
                scene.snapshot.bodyRot = scene.targetBaseYawDeg + (float) f.targetSpinDeg();
                scene.snapshot.yRot = 0.0f;
                scene.snapshot.walkAnimationSpeed = f.phase() == Phase.BIND ? 0.65f : 0.0f;
                scene.snapshot.walkAnimationPos = (float) (elapsed * 12.0);

                poseStack.pushPose();
                poseStack.translate(
                        scene.anchor.x - camPos.x,
                        scene.anchor.y + f.targetLiftY() - camPos.y,
                        scene.anchor.z - camPos.z
                );
                float ts = (float) f.targetScale();
                if (ts < 0.999f) {
                    poseStack.scale(ts, ts, ts);
                }
                dispatcher.submit(scene.snapshot, cam, 0.0, 0.0, 0.0, poseStack, collector);
                poseStack.popPose();
            }

            float ox = (float) (scene.anchor.x - camPos.x);
            float oy = (float) (scene.anchor.y - camPos.y);
            float oz = (float) (scene.anchor.z - camPos.z);

            int primaryCol = scene.useThemeColor ? scheme.primary() : 0xFFFF1744;
            int accentCol = scene.useThemeColor ? scheme.tertiary() : 0xFFD946EF;
            int goldIrisCol = scene.useThemeColor ? scheme.secondary() : 0xFFFFB703;
            float alpha = f.alpha();

            // 2. Solid High-Contrast Shaded 3D Prison Realm Cube (6 Eye-Faces + Core + Monoliths)
            collector.submitCustomGeometry(poseStack, RenderTypes.debugQuads(), (pose, vc) -> {
                renderSolidPrisonRealm(
                        pose, vc, ox, oy, oz, f, elapsed,
                        primaryCol, accentCol, goldIrisCol, alpha
                );
            });

            // 3. Additive Cursed Seal Rings, Hexagram Runes, Chains & Shockwave
            collector.submitCustomGeometry(poseStack, Draw3D.worldAdditive(), (pose, vc) -> {
                renderAdditiveCursedEnergy(
                        pose, vc, ox, oy, oz, f, elapsed,
                        primaryCol, accentCol, goldIrisCol, alpha
                );
            });

            // 4. Billboard Eye Glints, Singularity Core Glow & Impact Star Sparks
            collector.submitCustomGeometry(poseStack, Draw3D.worldBillboard(Draw3D.STAR_TEX), (pose, vc) -> {
                renderBillboardGlints(
                        pose, vc, ox, oy, oz, f, elapsed,
                        camRight, camUp, primaryCol, accentCol, goldIrisCol, scene.starBurst, alpha
                );
            });
        }
    }

    private static void renderSolidPrisonRealm(
            PoseStack.Pose pose, VertexConsumer vc,
            float ox, float oy, float oz,
            TimelineFrame f, double elapsed,
            int primaryCol, int accentCol, int goldIrisCol, float alpha
    ) {
        int a = Math.max(0, Math.min(255, Math.round(alpha * 255.0f)));
        int obsidianDark = withAlpha(0x07040B, a);
        int obsidianSocket = withAlpha(0x160D1E, a);
        int boneIvory = withAlpha(0xF4ECE0, a);
        int boneShade = withAlpha(0xC9BCA8, a);
        int boneGroove = withAlpha(0x281B30, a);
        int scleraWhite = withAlpha(0xFFFDF8, a);
        int irisCrimson = withAlpha(primaryCol, a);
        int irisGold = withAlpha(goldIrisCol, a);
        int pupilBlack = withAlpha(0x040107, a);
        int coreViolet = withAlpha(accentCol, Math.round(alpha * 240.0f));
        int glintWhite = withAlpha(0xFFFFFF, a);

        double yawRad = Math.toRadians(f.cubeYawDeg());
        double tiltRad = Math.toRadians(f.cubeTiltDeg());
        float cy = oy + (float) f.cubeY();
        float scale = (float) f.cubeScale();
        float halfSize = 0.44f * scale;
        float expand = (float) (f.faceExpand() * 0.72 * scale);

        Quaternionf cubeRot = new Quaternionf()
                .rotateY((float) yawRad)
                .rotateX((float) tiltRad)
                .rotateZ((float) (tiltRad * 0.5));

        // Inner Singularity Core visible while unfolded
        if (f.faceExpand() > 0.05) {
            Quaternionf coreRot = new Quaternionf().rotateY((float) (elapsed * 4.5)).rotateX((float) (elapsed * 2.2));
            float coreRadius = (float) (0.22 * scale * (0.7 + 0.3 * Math.sin(elapsed * 8.0)));
            Draw3D.emitOctahedronCrystal(pose, vc, ox, cy, oz, coreRot, coreRadius, coreRadius * 1.45f, irisCrimson);
            Draw3D.emitOctahedronCrystal(pose, vc, ox, cy, oz, coreRot.invert(), coreRadius * 0.68f, coreRadius * 0.95f, coreViolet);
        }

        // Solid inner obsidian core box (visible when faces are closed or cracked open)
        if (f.faceExpand() < 0.85) {
            float innerHalf = halfSize * (f.faceExpand() < 0.08 ? 0.94f : 0.62f);
            emitOrientedBox(pose, vc, ox, cy, oz, cubeRot, 0, 0, 0, innerHalf, innerHalf, innerHalf, obsidianDark);
        }

        // 6 Articulated Eye-Faces (+Z, -Z, +X, -X, +Y, -Y)
        Vector3f nVec = new Vector3f();
        Vector3f uVec = new Vector3f();
        Vector3f vVec = new Vector3f();

        float[][] faceAxes = {
                {0, 0, 1, 1, 0, 0, 0, 1, 0},   // +Z Front
                {0, 0, -1, -1, 0, 0, 0, 1, 0}, // -Z Back
                {1, 0, 0, 0, 0, -1, 0, 1, 0},  // +X Right
                {-1, 0, 0, 0, 0, 1, 0, 1, 0},  // -X Left
                {0, 1, 0, 1, 0, 0, 0, 0, -1},  // +Y Top
                {0, -1, 0, 1, 0, 0, 0, 0, 1}   // -Y Bottom
        };

        for (int faceIdx = 0; faceIdx < 6; faceIdx++) {
            float[] ax = faceAxes[faceIdx];
            nVec.set(ax[0], ax[1], ax[2]).rotate(cubeRot);
            uVec.set(ax[3], ax[4], ax[5]).rotate(cubeRot);
            vVec.set(ax[6], ax[7], ax[8]).rotate(cubeRot);

            float faceDist = halfSize + expand;
            float fcx = ox + nVec.x * faceDist;
            float fcy = cy + nVec.y * faceDist;
            float fcz = oz + nVec.z * faceDist;

            // Thick obsidian backplate behind each face
            emitFacePlate(pose, vc, fcx, fcy, fcz, nVec, uVec, vVec,
                    -halfSize, halfSize, -halfSize, halfSize, -0.055f * scale, 0.0f, obsidianDark);

            // Recessed eye socket pad
            float eyeZone = halfSize * 0.64f;
            emitFaceQuad(pose, vc, fcx, fcy, fcz, nVec, uVec, vVec,
                    -eyeZone, eyeZone, -eyeZone, eyeZone, 0.004f * scale, obsidianSocket);

            // 4 Carved Ivory-Bone Border Frame Bars (Protruding 3D relief)
            float frameThickness = halfSize * 0.24f;
            float frameDepth = 0.042f * scale;
            emitFacePlate(pose, vc, fcx, fcy, fcz, nVec, uVec, vVec,
                    -halfSize, halfSize, halfSize - frameThickness, halfSize, 0.0f, frameDepth, boneIvory);
            emitFacePlate(pose, vc, fcx, fcy, fcz, nVec, uVec, vVec,
                    -halfSize, halfSize, -halfSize, -halfSize + frameThickness, 0.0f, frameDepth, boneIvory);
            emitFacePlate(pose, vc, fcx, fcy, fcz, nVec, uVec, vVec,
                    -halfSize, -halfSize + frameThickness, -halfSize + frameThickness, halfSize - frameThickness, 0.0f, frameDepth, boneShade);
            emitFacePlate(pose, vc, fcx, fcy, fcz, nVec, uVec, vVec,
                    halfSize - frameThickness, halfSize, -halfSize + frameThickness, halfSize - frameThickness, 0.0f, frameDepth, boneShade);

            // 4 Raised 3D Corner Bone Clasps & Etched Center Grooves for crisp detail
            float clasp = frameThickness * 1.18f;
            float claspDepth = 0.062f * scale;
            emitFacePlate(pose, vc, fcx, fcy, fcz, nVec, uVec, vVec,
                    -halfSize, -halfSize + clasp, halfSize - clasp, halfSize, 0.0f, claspDepth, boneIvory);
            emitFacePlate(pose, vc, fcx, fcy, fcz, nVec, uVec, vVec,
                    halfSize - clasp, halfSize, halfSize - clasp, halfSize, 0.0f, claspDepth, boneIvory);
            emitFacePlate(pose, vc, fcx, fcy, fcz, nVec, uVec, vVec,
                    -halfSize, -halfSize + clasp, -halfSize, -halfSize + clasp, 0.0f, claspDepth, boneIvory);
            emitFacePlate(pose, vc, fcx, fcy, fcz, nVec, uVec, vVec,
                    halfSize - clasp, halfSize, -halfSize, -halfSize + clasp, 0.0f, claspDepth, boneIvory);

            float grooveW = halfSize * 0.065f;
            emitFaceQuad(pose, vc, fcx, fcy, fcz, nVec, uVec, vVec,
                    -grooveW, grooveW, halfSize - frameThickness, halfSize, frameDepth + 0.003f * scale, boneGroove);
            emitFaceQuad(pose, vc, fcx, fcy, fcz, nVec, uVec, vVec,
                    -grooveW, grooveW, -halfSize, -halfSize + frameThickness, frameDepth + 0.003f * scale, boneGroove);

            // Detailed Multi-Layer Anatomical Eye (Sclera + Crimson Iris + Gold Flare + Vertical Pupil + Glint)
            float open = (float) f.eyeOpen();
            float eyeHalfH = eyeZone * 0.72f * Math.max(0.06f, open);
            float eyeHalfW = eyeZone * 0.88f;

            // Subtle tracking gaze shift
            float gazeU = (float) Math.sin(elapsed * 2.8 + faceIdx * 1.1) * eyeHalfW * 0.14f;
            float gazeV = (float) Math.cos(elapsed * 2.1 + faceIdx * 0.7) * eyeHalfH * 0.12f;

            // Bright white octagon sclera
            emitFaceOctagon(pose, vc, fcx, fcy, fcz, nVec, uVec, vVec,
                    0.0f, 0.0f, eyeHalfW, eyeHalfH, 0.008f * scale, scleraWhite);

            // Outer vivid crimson iris + inner blazing gold-amber iris ring
            float irisR = Math.min(eyeHalfW * 0.56f, eyeHalfH * 0.82f);
            if (open > 0.12f) {
                emitFaceOctagon(pose, vc, fcx, fcy, fcz, nVec, uVec, vVec,
                        gazeU, gazeV, irisR, irisR * Math.min(1.0f, open * 1.1f), 0.014f * scale, irisCrimson);
                emitFaceOctagon(pose, vc, fcx, fcy, fcz, nVec, uVec, vVec,
                        gazeU, gazeV, irisR * 0.62f, irisR * 0.62f * Math.min(1.0f, open * 1.1f), 0.019f * scale, irisGold);

                // Sharp diamond/slit abyss pupil
                float pupilW = irisR * 0.24f;
                float pupilH = irisR * 0.82f * Math.min(1.0f, open * 1.1f);
                emitFaceDiamond(pose, vc, fcx, fcy, fcz, nVec, uVec, vVec,
                        gazeU, gazeV, pupilW, pupilH, 0.024f * scale, pupilBlack);

                // Specular white highlight catchlight
                float gx = gazeU + irisR * 0.28f;
                float gy = gazeV + irisR * 0.30f;
                float gs = Math.max(0.018f * scale, irisR * 0.18f);
                emitFaceQuad(pose, vc, fcx, fcy, fcz, nVec, uVec, vVec,
                        gx - gs, gx + gs, gy - gs, gy + gs, 0.028f * scale, glintWhite);
            }

            // Articulated closing eyelids when blinking or opening
            float lidClose = 1.0f - open;
            if (lidClose > 0.02f) {
                float lidCov = eyeZone * lidClose * 0.96f;
                emitFacePlate(pose, vc, fcx, fcy, fcz, nVec, uVec, vVec,
                        -eyeZone, eyeZone, eyeZone - lidCov, eyeZone, 0.029f * scale, 0.044f * scale, obsidianDark);
                emitFacePlate(pose, vc, fcx, fcy, fcz, nVec, uVec, vVec,
                        -eyeZone, eyeZone, -eyeZone, -eyeZone + lidCov, 0.029f * scale, 0.044f * scale, obsidianDark);
            }
        }

        // 6 Orbiting Obsidian Seal Monoliths around perimeter during active phases
        double pillarR = Math.max(1.3, f.sealRadius() * 0.92);
        float pillarH = f.phase() == Phase.SETTLE ? 0.55f : 0.95f;
        Quaternionf pillarQuat = new Quaternionf();
        for (int i = 0; i < 6; i++) {
            double ang = elapsed * 0.85 + i * (Math.PI / 3.0);
            float px = ox + (float) (Math.cos(ang) * pillarR);
            float pz = oz + (float) (Math.sin(ang) * pillarR);
            float bob = (float) Math.sin(elapsed * 3.2 + i) * 0.12f;
            float py = oy + 0.62f + bob;
            pillarQuat.identity().rotateY((float) -ang);
            Draw3D.emitOctahedronCrystal(pose, vc, px, py, pz, pillarQuat, 0.11f, pillarH * 0.36f, obsidianDark);
            Draw3D.emitOctahedronCrystal(pose, vc, px, py, pz, pillarQuat, 0.055f, pillarH * 0.22f, irisCrimson);
        }
    }

    private static void renderAdditiveCursedEnergy(
            PoseStack.Pose pose, VertexConsumer vc,
            float ox, float oy, float oz,
            TimelineFrame f, double elapsed,
            int primaryCol, int accentCol, int goldIrisCol, float alpha
    ) {
        int crimsonGlow = ColorUtil.scaleAlpha(primaryCol, 0.88f * alpha);
        int violetGlow = ColorUtil.scaleAlpha(accentCol, 0.78f * alpha);
        int goldGlow = ColorUtil.scaleAlpha(goldIrisCol, 0.92f * alpha);
        int whiteCore = ColorUtil.scaleAlpha(0xFFF5F8, 0.92f * alpha);
        int zeroGlow = ColorUtil.withAlpha(primaryCol, 0);

        float r = (float) f.sealRadius();
        if (r > 0.1f) {
            // Concentric dual-color cursed seal rings on ground
            Draw3D.emitGroundRing(pose, vc, ox, oy + 0.04f, oz,
                    Math.max(0.05f, r - 0.36f), r, zeroGlow, crimsonGlow, 48);
            Draw3D.emitGroundRing(pose, vc, ox, oy + 0.05f, oz,
                    r * 0.58f, r * 0.70f, ColorUtil.withAlpha(accentCol, 0), violetGlow, 40);
            Draw3D.emitGroundRing(pose, vc, ox, oy + 0.06f, oz,
                    Math.max(0.04f, r * 0.24f), r * 0.32f, ColorUtil.withAlpha(goldIrisCol, 0), goldGlow, 32);

            // Rotating 6-pointed cursed hexagram seal (2 overlapping triangles)
            double rot1 = elapsed * 0.75;
            double rot2 = rot1 + Math.PI / 3.0;
            float hexR = r * 0.86f;
            float hexY = oy + 0.055f;
            for (int tri = 0; tri < 2; tri++) {
                double base = tri == 0 ? rot1 : rot2;
                int col = tri == 0 ? crimsonGlow : violetGlow;
                for (int i = 0; i < 3; i++) {
                    double a0 = base + i * (Math.PI * 2.0 / 3.0);
                    double a1 = base + (i + 1) * (Math.PI * 2.0 / 3.0);
                    Draw3D.emitBeamRibbon(pose, vc,
                            ox + (float) Math.cos(a0) * hexR, hexY, oz + (float) Math.sin(a0) * hexR,
                            ox + (float) Math.cos(a1) * hexR, hexY, oz + (float) Math.sin(a1) * hexR,
                            0.055f, 0.055f, col, col);
                }
            }
        }

        // Expanding radial slam shockwave ring
        if (f.slamShock() > 0.02) {
            float s = (float) (1.0 - f.slamShock());
            float shockR = 0.6f + s * 4.4f;
            int shockCol = ColorUtil.scaleAlpha(goldIrisCol, (float) f.slamShock() * 0.95f * alpha);
            Draw3D.emitGroundRing(pose, vc, ox, oy + 0.10f + s * 0.25f, oz,
                    Math.max(0.1f, shockR - 0.52f), shockR,
                    ColorUtil.withAlpha(goldIrisCol, 0), shockCol, 44);
        }

        // 6 Spiralling Cursed Chains / Tendrils wrapping the target during BIND & SEAL
        if (f.tendrilProgress() > 0.02) {
            float prog = (float) f.tendrilProgress();
            float cy = oy + (float) f.cubeY();
            for (int c = 0; c < CHAIN_COUNT; c++) {
                double phaseAng = c * (Math.PI * 2.0 / CHAIN_COUNT) + elapsed * 1.4;
                for (int s = 0; s < CHAIN_SAMPLES; s++) {
                    float u = s / (float) (CHAIN_SAMPLES - 1);
                    float maxU = prog;
                    float fu = u * maxU;
                    double swirl = phaseAng + fu * Math.PI * 2.8;
                    float rad = 1.45f * (1.0f - fu * 0.72f);
                    CX[s] = ox + (float) Math.cos(swirl) * rad;
                    CY[s] = lerp(oy + 0.08f, cy, fu) + (float) Math.sin(fu * Math.PI) * 0.35f;
                    CZ[s] = oz + (float) Math.sin(swirl) * rad;
                    CHW[s] = 0.042f * (1.0f - fu * 0.25f);
                    int bodyCol = ColorUtil.lerp(primaryCol, accentCol, fu);
                    CBODY[s] = ColorUtil.scaleAlpha(bodyCol, 0.90f * alpha * Math.min(1.0f, prog * 1.4f));
                    CCORE[s] = whiteCore;
                }
                Draw3D.emitSmoothRibbonStrip(pose, vc, CX, CY, CZ, CHW, CBODY, CCORE, CHAIN_SAMPLES, false);
            }
        }

        // Pulsing vertical singularity vortex pillar during SEAL
        if (f.phase() == Phase.SEAL || f.phase() == Phase.SLAM) {
            float beamAlpha = f.phase() == Phase.SEAL ? 0.65f : (float) (f.slamShock() * 0.95);
            if (beamAlpha > 0.02f) {
                Draw3D.emitBeamRibbon(pose, vc,
                        ox, oy + 0.05f, oz,
                        ox, oy + (float) f.cubeY() + 2.8f, oz,
                        0.18f, 0.04f,
                        ColorUtil.scaleAlpha(primaryCol, beamAlpha * alpha),
                        ColorUtil.scaleAlpha(accentCol, 0.15f * alpha));
            }
        }
    }

    private static void renderBillboardGlints(
            PoseStack.Pose pose, VertexConsumer vc,
            float ox, float oy, float oz,
            TimelineFrame f, double elapsed,
            Vector3f right, Vector3f up,
            int primaryCol, int accentCol, int goldIrisCol,
            boolean starBurst, float alpha
    ) {
        float cy = oy + (float) f.cubeY();
        if (f.faceExpand() > 0.08) {
            float coreFlash = 0.65f + 0.35f * (float) Math.sin(elapsed * 12.0);
            Draw3D.emitBillboard(pose, vc, ox, cy, oz,
                    right.x, right.y, right.z, up.x, up.y, up.z,
                    0.58f * coreFlash,
                    ColorUtil.scaleAlpha(goldIrisCol, 0.92f * alpha),
                    (float) (elapsed * 2.5));
        }
        if (starBurst && f.slamShock() > 0.05) {
            float shock = (float) f.slamShock();
            Draw3D.emitBillboard(pose, vc, ox, cy + 0.1f, oz,
                    right.x, right.y, right.z, up.x, up.y, up.z,
                    1.65f * shock,
                    ColorUtil.scaleAlpha(0xFFFFFFFF, 0.95f * shock * alpha),
                    shock * 3.0f);
            for (int i = 0; i < 6; i++) {
                double ang = i * (Math.PI / 3.0) + elapsed * 2.0;
                double dist = (1.0 - shock) * 2.6;
                float sx = ox + (float) Math.cos(ang) * (float) dist;
                float sz = oz + (float) Math.sin(ang) * (float) dist;
                int col = (i % 2 == 0) ? primaryCol : accentCol;
                Draw3D.emitBillboard(pose, vc, sx, oy + 0.25f + shock * 0.4f, sz,
                        right.x, right.y, right.z, up.x, up.y, up.z,
                        0.42f * shock,
                        ColorUtil.scaleAlpha(col, 0.90f * shock * alpha),
                        (float) ang);
            }
        }
    }

    // ---- Low-level Oriented Face & Box Builders ----

    private static void emitOrientedBox(
            PoseStack.Pose pose, VertexConsumer vc,
            float cx, float cy, float cz, Quaternionf rot,
            float lcX, float lcY, float lcZ,
            float hx, float hy, float hz, int color
    ) {
        Vector3f[] corners = new Vector3f[8];
        int idx = 0;
        for (int ix = -1; ix <= 1; ix += 2) {
            for (int iy = -1; iy <= 1; iy += 2) {
                for (int iz = -1; iz <= 1; iz += 2) {
                    corners[idx++] = new Vector3f(lcX + ix * hx, lcY + iy * hy, lcZ + iz * hz)
                            .rotate(rot).add(cx, cy, cz);
                }
            }
        }
        int top = shadeColor(color, 1.08f);
        int bot = shadeColor(color, 0.65f);
        int sideA = shadeColor(color, 0.96f);
        int sideB = shadeColor(color, 0.84f);
        // 0:(-,-,-) 1:(-,-,+) 2:(-,+,-) 3:(-,+,+) 4:(+,-,-) 5:(+,-,+) 6:(+,+,-) 7:(+,+,+)
        quad(pose, vc, corners[2], corners[3], corners[7], corners[6], top);
        quad(pose, vc, corners[0], corners[4], corners[5], corners[1], bot);
        quad(pose, vc, corners[1], corners[5], corners[7], corners[3], sideA);
        quad(pose, vc, corners[4], corners[0], corners[2], corners[6], sideB);
        quad(pose, vc, corners[5], corners[4], corners[6], corners[7], sideA);
        quad(pose, vc, corners[0], corners[1], corners[3], corners[2], sideB);
    }

    private static void emitFacePlate(
            PoseStack.Pose pose, VertexConsumer vc,
            float fx, float fy, float fz,
            Vector3f n, Vector3f u, Vector3f v,
            float u0, float u1, float v0, float v1,
            float d0, float d1, int color
    ) {
        Vector3f p000 = facePt(fx, fy, fz, n, u, v, u0, v0, d0);
        Vector3f p100 = facePt(fx, fy, fz, n, u, v, u1, v0, d0);
        Vector3f p110 = facePt(fx, fy, fz, n, u, v, u1, v1, d0);
        Vector3f p010 = facePt(fx, fy, fz, n, u, v, u0, v1, d0);

        Vector3f p001 = facePt(fx, fy, fz, n, u, v, u0, v0, d1);
        Vector3f p101 = facePt(fx, fy, fz, n, u, v, u1, v0, d1);
        Vector3f p111 = facePt(fx, fy, fz, n, u, v, u1, v1, d1);
        Vector3f p011 = facePt(fx, fy, fz, n, u, v, u0, v1, d1);

        int frontCol = shadeColor(color, 1.06f);
        int backCol = shadeColor(color, 0.68f);
        int rimCol = shadeColor(color, 0.88f);

        quad(pose, vc, p001, p101, p111, p011, frontCol); // outer +n
        quad(pose, vc, p100, p000, p010, p110, backCol);  // inner -n
        quad(pose, vc, p010, p011, p111, p110, rimCol);   // +v
        quad(pose, vc, p000, p100, p101, p001, backCol);  // -v
        quad(pose, vc, p100, p110, p111, p101, rimCol);   // +u
        quad(pose, vc, p001, p011, p010, p000, rimCol);   // -u
    }

    private static void emitFaceQuad(
            PoseStack.Pose pose, VertexConsumer vc,
            float fx, float fy, float fz,
            Vector3f n, Vector3f u, Vector3f v,
            float u0, float u1, float v0, float v1,
            float d, int color
    ) {
        Vector3f a = facePt(fx, fy, fz, n, u, v, u0, v0, d);
        Vector3f b = facePt(fx, fy, fz, n, u, v, u1, v0, d);
        Vector3f c = facePt(fx, fy, fz, n, u, v, u1, v1, d);
        Vector3f dd = facePt(fx, fy, fz, n, u, v, u0, v1, d);
        quad(pose, vc, a, b, c, dd, color);
        quad(pose, vc, a, dd, c, b, color);
    }

    private static void emitFaceOctagon(
            PoseStack.Pose pose, VertexConsumer vc,
            float fx, float fy, float fz,
            Vector3f n, Vector3f u, Vector3f v,
            float cu, float cv, float rx, float ry,
            float d, int color
    ) {
        Vector3f center = facePt(fx, fy, fz, n, u, v, cu, cv, d);
        int sides = 8;
        Vector3f prev = null;
        Vector3f first = null;
        for (int i = 0; i <= sides; i++) {
            double ang = i * (Math.PI * 2.0 / sides);
            Vector3f cur = facePt(fx, fy, fz, n, u, v,
                    cu + (float) Math.cos(ang) * rx,
                    cv + (float) Math.sin(ang) * ry, d);
            if (prev != null) {
                quad(pose, vc, center, prev, cur, center, color);
                quad(pose, vc, center, cur, prev, center, color);
            } else {
                first = cur;
            }
            prev = cur;
        }
        if (first != null && prev != null) {
            quad(pose, vc, center, prev, first, center, color);
        }
    }

    private static void emitFaceDiamond(
            PoseStack.Pose pose, VertexConsumer vc,
            float fx, float fy, float fz,
            Vector3f n, Vector3f u, Vector3f v,
            float cu, float cv, float hw, float hh,
            float d, int color
    ) {
        Vector3f a = facePt(fx, fy, fz, n, u, v, cu, cv - hh, d);
        Vector3f b = facePt(fx, fy, fz, n, u, v, cu + hw, cv, d);
        Vector3f c = facePt(fx, fy, fz, n, u, v, cu, cv + hh, d);
        Vector3f dd = facePt(fx, fy, fz, n, u, v, cu - hw, cv, d);
        quad(pose, vc, a, b, c, dd, color);
        quad(pose, vc, a, dd, c, b, color);
    }

    private static Vector3f facePt(
            float fx, float fy, float fz,
            Vector3f n, Vector3f u, Vector3f v,
            float pu, float pv, float pd
    ) {
        return new Vector3f(
                fx + u.x * pu + v.x * pv + n.x * pd,
                fy + u.y * pu + v.y * pv + n.y * pd,
                fz + u.z * pu + v.z * pv + n.z * pd
        );
    }

    private static void quad(
            PoseStack.Pose pose, VertexConsumer vc,
            Vector3f a, Vector3f b, Vector3f c, Vector3f d, int argb
    ) {
        vc.addVertex(pose, a.x, a.y, a.z).setColor(argb);
        vc.addVertex(pose, b.x, b.y, b.z).setColor(argb);
        vc.addVertex(pose, c.x, c.y, c.z).setColor(argb);
        vc.addVertex(pose, d.x, d.y, d.z).setColor(argb);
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

    private static double smoothstep(double edge0, double edge1, double x) {
        double t = Math.max(0.0, Math.min(1.0, (x - edge0) / (edge1 - edge0)));
        return t * t * (3.0 - 2.0 * t);
    }

    private static double lerp(double a, double b, double t) {
        return a + (b - a) * t;
    }

    private static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }

    private static void playLocal(Minecraft mc, Vec3 pos, SoundEvent ev, float volume, float pitch) {
        if (mc.level != null && ev != null && volume > 0.01f) {
            mc.level.playLocalSound(pos.x, pos.y, pos.z, ev, SoundSource.PLAYERS, volume, pitch, false);
        }
    }
}
