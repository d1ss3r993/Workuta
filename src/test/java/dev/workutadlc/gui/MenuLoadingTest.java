package dev.workutadlc.gui;

import dev.workutadlc.theme.MenuBackdrop;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class MenuLoadingTest {
    @Test void revealIsBoundedAndMonotonic() {
        assertEquals(0f, MenuLoading.ease(-1));
        assertEquals(1f, MenuLoading.ease(2));
        for(int i=0;i<100;i++)
            assertTrue(MenuLoading.ease(i/100f)<=MenuLoading.ease((i+1)/100f));
    }

    @Test void artworkIsAvailableBeforeReload() {
        for (var scene: MenuBackdrop.values())
            assertNotNull(MenuLoading.class.getResource("/assets/workutadlc/"+scene.texture.getPath()));
        assertNotNull(MenuLoading.class.getResource("/assets/workutadlc/textures/gui/client_avatar.png"));
    }
}
