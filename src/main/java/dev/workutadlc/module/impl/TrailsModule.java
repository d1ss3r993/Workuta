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
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import org.joml.Vector3f;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Render module: true depth-tested 3D glowing gradient curtains, additive core ribbons,
 * floating orbs, and sparkle wakes sampled smoothly in frame-time.
 */
public final class TrailsModule extends Module {
    private record TrailPoint(double x, double y, double z, long timeMs) {
    }

    private final ModeSetting mode = addSetting(new ModeSetting(
            "Mode", "Unified trail & breadcrumb rendering style",
            List.of("Ribbon", "Line", "Orbs", "Sparkle"), "Ribbon"
    ));
    private final NumberSetting length = addSetting(new NumberSetting(
            "Length", "Trail fade duration", 0.5, 4.0, 0.1, 1.6, "s"
    ));
    private final NumberSetting width = addSetting(new NumberSetting(
            "Width", "Ribbon height, line bloom or orb radius", 1.5, 6.0, 0.25, 3.0, "dp"
    ));
    private final BooleanSetting firstPerson = addSetting(new BooleanSetting(
            "First Person", "Render own trail even in first-person camera", false
    ));
    private final BooleanSetting otherPlayers = addSetting(new BooleanSetting(
            "Other Players", "Render trails behind other players", false
    ));
    private final BooleanSetting glow = addSetting(new BooleanSetting(
            "Glow", "Render soft luminous bloom around trail", true
    ));

    private final Map<UUID, Deque<TrailPoint>> trails = new HashMap<>();
    private final Vector3f camRight = new Vector3f();
    private final Vector3f camUp = new Vector3f();
    private final float[] xsScratch = new float[200];
    private final float[] ysScratch = new float[200];
    private final float[] zsScratch = new float[200];
    private final float[] hwScratch = new float[200];
    private final int[] bodyColScratch = new int[200];
    private final int[] coreColScratch = new int[200];
    private ClientLevel lastLevel;

    public TrailsModule() {
        super("trails", "Trails",
                "Glowing 3D depth-tested gradient curtains, ribbons, orbs & sparkles",
                Category.RENDER, Bind.NONE, false);
    }

    @Override
    protected void onDisable() {
        trails.clear();
        lastLevel = null;
    }

