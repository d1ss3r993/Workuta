package dev.workutadlc.render.anim;

import java.util.HashMap;
import java.util.Map;

/** A screen retains only hovered controls and those still fading out. */
public final class HoverAnimations {
    private static final class Entry {
        final SpringAnimation focus = new SpringAnimation(0, SpringAnimation.EFFECTS_FAST);
        long seen = -1;
    }

    private final Map<Object, Entry> entries = new HashMap<>();
    private long frame;

    public void beginFrame() {
        if (!entries.isEmpty()) entries.values().removeIf(entry -> entry.seen != frame);
        frame++;
    }

    public float sample(Object key, boolean hovered, float dt) {
        Entry entry = entries.get(key);
        if (entry == null) {
            if (!hovered) return 0;
            entry = new Entry();
            entries.put(key, entry);
        }
        entry.focus.setTarget(hovered ? 1 : 0);
        if (entry.seen != frame) {
            entry.seen = frame;
            entry.focus.update(dt);
        }
        if (!hovered && entry.focus.isSettled()) entries.remove(key);
        return Math.clamp(entry.focus.getValue(), 0f, 1f);
    }

    int size() { return entries.size(); }
}
