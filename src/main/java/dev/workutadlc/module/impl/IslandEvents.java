package dev.workutadlc.module.impl;

/** Two newest distinct switches are visible together, each with its own lifetime. */
final class IslandEvents {
    record Event(String id, String title, String detail, boolean positive, long created) {
        float remaining(long now) {
            return Math.clamp(1f - (now-created)/1550f, 0f, 1f);
        }
    }
    private Event first, second;

    void push(String id, String title, String detail, boolean positive, long now) {
        current(now);
        Event next = new Event(id,title,detail,positive,now);
        if (first == null || first.id().equals(id)) first = next;
        else {
            if (second != null && !second.id().equals(id) && second.created() >= first.created()) first = second;
            second = next;
        }
    }

    Event current(long now) {
        if (second != null && second.remaining(now) <= 0) second = null;
        if (first != null && first.remaining(now) <= 0) {
            first = second;
            second = null;
        }
        return first;
    }

    Event second() { return second; }

    void clear() { first = second = null; }

    static int signalBars(int ms) {
        return ms < 0 ? 0 : ms <= 60 ? 4 : ms <= 120 ? 3 : ms <= 220 ? 2 : 1;
    }
}
