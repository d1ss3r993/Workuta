package dev.workutadlc.module.impl.killaura;

import dev.workutadlc.module.impl.killaura.Rotation;

record AimStep(Rotation rotation, float yawStep, float pitchStep, Rotation targetRotation) {}
