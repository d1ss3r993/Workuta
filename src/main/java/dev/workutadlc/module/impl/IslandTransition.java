package dev.workutadlc.module.impl;

import dev.workutadlc.render.anim.Motion;
import dev.workutadlc.render.anim.SpringAnimation;

/** Retains at most one outgoing page. The event queue still owns all lifetimes. */
final class IslandTransition {
    record Page(IslandEvents.Event first, IslandEvents.Event second, IslandStatus status) {
        static final Page BRAND = new Page(null,null,null);

        boolean sameContent(Page other) {
            if (first != other.first || second != other.second) return false;
            if (status == null || other.status == null) return status == other.status;
            // A running timer and progress meter update in place.
            return status.icon().equals(other.status.icon()) && status.title().equals(other.status.title());
        }

        boolean warning() { return first != null ? !first.positive() : status != null && status.warning(); }
    }

    private final SpringAnimation blend = new SpringAnimation(1, SpringAnimation.EFFECTS_DEFAULT);
    private Page current = Page.BRAND;
    private Page previous = Page.BRAND;

    boolean update(IslandEvents.Event first, IslandEvents.Event second, IslandStatus status, float dt) {
        Page next = current;
        if (first != current.first || second != current.second || status != current.status) {
            next = first == null && status == null ? Page.BRAND : new Page(first,second,status);
        }
        boolean changed = !next.sameContent(current);
        if (changed) {
            float value = blend.getValue();
            if (value < 1 && next.sameContent(previous)) {
                previous = current;
                blend.snapTo(1 - value);
            } else {
                if (value >= .5f) previous = current;
                blend.snapTo(0);
            }
            blend.setTarget(1);
        }
        current = next;
        if (blend.update(dt) >= .999f) {
            blend.snapTo(1);
            previous = Page.BRAND;
        }
        return changed;
    }

    float progress() { return blend.getValue(); }
    float incoming() { return Motion.smooth((progress()-.12f)/.88f); }
    float outgoing() { return Motion.smooth((.88f-progress())/.88f); }
    // Keep an unchanged notification anchored as its neighbour arrives or leaves.
    // One shared divider prevents the two slots from drawing over one another.
    float split() {
        if (previous.second == null && current.second == null) return 0;
        if (previous.first == null || current.first == null) return 1;
        if (previous.second == null) return Motion.smooth(progress());
        if (current.second == null) return Motion.smooth(1 - progress());
        return 1;
    }

    Page current() { return current; }
    Page previous() { return previous; }

    void reset() {
        current = previous = Page.BRAND;
        blend.snapTo(1);
    }
}
