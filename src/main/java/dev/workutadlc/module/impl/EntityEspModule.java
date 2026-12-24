package dev.workutadlc.module.impl;

import dev.workutadlc.bind.Bind;
import dev.workutadlc.friend.FriendManager;
import dev.workutadlc.module.Category;
import dev.workutadlc.module.Module;
import dev.workutadlc.module.setting.BooleanSetting;
import dev.workutadlc.module.setting.ColorSetting;
import dev.workutadlc.module.setting.ModeSetting;
import dev.workutadlc.module.setting.MultiSelectSetting;
import dev.workutadlc.module.setting.NumberSetting;
import dev.workutadlc.render.ColorUtil;
import dev.workutadlc.render.Draw3D;
import dev.workutadlc.render.EntityAnimTracker;
import dev.workutadlc.render.EntityCache;
import dev.workutadlc.render.HardwareProfile;
import dev.workutadlc.render.PulseDrawContext;
import dev.workutadlc.render.WorldProjection;
import dev.workutadlc.render.WorldRender3D;
import dev.workutadlc.theme.M3ColorScheme;
import dev.workutadlc.theme.M3ThemeManager;
import dev.workutadlc.util.HealthResolver;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.List;
import java.util.Set;

/**
 * Render module (Rockstar ESP inspired + improved): native shader Glow outline,
 * 2D Box, Corner Box, depth-tested 3D Box, 3D Flame tongues aura, Friend Sims crystal plumbob,
 * smooth animated Health & Absorption bars, and soft additive Glow Aura.
 */
public final class EntityEspModule extends Module {
    private final ModeSetting style = addSetting(new ModeSetting(
            "Style", "EntityESP rendering style",
            List.of("Full", "2D Box", "Corner Box", "3D Box", "Glow", "Flame"),
            "Full"
    ));
    private final MultiSelectSetting targets = addSetting(new MultiSelectSetting(
            "Targets", "Select which entity groups display EntityESP",
            List.of("Players", "Hostiles", "Passives", "Show Self"),
            Set.of("Players")
    ));
    private final MultiSelectSetting elements = addSetting(new MultiSelectSetting(
            "Elements", "Select EntityESP visual layers",
            List.of("Fill", "Health Bar", "Friend Sims", "Glow Aura"),
            Set.of("Fill", "Health Bar", "Friend Sims", "Glow Aura")
    ));
    private final BooleanSetting themeColor = addSetting(new BooleanSetting(
            "Theme Color", "Tint ESP with active Material You primary/tertiary colors", true
    ));
    private final ColorSetting customColor = addSetting(new ColorSetting(
            "Color", "Custom ESP primary accent color", 0xFF38BDF8
    ), () -> !themeColor.get());
    private final NumberSetting maxDistance = addSetting(new NumberSetting(
            "Max Distance", "Maximum render distance for EntityESP", 16.0, 128.0, 8.0, 64.0, "m"
    ));

    private final EntityAnimTracker animTracker = new EntityAnimTracker();
    private final Vector3f camRight = new Vector3f();
    private final Vector3f camUp = new Vector3f();
    private final Quaternionf crystalQuat = new Quaternionf();
    private final float[] cornerScratch = new float[24]; // 8 corners * (x, y, dist)
    private final double[] boxXs = new double[2];
    private final double[] boxYs = new double[2];
    private final double[] boxZs = new double[2];

    public EntityEspModule() {
        super("entity_esp", "EntityESP", "2D/3D/Corner/Flame ESP, shader glow, HP bar & Friend Sims crystal",
                Category.RENDER, Bind.NONE, false);
    }

    public String previewStyle() { return style.get(); }
    public boolean previewElement(String name) { return elements.isSelected(name); }
    public int previewColor(M3ColorScheme scheme) { return themeColor.get() ? scheme.primary() : customColor.get(); }

    public boolean isThemeColor() {
        return themeColor.get();
    }

    public boolean isTargetedEntity(Entity entity, boolean includeSelf) {
        if (!isEnabled() || entity == null || !entity.isAlive() || entity.isSpectator()
                || entity instanceof ArmorStand) {
            return false;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null) {
            return false;
        }
        if (entity == mc.player && !includeSelf) {
            return false;
        }
        if (mc.player.distanceTo(entity) > maxDistance.get()) {
            return false;
        }
        if (entity instanceof Avatar) {
            return targets.isSelected("Players");
        }
        if (entity instanceof Enemy) {
            return targets.isSelected("Hostiles");
        }
        if (entity instanceof Animal || entity instanceof Mob) {
            return targets.isSelected("Passives");
        }
        return false;
    }

