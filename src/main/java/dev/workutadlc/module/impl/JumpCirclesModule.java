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
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import org.joml.Vector3f;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Render module: true depth-tested 3D luminous ground shockwaves, rotating rune arcs,
 * additive neon waves, textured bloom halos, and rising sparks on jump takeoff.
 */
public final class JumpCirclesModule extends Module {
    private record JumpRing(double x, double y, double z, long createdAtMs, float rotOffset) {
    }

    private record Spark(double x, double y, double z, double vx, double vy, double vz, long createdAtMs, long lifeMs, float colorMix) {
    }

    private final ModeSetting style = addSetting(new ModeSetting(
            "Style", "Jump circle animation style",
            List.of("Wave", "Rune", "Pulse", "Neon", "Portal", "Ripple"), "Wave"
    ));
    private final NumberSetting maxRadius = addSetting(new NumberSetting(
            "Max Radius", "Maximum world radius of jump ripple", 0.9, 2.8, 0.1, 1.7, "m"
    ));
    private final NumberSetting duration = addSetting(new NumberSetting(
            "Duration", "Ripple animation lifetime", 0.4, 2.0, 0.05, 1.05, "s"
    ));
    private final BooleanSetting sparks = addSetting(new BooleanSetting(
            "Sparks", "Spawn rising glowing micro-sparks around jump ring", true
    ));
    private final BooleanSetting otherPlayers = addSetting(new BooleanSetting(
            "Other Players", "Also spawn circles when nearby players jump", true
    ));

    private final Deque<JumpRing> rings = new ArrayDeque<>();
    private final List<Spark> activeSparks = new ArrayList<>();
    private final Map<UUID, Boolean> prevOnGround = new HashMap<>();
    private final Set<UUID> activeUuidScratch = new HashSet<>();
    private final Vector3f camRight = new Vector3f();
    private final Vector3f camUp = new Vector3f();
    private final float[] xsScratch = new float[64];
    private final float[] ysScratch = new float[64];
    private final float[] zsScratch = new float[64];
    private final float[] hwScratch = new float[64];
    private final int[] bodyColScratch = new int[64];
    private final int[] coreColScratch = new int[64];
    private ClientLevel lastLevel;

    public JumpCirclesModule() {
        super("jump_circles", "JumpCircles",
                "Luminous 3D depth-tested jump shockwaves, runes & rising sparks",
                Category.RENDER, Bind.NONE, false);
    }

    @Override
    protected void onDisable() {
        rings.clear();
        activeSparks.clear();
        prevOnGround.clear();
        lastLevel = null;
    }

    @Override
    public void onTick(Minecraft mc) {
        if (mc == null || mc.level == null || mc.player == null) {
            rings.clear();
            activeSparks.clear();
            prevOnGround.clear();
            lastLevel = null;
            return;
        }
        if (lastLevel != mc.level) {
            rings.clear();
            activeSparks.clear();
            prevOnGround.clear();
            lastLevel = mc.level;
        }

        long now = System.currentTimeMillis();
        ThreadLocalRandom rng = ThreadLocalRandom.current();
        activeUuidScratch.clear();

        List<? extends Player> players = EntityCache.getInstance().isValidFor(mc.level)
                ? EntityCache.getInstance().getPlayers()
                : mc.level.players();
        for (int pi = 0, pn = players.size(); pi < pn; pi++) {
            Player p = players.get(pi);
            if (!otherPlayers.get() && p != mc.player) {
                continue;
            }
            if (!p.isAlive() || p.isSpectator()) {
                continue;
            }
            UUID uuid = p.getUUID();
            activeUuidScratch.add(uuid);
            boolean was = prevOnGround.getOrDefault(uuid, p.onGround());
            boolean curr = p.onGround();
            boolean jumped = p == mc.player
                    ? p.getDeltaMovement().y > 0.12
                    : (p.getY() - p.yo) > 0.05;
            if (was && !curr && jumped) {
                double rx = p.getX();
                double ry = (p == mc.player ? p.getY() : p.yo) + 0.03;
                double rz = p.getZ();
                rings.addLast(new JumpRing(rx, ry, rz, now, rng.nextFloat() * 6.28318f));
                if (rings.size() > 14) {
                    rings.removeFirst();
                }

                if (sparks.get()) {
                    int spawnCount = HardwareProfile.getInstance().scaleParticles(12, 5);
                    for (int i = 0; i < spawnCount; i++) {
                        double ang = (Math.PI * 2.0 * i) / spawnCount + rng.nextDouble(-0.22, 0.22);
                        double horizSpd = rng.nextDouble(0.7, 1.5);
                        activeSparks.add(new Spark(
                                rx + Math.cos(ang) * 0.25,
                                ry + 0.05,
                                rz + Math.sin(ang) * 0.25,
                                Math.cos(ang) * horizSpd,
                                rng.nextDouble(0.75, 1.85),
                                Math.sin(ang) * horizSpd,
                                now,
                                rng.nextLong(380L, 650L),
                                rng.nextFloat()
                        ));
                    }
                    while (activeSparks.size() > 96) {
                        activeSparks.removeFirst();
                    }
                }
            }
            prevOnGround.put(uuid, curr);
        }

        // Prevent UUID map growth when players leave chunk/server
        prevOnGround.keySet().retainAll(activeUuidScratch);

        long lifeMs = Math.max(300L, Math.round(duration.get() * 1000.0));
        while (!rings.isEmpty() && now - rings.getFirst().createdAtMs() > lifeMs) {
            rings.removeFirst();
        }
        Iterator<Spark> it = activeSparks.iterator();
        while (it.hasNext()) {
            Spark sp = it.next();
            if (now - sp.createdAtMs() > sp.lifeMs()) {
                it.remove();
            }
        }
    }

