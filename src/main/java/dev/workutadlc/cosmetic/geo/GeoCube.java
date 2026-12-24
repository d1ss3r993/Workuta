// Adapted from the supplied Warecode 26.3 Cosmetics component.
package dev.workutadlc.cosmetic.geo;

import dev.workutadlc.cosmetic.geo.GeoQuad;
import dev.workutadlc.cosmetic.geo.Vec3F;

public final class GeoCube {
    public final GeoQuad[] quads = new GeoQuad[6];
    public final Vec3F size;
    public Vec3F pivot = new Vec3F(0.0f, 0.0f, 0.0f);
    public Vec3F rotation = new Vec3F(0.0f, 0.0f, 0.0f);
    public float inflate;
    public boolean mirror;

    public GeoCube(float sx, float sy, float sz) {
        this.size = new Vec3F(sx, sy, sz);
    }
}