    @Override
    public void onFrameUpdate(Minecraft mc, float dt) {
        if (!isEnabled() || mc == null || mc.level == null || mc.player == null) {
            trails.clear();
            lastLevel = null;
            return;
        }
        if (lastLevel != mc.level) {
            trails.clear();
            lastLevel = mc.level;
        }

        long now = System.currentTimeMillis();
        long maxAgeMs = Math.max(300L, Math.round(length.get() * 1000.0));
        float pt = mc.getDeltaTracker() != null ? mc.getDeltaTracker().getGameTimeDeltaPartialTick(true) : 1.0f;

        for (Player p : mc.level.players()) {
            if (p != mc.player && !otherPlayers.get()) {
                continue;
            }
            if (!p.isAlive() || p.isSpectator()) {
                continue;
            }
            Deque<TrailPoint> list = trails.computeIfAbsent(p.getUUID(), _ -> new ArrayDeque<>(160));
            double px = Mth.lerp(pt, p.xo, p.getX());
            double py = Mth.lerp(pt, p.yo, p.getY()) + 0.10;
            double pz = Mth.lerp(pt, p.zo, p.getZ());

            if (list.isEmpty()) {
                list.addLast(new TrailPoint(px, py, pz, now));
            } else {
                TrailPoint last = list.getLast();
                double dx = px - last.x();
                double dy = py - last.y();
                double dz = pz - last.z();
                double distSq = dx * dx + dy * dy + dz * dz;
                if (distSq > 100.0) {
                    // Clear on teleport so no giant line stretches across world
                    list.clear();
                    list.addLast(new TrailPoint(px, py, pz, now));
                } else if (distSq > 0.0036) {
                    list.addLast(new TrailPoint(px, py, pz, now));
                }
            }
            while (!list.isEmpty() && now - list.getFirst().timeMs() > maxAgeMs) {
                list.removeFirst();
            }
            while (list.size() > 160) {
                list.removeFirst();
            }
        }

        Iterator<Map.Entry<UUID, Deque<TrailPoint>>> it = trails.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, Deque<TrailPoint>> e = it.next();
            while (!e.getValue().isEmpty() && now - e.getValue().getFirst().timeMs() > maxAgeMs) {
                e.getValue().removeFirst();
            }
            if (e.getValue().isEmpty()) {
                it.remove();
            }
        }
    }

    @Override
    public void onWorldRender(WorldRender3D.Context ctx) {
        if (trails.isEmpty()) {
            return;
        }
        Minecraft mc = ctx.mc();
        Camera camera = mc.gameRenderer != null ? mc.gameRenderer.mainCamera() : null;
        float modAlpha = Mth.clamp(getToggleAnim().getValue(), 0.0f, 1.0f);
        if (modAlpha <= 0.02f) {
            return;
        }

        M3ColorScheme scheme = M3ThemeManager.getInstance().getScheme();
        long now = ctx.nowMs();
        long maxAgeMs = Math.max(300L, Math.round(length.get() * 1000.0));
        float w = width.getFloat();
        String curMode = mode.get();
        boolean bloom = glow.get() && HardwareProfile.getInstance().allowHeavyGlow();
        float ribbonH = Mth.clamp(w * 0.24f, 0.35f, 1.35f);
        double cx = ctx.camX(), cy = ctx.camY(), cz = ctx.camZ();

        if ("Ribbon".equals(curMode) || "Sparkle".equals(curMode) || "Line".equals(curMode)) {
            boolean lineOnly = "Line".equals(curMode);
            ctx.collector().submitCustomGeometry(ctx.poseStack(), Draw3D.worldAdditive(), (pose, vc) -> {
                for (Map.Entry<UUID, Deque<TrailPoint>> entry : trails.entrySet()) {
                    if (entry.getKey().equals(mc.player.getUUID()) && !firstPerson.get()
                            && camera != null && !camera.isDetached()) {
                        continue;
                    }
                    Deque<TrailPoint> dq = entry.getValue();
                    if (dq.size() < 2) continue;

                    int nPts = Math.min(dq.size(), xsScratch.length);
                    int idx = 0;
                    for (TrailPoint pt : dq) {
                        if (idx >= nPts) break;
                        float life = Mth.clamp(1.0f - (now - pt.timeMs()) / (float) maxAgeMs, 0.0f, 1.0f);
                        float u = (float) idx / Math.max(1, nPts - 1);
                        int col = ColorUtil.lerp(scheme.tertiary(), scheme.primary(), u);

                        xsScratch[idx] = (float) (pt.x() - cx);
                        ysScratch[idx] = (float) (pt.y() - cy) + (lineOnly ? 0.0f : 0.02f);
                        zsScratch[idx] = (float) (pt.z() - cz);
                        if (lineOnly) {
                            hwScratch[idx] = Mth.clamp(w * 0.022f * life, 0.015f, 0.18f);
                            bodyColScratch[idx] = ColorUtil.scaleAlpha(col, 0.88f * life * modAlpha);
                            coreColScratch[idx] = ColorUtil.scaleAlpha(ColorUtil.lerp(col, 0xFFFFFFFF, 0.45f), 0.94f * life * modAlpha);
                        } else {
                            hwScratch[idx] = 0.048f * life;
                            bodyColScratch[idx] = ColorUtil.scaleAlpha(col, 0.78f * life * modAlpha);
                            coreColScratch[idx] = ColorUtil.scaleAlpha(ColorUtil.lerp(col, 0xFFFFFFFF, 0.42f), 0.90f * life * modAlpha);
                        }
                        idx++;
                    }

                    if (!lineOnly) {
                        for (int i = 1; i < nPts; i++) {
                            int bot0 = bodyColScratch[i - 1];
                            int bot1 = bodyColScratch[i];
                            int top0 = ColorUtil.withAlpha(bot0, 0);
                            int top1 = ColorUtil.withAlpha(bot1, 0);
                            float x0 = xsScratch[i - 1], y0 = ysScratch[i - 1] - 0.02f, z0 = zsScratch[i - 1];
                            float x1 = xsScratch[i], y1 = ysScratch[i] - 0.02f, z1 = zsScratch[i];
                            Draw3D.emitQuad(pose, vc,
                                    x0, y0, z0, ColorUtil.scaleAlpha(bot0, 0.65f),
                                    x0, y0 + ribbonH, z0, top0,
                                    x1, y1 + ribbonH, z1, top1,
                                    x1, y1, z1, ColorUtil.scaleAlpha(bot1, 0.65f));
                            // Soft bottom AA feather skirt
                            Draw3D.emitQuad(pose, vc,
                                    x0, y0 - 0.06f, z0, top0,
                                    x0, y0, z0, ColorUtil.scaleAlpha(bot0, 0.65f),
                                    x1, y1, z1, ColorUtil.scaleAlpha(bot1, 0.65f),
                                    x1, y1 - 0.06f, z1, top1);
                        }
                    }
                    if (lineOnly || bloom) {
                        Draw3D.emitSmoothRibbonStrip(pose, vc, xsScratch, ysScratch, zsScratch,
                                hwScratch, bodyColScratch, coreColScratch, nPts, false);
                    }
                }
            });
        }

        if ("Orbs".equals(curMode) || "Sparkle".equals(curMode)) {
            ctx.fillCameraBasis(camRight, camUp);
            boolean stars = "Sparkle".equals(curMode);
            ctx.collector().submitCustomGeometry(ctx.poseStack(),
                    Draw3D.worldBillboard(stars ? Draw3D.STAR_TEX : Draw3D.BLOOM_TEX), (pose, vc) -> {
                for (Map.Entry<UUID, Deque<TrailPoint>> entry : trails.entrySet()) {
                    if (entry.getKey().equals(mc.player.getUUID()) && !firstPerson.get()
                            && camera != null && !camera.isDetached()) {
                        continue;
                    }
                    Deque<TrailPoint> dq = entry.getValue();
                    int idx = 0;
                    int total = dq.size();
                    int stride = stars ? 3 : 2;
                    for (TrailPoint pt : dq) {
                        if ((idx % stride) != 0) {
                            idx++;
                            continue;
                        }
                        float life = Mth.clamp(1.0f - (now - pt.timeMs()) / (float) maxAgeMs, 0.0f, 1.0f);
                        if (life <= 0.03f) {
                            idx++;
                            continue;
                        }
                        float u = (float) idx / Math.max(1, total - 1);
                        int col = ColorUtil.scaleAlpha(ColorUtil.lerp(scheme.tertiary(), scheme.primary(), u),
                                (stars ? 0.88f : 0.78f) * life * modAlpha);
                        float lift = stars ? (float) Math.sin(idx * 1.9 + now / 220.0) * 0.22f + 0.32f : 0.18f;
                        float r = Mth.clamp(w * 0.05f * life, 0.04f, 0.36f);
                        Draw3D.emitBillboard(pose, vc,
                                (float) (pt.x() - cx), (float) (pt.y() + lift - cy), (float) (pt.z() - cz),
                                camRight.x, camRight.y, camRight.z, camUp.x, camUp.y, camUp.z,
                                r, col, stars ? idx * 0.7f : 0.0f);
                        idx++;
                    }
                }
            });
        }
    }
}
