package dev.workutadlc.module.impl.killaura;

@FunctionalInterface
public interface RotationTransform {
    Rotation apply(Rotation rotation, Rotation targetRotation);
}
