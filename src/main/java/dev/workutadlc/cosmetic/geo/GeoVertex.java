// Adapted from the supplied Warecode 26.3 Cosmetics component.
package dev.workutadlc.cosmetic.geo;

import dev.workutadlc.cosmetic.geo.Vec3F;

public final class GeoVertex {
    public final Vec3F position;
    public final float textureU;
    public final float textureV;

    public GeoVertex(float x, float y, float z, float u, float v) {
        this.position = new Vec3F(x, y, z);
        this.textureU = u;
        this.textureV = v;
    }
}

