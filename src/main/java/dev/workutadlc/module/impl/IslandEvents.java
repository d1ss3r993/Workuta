package dev.workutadlc.module.impl;

import java.util.ArrayDeque;

/** Two live slots. Additional warnings get their full lifetime when a slot opens. */
final class IslandEvents {
    record Event(String id, String icon, String title, String detail, boolean positive,
                 long created, int duration, boolean alert) {
        float remaining(long now) {
            return Math.clamp(1f - (now-created)/(float)duration, 0f, 1f);
        }

        Event start(long now) {
            return new Event(id, icon, title, detail, positive, now, duration, alert);
        }
    }

    private final ArrayDeque<Event> waiting = new ArrayDeque<>();
    private Event first, second;

    void push(String id, String title, String detail, boolean positive, long now) {
        offer(new Event(id, id.equals("xp") ? "particles" : id, title, detail, positive, now, 1550, false));
    }

    void alert(String id, String icon, String title, String detail, boolean positive, int duration, long now) {
        offer(new Event(id, icon, title, detail, positive, now, duration, true));
    }

    private void offer(Event next) {
        current(next.created());
        if (first == null || first.id().equals(next.id())) first = next;
        else if (second == null || second.id().equals(next.id())) second = next;
        else if (first.alert() && second.alert()) {
            waiting.removeIf(e -> e.id().equals(next.id()) || !e.alert());
            if (waiting.size() >= 6) {
                if (!next.alert()) return;
                waiting.removeFirst();
            }
            waiting.addLast(next);
        } else {
            if (!first.alert() && (second.alert() || second.created() >= first.created())) first = second;
            second = next;
        }
    }

    Event current(long now) {
        if (second != null && second.remaining(now) <= 0) second = null;
        if (first != null && first.remaining(now) <= 0) {
            first = second;
            second = null;
        }
        while (second == null && !waiting.isEmpty()) {
            Event next = waiting.removeFirst();
            if (now - next.created() > 8000) continue;
            if (first == null) first = next.start(now);
            else second = next.start(now);
        }
        return first;
    }

    Event second() { return second; }

    void clear() {
        first = second = null;
        waiting.clear();
    }

    static int signalBars(int ms) {
        return ms < 0 ? 0 : ms <= 60 ? 4 : ms <= 120 ? 3 : ms <= 220 ? 2 : 1;
    }
}
