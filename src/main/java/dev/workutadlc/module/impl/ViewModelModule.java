package dev.workutadlc.module.impl;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.workutadlc.bind.Bind;
import dev.workutadlc.module.Category;
import dev.workutadlc.module.Module;
import dev.workutadlc.module.setting.BooleanSetting;
import dev.workutadlc.module.setting.ModeSetting;
import dev.workutadlc.module.setting.NumberSetting;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;

import java.util.List;

/**
 * Render module: custom first-person hand offsets, independent offhand scale,
 * XYZ rotations, left-hand awareness, item-use guard & 14 swing animations.
 */
public final class ViewModelModule extends Module {
    private final ModeSetting swingStyle = addSetting(new ModeSetting(
            "Swing Style", "Custom attack swing animation profile",
            List.of("Default", "Smooth", "Block", "Swipe", "Spin", "Spin Y",
                    "Slash", "Thrust", "Slap", "Exhibition", "Punch", "Glide",
                    "Smooth Slash", "360 Spin"),
            "Smooth"
    ));
    private final NumberSetting swingSpeed = addSetting(new NumberSetting(
            "Swing Speed", "Attack swing speed multiplier (lower = slower/smoother)", 0.3, 2.0, 0.1, 0.7, "x"
    ));
    private final NumberSetting swingPower = addSetting(new NumberSetting(
            "Swing Power", "Swing animation intensity multiplier", 0.5, 1.8, 0.1, 1.0, "x"
    ));
    private final BooleanSetting noEquipDrop = addSetting(new BooleanSetting(
            "No Equip Drop", "Prevent hand from dropping off-screen during attack cooldown", true
    ));
    private final NumberSetting mainX = addSetting(new NumberSetting(
            "Main X", "Main hand horizontal offset", -0.6, 0.6, 0.02, 0.0, ""
    ));
    private final NumberSetting mainY = addSetting(new NumberSetting(
            "Main Y", "Main hand vertical offset", -0.6, 0.6, 0.02, 0.0, ""
    ));
    private final NumberSetting mainZ = addSetting(new NumberSetting(
            "Main Z", "Main hand depth offset", -0.8, 0.6, 0.02, 0.0, ""
    ));
    private final NumberSetting mainRotX = addSetting(new NumberSetting(
            "Main Rot X", "Main hand pitch rotation", -90.0, 90.0, 2.0, 0.0, "°"
    ));
    private final NumberSetting mainRotY = addSetting(new NumberSetting(
            "Main Rot Y", "Main hand yaw rotation", -90.0, 90.0, 2.0, 0.0, "°"
    ));
    private final NumberSetting mainRotZ = addSetting(new NumberSetting(
            "Main Rot Z", "Main hand roll rotation", -90.0, 90.0, 2.0, 0.0, "°"
    ));
    private final NumberSetting offX = addSetting(new NumberSetting(
            "Off X", "Offhand horizontal offset", -0.6, 0.6, 0.02, 0.0, ""
    ));
    private final NumberSetting offY = addSetting(new NumberSetting(
            "Off Y", "Offhand vertical offset", -0.6, 0.6, 0.02, 0.0, ""
    ));
    private final NumberSetting offZ = addSetting(new NumberSetting(
            "Off Z", "Offhand depth offset", -0.8, 0.6, 0.02, 0.0, ""
    ));
    private final NumberSetting offRotX = addSetting(new NumberSetting(
            "Off Rot X", "Offhand pitch rotation", -90.0, 90.0, 2.0, 0.0, "°"
    ));
    private final NumberSetting offRotY = addSetting(new NumberSetting(
            "Off Rot Y", "Offhand yaw rotation", -90.0, 90.0, 2.0, 0.0, "°"
    ));
    private final NumberSetting offRotZ = addSetting(new NumberSetting(
            "Off Rot Z", "Offhand roll rotation", -90.0, 90.0, 2.0, 0.0, "°"
    ));
    private final NumberSetting scale = addSetting(new NumberSetting(
            "Scale", "Main hand & held item size multiplier", 0.3, 1.5, 0.05, 1.0, "x"
    ));
    private final NumberSetting offScale = addSetting(new NumberSetting(
            "Off Scale", "Offhand item size multiplier", 0.3, 1.5, 0.05, 1.0, "x"
    ));

    public ViewModelModule() {
        super("view_model", "ViewModel", "Custom first-person hand offsets, rotations, scale & 14 swing animations",
                Category.RENDER, Bind.NONE, false);
    }

