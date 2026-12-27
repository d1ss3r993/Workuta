package dev.workutadlc.module.impl;

import dev.workutadlc.gui.PulseLocalization;

record IslandStatus(String icon, String title, String detail, float progress, boolean warning) {
    static IslandStatus air(int remaining, int max) {
        float fraction = Math.clamp(remaining / (float)Math.max(1, max), 0f, 1f);
        return new IslandStatus("water_speed", PulseLocalization.ui("Запас воздуха", "Air supply"),
                Math.round(fraction * 100) + "%", fraction, fraction <= .2f);
    }

    static IslandStatus use(String name, int remaining, int duration) {
        int ticks = Math.clamp(remaining, 0, duration);
        int tenths = (ticks + 1) / 2;
        return new IslandStatus("timer", name, tenths / 10 + "." + tenths % 10 + PulseLocalization.ui(" с", " s"),
                1f - ticks / (float)Math.max(1, duration), false);
    }

    static int wearLevel(int left, int max) {
        if (max <= 0 || left > max / 10) return 0;
        return left <= Math.max(1, max / 50) ? 2 : 1;
    }

    static IslandStatus wear(String name, int left, int max) {
        return new IslandStatus("auto_tool", name, PulseLocalization.ui("Прочность ", "Durability ") + left + " / " + max,
                Math.clamp(left / (float)Math.max(1, max), 0f, 1f), true);
    }
}
