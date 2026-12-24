package dev.workutadlc.gui;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class MenuFrameTest {
    @Test
    void settingsStayToTheRightAndWithinTheScreen() {
        for (int width = 320; width <= 1920; width++) {
            var layout = MenuFrame.withSettings(width, 240, 1);
            MenuFrame menu = layout.menu();
            float center = width / 2f;
            assertTrue(menu.w() >= 314 && layout.panelWidth() >= 236);
            assertTrue(layout.panelX() > menu.x() + menu.w());
            assertTrue(center + (menu.x() - center) * layout.scale() >= 3);
            assertTrue(center + (layout.panelX() + layout.panelWidth() - center) * layout.scale() <= width - 3);
            if (width >= 432) assertEquals(.75f, layout.scale());
        }
    }

    @Test
    void collapsedCardsAndPanelAnimation() {
        for (int width : new int[]{640, 960, 1920}) {
            var layout = MenuFrame.withSettings(width, 540, 1);
            assertEquals(2, MenuFrame.moduleColumns(MenuFrame.fit(width, 540).contentWidth()));
            assertEquals(2, MenuFrame.moduleColumns(layout.menu().contentWidth()));
            assertEquals(layout.panelX(), layout.slidingX(), .001f);
        }
        assertEquals(1, MenuFrame.moduleColumns(MenuFrame.fit(320, 240).contentWidth()));
    }

    @Test
    void visibleMenuAndDrawerStayCenteredThroughoutSlide() {
        for (int width : new int[]{320, 427, 640, 960, 1920}) {
            for (int i = 0; i <= 100; i++) {
                var layout = MenuFrame.withSettings(width, 540, i / 100f);
                float left = layout.menu().x();
                float right = layout.slidingX() + layout.panelWidth();
                assertEquals(width / 2f, (left + right) / 2, .001f);
                assertTrue((right - left) * layout.scale() <= width - 6);
                if (i == 0) assertEquals(MenuFrame.fit(width, 540), layout.menu());
            }
        }
    }

    @Test
    void referenceLayout() {
        MenuFrame frame = MenuFrame.fit(726, 460);
        assertEquals(720, frame.w());
        assertEquals(452, frame.h());
        assertEquals(165, frame.contentX());
        assertEquals(55, frame.profileY());
        float column = MenuFrame.columnWidth(frame.contentWidth(), 2);
        assertEquals(270, column);
        assertEquals(444, frame.contentX() + column + 9);
        assertEquals(714, frame.contentX() + frame.contentWidth());
    }

    @Test
    void bothMenusFitMinecraftGuiSizes() {
        for (int[] size : new int[][] {{320, 240}, {427, 240}, {640, 360}, {960, 540}, {1920, 1080}}) {
            MenuFrame frame = MenuFrame.fit(size[0], size[1]);
            assertTrue(frame.x() >= 3 && frame.y() >= 4);
            assertTrue(frame.h() >= 232);
            assertTrue(MenuFrame.columnWidth(frame.contentWidth(), 2) >= 97);
            assertEquals(frame.w() + frame.x() - 9, frame.contentX() + frame.contentWidth(), .001f);
        }
    }

    @Test
    void menusUseSeventyFivePercentScaleAndPointerTracksAnimatedContent() {
        for (int[] size : new int[][] {{320, 240}, {427, 240}, {640, 360}, {960, 540}, {1920, 1080}}) {
            MenuFrame frame = MenuFrame.fit(size[0], size[1]);
            var still = MenuFrame.Transform.centered(size[0], size[1], 1, 0);
            assertEquals(frame.w() * .75f, frame.w() * still.scale(), .001);
            assertEquals(frame.h() * .75f, frame.h() * still.scale(), .001);
            assertEquals(frame.x(), still.localX(size[0] / 2f - frame.w() * .375f), .001);
            assertEquals(frame.y(), still.localY(size[1] / 2f - frame.h() * .375f), .001);
            var moving = MenuFrame.Transform.centered(size[0], size[1], .94f, 12);
            assertEquals(frame.contentX(), moving.localX(moving.cx() + (frame.contentX() - moving.cx()) * .705f), .001);
            assertEquals(frame.profileY(), moving.localY(moving.cy() + (frame.profileY() - moving.cy()) * .705f + 9f), .001);
        }
    }
}
