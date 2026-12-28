package dev.workutadlc.module.impl;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class IslandTransitionTest {
    private final IslandTransition animation = new IslandTransition();
    private final IslandEvents.Event first = new IslandEvents.Event("one","i","A","1",true,1,1500,false);
    private final IslandEvents.Event second = new IslandEvents.Event("two","j","B","2",false,2,1500,false);

    @Test void eventsRetainAnOutgoingPageAndReleaseItWhenSettled() {
        for (int n=0;n<60;n++) animation.update(first,second,null,1f/60);
        assertTrue(animation.update(second,null,null,.02f));
        assertSame(first,animation.previous().first());
        assertSame(second,animation.current().first());
        assertTrue(animation.current().warning());
        assertTrue(animation.outgoing() > animation.incoming());
        for (int n=0;n<60;n++) animation.update(second,null,null,1f/60);
        assertSame(IslandTransition.Page.BRAND,animation.previous());
        assertEquals(1,animation.incoming());
        animation.reset();
        assertSame(IslandTransition.Page.BRAND,animation.current());
        assertEquals(0,animation.outgoing());
    }

    @Test void reversingDuringDismissalPreservesOpacity() {
        for (int n=0;n<60;n++) animation.update(first,null,null,1f/60);
        animation.update(null,null,null,.045f);
        float before = animation.outgoing();
        animation.update(first,null,null,0);
        assertEquals(before,animation.incoming(),.0001f);
    }

    @Test void addingAndRemovingANeighbourUsesOneContinuousDivider() {
        for (int n=0;n<60;n++) animation.update(first,null,null,1f/60);
        assertEquals(0,animation.split());
        animation.update(first,second,null,.045f);
        assertSame(animation.previous().first(),animation.current().first());
        float divider = animation.split();
        assertTrue(divider > 0 && divider < 1);
        animation.update(first,null,null,0);
        assertEquals(divider,animation.split(),.0001f);
        for (int n=0;n<60;n++) animation.update(first,second,null,1f/60);
        assertEquals(1,animation.split());
        for (int n=0;n<60;n++) animation.update(first,null,null,1f/60);
        assertEquals(0,animation.split());
    }

    @Test void statusProgressDoesNotRestartTheAnimation() {
        for (int n=0;n<60;n++) {
            var countdown = new IslandStatus("timer","use",""+n,n/60f,false);
            assertEquals(n==0,animation.update(null,null,countdown,1f/60));
        }
        assertEquals(1,animation.incoming());
        assertEquals("59",animation.current().status().detail());
    }
}
