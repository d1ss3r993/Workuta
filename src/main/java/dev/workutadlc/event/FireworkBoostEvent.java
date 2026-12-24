package dev.workutadlc.event;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

public final class FireworkBoostEvent {
    private LivingEntity entity;
    private float boostX;
    private float boostY;
    private float boostZ;
    private Vec3 lookVector;
    private Vec3 currentVelocity;
    private Vec3 replacementVelocity;

    public FireworkBoostEvent(LivingEntity entity, float boostX, float boostY, float boostZ) {
        this.entity = entity;
        this.boostX = boostX;
        this.boostY = boostY;
        this.boostZ = boostZ;
    }

    public FireworkBoostEvent(float boostX, float boostY, float boostZ) {
        this(null, boostX, boostY, boostZ);
    }

    public LivingEntity getEntity() { return entity; }
    public void setEntity(LivingEntity entity) { this.entity = entity; }
    public float getBoostX() { return boostX; }
    public void setBoostX(float boostX) { this.boostX = boostX; }
    public float getBoostY() { return boostY; }
    public void setBoostY(float boostY) { this.boostY = boostY; }
    public float getBoostZ() { return boostZ; }
    public void setBoostZ(float boostZ) { this.boostZ = boostZ; }
    public Vec3 getLookVector() { return lookVector; }
    public void setLookVector(Vec3 lookVector) { this.lookVector = lookVector; }
    public Vec3 getCurrentVelocity() { return currentVelocity; }
    public void setCurrentVelocity(Vec3 currentVelocity) { this.currentVelocity = currentVelocity; }
    public Vec3 getReplacementVelocity() { return replacementVelocity; }
    public void setReplacementVelocity(Vec3 replacementVelocity) { this.replacementVelocity = replacementVelocity; }
}
