package dev.workutadlc.module.impl;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static dev.workutadlc.module.impl.CrystalAuraModule.matchesBlockHit;
import static org.junit.jupiter.api.Assertions.*;

class CrystalInteractionTest {
    private static final BlockPos BASE = new BlockPos(0, 0, 3);
    private static final Vec3 EYE = new Vec3(.5, .5, 0);
    private static final Vec3 POINT = new Vec3(.5, .5, 3);
    private static final Direction FACE = Direction.NORTH;

    @Test void flatGroundSupportMustProduceAReachableCrystal() {
        Vec3 eye = new Vec3(.5, 1.62, .5);
        assertFalse(CrystalAuraModule.canReachCrystal(eye, .5, 1, -.5, 3));
        assertFalse(CrystalAuraModule.canReachCrystal(eye, .5, 1, .5, 3));
        assertTrue(CrystalAuraModule.canReachCrystal(eye, .5, 1, 4.3, 3));
        assertFalse(CrystalAuraModule.canReachCrystal(eye, .5, 1, 4.6, 3));
        assertFalse(CrystalAuraModule.canReachCrystal(eye, .5, 5, 1.5, 3));
    }

    @Test void requiresTheFirstBlockAndFace() {
        var hit = new BlockHitResult(POINT, FACE, BASE, false);
        assertTrue(matchesBlockHit(hit, EYE, 3, BASE, FACE));
        assertFalse(matchesBlockHit(hit, EYE, 3, BASE.south(), FACE));
        assertFalse(matchesBlockHit(hit, EYE, 3, BASE, Direction.UP));
    }

    @Test void usesDistanceToTheHitNotJustTheBlock() {
        var hit = new BlockHitResult(POINT, FACE, BASE, false);
        assertFalse(matchesBlockHit(hit, EYE, 2.999, BASE, FACE));
        assertFalse(matchesBlockHit(new BlockHitResult(POINT.add(.25, 0, 0), FACE, BASE, false),
                EYE, 3, BASE, FACE));
    }

    @Test void rejectsMissAndInsideHitsEvenWhenThePositionMatches() {
        assertFalse(matchesBlockHit(BlockHitResult.miss(POINT, FACE, BASE), EYE, 4, BASE, FACE));
        assertFalse(matchesBlockHit(new BlockHitResult(POINT, FACE, BASE, true), EYE, 4, BASE, FACE));
    }
}
