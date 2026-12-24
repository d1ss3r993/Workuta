package dev.workutadlc.module.impl;

import dev.workutadlc.bind.Bind;
import dev.workutadlc.friend.FriendManager;
import dev.workutadlc.module.Category;
import dev.workutadlc.module.Module;
import dev.workutadlc.module.setting.MultiSelectSetting;
import dev.workutadlc.module.setting.NumberSetting;
import dev.workutadlc.render.ColorUtil;
import dev.workutadlc.render.EntityAnimTracker;
import dev.workutadlc.render.EntityCache;
import dev.workutadlc.render.HardwareProfile;
import dev.workutadlc.render.PulseDrawContext;
import dev.workutadlc.render.WorldProjection;
import dev.workutadlc.theme.M3ColorScheme;
import dev.workutadlc.theme.M3ThemeManager;
import dev.workutadlc.util.HealthResolver;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import java.util.List;
import java.util.Set;

/**
 * Render module (Rockstar Arrows inspired + Material You):
 * smooth angularly interpolated directional chevrons orbiting the crosshair with additive glow halos,
 * Off-Screen Only & Hide Naked filters, pop-in/fade-out spring animations, and distance pills.
 */
public final class ArrowsModule extends Module {
    private final NumberSetting radius = addSetting(new NumberSetting(
            "Radius", "Orbit radius around crosshair", 28.0, 96.0, 2.0, 48.0, "dp"
    ));
    private final NumberSetting size = addSetting(new NumberSetting(
            "Size", "Arrow chevron size", 6.0, 16.0, 0.5, 9.0, "dp"
    ));
    private final MultiSelectSetting elements = addSetting(new MultiSelectSetting(
            "Elements", "Select Arrows display options and filters",
            List.of("Show Distance", "Off-Screen Only", "Hide Naked", "Glow", "Distance Fade", "Pulse Near"),
            Set.of("Show Distance", "Glow", "Distance Fade", "Pulse Near")
    ));
    private final NumberSetting maxDistance = addSetting(new NumberSetting(
            "Max Distance", "Maximum distance to display player arrows", 16.0, 160.0, 8.0, 80.0, "m"
    ));

    private record ArrowDraw(
            float tipX, float tipY,
            float leftX, float leftY,
            float notchX, float notchY,
            float rightX, float rightY,
            float scaledSize,
            int tipCol, int wingCol, int shadowCol, int baseColor,
            float finalAlpha,
            String label, float lx, float ly, float labelW, int labelCol
    ) {
    }

    private final EntityAnimTracker animTracker = new EntityAnimTracker();
    private final List<ArrowDraw> drawBuf = new java.util.ArrayList<>(16);

    public ArrowsModule() {
        super("arrows", "Arrows", "Smooth directional chevrons around the crosshair with glow & filters",
                Category.RENDER, Bind.NONE, false);
    }

    /**
     * Returns relative horizontal angle in radians where 0 = straight ahead, +PI/2 = right, -PI/2 = left.
     */
    public static float relativeYawRadians(
            double playerX,
            double playerZ,
            float playerYawDeg,
            double targetX,
            double targetZ
    ) {
        double dx = targetX - playerX;
        double dz = targetZ - playerZ;
        double targetYawDeg = Math.toDegrees(Math.atan2(dz, dx)) - 90.0;
        double relDeg = Mth.wrapDegrees(targetYawDeg - playerYawDeg);
        return (float) Math.toRadians(relDeg);
    }

    private static boolean hasGear(Player p) {
        if (!p.getMainHandItem().isEmpty() || !p.getOffhandItem().isEmpty()) return true;
        return !p.getItemBySlot(EquipmentSlot.HEAD).isEmpty()
                || !p.getItemBySlot(EquipmentSlot.CHEST).isEmpty()
                || !p.getItemBySlot(EquipmentSlot.LEGS).isEmpty()
                || !p.getItemBySlot(EquipmentSlot.FEET).isEmpty();
    }

    @Override
    protected void onDisable() {
        animTracker.clear();
    }

