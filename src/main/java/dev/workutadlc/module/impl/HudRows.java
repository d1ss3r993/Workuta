package dev.workutadlc.module.impl;

import dev.workutadlc.render.anim.SpringAnimation;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * Keyed HUD rows. A removed entry keeps its last label while fading out.
 * Positions are in row units so text, badges and game sprites share one motion.
 */
final class HudRows<T, K> {
    private static final class Row<T, K> {
        final K key;
        final SpringAnimation visibility = new SpringAnimation(0, SpringAnimation.EFFECTS_FAST);
        final SpringAnimation position;
        T data;
        long frame;

        Row(K key, int index) {
            this.key = key;
            position = new SpringAnimation(index + .24f, SpringAnimation.EFFECTS_DEFAULT);
        }
    }

    private final Function<T,K> keyOf;
    private final Map<K,Row<T,K>> byKey = new HashMap<>();
    private final List<Row<T,K>> rows = new ArrayList<>();
    private final SpringAnimation extent = new SpringAnimation(0, SpringAnimation.EFFECTS_DEFAULT);
    private long frame;
    private int count;
    private List<T> preview;

    HudRows(Function<T,K> keyOf) {
        this.keyOf = keyOf;
    }

    void update(List<T> items, boolean editor, float dt) {
        // Dummy editor rows must never leak into the actual HUD on chat close.
        preview = editor ? items : null;
        if (editor) return;
        frame++;
        count = 0;
        for (int i = 0; i < items.size(); i++) {
            T item = items.get(i);
            K key = keyOf.apply(item);
            Row<T,K> row = byKey.get(key);
            if (row == null) {
                row = new Row<>(key, count);
                byKey.put(key, row);
                rows.add(row);
            }
            row.data = item;
            if (row.frame != frame) row.position.setTarget(count++);
            row.frame = frame;
        }
        for (int i = rows.size()-1; i >= 0; i--) {
            Row<T,K> row = rows.get(i);
            boolean present = row.frame == frame;
            row.visibility.setTarget(present ? 1 : 0);
            row.visibility.update(dt);
            row.position.update(dt);
            if (!present && row.visibility.getValue() < .01f) {
                byKey.remove(row.key);
                rows.remove(i);
            }
        }
        extent.setTarget(count);
        extent.update(dt);
        if (rows.isEmpty()) extent.snapTo(0);
    }

    int size() { return preview != null ? preview.size() : rows.size(); }
    int count() { return preview != null ? preview.size() : count; }
    boolean isEmpty() { return size() == 0; }
    float extent() { return preview != null ? preview.size() : extent.getValue(); }
    float sectionVisibility() { return Math.min(1f, extent()); }
    T get(int i) { return preview != null ? preview.get(i) : rows.get(i).data; }
    float y(int i) { return preview != null ? i : rows.get(i).position.getValue(); }
    float alpha(int i) { return preview != null ? 1 : rows.get(i).visibility.getValue(); }

    void clear() {
        preview = null;
        count = 0;
        byKey.clear();
        rows.clear();
        extent.snapTo(0);
    }
}
