// Adapted from the supplied Warecode 26.3 Cosmetics component.
package dev.workutadlc.cosmetic.geo;

import java.util.ArrayList;
import java.util.List;
import dev.workutadlc.cosmetic.geo.GeoBone;

public final class GeoModel {
    public final List<GeoBone> topLevelBones = new ArrayList<GeoBone>();
    public int textureWidth = 64;
    public int textureHeight = 64;

    public GeoBone findBone(String name) {
        if (name == null) {
            return null;
        }
        for (GeoBone bone : this.topLevelBones) {
            GeoBone found = GeoModel.findIn(bone, name);
            if (found == null) continue;
            return found;
        }
        return null;
    }

    private static GeoBone findIn(GeoBone bone, String name) {
        if (name.equals(bone.name)) {
            return bone;
        }
        for (GeoBone child : bone.childBones) {
            GeoBone found = GeoModel.findIn(child, name);
            if (found == null) continue;
            return found;
        }
        return null;
    }
}

