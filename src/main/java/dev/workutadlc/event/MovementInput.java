package dev.workutadlc.event;

/**
 * Mutable movement input snapshot dispatched from {@code KeyboardInput#tick}
 * so modules can suppress, inject, or redirect movement keys.
 */
public final class MovementInput {
    private float forwardImpulse;
    private float leftImpulse;
    private boolean forwardPressed;
    private boolean backwardPressed;
    private boolean leftPressed;
    private boolean rightPressed;
    private boolean jumping;
    private boolean sneaking;
    private boolean sprinting;
    private boolean cancelled;

    public MovementInput(
            float forwardImpulse,
            float leftImpulse,
            boolean forwardPressed,
            boolean backwardPressed,
            boolean leftPressed,
            boolean rightPressed,
            boolean jumping,
            boolean sneaking,
            boolean sprinting
    ) {
        this.forwardImpulse = forwardImpulse;
        this.leftImpulse = leftImpulse;
        this.forwardPressed = forwardPressed;
        this.backwardPressed = backwardPressed;
        this.leftPressed = leftPressed;
        this.rightPressed = rightPressed;
        this.jumping = jumping;
        this.sneaking = sneaking;
        this.sprinting = sprinting;
    }

    public float getForwardImpulse() { return forwardImpulse; }
    public void setForwardImpulse(float v) { this.forwardImpulse = v; }

    public float getLeftImpulse() { return leftImpulse; }
    public void setLeftImpulse(float v) { this.leftImpulse = v; }

    public boolean isForwardPressed() { return forwardPressed; }
    public void setForwardPressed(boolean v) { this.forwardPressed = v; }

    public boolean isBackwardPressed() { return backwardPressed; }
    public void setBackwardPressed(boolean v) { this.backwardPressed = v; }

    public boolean isLeftPressed() { return leftPressed; }
    public void setLeftPressed(boolean v) { this.leftPressed = v; }

    public boolean isRightPressed() { return rightPressed; }
    public void setRightPressed(boolean v) { this.rightPressed = v; }

    public boolean isJumping() { return jumping; }
    public void setJumping(boolean v) { this.jumping = v; }

    public boolean isSneaking() { return sneaking; }
    public void setSneaking(boolean v) { this.sneaking = v; }

    public boolean isSprinting() { return sprinting; }
    public void setSprinting(boolean v) { this.sprinting = v; }

    public boolean isCancelled() { return cancelled; }
    public void setCancelled(boolean v) { this.cancelled = v; }

    public void zeroMovement(boolean jump) {
        this.forwardImpulse = 0.0f;
        this.leftImpulse = 0.0f;
        this.forwardPressed = false;
        this.backwardPressed = false;
        this.leftPressed = false;
        this.rightPressed = false;
        this.jumping = jump;
        this.sneaking = false;
        this.sprinting = false;
    }
}