    @Override
    public void onWorldRender(WorldRender3D.Context ctx) {
        if (rings.isEmpty() && activeSparks.isEmpty()) {
            return;
        }
        float modAlpha = Mth.clamp(getToggleAnim().getValue(), 0.0f, 1.0f);
        if (modAlpha <= 0.02f) {
            return;
        }

        M3ColorScheme scheme = M3ThemeManager.getInstance().getScheme();
        long now = ctx.nowMs();
        long lifeMs = Math.max(300L, Math.round(duration.get() * 1000.0));
        float maxR = maxRadius.getFloat();
        String curStyle = style.get();
        int segs = Math.min(xsScratch.length - 1, HardwareProfile.getInstance().scaleSegments(56, 32));
        double cx = ctx.camX(), cy = ctx.camY(), cz = ctx.camZ();

        ctx.collector().submitCustomGeometry(ctx.poseStack(), Draw3D.worldAdditive(), (pose, vc) -> {
            for (JumpRing ring : rings) {
                float rawT = (now - ring.createdAtMs()) / (float) lifeMs;
                if (rawT < 0.0f || rawT >= 1.0f) continue;

                float invT = 1.0f - rawT;
                float ease = 1.0f - invT * invT * invT;
                float fade = (rawT < 0.14f ? rawT / 0.14f : (float) Math.pow(1.0f - (rawT - 0.14f) / 0.86f, 1.5)) * modAlpha;
                if (fade <= 0.02f) continue;

                float r = 0.22f + maxR * ease;
                float bandW = Mth.clamp(maxR * 0.28f * (1.0f - rawT * 0.35f), 0.12f, 0.55f);
                float rx = (float) (ring.x() - cx);
                float ry = (float) (ring.y() - cy);
                float rz = (float) (ring.z() - cz);
                if ("Ripple".equals(curStyle)) {
                    for(int i=0;i<3;i++) {
                        float u=(rawT-i*.12f)/(1-i*.12f);
                        if(u<0) continue;
                        float crest=.22f+maxR*(1-(1-u)*(1-u));
                        float width=.03f+.06f*(1-u);
                        int hue=ColorUtil.lerp(scheme.primary(),scheme.tertiary(),i*.5f);
                        int peak=ColorUtil.scaleAlpha(hue,fade*(1-.18f*i));
                        int edge=ColorUtil.scaleAlpha(hue,0);
                        float lift=ry+.012f+i*.009f;
                        Draw3D.emitGroundRing(pose,vc,rx,lift,rz,crest-2*width,crest,edge,peak,segs);
                        Draw3D.emitGroundRing(pose,vc,rx,lift,rz,crest,crest+width,peak,edge,segs);
                    }
                    continue;
                }

                double step = (Math.PI * 2.0) / segs;
                float rIn = Math.max(0.05f, r - bandW);
                float rOut = r;
                float rAaOut = rOut + bandW * 0.30f;
                boolean doEcho = "Neon".equals(curStyle) || "Pulse".equals(curStyle) || "Portal".equals(curStyle);
                float rEcho = Math.max(0.10f, r * 0.68f);

                for (int i = 0; i < segs; i++) {
                    double a0 = i * step;
                    double a1 = (i + 1) * step;
                    float g0 = (float) (0.5 + 0.5 * Math.sin(a0 * 2.0 + ring.rotOffset() + rawT * 4.5));
                    float g1 = (float) (0.5 + 0.5 * Math.sin(a1 * 2.0 + ring.rotOffset() + rawT * 4.5));
                    int col0 = ColorUtil.lerp(scheme.primary(), scheme.tertiary(), g0);
                    int col1 = ColorUtil.lerp(scheme.primary(), scheme.tertiary(), g1);

                    float c0 = (float) Math.cos(a0), s0 = (float) Math.sin(a0);
                    float c1 = (float) Math.cos(a1), s1 = (float) Math.sin(a1);

                    int innerClear0 = ColorUtil.withAlpha(col0, 0);
                    int innerClear1 = ColorUtil.withAlpha(col1, 0);
                    int rimCol0 = ColorUtil.scaleAlpha(col0, 0.85f * fade);
                    int rimCol1 = ColorUtil.scaleAlpha(col1, 0.85f * fade);

                    Draw3D.emitQuad(pose, vc,
                            rx + c0 * rIn, ry, rz + s0 * rIn, innerClear0,
                            rx + c0 * rOut, ry, rz + s0 * rOut, rimCol0,
                            rx + c1 * rOut, ry, rz + s1 * rOut, rimCol1,
                            rx + c1 * rIn, ry, rz + s1 * rIn, innerClear1);
                    // Outer soft AA feather rim
                    Draw3D.emitQuad(pose, vc,
                            rx + c0 * rOut, ry, rz + s0 * rOut, rimCol0,
                            rx + c0 * rAaOut, ry, rz + s0 * rAaOut, innerClear0,
                            rx + c1 * rAaOut, ry, rz + s1 * rAaOut, innerClear1,
                            rx + c1 * rOut, ry, rz + s1 * rOut, rimCol1);

                    if (doEcho) {
                        xsScratch[i] = rx + c0 * rEcho;
                        ysScratch[i] = ry + 0.015f;
                        zsScratch[i] = rz + s0 * rEcho;
                        hwScratch[i] = 0.036f;
                        bodyColScratch[i] = ColorUtil.scaleAlpha(col0, 0.62f * fade);
                        coreColScratch[i] = ColorUtil.scaleAlpha(ColorUtil.lerp(col0, 0xFFFFFFFF, 0.42f), 0.86f * fade);
                    }
                    if ("Rune".equals(curStyle) && (i % 3 == 0)) {
                        double rotAng = a0 + rawT * 2.2 + ring.rotOffset();
                        double rotNext = rotAng + step * 1.6;
                        int runeCol = ColorUtil.scaleAlpha(scheme.tertiary(), 0.90f * fade);
                        Draw3D.emitBeamRibbon(pose, vc,
                                rx + (float) Math.cos(rotAng) * r, ry + 0.02f, rz + (float) Math.sin(rotAng) * r,
                                rx + (float) Math.cos(rotNext) * r, ry + 0.02f, rz + (float) Math.sin(rotNext) * r,
                                0.036f, 0.036f, runeCol, runeCol);
                    }
                    if ("Portal".equals(curStyle)) {
                        float rOuterHalo = r + 0.16f;
                        Draw3D.emitQuad(pose, vc,
                                rx + c0 * r, ry, rz + s0 * r, ColorUtil.scaleAlpha(col0, 0.42f * fade),
                                rx + c0 * rOuterHalo, ry, rz + s0 * rOuterHalo, innerClear0,
                                rx + c1 * rOuterHalo, ry, rz + s1 * rOuterHalo, innerClear1,
                                rx + c1 * r, ry, rz + s1 * r, ColorUtil.scaleAlpha(col1, 0.42f * fade));
                    }
                }
                if (doEcho) {
                    Draw3D.emitSmoothRibbonStrip(pose, vc, xsScratch, ysScratch, zsScratch,
                            hwScratch, bodyColScratch, coreColScratch, segs, true);
                }
            }
        });

        // Glowing BLOOM_TEX sparks
        ctx.fillCameraBasis(camRight, camUp);
        if (!activeSparks.isEmpty()) {
            ctx.collector().submitCustomGeometry(ctx.poseStack(), Draw3D.worldBillboard(Draw3D.BLOOM_TEX), (pose, vc) -> {
                for (Spark sp : activeSparks) {
                    float st = (now - sp.createdAtMs()) / (float) sp.lifeMs();
                    if (st < 0.0f || st >= 1.0f) continue;
                    double ageSec = (now - sp.createdAtMs()) / 1000.0;
                    float sx = (float) (sp.x() + sp.vx() * ageSec - cx);
                    float sy = (float) (sp.y() + sp.vy() * ageSec - 2.6 * ageSec * ageSec - cy);
                    float sz = (float) (sp.z() + sp.vz() * ageSec - cz);
                    float sFade = (1.0f - st) * modAlpha;
                    int sCol = ColorUtil.scaleAlpha(ColorUtil.lerp(scheme.primary(), scheme.tertiary(), sp.colorMix()), 0.92f * sFade);
                    Draw3D.emitBillboard(pose, vc, sx, sy, sz,
                            camRight.x, camRight.y, camRight.z,
                            camUp.x, camUp.y, camUp.z,
                            0.085f * (1.0f - st * 0.4f), sCol, 0.0f);
                }
            });
        }
    }
}
