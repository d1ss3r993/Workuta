package dev.workutadlc.module.impl;

import com.mojang.blaze3d.platform.InputConstants;
import dev.workutadlc.bind.Bind;
import dev.workutadlc.module.Category;
import dev.workutadlc.module.Module;
import dev.workutadlc.module.ModuleManager;
import dev.workutadlc.module.setting.BooleanSetting;
import dev.workutadlc.module.setting.NumberSetting;
import dev.workutadlc.render.ColorUtil;
import dev.workutadlc.render.PulseDrawContext;
import dev.workutadlc.theme.M3ColorScheme;
import dev.workutadlc.theme.M3ThemeManager;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import java.util.Locale;

/**
 * Render module: detaches camera to fly freely around the world while keeping your player body still.
 */
public final class FreecamModule extends Module {
    private final NumberSetting speed = addSetting(new NumberSetting(
            "Speed", "Horizontal camera fly speed multiplier", 0.2, 5.0, 0.1, 1.0, "x"
    ));
    private final NumberSetting verticalSpeed = addSetting(new NumberSetting(
            "Vertical Speed", "Up/down camera speed multiplier", 0.2, 4.0, 0.1, 0.8, "x"
    ));
    private final BooleanSetting disableOnHurt = addSetting(new BooleanSetting(
            "Disable On Hurt", "Automatically exit Freecam when taking damage", true
    ));

    private double camX;
    private double camY;
    private double camZ;
    private float camYaw;
    private float camPitch;
    private int lastHurtTime;

    public FreecamModule() {
        super("freecam", "Freecam", "Detaches camera to fly freely without moving your player",
                Category.RENDER, Bind.NONE, false);
    }

    public double getCamX() { return camX; }
    public double getCamY() { return camY; }
    public double getCamZ() { return camZ; }
    public float getCamYaw() { return camYaw; }
    public float getCamPitch() { return camPitch; }

    @Override
    protected void onEnable() {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.player != null) {
            LocalPlayer p = mc.player;
            Vec3 eye = p.getEyePosition(1.0f);
            camX = eye.x;
            camY = eye.y;
            camZ = eye.z;
            camYaw = p.getYRot();
            camPitch = p.getXRot();
            lastHurtTime = p.hurtTime;
        }
    }

    public void onMouseDelta(double dx, double dy, double sensitivity) {
        double f = sensitivity * 0.6 + 0.2;
        double scale = f * f * f * 8.0 * 0.15;
        camYaw += (float) (dx * scale);
        camPitch = Mth.clamp(camPitch + (float) (dy * scale), -90.0f, 90.0f);
    }

    @Override
    public void onFrameUpdate(Minecraft mc, float dt) {
        if (!isEnabled() || mc == null || mc.player == null || mc.options == null) {
            return;
        }
        LocalPlayer player = mc.player;
        if (disableOnHurt.get() && player.hurtTime > lastHurtTime) {
            setEnabled(false);
            return;
        }
        lastHurtTime = player.hurtTime;

        if (mc.gui.screen() != null) {
            return;
        }

        float forward = 0.0f;
        if (isKeyHeld(mc.options.keyUp)) forward += 1.0f;
        if (isKeyHeld(mc.options.keyDown)) forward -= 1.0f;

        float strafe = 0.0f;
        if (isKeyHeld(mc.options.keyLeft)) strafe += 1.0f;
        if (isKeyHeld(mc.options.keyRight)) strafe -= 1.0f;

        float vertical = 0.0f;
        if (isKeyHeld(mc.options.keyJump)) vertical += 1.0f;
        if (isKeyHeld(mc.options.keyShift)) vertical -= 1.0f;

        if (forward != 0.0f && strafe != 0.0f) {
            float inv = 0.70710677f;
            forward *= inv;
            strafe *= inv;
        }

        double yawRad = Math.toRadians(camYaw);
        double fwdX = -Math.sin(yawRad);
        double fwdZ = Math.cos(yawRad);
        double leftX = Math.cos(yawRad);
        double leftZ = Math.sin(yawRad);

        double hMove = 10.0 * speed.get() * dt;
        double vMove = 8.0 * verticalSpeed.get() * dt;

        camX += (fwdX * forward + leftX * strafe) * hMove;
        camZ += (fwdZ * forward + leftZ * strafe) * hMove;
        camY += vertical * vMove;
    }

    private static boolean isKeyHeld(KeyMapping mapping) {
        InputConstants.Key bound = KeyMappingHelper.getBoundKeyOf(mapping);
        return bound.getType() == InputConstants.Type.KEYBOARD
                && bound.getValue() >= 0
                && InputConstants.isKeyDown(bound.getValue());
    }

    @Override
    public void onHudRender(PulseDrawContext ctx, DeltaTracker deltaTracker, float dt) {
        if (!isEnabled()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null) {
            return;
        }
        float anim = Math.max(0.0f, Math.min(1.0f, getToggleAnim().getValue()));
        if (anim <= 0.02f) {
            return;
        }

        double dist = mc.player.position().distanceTo(new Vec3(camX, camY, camZ));
        M3ColorScheme scheme = M3ThemeManager.getInstance().getScheme();
        InterfaceModule ui = ModuleManager.getInstance().getInterfaceModule();
        float sc = ui != null ? ui.getHudScale() : 1.0f;

        String title = "FREECAM";
        String distText = String.format(Locale.ROOT, "%.1fm", dist);
        float w = 12.0f + ctx.measureBoldText(title, 7.0f) + 6.0f + ctx.measureBoldText(distText, 6.4f) + 8.0f;
        float h = 16.0f;
        float cx = ctx.getLogicalWidth() * 0.5f;
        float topY = ctx.getLogicalHeight() * 0.5f + 24.0f;
        float x = cx - w * 0.5f;

        ctx.pushTransform();
        ctx.scaleAround(cx, topY, sc, sc);
        ctx.drawElevationShadow(x, topY, w, h, h * 0.5f, 1, ColorUtil.scaleAlpha(scheme.shadow(), 0.9f * anim));
        ctx.fillRoundedRect(x, topY, w, h, h * 0.5f, ColorUtil.scaleAlpha(scheme.surfaceContainer(), 0.90f * anim));
        ctx.strokeRoundedRect(x, topY, w, h, h * 0.5f, 0.85f, ColorUtil.scaleAlpha(scheme.primary(), 0.55f * anim));
        ctx.drawBoldText(title, x + 8.0f, topY + (h - ctx.lineHeight(7.0f)) * 0.5f, 7.0f,
                ColorUtil.scaleAlpha(scheme.onSurface(), anim));
        ctx.drawBoldText(distText, x + 14.0f + ctx.measureBoldText(title, 7.0f),
                topY + (h - ctx.lineHeight(6.4f)) * 0.5f + 0.1f, 6.4f, ColorUtil.scaleAlpha(scheme.primary(), anim));
        ctx.popTransform();
    }
}
