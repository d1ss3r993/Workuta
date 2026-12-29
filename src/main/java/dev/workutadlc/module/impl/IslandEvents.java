package dev.workutadlc.module.impl;

import java.util.ArrayDeque;
import java.util.List;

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

    private static final int RECENT_LIMIT = 24;
    private static final int QUEUE_LIMIT = 6;
    private final ArrayDeque<Event> recent = new ArrayDeque<>();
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
        Event last = recent.peekFirst();
        if (last != null && last.id().equals(next.id()) && last.positive() == next.positive()
                && last.detail().equals(next.detail()) && next.created() - last.created() < 1000) {
            recent.removeFirst();
        }
        recent.addFirst(next);
        if (recent.size() > RECENT_LIMIT) recent.removeLast();
        if (first == null || first.id().equals(next.id())) first = next;
        else if (second == null || second.id().equals(next.id())) second = next;
        else if (first.alert() && second.alert()) {
            waiting.removeIf(e -> e.id().equals(next.id()));
            if (waiting.size() >= QUEUE_LIMIT) {
                Event oldestSwitch = null;
                for (Event event : waiting) {
                    if (!event.alert()) { oldestSwitch = event; break; }
                }
                if (oldestSwitch != null) waiting.remove(oldestSwitch);
                else if (next.alert()) waiting.removeFirst();
                else return;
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

    List<Event> history() { return List.copyOf(recent); }

    void dismiss(boolean lowerRow, long now) {
        if (lowerRow) second = null;
        else { first = second; second = null; }
        current(now);
    }

    void clear() {
        first = second = null;
        waiting.clear();
        recent.clear();
    }

    static int signalBars(int ms) {
        return ms < 0 ? 0 : ms <= 60 ? 4 : ms <= 120 ? 3 : ms <= 220 ? 2 : 1;
    }
}
