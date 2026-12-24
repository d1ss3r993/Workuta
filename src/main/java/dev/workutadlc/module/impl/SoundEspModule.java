package dev.workutadlc.module.impl;

import dev.workutadlc.bind.Bind;
import dev.workutadlc.module.Category;
import dev.workutadlc.module.Module;
import dev.workutadlc.module.setting.BooleanSetting;
import dev.workutadlc.module.setting.NumberSetting;
import dev.workutadlc.render.ColorUtil;
import dev.workutadlc.render.Draw3D;
import dev.workutadlc.render.HardwareProfile;
import dev.workutadlc.render.PulseDrawContext;
import dev.workutadlc.render.WorldProjection;
import dev.workutadlc.render.WorldRender3D;
import dev.workutadlc.theme.M3ColorScheme;
import dev.workutadlc.theme.M3ThemeManager;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import java.util.Iterator;
import java.util.LinkedList;
import java.util.List;
import java.util.Locale;

/**
 * Render module (Rockstar SoundESP inspired + upgraded):
 * visualizes important spatial sounds (Explosions, Ender Pearls, Totem pops, Tridents,
 * Fireworks, Chests, Footsteps) with expanding 3D acoustic ripple rings & glowing distance badges.
 */
public final class SoundEspModule extends Module {
    public enum SoundCategory {
        EXPLOSION("TNT / Boom", 0xFFEF4444),
        TELEPORT("Pearl / TP", 0xFFA855F7),
        TOTEM("Totem Pop", 0xFFFACC15),
        PROJECTILE("Projectile", 0xFF38BDF8),
        COMBAT("Hit / Sword", 0xFFF97316),
        CONTAINER("Chest", 0xFF22C55E),
        STEP("Step", 0xFF94A3B8);

        final String label;
        final int color;

        SoundCategory(String label, int color) {
            this.label = label;
            this.color = color;
        }
    }

    private record SoundWave(
            double x, double y, double z, SoundCategory cat, long createdAtMs
    ) {
    }

    private record Tag(float x, float y, float w, float h, String text, int col, float alpha) {
    }

    private final NumberSetting maxDistance = addSetting(new NumberSetting(
            "Max Distance", "Maximum radius to track spatial sounds", 8.0, 96.0, 4.0, 48.0, "m"
    ));
    private final NumberSetting duration = addSetting(new NumberSetting(
            "Duration", "Ripple & badge lifetime", 0.5, 4.0, 0.1, 1.8, "s"
    ));
    private final BooleanSetting rings3d = addSetting(new BooleanSetting(
            "3D Rings", "Draw expanding 3D acoustic shockwave rings in world", true
    ));
    private final BooleanSetting showLabels = addSetting(new BooleanSetting(
            "Show Labels", "Draw color-coded sound badges with distance", true
    ));
    private final BooleanSetting footsteps = addSetting(new BooleanSetting(
            "Footsteps", "Include nearby entity footstep & swim sounds", false
    ));
    private final BooleanSetting glow = addSetting(new BooleanSetting(
            "Glow", "Render additive bloom behind sound badges", true
    ));

    private final List<SoundWave> waves = new LinkedList<>();
    private final List<Tag> tagsBuf = new java.util.ArrayList<>(24);

    public SoundEspModule() {
        super("sound_esp", "SoundESP", "3D acoustic ripple rings & badges for Explosions, Pearls, Totems & Steps",
                Category.RENDER, Bind.NONE, false);
    }

    @Override
    protected void onDisable() {
        synchronized (waves) {
            waves.clear();
        }
    }

