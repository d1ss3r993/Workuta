package dev.workutadlc.module.impl.killaura;

import net.minecraft.client.player.LocalPlayer;

/**
 * Tracks the rotation currently applied by KillAura so the ported aim strategies can
 * continue smoothing from the last sent silent rotation instead of snapping back to the
 * client camera angle.
 */
public final class AimRotation {
    private static RotationController controller;
    private static Rotation currentRotation;
    private static Rotation previousRotation;
    private static LocalPlayer trackedPlayer;

    private AimRotation() {
    }

    public static void setController(RotationController rotationController) {
        controller = rotationController;
    }

    public static void releaseController(RotationController rotationController) {
        if (controller == rotationController) {
            controller = null;
        }
    }

    public static void clearState() {
        controller = null;
        currentRotation = null;
        previousRotation = null;
        trackedPlayer = null;
    }

    public static RotationController controller() {
        return controller;
    }

    public static void sync(LocalPlayer player) {
        if (player != trackedPlayer) {
            trackedPlayer = player;
            controller = null;
            if (player != null) {
                currentRotation = new Rotation(player.getYRot(), player.getXRot());
                previousRotation = currentRotation;
            } else {
                currentRotation = null;
                previousRotation = null;
            }
        }
    }

    public static Rotation resolvedRotation(LocalPlayer player) {
        sync(player);
        if (currentRotation != null && trackedPlayer == player) {
            return currentRotation;
        }
        return player != null
                ? new Rotation(player.getYRot(), player.getXRot())
                : new Rotation(0.0f, 0.0f);
    }

    public static Rotation playerRotation(LocalPlayer player) {
        sync(player);
        return trackedPlayer == player && previousRotation != null
                ? previousRotation
                : new Rotation(resolvePlayerYaw(player), resolvePlayerPitch(player));
    }

    public static float resolvePlayerYaw(LocalPlayer player) {
        return resolvedRotation(player).yaw();
    }

    public static float resolvePlayerPitch(LocalPlayer player) {
        return resolvedRotation(player).pitch();
    }

    public static void recordApplied(LocalPlayer player, float yaw, float pitch) {
        trackedPlayer = player;
        currentRotation = new Rotation(yaw, pitch);
        previousRotation = currentRotation;
    }

    public static void resetForPlayer(LocalPlayer player) {
        clearState();
        if (player != null) {
            trackedPlayer = player;
            currentRotation = new Rotation(player.getYRot(), player.getXRot());
            previousRotation = currentRotation;
        }
    }
}
