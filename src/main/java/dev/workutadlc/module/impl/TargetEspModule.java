package dev.workutadlc.module.impl;

import dev.workutadlc.bind.Bind;
import dev.workutadlc.friend.FriendManager;
import dev.workutadlc.module.Category;
import dev.workutadlc.module.Module;
import dev.workutadlc.module.ModuleManager;
import dev.workutadlc.module.setting.BooleanSetting;
import dev.workutadlc.module.setting.ColorSetting;
import dev.workutadlc.module.setting.ModeSetting;
import dev.workutadlc.module.setting.NumberSetting;
import dev.workutadlc.render.ColorUtil;
import dev.workutadlc.render.TargetMesh;
import dev.workutadlc.render.HardwareProfile;
import dev.workutadlc.render.PulseDrawContext;
import dev.workutadlc.render.WorldProjection;
import dev.workutadlc.render.WorldRender3D;
import dev.workutadlc.render.anim.SpringAnimation;
import dev.workutadlc.theme.M3ColorScheme;
import dev.workutadlc.theme.M3ThemeManager;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.List;

public final class TargetEspModule extends Module {
    private final ModeSetting style = addSetting(new ModeSetting(
            "Style", "TargetESP visual style",
            List.of("Argent", "Birds", "Scan", "Cards", "Glass Trails", "Dust", "Souls", "Crystals", "Halo"),
            "Argent"
    ));
    private final NumberSetting speed = addSetting(new NumberSetting(
            "Speed", "Animation speed multiplier", 0.4, 3.0, 0.1, 1.2, "x"
    ));
    private final NumberSetting size = addSetting(new NumberSetting(
            "Size", "Target orbit scale", 0.6, 1.8, 0.1, 1.0, "x"
    ));
    private final BooleanSetting glow = addSetting(new BooleanSetting(
            "Glow", "Render soft luminous additive bloom", true
    ));
    private final BooleanSetting hurtFlash = addSetting(new BooleanSetting(
            "Hurt Flash", "Flash accent toward crimson & pulse on hit", true
    ));
    private final BooleanSetting throughWalls = addSetting(new BooleanSetting(
            "Through Walls", "Show crisp X-Ray glow projection when target is behind blocks", true
    ));
    private final BooleanSetting themeSync = addSetting(new BooleanSetting(
            "Theme Sync", "Synchronize colors with Material You theme palette", true
    ));
    private final ColorSetting primaryColor = addSetting(new ColorSetting(
            "Primary Color", "Primary custom target color", 0xFF38BDF8
    ));
    private final ColorSetting secondaryColor = addSetting(new ColorSetting(
            "Secondary Color", "Secondary custom target gradient color", 0xFFA855F7
    ));

    private LivingEntity activeTarget;
    private Vec3 lastTargetPos;
    private long lastInteractionMs;
    private float recoil;
    private float hurtShift;
    private final SpringAnimation visibilitySpring = new SpringAnimation(0.0f, SpringAnimation.SPATIAL_FAST);
    private final SpringAnimation recoilSpring = new SpringAnimation(0.0f, SpringAnimation.SPATIAL_FAST);
    private final Vector3f camRight = new Vector3f();
    private final Vector3f camUp = new Vector3f();
    public TargetEspModule() {
        super("target_esp", "TargetESP", "Animated 3D target effects",
                Category.RENDER, Bind.NONE, false);
    }

    public String getStyleName() { return style.get(); }
    public float getSpeed() { return speed.getFloat(); }
    public float getSize() { return size.getFloat(); }
    public boolean isGlowEnabled() { return glow.get(); }
    public int previewPrimaryColor(M3ColorScheme scheme) { return themeSync.get() ? scheme.primary() : primaryColor.get(); }
    public int previewSecondaryColor(M3ColorScheme scheme) { return themeSync.get() ? scheme.tertiary() : secondaryColor.get(); }

    public ModeSetting getStyleSetting() {
        return style;
    }

    public LivingEntity getActiveTarget() {
        if (!isEnabled() || activeTarget == null || !activeTarget.isAlive() || activeTarget.isRemoved()
                || activeTarget.isSpectator()) {
            return null;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.level != null && mc.level.getEntity(activeTarget.getId()) != activeTarget) {
            return null;
        }
        if ((System.currentTimeMillis() - lastInteractionMs) >= 4200L) {
            return null;
        }
        return activeTarget;
    }