    public ModeSetting getSwingStyleSetting() {
        return swingStyle;
    }

    public boolean isNoEquipDrop() {
        return noEquipDrop.get();
    }

    public int computeSwingDuration(int baseDuration) {
        return computeSwingDuration(baseDuration, swingSpeed.get());
    }

    public static int computeSwingDuration(int baseDuration, double speed) {
        return Math.max(2, Math.min(30, (int) Math.round(baseDuration / Math.max(0.25, speed))));
    }

    private static boolean isMainHand(HumanoidArm arm) {
        Minecraft mc = Minecraft.getInstance();
        HumanoidArm configuredMain = (mc != null && mc.options != null)
                ? mc.options.mainHand().get()
                : HumanoidArm.RIGHT;
        return arm == configuredMain;
    }

    public void applyHandTransform(PoseStack poseStack, HumanoidArm arm, float equipProgress) {
        if (!isEnabled() || poseStack == null) {
            return;
        }
        int dir = (arm == HumanoidArm.RIGHT) ? 1 : -1;
        boolean main = isMainHand(arm);
        float equip = noEquipDrop.get() ? 0.0f : equipProgress;
        poseStack.translate(dir * 0.56f, -0.52f + equip * -0.6f, -0.72f);

        if (main) {
            poseStack.translate(dir * mainX.getFloat(), mainY.getFloat(), mainZ.getFloat());
            applyHandRotation(poseStack, dir, mainRotX.getFloat(), mainRotY.getFloat(), mainRotZ.getFloat());
            float s = scale.getFloat();
            if (Math.abs(s - 1.0f) > 0.001f) {
                poseStack.scale(s, s, s);
            }
        } else {
            poseStack.translate(dir * offX.getFloat(), offY.getFloat(), offZ.getFloat());
            applyHandRotation(poseStack, dir, offRotX.getFloat(), offRotY.getFloat(), offRotZ.getFloat());
            float s = offScale.getFloat();
            if (Math.abs(s - 1.0f) > 0.001f) {
                poseStack.scale(s, s, s);
            }
        }
    }

    private static void applyHandRotation(PoseStack poseStack, int dir, float rx, float ry, float rz) {
        if (Math.abs(ry) > 0.05f) poseStack.rotateDegrees(Axis.YP, dir * ry);
        if (Math.abs(rx) > 0.05f) poseStack.rotateDegrees(Axis.XP, rx);
        if (Math.abs(rz) > 0.05f) poseStack.rotateDegrees(Axis.ZP, dir * rz);
    }

