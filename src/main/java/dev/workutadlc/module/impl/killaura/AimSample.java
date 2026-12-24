package dev.workutadlc.module.impl.killaura;

import dev.workutadlc.module.impl.killaura.Rotation;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

record AimSample(
        Rotation rotation,
        Vec3 origin,
        Vec3 direction,
        AABB bounds,
        double reach,
        Vec3 targetPosition,
        float pitchFactor,
        double height,
        AABB hitbox,
        float distanceFactor,
        boolean visible,
        int tick,
        double distance) {}