    /**
     * Used by {@code MinecraftMixin.shouldEntityAppearGlowing} and {@code EntityMixin.getTeamColor}.
     */
    public boolean shouldGlow(Entity entity) {
        if (!style.is("Glow") && !style.is("Full")) {
            return false;
        }
        return isTargetedEntity(entity, false);
    }

    @Override
    protected void onDisable() {
        animTracker.clear();
    }

    private int resolveEntityColor(Entity entity, M3ColorScheme scheme) {
        if (FriendManager.getInstance().isFriend(entity)) {
            return FriendManager.FRIEND_COLOR;
        }
        if (themeColor.get()) {
            return entity instanceof Enemy ? scheme.error() : scheme.primary();
        }
        return entity instanceof Enemy ? ColorUtil.lerp(customColor.get(), 0xFFEF4444, 0.55f) : customColor.get();
    }

    @Override
    public void onWorldRender(WorldRender3D.Context ctx) {
        if (!isEnabled()) {
            return;
        }
        Minecraft mc = ctx.mc();
        Camera cam = mc.gameRenderer != null ? mc.gameRenderer.mainCamera() : null;
        boolean includeSelf = targets.isSelected("Show Self") && cam != null && cam.isDetached();
        float modAlpha = Mth.clamp(getToggleAnim().getValue(), 0.0f, 1.0f);
        if (modAlpha <= 0.02f) {
            return;
        }

        String st = style.get();
        boolean draw3dBox = "3D Box".equals(st) || "Full".equals(st);
        boolean drawFlame = "Flame".equals(st);
        boolean drawSims = elements.isSelected("Friend Sims");
        if (!draw3dBox && !drawFlame && !drawSims) {
            return;
        }

        M3ColorScheme scheme = M3ThemeManager.getInstance().getScheme();
        float pt = ctx.partialTicks();
        float t = (ctx.nowMs() % 1_000_000L) / 1000.0f;
        boolean bloom = elements.isSelected("Glow Aura") && HardwareProfile.getInstance().allowHeavyGlow();
        double cx = ctx.camX(), cy = ctx.camY(), cz = ctx.camZ();
        ctx.fillCameraBasis(camRight, camUp);

        EntityCache cache = EntityCache.getInstance();
        Iterable<? extends Entity> livingEntities = cache.isValidFor(ctx.level())
                ? cache.getLiving()
                : ctx.level().entitiesForRendering();

        if (draw3dBox) {
            if (elements.isSelected("Fill")) {
                ctx.collector().submitCustomGeometry(ctx.poseStack(), RenderTypes.debugQuads(), (pose, vc) -> {
                    for (Entity e : livingEntities) {
                        if (!isTargetedEntity(e, includeSelf)) continue;
                        int col = resolveEntityColor(e, scheme);
                        AABB box = interpolatedCamBox(e, pt, cx, cy, cz);
                        Draw3D.emitBoxFilled(pose, vc,
                                (float) box.minX, (float) box.minY, (float) box.minZ,
                                (float) box.maxX, (float) box.maxY, (float) box.maxZ,
                                ColorUtil.scaleAlpha(col, 0.08f * modAlpha),
                                ColorUtil.scaleAlpha(col, 0.24f * modAlpha));
                    }
                });
            }
            ctx.collector().submitCustomGeometry(ctx.poseStack(), RenderTypes.linesTranslucentNoDepthWrite(), (pose, vc) -> {
                for (Entity e : livingEntities) {
                    if (!isTargetedEntity(e, includeSelf)) continue;
                    int col = ColorUtil.scaleAlpha(resolveEntityColor(e, scheme), 0.90f * modAlpha);
                    AABB box = interpolatedCamBox(e, pt, cx, cy, cz);
                    Draw3D.emitBoxWireframe(pose, vc,
                            (float) box.minX, (float) box.minY, (float) box.minZ,
                            (float) box.maxX, (float) box.maxY, (float) box.maxZ,
                            col, col, 1.5f, false, 0.0f);
                }
            });
        }

        if (drawFlame) {
            int tongues = HardwareProfile.getInstance().scaleSegments(10, 6);
            ctx.collector().submitCustomGeometry(ctx.poseStack(), Draw3D.worldAdditive(), (pose, vc) -> {
                for (Entity e : livingEntities) {
                    if (!isTargetedEntity(e, includeSelf)) continue;
                    int c1 = resolveEntityColor(e, scheme);
                    int c2 = themeColor.get() ? scheme.tertiary() : 0xFFFF7A18;
                    float ex = (float) (Mth.lerp(pt, e.xo, e.getX()) - cx);
                    float ey = (float) (Mth.lerp(pt, e.yo, e.getY()) - cy);
                    float ez = (float) (Mth.lerp(pt, e.zo, e.getZ()) - cz);
                    float w = Math.max(0.45f, e.getBbWidth() * 0.72f);
                    float h = Math.max(0.8f, e.getBbHeight());

                    for (int i = 0; i < tongues; i++) {
                        double phase = i * (Math.PI * 2.0 / tongues);
                        double cycle = ((t * 1.15 + i * 0.17) % 1.0);
                        float y0 = ey + (float) (cycle * h * 0.65);
                        float y1 = y0 + 0.42f + 0.25f * (float) Math.sin(t * 4.0 + i);
                        double ang = phase + t * 1.3 + Math.sin(cycle * Math.PI * 2.0) * 0.4;
                        float r = w * (1.0f - (float) cycle * 0.22f);
                        float fx = ex + (float) Math.cos(ang) * r;
                        float fz = ez + (float) Math.sin(ang) * r;
                        float env = (float) Math.sin(cycle * Math.PI);
                        int colBot = ColorUtil.scaleAlpha(c2, 0.85f * env * modAlpha);
                        int colTop = ColorUtil.withAlpha(c1, 0);
                        Draw3D.emitBeamRibbon(pose, vc, fx, y0, fz, fx, y1, fz, 0.09f * env, 0.015f, colBot, colTop);
                    }
                    Draw3D.emitGroundRing(pose, vc, ex, ey + 0.02f, ez, w * 0.55f, w * 1.15f,
                            ColorUtil.scaleAlpha(c1, 0.65f * modAlpha), ColorUtil.withAlpha(c1, 0), 40);
                }
            });
        }

        if (drawSims) {
            List<? extends Player> simPlayers = cache.isValidFor(ctx.level()) ? cache.getPlayers() : ctx.level().players();
            ctx.collector().submitCustomGeometry(ctx.poseStack(), RenderTypes.debugQuads(), (pose, vc) -> {
                for (int i = 0, n = simPlayers.size(); i < n; i++) {
                    Player p = simPlayers.get(i);
                    if (p == mc.player || !p.isAlive() || p.isSpectator()
                            || mc.player.distanceTo(p) > maxDistance.get()
                            || !FriendManager.getInstance().isFriend(p)) {
                        continue;
                    }
                    float px = (float) (Mth.lerp(pt, p.xo, p.getX()) - cx);
                    float py = (float) (Mth.lerp(pt, p.yo, p.getY()) - cy) + p.getBbHeight() + 0.46f
                            + (float) Math.sin(t * 3.0) * 0.05f;
                    float pz = (float) (Mth.lerp(pt, p.zo, p.getZ()) - cz);
                    crystalQuat.identity().rotateY(t * 2.2f);
                    Draw3D.emitOctahedronCrystal(pose, vc, px, py, pz, crystalQuat, 0.14f, 0.24f,
                            ColorUtil.scaleAlpha(FriendManager.FRIEND_COLOR, 0.94f * modAlpha));
                }
            });
            if (bloom) {
                ctx.collector().submitCustomGeometry(ctx.poseStack(), Draw3D.worldBillboard(Draw3D.BLOOM_TEX), (pose, vc) -> {
                    for (int i = 0, n = simPlayers.size(); i < n; i++) {
                        Player p = simPlayers.get(i);
                        if (p == mc.player || !p.isAlive() || p.isSpectator()
                                || mc.player.distanceTo(p) > maxDistance.get()
                                || !FriendManager.getInstance().isFriend(p)) {
                            continue;
                        }
                        float px = (float) (Mth.lerp(pt, p.xo, p.getX()) - cx);
                        float py = (float) (Mth.lerp(pt, p.yo, p.getY()) - cy) + p.getBbHeight() + 0.46f
                                + (float) Math.sin(t * 3.0) * 0.05f;
                        float pz = (float) (Mth.lerp(pt, p.zo, p.getZ()) - cz);
                        Draw3D.emitBillboard(pose, vc, px, py, pz, camRight.x, camRight.y, camRight.z,
                                camUp.x, camUp.y, camUp.z, 0.45f,
                                ColorUtil.scaleAlpha(FriendManager.FRIEND_COLOR, 0.45f * modAlpha), 0.0f);
                    }
                });
            }
        }
    }

