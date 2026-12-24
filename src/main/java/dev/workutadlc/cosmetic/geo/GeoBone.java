// Adapted from the supplied Warecode 26.3 Cosmetics component.
package dev.workutadlc.cosmetic.geo;

import java.util.ArrayList;
import java.util.List;
import dev.workutadlc.cosmetic.geo.GeoCube;

public final class GeoBone {
    public GeoBone parent;
    public final List<GeoBone> childBones = new ArrayList<GeoBone>();
    public final List<GeoCube> childCubes = new ArrayList<GeoCube>();
    public String name;
    public boolean isHidden;
    public float rotationPointX;
    public float rotationPointY;
    public float rotationPointZ;
    private float rotateX;
    private float rotateY;
    private float rotateZ;
    private float positionX;
    private float positionY;
    private float positionZ;
    private float scaleX = 1.0f;
    private float scaleY = 1.0f;
    private float scaleZ = 1.0f;

    public float getRotationX() {
        return this.rotateX;
    }

    public float getRotationY() {
        return this.rotateY;
    }

    public float getRotationZ() {
        return this.rotateZ;
    }

    public void setRotationX(float v) {
        this.rotateX = v;
    }

    public void setRotationY(float v) {
        this.rotateY = v;
    }

    public void setRotationZ(float v) {
        this.rotateZ = v;
    }

    public float getPositionX() {
        return this.positionX;
    }

    public float getPositionY() {
        return this.positionY;
    }

    public float getPositionZ() {
        return this.positionZ;
    }

    public void setPositionX(float v) {
        this.positionX = v;
    }

    public void setPositionY(float v) {
        this.positionY = v;
    }

    public void setPositionZ(float v) {
        this.positionZ = v;
    }

    public float getScaleX() {
        return this.scaleX;
    }

    public float getScaleY() {
        return this.scaleY;
    }

    public float getScaleZ() {
        return this.scaleZ;
    }

    public void setScaleX(float v) {
        this.scaleX = v;
    }

    public void setScaleY(float v) {
        this.scaleY = v;
    }

    public void setScaleZ(float v) {
        this.scaleZ = v;
    }

    public float getPivotX() {
        return this.rotationPointX;
    }

    public float getPivotY() {
        return this.rotationPointY;
    }

    public float getPivotZ() {
        return this.rotationPointZ;
    }
}