    @Override
    public void onHudRender(PulseDrawContext ctx, DeltaTracker deltaTracker, float dt) {
        if (!isEnabled()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || mc.gui.screen() != null) {
            animTracker.clear();
            return;
        }

        float anim = Math.max(0.0f, Math.min(1.0f, getToggleAnim().getValue()));
        if (anim <= 0.02f) {
            return;
        }

        LocalPlayer self = mc.player;
        float partial = deltaTracker.getGameTimeDeltaPartialTick(true);
        double px = Mth.lerp(partial, self.xo, self.getX());
        double pz = Mth.lerp(partial, self.zo, self.getZ());
        float playerYaw = Mth.lerp(partial, self.yRotO, self.getYRot());

        M3ColorScheme scheme = M3ThemeManager.getInstance().getScheme();
        float lw = ctx.getLogicalWidth();
        float lh = ctx.getLogicalHeight();
        float centerX = lw * 0.5f;
        float centerY = lh * 0.5f;
        float baseR = radius.getFloat();
        float arrowSize = size.getFloat();
        double maxDist = maxDistance.get();
        long nowMs = System.currentTimeMillis();
        double nowSec = nowMs / 1000.0;
        boolean bloom = elements.isSelected("Glow") && HardwareProfile.getInstance().allowHeavyGlow();
        boolean checkOffScreen = elements.isSelected("Off-Screen Only");
        boolean skipNaked = elements.isSelected("Hide Naked");
        boolean doDistFade = elements.isSelected("Distance Fade");
        boolean doPulseNear = elements.isSelected("Pulse Near");
        boolean doShowDist = elements.isSelected("Show Distance");
        Vec3 camPos = checkOffScreen ? ctx.getCameraPos() : null;
        Matrix4f viewProj = checkOffScreen ? ctx.getViewProjMatrix() : null;

        animTracker.updateAll(dt, nowMs, mc.level);
        drawBuf.clear();
        EntityCache cache = EntityCache.getInstance();
        List<? extends Player> players = cache.isValidFor(mc.level) ? cache.getPlayers() : mc.level.players();

        for (int i = 0, n = players.size(); i < n; i++) {
            Player target = players.get(i);
            if (target == self || !target.isAlive() || target.isSpectator()) {
                continue;
            }
            if (skipNaked && !hasGear(target)) {
                continue;
            }
            double tx = Mth.lerp(partial, target.xo, target.getX());
            double tz = Mth.lerp(partial, target.zo, target.getZ());
            double dist = Math.hypot(tx - px, tz - pz);
            if (dist < 0.8 || dist > maxDist) {
                continue;
            }
            if (checkOffScreen) {
                double ty = Mth.lerp(partial, target.yo, target.getY()) + target.getBbHeight() * 0.5;
                WorldProjection.Projected proj = WorldProjection.project(tx, ty, tz, camPos, viewProj, lw, lh);
                if (WorldProjection.isOnScreen(proj, lw, lh, 0.0f)) {
                    continue;
                }
            }

            float rawRelDeg = (float) Math.toDegrees(relativeYawRadians(px, pz, playerYaw, tx, tz));
            animTracker.markSeen(target.getId(), nowMs, 20.0f, rawRelDeg, target.hurtTime > 0);
            EntityAnimTracker.Entry entry = animTracker.get(target.getId());
            float relRad = (float) Math.toRadians(entry != null ? entry.smoothYawDeg : rawRelDeg);
            float pop = entry != null ? Mth.clamp(entry.popScale, 0.65f, 1.15f) : 1.0f;
            float vis = entry != null ? Mth.clamp(entry.visibility, 0.0f, 1.0f) : 1.0f;
            float distAlpha = doDistFade ? Mth.clamp((float) (1.15 - (dist / maxDist) * 0.55), 0.35f, 1.0f) : 1.0f;
            float finalAlpha = anim * vis * distAlpha;
            if (finalAlpha <= 0.02f) {
                continue;
            }

            float dirX = (float) Math.sin(relRad);
            float dirY = (float) -Math.cos(relRad);

            float pulse = (doPulseNear && dist < 12.0)
                    ? (float) (1.0 + 0.08 * Math.sin(nowSec * 7.0))
                    : 1.0f;
            float orbitR = baseR * pulse;
            float scaledSize = arrowSize * pop;

            float tipX = centerX + dirX * (orbitR + scaledSize * 0.55f);
            float tipY = centerY + dirY * (orbitR + scaledSize * 0.55f);

            float perpX = -dirY;
            float perpY = dirX;
            float wingBack = scaledSize * 0.95f;
            float wingSpread = scaledSize * 0.58f;
            float notchBack = scaledSize * 0.62f;

            float leftX = tipX - dirX * wingBack + perpX * wingSpread;
            float leftY = tipY - dirY * wingBack + perpY * wingSpread;
            float rightX = tipX - dirX * wingBack - perpX * wingSpread;
            float rightY = tipY - dirY * wingBack - perpY * wingSpread;
            float notchX = tipX - dirX * notchBack;
            float notchY = tipY - dirY * notchBack;

            boolean isFriend = FriendManager.getInstance().isFriend(target);
            float hpRatio = HealthResolver.resolve(target).ratio();
            int baseColor = isFriend
                    ? FriendManager.FRIEND_COLOR
                    : (hpRatio < 0.35f ? scheme.error() : scheme.primary());
            int tipCol = ColorUtil.scaleAlpha(ColorUtil.lerp(baseColor, 0xFFFFFFFF, 0.25f), finalAlpha);
            int wingCol = ColorUtil.scaleAlpha(baseColor, 0.92f * finalAlpha);
            int shadowCol = ColorUtil.scaleAlpha(0xFF000000, 0.36f * finalAlpha);

            String label = null;
            float lx = 0.0f, ly = 0.0f, pw = 0.0f;
            int labelCol = 0;
            if (doShowDist) {
                label = Math.round(dist) + "m";
                float labelSize = 6.2f;
                float textW = ctx.measureBoldText(label, labelSize);
                float labelR = orbitR + scaledSize * 0.95f + 8.0f;
                lx = centerX + dirX * labelR;
                ly = centerY + dirY * labelR;
                pw = textW + 7.0f;
                labelCol = ColorUtil.scaleAlpha(isFriend ? FriendManager.FRIEND_COLOR : scheme.onSurface(), finalAlpha);
            }
            drawBuf.add(new ArrowDraw(
                    tipX, tipY, leftX, leftY, notchX, notchY, rightX, rightY,
                    scaledSize, tipCol, wingCol, shadowCol, baseColor, finalAlpha,
                    label, lx, ly, pw, labelCol
            ));
        }

        if (drawBuf.isEmpty()) {
            return;
        }

        if (bloom) {
            ctx.beginGlowBatch();
            for (int i = 0, n = drawBuf.size(); i < n; i++) {
                ArrowDraw a = drawBuf.get(i);
                float midArrowX = (a.tipX() + a.notchX()) * 0.5f;
                float midArrowY = (a.tipY() + a.notchY()) * 0.5f;
                ctx.drawGlowOrb(midArrowX, midArrowY, a.scaledSize() * 1.45f,
                        ColorUtil.scaleAlpha(a.baseColor(), 0.34f * a.finalAlpha()), 1.9f);
            }
            ctx.endGlowBatch();
        }

        ctx.beginMeshBatch();
        for (int i = 0, n = drawBuf.size(); i < n; i++) {
            ArrowDraw a = drawBuf.get(i);
            ctx.fillQuad(
                    a.tipX() + 0.6f, a.tipY() + 0.9f, a.shadowCol(),
                    a.leftX() + 0.6f, a.leftY() + 0.9f, a.shadowCol(),
                    a.notchX() + 0.6f, a.notchY() + 0.9f, a.shadowCol(),
                    a.rightX() + 0.6f, a.rightY() + 0.9f, a.shadowCol()
            );
            ctx.fillQuad(
                    a.tipX(), a.tipY(), a.tipCol(),
                    a.leftX(), a.leftY(), a.wingCol(),
                    a.notchX(), a.notchY(), a.wingCol(),
                    a.rightX(), a.rightY(), a.wingCol()
            );
        }
        ctx.endMeshBatch();

        if (doShowDist) {
            float ph = 10.5f;
            ctx.beginSdfBatch();
            for (int i = 0, n = drawBuf.size(); i < n; i++) {
                ArrowDraw a = drawBuf.get(i);
                if (a.label() == null) continue;
                ctx.fillPill(a.lx() - a.labelW() * 0.5f, a.ly() - ph * 0.5f, a.labelW(), ph,
                        ColorUtil.scaleAlpha(scheme.surfaceContainer(), 0.84f * a.finalAlpha()));
                ctx.strokePill(a.lx() - a.labelW() * 0.5f, a.ly() - ph * 0.5f, a.labelW(), ph, 0.65f,
                        ColorUtil.scaleAlpha(a.baseColor(), 0.70f * a.finalAlpha()));
            }
            ctx.endSdfBatch();

            ctx.beginTextBatch();
            for (int i = 0, n = drawBuf.size(); i < n; i++) {
                ArrowDraw a = drawBuf.get(i);
                if (a.label() == null) continue;
                ctx.drawCenteredText(a.label(), a.lx(), a.ly(), 6.2f, a.labelCol(), true);
            }
            ctx.endTextBatch();
        }
    }
}