    @Override
    public void onHudRender(PulseDrawContext ctx, DeltaTracker deltaTracker, float dt) {
        if (!isEnabled()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || mc.gameRenderer == null || mc.gui.screen() != null) {
            animTracker.clear();
            return;
        }

        float modAlpha = Mth.clamp(getToggleAnim().getValue(), 0.0f, 1.0f);
        if (modAlpha <= 0.02f) {
            return;
        }

        String st = style.get();
        boolean draw2dBox = "2D Box".equals(st) || "Full".equals(st);
        boolean drawCorner = "Corner Box".equals(st);
        boolean drawHp = elements.isSelected("Health Bar");
        if (!draw2dBox && !drawCorner && !drawHp) {
            return;
        }

        Camera cam = mc.gameRenderer.mainCamera();
        boolean includeSelf = targets.isSelected("Show Self") && cam != null && cam.isDetached();
        Vec3 camPos = ctx.getCameraPos();
        Matrix4f viewProj = ctx.getViewProjMatrix();
        float lw = ctx.getLogicalWidth();
        float lh = ctx.getLogicalHeight();
        float pt = deltaTracker.getGameTimeDeltaPartialTick(true);
        M3ColorScheme scheme = M3ThemeManager.getInstance().getScheme();
        long nowMs = System.currentTimeMillis();
        boolean bloom = elements.isSelected("Glow Aura") && HardwareProfile.getInstance().allowHeavyGlow();

        animTracker.updateAll(dt, nowMs, mc.level);

        if (bloom) {
            ctx.beginGlowBatch();
        }
        ctx.beginMeshBatch();

        EntityCache cache = EntityCache.getInstance();
        Iterable<? extends Entity> entities = cache.isValidFor(mc.level)
                ? cache.getLiving()
                : mc.level.entitiesForRendering();
        for (Entity e : entities) {
            if (!isTargetedEntity(e, includeSelf)) {
                continue;
            }
            float curHp = e instanceof LivingEntity le ? HealthResolver.resolve(le).total() : 0.0f;
            float maxHp = e instanceof LivingEntity le ? Math.max(1.0f, le.getMaxHealth()) : 1.0f;
            animTracker.markSeen(e.getId(), nowMs, curHp, e.getYRot(), e instanceof LivingEntity le && le.hurtTime > 0);
            EntityAnimTracker.Entry anim = animTracker.get(e.getId());
            float entAlpha = modAlpha * Mth.clamp(anim != null ? anim.visibility : 1.0f, 0.0f, 1.0f);
            if (entAlpha <= 0.02f) {
                continue;
            }

            AABB box = interpolatedWorldBox(e, pt);
            float minX = Float.POSITIVE_INFINITY, minY = Float.POSITIVE_INFINITY;
            float maxX = Float.NEGATIVE_INFINITY, maxY = Float.NEGATIVE_INFINITY;
            int valid = 0;
            boxXs[0] = box.minX; boxXs[1] = box.maxX;
            boxYs[0] = box.minY; boxYs[1] = box.maxY;
            boxZs[0] = box.minZ; boxZs[1] = box.maxZ;
            for (int ix = 0; ix < 2; ix++) {
                for (int iy = 0; iy < 2; iy++) {
                    for (int iz = 0; iz < 2; iz++) {
                        int off = (ix * 4 + iy * 2 + iz) * 3;
                        if (WorldProjection.projectInto(boxXs[ix], boxYs[iy], boxZs[iz], camPos, viewProj, lw, lh, cornerScratch, off)) {
                            float sx = cornerScratch[off];
                            float sy = cornerScratch[off + 1];
                            if (Float.isFinite(sx) && Float.isFinite(sy)) {
                                if (sx < minX) minX = sx;
                                if (sy < minY) minY = sy;
                                if (sx > maxX) maxX = sx;
                                if (sy > maxY) maxY = sy;
                                valid++;
                            }
                        }
                    }
                }
            }
            if (valid == 0 || maxX < -20.0f || minX > lw + 20.0f || maxY < -20.0f || minY > lh + 20.0f) {
                continue;
            }
            float w = maxX - minX;
            float h = maxY - minY;
            if (w < 2.0f || h < 2.0f) {
                continue;
            }

            int primCol = resolveEntityColor(e, scheme);
            int secCol = themeColor.get() ? scheme.tertiary() : primCol;
            if (anim != null && anim.hurtFlash > 0.05f) {
                primCol = ColorUtil.lerp(primCol, scheme.error(), anim.hurtFlash * 0.7f);
            }

            if (bloom && (draw2dBox || drawCorner)) {
                ctx.drawGlowSprite(minX + w * 0.5f, minY + h * 0.5f, w * 0.85f, h * 0.75f,
                        ColorUtil.scaleAlpha(primCol, 0.16f * entAlpha), 0.0f, 1.8f);
            }

            if (elements.isSelected("Fill") && (draw2dBox || drawCorner)) {
                int topFill = ColorUtil.scaleAlpha(primCol, 0.14f * entAlpha);
                int botFill = ColorUtil.scaleAlpha(secCol, 0.04f * entAlpha);
                ctx.fillQuad(minX, minY, topFill, minX, maxY, botFill, maxX, maxY, botFill, maxX, minY, topFill);
            }

            if (draw2dBox) {
                drawOutlinedRect(ctx, minX, minY, maxX, maxY, 1.15f, primCol, secCol, entAlpha);
            } else if (drawCorner) {
                drawCornerBrackets(ctx, minX, minY, maxX, maxY, 1.35f, primCol, secCol, entAlpha);
            }

            if (drawHp && e instanceof LivingEntity le) {
                float smoothHp = anim != null && anim.smoothHealth >= 0.0f ? anim.smoothHealth : curHp;
                float hpRatio = Mth.clamp(smoothHp / maxHp, 0.0f, 1.0f);
                float absRatio = Mth.clamp(le.getAbsorptionAmount() / maxHp, 0.0f, 0.6f);
                float barW = Math.max(1.8f, Math.min(3.2f, w * 0.06f));
                float bx = minX - barW - 2.2f;
                int bgCol = ColorUtil.scaleAlpha(0xFF0A0C12, 0.72f * entAlpha);
                ctx.fillQuad(bx - 0.6f, minY - 0.6f, bgCol, bx - 0.6f, maxY + 0.6f, bgCol,
                        bx + barW + 0.6f, maxY + 0.6f, bgCol, bx + barW + 0.6f, minY - 0.6f, bgCol);

                float fillH = h * hpRatio;
                float fy0 = maxY - fillH;
                int lowCol = 0xFFEF4444;
                int midCol = 0xFFF59E0B;
                int highCol = 0xFF22C55E;
                int topHpCol = hpRatio > 0.5f ? ColorUtil.lerp(midCol, highCol, (hpRatio - 0.5f) * 2.0f)
                        : ColorUtil.lerp(lowCol, midCol, hpRatio * 2.0f);
                int botHpCol = ColorUtil.scaleAlpha(ColorUtil.lerp(lowCol, topHpCol, 0.35f), entAlpha);
                topHpCol = ColorUtil.scaleAlpha(topHpCol, entAlpha);
                ctx.fillQuad(bx, fy0, topHpCol, bx, maxY, botHpCol, bx + barW, maxY, botHpCol, bx + barW, fy0, topHpCol);

                if (absRatio > 0.02f) {
                    float absH = Math.min(h * 0.5f, h * absRatio);
                    int gold = ColorUtil.scaleAlpha(0xFFFACC15, 0.95f * entAlpha);
                    ctx.fillQuad(bx - barW - 1.2f, maxY - absH, gold, bx - barW - 1.2f, maxY, gold,
                            bx - 1.2f, maxY, gold, bx - 1.2f, maxY - absH, gold);
                }
            }
        }

        ctx.endMeshBatch();
        if (bloom) {
            ctx.endGlowBatch();
        }
    }

