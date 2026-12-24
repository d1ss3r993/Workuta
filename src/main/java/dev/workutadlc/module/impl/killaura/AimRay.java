package dev.workutadlc.module.impl.killaura;

import net.minecraft.world.phys.Vec3;

public record AimRay(Vec3 origin, Vec3 destination) {
    public static AimRay at(Vec3 vector) {
        return new AimRay(vector, vector);
    }
}