    public void onAttack(Player attacker, Entity target) {
        if (!isEnabled()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.player == attacker && target instanceof LivingEntity living
                && living.isAlive() && !living.isSpectator()
                && !FriendManager.getInstance().isFriend(living)) {
            this.activeTarget = living;
            this.lastTargetPos = living.position();
            this.lastInteractionMs = System.currentTimeMillis();
            this.recoilSpring.snapTo(1.0f);
            this.recoilSpring.setTarget(0.0f);
        }
    }

    @Override
    protected void onDisable() {
        activeTarget = null;
        lastTargetPos = null;
        visibilitySpring.snapTo(0.0f);
        recoilSpring.snapTo(0.0f);
    }

    private LivingEntity updateTargetState(Minecraft mc, float dt, long now) {
        KillAuraModule aura = ModuleManager.getInstance().getKillAura();
        LivingEntity auraTarget = (aura != null && aura.isEnabled()) ? aura.getActiveTarget() : null;
        if (auraTarget != null && auraTarget.isAlive() && !auraTarget.isSpectator()
                && !FriendManager.getInstance().isFriend(auraTarget)) {
            activeTarget = auraTarget;
            lastTargetPos = auraTarget.position();
            lastInteractionMs = now;
        } else if (mc.hitResult instanceof EntityHitResult hit && hit.getEntity() instanceof LivingEntity living
                && living.isAlive() && !living.isSpectator()
                && !FriendManager.getInstance().isFriend(living)) {
            if (activeTarget == null || (now - lastInteractionMs) >= 1200L) {
                activeTarget = living;
                lastTargetPos = living.position();
                lastInteractionMs = now;
            }
        }
        if (activeTarget != null && FriendManager.getInstance().isFriend(activeTarget)) {
            activeTarget = null;
            lastTargetPos = null;
        }
        if (activeTarget != null && lastTargetPos != null
                && lastTargetPos.distanceToSqr(activeTarget.position()) > 16.0 * 16.0) {
            activeTarget = null;
            lastTargetPos = null;
        }
        boolean valid = activeTarget != null
                && activeTarget.isAlive()
                && !activeTarget.isRemoved()
                && !activeTarget.isSpectator()
                && activeTarget.level() == mc.level
                && mc.level.getEntity(activeTarget.getId()) == activeTarget
                && (now - lastInteractionMs) < 4200L
                && mc.player.distanceTo(activeTarget) <= 24.0f;
        if (valid) {
            lastTargetPos = activeTarget.position();
        }

        visibilitySpring.setTarget(valid ? 1.0f : 0.0f);
        float alpha = Mth.clamp(visibilitySpring.update(dt) * getToggleAnim().getValue(), 0.0f, 1.0f);
        if (alpha <= 0.015f || activeTarget == null) {
            return null;
        }
        recoil = Mth.clamp(recoilSpring.update(dt), 0.0f, 1.2f);
        hurtShift = hurtFlash.get()
                ? Mth.clamp(Math.max(recoil * 0.85f, activeTarget.hurtTime > 0 ? activeTarget.hurtTime / 10.0f : 0.0f), 0.0f, 1.0f)
                : 0.0f;
        return activeTarget;
    }

    private int resolvePrimary(M3ColorScheme scheme) {
        int base = themeSync.get() ? scheme.primary() : primaryColor.get();
        return ColorUtil.lerp(base, scheme.error(), hurtShift * 0.88f);
    }

    private int resolveSecondary(M3ColorScheme scheme) {
        int base = themeSync.get() ? scheme.tertiary() : secondaryColor.get();
        return ColorUtil.lerp(base, scheme.error(), hurtShift * 0.88f);
    }