    private static void drawOutlinedRect(
            PulseDrawContext ctx, float x0, float y0, float x1, float y1,
            float thick, int topCol, int botCol, float alpha
    ) {
        int bk = ColorUtil.scaleAlpha(0xFF000000, 0.55f * alpha);
        int tc = ColorUtil.scaleAlpha(topCol, 0.94f * alpha);
        int bc = ColorUtil.scaleAlpha(botCol, 0.94f * alpha);
        float bkThick = thick + 1.2f;
        ctx.drawLine(x0, y0, x1, y0, bkThick, bk);
        ctx.drawLine(x1, y0, x1, y1, bkThick, bk);
        ctx.drawLine(x1, y1, x0, y1, bkThick, bk);
        ctx.drawLine(x0, y1, x0, y0, bkThick, bk);

        ctx.drawLine(x0, y0, x1, y0, thick, tc);
        ctx.drawLine(x0, y1, x1, y1, thick, bc);
        ctx.fillQuad(x0 - thick * 0.5f, y0, tc, x0 - thick * 0.5f, y1, bc, x0 + thick * 0.5f, y1, bc, x0 + thick * 0.5f, y0, tc);
        ctx.fillQuad(x1 - thick * 0.5f, y0, tc, x1 - thick * 0.5f, y1, bc, x1 + thick * 0.5f, y1, bc, x1 + thick * 0.5f, y0, tc);
    }