    public static SoundCategory classifySoundPath(String path, boolean includeFootsteps) {
        if (path == null || path.isEmpty()) {
            return null;
        }
        String p = path.toLowerCase(Locale.ROOT);
        if (p.contains("explode") || p.contains("tnt") || p.contains("creeper.primed") || p.contains("wind_charge.burst")) {
            return SoundCategory.EXPLOSION;
        }
        if (p.contains("totem.use")) {
            return SoundCategory.TOTEM;
        }
        if (p.contains("enderman.teleport") || p.contains("chorus_fruit.teleport") || p.contains("ender_pearl")) {
            return SoundCategory.TELEPORT;
        }
        if (p.contains("arrow.shoot") || p.contains("crossbow.shoot") || p.contains("trident.throw")
                || p.contains("trident.return") || p.contains("firework_rocket.launch") || p.contains("bow.shoot")) {
            return SoundCategory.PROJECTILE;
        }
        if (p.contains("player.attack") || p.contains("shield.block") || p.contains("shield.break")
                || p.contains("mace.smash") || p.contains("anvil.land")) {
            return SoundCategory.COMBAT;
        }
        if (p.contains("chest.open") || p.contains("ender_chest.open") || p.contains("shulker_box.open") || p.contains("barrel.open")) {
            return SoundCategory.CONTAINER;
        }
        if (includeFootsteps && (p.contains(".step") || p.contains(".swim") || p.contains("splash"))) {
            return SoundCategory.STEP;
        }
        return null;
    }

