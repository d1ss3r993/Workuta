package dev.workutadlc.gui;

import com.google.gson.JsonObject;
import dev.workutadlc.module.impl.KillAuraModule;
import dev.workutadlc.module.impl.killaura.CustomRotationProfile;
import dev.workutadlc.module.setting.ModeSetting;
import dev.workutadlc.module.setting.NumberSetting;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/** One undo entry per completed gesture. Nothing outside the rotation editor is captured. */
final class RotationEditHistory {
    private static final int LIMIT = 32;
    private record Edit(List<String> choices, List<Double> values, JsonObject custom) {}
    private final List<ModeSetting> choices;
    private final List<NumberSetting> sliders = new ArrayList<>();
    private final ArrayDeque<Edit> undo = new ArrayDeque<>(), redo = new ArrayDeque<>();
    private Edit current;

    RotationEditHistory(KillAuraModule aura) {
        var neuro = aura.neuroSettings();
        var matrix = aura.matrixSettings();
        choices = List.of(aura.getRotationSetting(),neuro.style,neuro.focus,matrix.focus);
        sliders.add(neuro.reaction);
        sliders.add(neuro.missChance);
        for (var control : neuro.controls) sliders.add(control.setting());
        sliders.addAll(matrix.controls);
        current = capture();
    }

    private Edit capture() {
        return new Edit(choices.stream().map(ModeSetting::get).toList(),
                sliders.stream().map(NumberSetting::getValue).toList(),CustomRotationProfile.get().toJson());
    }

    void record() {
        Edit next = capture();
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
        for (int i=0;i<choices.size();i++) choices.get(i).setValueQuiet(current.choices.get(i));
        for (int i=0;i<sliders.size();i++) sliders.get(i).setValueQuiet(current.values.get(i));
        CustomRotationProfile.get().fromJson(current.custom);
        return true;
    }
}