    private static void drawCornerBrackets(
            PulseDrawContext ctx, float x0, float y0, float x1, float y1,
            float thick, int topCol, int botCol, float alpha
    ) {
        float lx = (x1 - x0) * 0.28f;
        float ly = (y1 - y0) * 0.24f;
        int tc = ColorUtil.scaleAlpha(topCol, 0.96f * alpha);
        int bc = ColorUtil.scaleAlpha(botCol, 0.96f * alpha);
        int bk = ColorUtil.scaleAlpha(0xFF000000, 0.52f * alpha);
        float bkThick = thick + 1.1f;

        ctx.drawLine(x0, y0, x0 + lx, y0, bkThick, bk); ctx.drawLine(x0, y0, x0, y0 + ly, bkThick, bk);
        ctx.drawLine(x1, y0, x1 - lx, y0, bkThick, bk); ctx.drawLine(x1, y0, x1, y0 + ly, bkThick, bk);
        ctx.drawLine(x0, y1, x0 + lx, y1, bkThick, bk); ctx.drawLine(x0, y1, x0, y1 - ly, bkThick, bk);
        ctx.drawLine(x1, y1, x1 - lx, y1, bkThick, bk); ctx.drawLine(x1, y1, x1, y1 - ly, bkThick, bk);

        ctx.drawLine(x0, y0, x0 + lx, y0, thick, tc); ctx.drawLine(x0, y0, x0, y0 + ly, thick, tc);
        ctx.drawLine(x1, y0, x1 - lx, y0, thick, tc); ctx.drawLine(x1, y0, x1, y0 + ly, thick, tc);
        ctx.drawLine(x0, y1, x0 + lx, y1, thick, bc); ctx.drawLine(x0, y1, x0, y1 - ly, thick, bc);
        ctx.drawLine(x1, y1, x1 - lx, y1, thick, bc); ctx.drawLine(x1, y1, x1, y1 - ly, thick, bc);
    }

    private static AABB interpolatedWorldBox(Entity e, float pt) {
        double ix = Mth.lerp(pt, e.xo, e.getX()) - e.getX();
        double iy = Mth.lerp(pt, e.yo, e.getY()) - e.getY();
        double iz = Mth.lerp(pt, e.zo, e.getZ()) - e.getZ();
        return e.getBoundingBox().move(ix, iy, iz).inflate(0.05);
    }

    private static AABB interpolatedCamBox(Entity e, float pt, double cx, double cy, double cz) {
        double ix = Mth.lerp(pt, e.xo, e.getX()) - e.getX() - cx;
        double iy = Mth.lerp(pt, e.yo, e.getY()) - e.getY() - cy;
        double iz = Mth.lerp(pt, e.zo, e.getZ()) - e.getZ() - cz;
        return e.getBoundingBox().move(ix, iy, iz).inflate(0.05);
    }
}
