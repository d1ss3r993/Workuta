package dev.workutadlc.render;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;

class GlassDrawRangeTest {
    private static List<String> steps(int start, int end, Integer... glass) {
        var steps = new ArrayList<String>();
        var panels = List.of(glass);
        GlassDrawRange.submit(start, end, panels::contains,
                (a, b) -> steps.add(a + "-" + b), () -> steps.add("capture"));
        return steps;
    }

    @Test void wallpaperIsSubmittedBeforeSnapshotAndMultiplePanelsShareIt() {
        assertEquals(List.of("3-7", "capture", "7-12"), steps(3, 12, 7, 10));
    }

    @Test void glassAtStartNeedsNoEmptyPass() {
        assertEquals(List.of("capture", "0-5"), steps(0, 5, 0));
    }

    @Test void unrelatedRangesNeverCapture() {
        assertEquals(List.of("3-7"), steps(3, 7, 2, 7));
    }
}
