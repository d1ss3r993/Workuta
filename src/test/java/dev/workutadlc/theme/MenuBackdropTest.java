package dev.workutadlc.theme;

import dev.workutadlc.config.PulseConfig;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import static org.junit.jupiter.api.Assertions.*;

class MenuBackdropTest {
    @Test
    void sceneChoicePersistsAndLegacyThemesUseAurora() {
        var manager = M3ThemeManager.getInstance();
        var config = PulseConfig.getInstance();
        var saved = config.serialize(false);
        try {
            manager.setMenuBackdrop(MenuBackdrop.COSMOS);
            var copy = config.serialize(false);
            manager.setMenuBackdrop(MenuBackdrop.SUNSET);
            config.deserialize(copy, false);
            assertEquals(MenuBackdrop.COSMOS, manager.getMenuBackdrop());
            copy.getAsJsonObject("theme").remove("menuBackdrop");
            config.deserialize(copy, false);
            assertEquals(MenuBackdrop.AURORA, manager.getMenuBackdrop());
            assertEquals(MenuBackdrop.AURORA, MenuBackdrop.parse("unknown"));
        } finally {
            config.deserialize(saved, false);
        }
    }

    @Test
    void coverFillsScreenEvenAtMaximumPointerOffset() throws Exception {
        for (MenuBackdrop scene : MenuBackdrop.values()) {
            var url = getClass().getResource("/assets/workutadlc/" + scene.texture.getPath());
            assertNotNull(url, scene.name());
            var image = ImageIO.read(url);
            assertEquals(MenuBackdrop.WIDTH, image.getWidth());
            assertEquals(MenuBackdrop.HEIGHT, image.getHeight());
            for (float aspect : new float[] { .75f, 4f / 3, 16f / 9, 21f / 9, 32f / 9 }) {
                float width = 900 * aspect;
                float scale = MenuBackdrop.coverScale(width, 900);
                assertTrue(image.getWidth() * scale >= width * 1.018f);
                assertTrue(image.getHeight() * scale >= 900 * 1.018f);
            }
        }
    }
}