    @Override
    public void onWorldRender(WorldRender3D.Context ctx) {
        float tog = getToggleAnim().getValue();
        if (tog <= 0.02f) {
            return;
        }
        Minecraft mc = ctx.mc();
        LivingEntity target = updateTargetState(mc, ctx.dt(), ctx.nowMs());
        float alpha = Mth.clamp(visibilitySpring.getValue() * tog, 0.0f, 1.0f);
        if (target == null || alpha <= 0.02f) {
            return;
        }

        M3ColorScheme scheme = M3ThemeManager.getInstance().getScheme();
        int c1 = resolvePrimary(scheme);
        int c2 = resolveSecondary(scheme);
        boolean bloom = glow.get() && HardwareProfile.getInstance().allowHeavyGlow();
        float t = (ctx.nowMs() % 1_000_000L) / 1000.0f * speed.getFloat();
        float scaleFactor = size.getFloat() * (0.72f + 0.28f * alpha) * (1.0f + recoil * 0.14f);

        float pt = ctx.partialTicks();
        double wx = Mth.lerp(pt, target.xo, target.getX()) - ctx.camX();
        double wy = Mth.lerp(pt, target.yo, target.getY()) - ctx.camY();
        double wz = Mth.lerp(pt, target.zo, target.getZ()) - ctx.camZ();
        float tx = (float) wx;
        float ty = (float) wy;
        float tz = (float) wz;
        float height = Math.max(0.8f, target.getBbHeight());
        float radius = Math.max(0.45f, target.getBbWidth() * 0.88f) * scaleFactor;
        ctx.fillCameraBasis(camRight, camUp);

        float len=(float)Math.hypot(camRight.x,camRight.z);
        float rx=len<.001f?1:camRight.x/len, rz=len<.001f?0:camRight.z/len;
        int detail=HardwareProfile.getInstance().scaleSegments(72,36);
        String mode=style.get();
        ctx.collector().submitCustomGeometry(ctx.poseStack(), RenderTypes.debugQuads(), (pose,vc) ->
            new TargetMesh(pose,vc,tx,ty,tz,height,rx,rz).draw(mode,t,radius*1.52f/height,c1,c2,alpha,bloom,detail));
    }

    @Override
    public void onHudRender(PulseDrawContext ctx, DeltaTracker deltaTracker, float dt) {
        if (!isEnabled()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || mc.gameRenderer == null || mc.gui.screen() != null) {
            return;
        }

        LivingEntity target = getActiveTarget();
        float alpha = Mth.clamp(visibilitySpring.getValue() * getToggleAnim().getValue(), 0.0f, 1.0f);
        if (target == null || alpha <= 0.02f) {
            return;
        }

        boolean occludedXray = throughWalls.get() && !mc.player.hasLineOfSight(target);
        if (!occludedXray) {
            return;
        }

        M3ColorScheme scheme = M3ThemeManager.getInstance().getScheme();
        int c1 = resolvePrimary(scheme);
        int c2 = resolveSecondary(scheme);
        boolean bloom = glow.get() && HardwareProfile.getInstance().allowHeavyGlow();
        float partial = deltaTracker.getGameTimeDeltaPartialTick(true);

        Vec3 camPos = ctx.getCameraPos();
        Matrix4f viewProj = ctx.getViewProjMatrix();
        float lw = ctx.getLogicalWidth();
        float lh = ctx.getLogicalHeight();

        double wx = Mth.lerp(partial, target.xo, target.getX());
        double wy = Mth.lerp(partial, target.yo, target.getY()) + target.getBbHeight() * 0.54;
        double wz = Mth.lerp(partial, target.zo, target.getZ());
        WorldProjection.Projected center = WorldProjection.project(wx, wy, wz, camPos, viewProj, lw, lh);
        if (!WorldProjection.isOnScreen(center, lw, lh, 120.0f)) {
            return;
        }

        float scaleFactor = size.getFloat() * (0.72f + 0.28f * alpha) * (1.0f + recoil * 0.14f);
        WorldProjection.Projected feet = WorldProjection.project(wx, wy-target.getBbHeight()*.54, wz, camPos, viewProj, lw, lh);
        if (feet == null) return;
        float h = Mth.clamp(Math.abs(feet.y()-center.y())/.54f, 20, lh);
        float time=(System.currentTimeMillis()%1_000_000L)*.001f*getSpeed();
        ctx.beginMeshBatch();
        for(int i=0;i<2;i++) new TargetMesh(ctx,center.x(),center.y()+h*.54f,h,i==1)
                .draw(style.get(),time,.445f*scaleFactor,c1,c2,alpha,bloom,36);
        ctx.endMeshBatch();
    }
}
