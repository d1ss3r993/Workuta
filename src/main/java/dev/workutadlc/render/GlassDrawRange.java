package dev.workutadlc.render;

import java.util.function.IntPredicate;

public final class GlassDrawRange {
    private GlassDrawRange() {}

    @FunctionalInterface
    public interface Draw {
        void submit(int start, int end);
    }

    // End the background pass before copying. All glass surfaces in this range
    // share one snapshot so subsequent panels never sample their own controls.
    public static void submit(int start, int end, IntPredicate isGlass, Draw draw, Runnable capture) {
        for (int i = start; i < end; i++) {
            if (!isGlass.test(i)) continue;
            if (start < i) draw.submit(start, i);
            capture.run();
            draw.submit(i, end);
            return;
        }
        draw.submit(start, end);
    }
}
