package dev.workutadlc.event;

import net.minecraft.world.phys.Vec3;

/**
 * Mutable outgoing movement-packet snapshot. Modules may cancel the packet or
 * override the position/rotation written by {@code LocalPlayer#sendPosition}.
 */
public final class PlayerSync {
    private final Vec3 originalPosition;
    private Vec3 position;
    private final float originalYaw;
    private float yaw;
    private final float originalPitch;
    private float pitch;
    private final boolean originalOnGround;
    private boolean onGround;
    private boolean cancelled;

    public PlayerSync(Vec3 position, float yaw, float pitch, boolean onGround) {
        this.originalPosition = position;
        this.position = position;
        this.originalYaw = yaw;
        this.yaw = yaw;
        this.originalPitch = pitch;
        this.pitch = pitch;
        this.originalOnGround = onGround;
        this.onGround = onGround;
    }

    public Vec3 getPosition() { return position; }
    public void setPosition(Vec3 position) { this.position = position; }

    public float getYaw() { return yaw; }
    public void setYaw(float yaw) { this.yaw = yaw; }

    public float getPitch() { return pitch; }
    public void setPitch(float pitch) { this.pitch = pitch; }

    public boolean isOnGround() { return onGround; }
    public void setOnGround(boolean onGround) { this.onGround = onGround; }

    public boolean isCancelled() { return cancelled; }
    public void setCancelled(boolean cancelled) { this.cancelled = cancelled; }

    public boolean hasPositionOverride() { return !position.equals(originalPosition); }
    public boolean hasYawOverride() { return yaw != originalYaw; }
    public boolean hasPitchOverride() { return pitch != originalPitch; }
    public boolean hasOnGroundOverride() { return onGround != originalOnGround; }
}
