// Adapted from the supplied Warecode 26.3 Cosmetics component.
package dev.workutadlc.cosmetic.geo;

import dev.workutadlc.cosmetic.geo.GeoVertex;
import dev.workutadlc.cosmetic.geo.Vec3F;

public final class GeoQuad {
    public final GeoVertex[] vertices;
    public final Vec3F normal;

    public GeoQuad(GeoVertex[] vertices, float nx, float ny, float nz) {
        this.vertices = vertices;
        this.normal = new Vec3F(nx, ny, nz);
    }
}