    public void onSoundPlayed(SoundInstance sound) {
        if (!isEnabled() || sound == null || sound.isRelative() || sound.getIdentifier() == null) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null || mc.level == null) {
            return;
        }
        SoundCategory cat = classifySoundPath(sound.getIdentifier().getPath(), footsteps.get());
        if (cat == null) {
            return;
        }
        double sx = sound.getX(), sy = sound.getY(), sz = sound.getZ();
        double dSq = mc.player.distanceToSqr(sx, sy, sz);
        double maxD = maxDistance.get();
        if (dSq > maxD * maxD) {
            return;
        }
        // Ignore player's own footsteps within 1.1m
        if (cat == SoundCategory.STEP && dSq < 1.25) {
            return;
        }
        long now = System.currentTimeMillis();
        synchronized (waves) {
            // Merge rapid bursts from the exact same spot (<0.8m & <180ms)
            for (int i = waves.size() - 1; i >= 0; i--) {
                SoundWave w = waves.get(i);
                if ((now - w.createdAtMs()) < 180L && w.cat() == cat) {
                    double dx = w.x() - sx, dy = w.y() - sy, dz = w.z() - sz;
                    if (dx * dx + dy * dy + dz * dz < 0.8) {
                        return;
                    }
                }
            }
            waves.add(new SoundWave(sx, sy, sz, cat, now));
            if (waves.size() > 36) {
                waves.removeFirst();
            }
        }
    }

    private List<SoundWave> snapshotAndPrune(long now, long lifeMs) {
        synchronized (waves) {
            Iterator<SoundWave> it = waves.iterator();
            while (it.hasNext()) {
                if ((now - it.next().createdAtMs()) >= lifeMs) {
                    it.remove();
                }
            }
            return waves.isEmpty() ? List.of() : List.copyOf(waves);
        }
    }

    @Override
    public void onWorldRender(WorldRender3D.Context ctx) {
        if (!rings3d.get()) {
            return;
        }
        float modAlpha = Mth.clamp(getToggleAnim().getValue(), 0.0f, 1.0f);
        if (modAlpha <= 0.02f) {
            return;
        }
        long now = ctx.nowMs();
        long lifeMs = Math.max(400L, Math.round(duration.get() * 1000.0));
        List<SoundWave> snap = snapshotAndPrune(now, lifeMs);
        if (snap.isEmpty()) {
            return;
        }

        double cx = ctx.camX(), cy = ctx.camY(), cz = ctx.camZ();
        int segs = HardwareProfile.getInstance().scaleSegments(48, 28);
        ctx.collector().submitCustomGeometry(ctx.poseStack(), Draw3D.worldAdditive(), (pose, vc) -> {
            for (SoundWave w : snap) {
                float t = (now - w.createdAtMs()) / (float) lifeMs;
                float ease = 1.0f - (float) Math.pow(1.0f - t, 2.5);
                float fade = (1.0f - t) * modAlpha;
                if (fade <= 0.02f) continue;

                float maxR = w.cat() == SoundCategory.EXPLOSION ? 2.4f : (w.cat() == SoundCategory.STEP ? 0.85f : 1.55f);
                float r = 0.15f + maxR * ease;
                float band = Math.max(0.08f, maxR * 0.22f * (1.0f - t * 0.5f));
                Draw3D.emitGroundRing(pose, vc,
                        (float) (w.x() - cx), (float) (w.y() + 0.04 - cy), (float) (w.z() - cz),
                        Math.max(0.03f, r - band), r,
                        ColorUtil.withAlpha(w.cat().color, 0),
                        ColorUtil.scaleAlpha(w.cat().color, 0.90f * fade),
                        segs);
            }
        });
    }

    @Override
    public void onHudRender(PulseDrawContext ctx, DeltaTracker deltaTracker, float dt) {
        if (!isEnabled() || !showLabels.get()) {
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
        long now = System.currentTimeMillis();
        long lifeMs = Math.max(400L, Math.round(duration.get() * 1000.0));
        List<SoundWave> snap = snapshotAndPrune(now, lifeMs);
        if (snap.isEmpty()) {
            return;
        }

        Vec3 camPos = ctx.getCameraPos();
        Matrix4f viewProj = ctx.getViewProjMatrix();
        float lw = ctx.getLogicalWidth();
        float lh = ctx.getLogicalHeight();
        M3ColorScheme scheme = M3ThemeManager.getInstance().getScheme();
        boolean bloom = glow.get() && HardwareProfile.getInstance().allowHeavyGlow();

        tagsBuf.clear();
        for (SoundWave w : snap) {
            float t = (now - w.createdAtMs()) / (float) lifeMs;
            float fade = (t < 0.12f ? t / 0.12f : 1.0f - (t - 0.12f) / 0.88f) * modAlpha;
            if (fade <= 0.03f) continue;

            WorldProjection.Projected p = WorldProjection.project(w.x(), w.y() + 0.25, w.z(), camPos, viewProj, lw, lh);
            if (!WorldProjection.isOnScreen(p, lw, lh, 48.0f)) continue;

            double dist = mc.player.distanceToSqr(w.x(), w.y(), w.z());
            String txt = w.cat().label + " • " + Math.round(Math.sqrt(dist)) + "m";
            float pw = ctx.measureBoldText(txt, 7.0f) + 10.0f;
            float ph = 13.0f;
            tagsBuf.add(new Tag(p.x(), p.y(), pw, ph, txt, w.cat().color, fade));
        }
        if (tagsBuf.isEmpty()) {
            return;
        }

        if (bloom) {
            ctx.beginGlowBatch();
            for (int i = 0, n = tagsBuf.size(); i < n; i++) {
                Tag tag = tagsBuf.get(i);
                ctx.drawGlowSprite(tag.x(), tag.y(), tag.w() * 0.72f, tag.h() * 1.15f,
                        ColorUtil.scaleAlpha(tag.col(), 0.28f * tag.alpha()), 0.0f, 1.8f);
            }
            ctx.endGlowBatch();
        }

        ctx.beginSdfBatch();
        for (int i = 0, n = tagsBuf.size(); i < n; i++) {
            Tag tag = tagsBuf.get(i);
            float px = tag.x() - tag.w() * 0.5f;
            float py = tag.y() - tag.h() * 0.5f;
            ctx.fillPill(px, py, tag.w(), tag.h(), ColorUtil.scaleAlpha(scheme.surfaceContainerHigh(), 0.88f * tag.alpha()));
            ctx.strokePill(px, py, tag.w(), tag.h(), 0.85f, ColorUtil.scaleAlpha(tag.col(), 0.90f * tag.alpha()));
        }
        ctx.endSdfBatch();

        ctx.beginTextBatch();
        for (int i = 0, n = tagsBuf.size(); i < n; i++) {
            Tag tag = tagsBuf.get(i);
            ctx.drawCenteredText(tag.text(), tag.x(), tag.y(), 7.0f,
                    ColorUtil.scaleAlpha(tag.col(), tag.alpha()), true);
        }
        ctx.endTextBatch();
    }
}