    public boolean applySwingTransform(PoseStack poseStack, HumanoidArm arm, float swingProgress) {
        if (!isEnabled() || poseStack == null || swingStyle.is("Default")) {
            return false;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.player != null && mc.player.isUsingItem()) {
            return false;
        }
        if (swingProgress <= 0.0001f || swingProgress >= 0.9999f) {
            return true;
        }

        int dir = (arm == HumanoidArm.RIGHT) ? 1 : -1;
        float p = Mth.clamp(swingProgress, 0.0f, 1.0f);
        float sin = Mth.sin(p * p * (float) Math.PI);
        float sinLinear = Mth.sin(p * (float) Math.PI);
        float sinSqrt = Mth.sin(Mth.sqrt(p) * (float) Math.PI);
        float ease = p * p * (3.0f - 2.0f * p);
        float power = swingPower.getFloat();

        switch (swingStyle.get()) {
            case "Block" -> {
                poseStack.translate(dir * (-0.12f * sinSqrt * power), 0.04f * sinLinear * power, -0.10f * sinSqrt * power);
                poseStack.rotateDegrees(Axis.YP, dir * (48.0f * sinSqrt * power));
                poseStack.rotateDegrees(Axis.XP, -52.0f * sinSqrt * power);
                poseStack.rotateDegrees(Axis.ZP, dir * (-26.0f * sinSqrt * power));
            }
            case "Swipe" -> {
                poseStack.translate(dir * (-0.32f * sinSqrt * power), 0.04f * sinLinear * power, -0.14f * sin * power);
                poseStack.rotateDegrees(Axis.YP, dir * (-68.0f * sinSqrt * power));
                poseStack.rotateDegrees(Axis.XP, -32.0f * sinSqrt * power);
                poseStack.rotateDegrees(Axis.ZP, dir * (28.0f * sinSqrt * power));
            }
            case "Spin" -> {
                poseStack.translate(0.0f, 0.04f * sinLinear * power, -0.12f * sinLinear * power);
                poseStack.rotateDegrees(Axis.XP, -360.0f * ease);
            }
            case "Spin Y" -> {
                poseStack.translate(dir * (-0.06f * sinLinear * power), 0.02f * sinLinear * power, -0.10f * sinLinear * power);
                poseStack.rotateDegrees(Axis.XP, -28.0f * sinLinear * power);
                poseStack.rotateDegrees(Axis.YP, dir * (360.0f * ease));
            }
            case "Slash" -> {
                float chop = Mth.sin((float) Math.pow(p, 0.72) * (float) Math.PI);
                poseStack.translate(dir * (-0.22f * chop * power), -0.10f * chop * power, -0.16f * sinLinear * power);
                poseStack.rotateDegrees(Axis.YP, dir * (36.0f * chop * power));
                poseStack.rotateDegrees(Axis.ZP, dir * (-48.0f * chop * power));
                poseStack.rotateDegrees(Axis.XP, -82.0f * chop * power);
            }
            case "Smooth Slash" -> {
                poseStack.translate(dir * (-0.18f * sinSqrt * power), 0.08f * sinSqrt * power, -0.18f * sinSqrt * power);
                poseStack.rotateDegrees(Axis.YP, dir * (58.0f * sinSqrt * power));
                poseStack.rotateDegrees(Axis.ZP, dir * (-34.0f * sinSqrt * power));
                poseStack.rotateDegrees(Axis.XP, -64.0f * sinSqrt * power);
            }
            case "360 Spin" -> {
                poseStack.translate(dir * (-0.08f * sinLinear * power), 0.06f * sinLinear * power, -0.14f * sinLinear * power);
                poseStack.rotateDegrees(Axis.ZP, dir * (-360.0f * ease));
                poseStack.rotateDegrees(Axis.XP, -36.0f * sinSqrt * power);
            }
            case "Thrust" -> {
                poseStack.translate(dir * (-0.04f * sinSqrt * power), 0.03f * sinSqrt * power, -0.36f * sinSqrt * power);
                poseStack.rotateDegrees(Axis.XP, -56.0f * sinSqrt * power);
                poseStack.rotateDegrees(Axis.ZP, dir * (22.0f * sinLinear * power));
            }
            case "Slap" -> {
                poseStack.translate(dir * (-0.26f * sinSqrt * power), -0.04f * sinLinear * power, -0.08f * sinSqrt * power);
                poseStack.rotateDegrees(Axis.ZP, dir * (68.0f * sinSqrt * power));
                poseStack.rotateDegrees(Axis.YP, dir * (-42.0f * sinSqrt * power));
            }
            case "Exhibition" -> {
                poseStack.translate(dir * (-0.10f * sinSqrt * power), 0.07f * sinSqrt * power, -0.16f * sinLinear * power);
                poseStack.rotateDegrees(Axis.YP, dir * 45.0f);
                poseStack.rotateDegrees(Axis.XP, -62.0f * sinSqrt * power);
                poseStack.rotateDegrees(Axis.ZP, dir * (-30.0f * sinSqrt * power));
                poseStack.rotateDegrees(Axis.YP, dir * -45.0f);
            }
            case "Punch" -> {
                float punch = Mth.sin(p * (float) Math.PI * 2.0f);
                poseStack.translate(dir * (-0.06f * sinLinear * power), -0.12f * sinSqrt * power,
                        (0.08f * punch - 0.24f * sinSqrt) * power);
                poseStack.rotateDegrees(Axis.XP, -88.0f * sinSqrt * power);
            }
            case "Glide" -> {
                poseStack.translate(dir * (-0.08f * sinLinear * power), 0.02f * sinLinear * power, -0.07f * sinLinear * power);
                poseStack.rotateDegrees(Axis.XP, -34.0f * sinLinear * power);
                poseStack.rotateDegrees(Axis.ZP, dir * (-12.0f * sinLinear * power));
            }
            default -> { // Smooth
                poseStack.translate(dir * (-0.14f * sinSqrt * power), 0.06f * sinLinear * power, -0.12f * sinSqrt * power);
                poseStack.rotateDegrees(Axis.YP, dir * (45.0f - 18.0f * sin * power));
                poseStack.rotateDegrees(Axis.ZP, dir * (-24.0f * sinSqrt * power));
                poseStack.rotateDegrees(Axis.XP, -74.0f * sinSqrt * power);
                poseStack.rotateDegrees(Axis.YP, dir * -45.0f);
            }
        }
        return true;
    }
}
