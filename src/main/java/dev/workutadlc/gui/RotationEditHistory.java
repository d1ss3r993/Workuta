package dev.workutadlc.gui;

import dev.workutadlc.module.impl.KillAuraModule;
import dev.workutadlc.module.impl.killaura.RotationPresets;
import dev.workutadlc.module.impl.killaura.RotationPresets.Snapshot;
import java.util.ArrayDeque;

/** One undo entry per completed gesture. Nothing outside the rotation editor is captured. */
final class RotationEditHistory {
    private static final int LIMIT = 32;
    private final RotationPresets presets;
    private final ArrayDeque<Snapshot> undo = new ArrayDeque<>(), redo = new ArrayDeque<>();
    private Snapshot current;

    RotationEditHistory(KillAuraModule aura) {
        presets = aura.rotationPresets();
        current = presets.capture();
    }

    void record() {
        Snapshot next = presets.capture();
        if (next.equals(current)) return;
        if (undo.size() == LIMIT) undo.removeFirst();
        undo.addLast(current);
        current = next;
        redo.clear();
    }

    boolean canUndo() { return !undo.isEmpty(); }
    boolean canRedo() { return !redo.isEmpty(); }

    boolean move(boolean forward) {
        var source = forward ? redo : undo;
        if (source.isEmpty()) return false;
        (forward ? undo : redo).addLast(current);
        current = source.removeLast();
        presets.apply(current);
        return true;
    }
}
