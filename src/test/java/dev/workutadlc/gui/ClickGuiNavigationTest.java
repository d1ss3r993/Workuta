package dev.workutadlc.gui;

import dev.workutadlc.gui.PulseClickGuiScreen.NavTab;
import dev.workutadlc.gui.PulseClickGuiScreen.RailLayout;
import dev.workutadlc.module.Category;
import java.util.List;
import org.junit.jupiter.api.Test;

import static dev.workutadlc.gui.PulseClickGuiScreen.RAIL_TABS;
import static org.junit.jupiter.api.Assertions.*;

class ClickGuiNavigationTest {
    @Test void atmosphereAndLastCategorySurviveReload() {
        var theme = dev.workutadlc.theme.M3ThemeManager.getInstance();
        var config = dev.workutadlc.config.PulseConfig.getInstance();
        var original = config.serialize(false);
        try {
            for (var tab : RAIL_TABS) {
                if (tab.category == null) continue;
                theme.setMenuCategory(tab.category);
                theme.setSideAtmosphere(true);
                var saved = config.serialize(false);
                theme.setMenuCategory(Category.COMBAT);
                theme.setSideAtmosphere(false);
                config.deserialize(saved,false);
                assertEquals(tab, PulseClickGuiScreen.menuTab(theme.menuCategory()));
                assertTrue(theme.sideAtmosphere());
            }
        } finally {
            config.deserialize(original,false);
        }
    }

    @Test void dockingIsReversibleAndFrameRateIndependent() {
        var menu = new AtmosphereEditor.Dock(false);
        var side = new AtmosphereEditor.Dock(true);
        assertEquals(0f, menu.amount());
        assertEquals(1f, side.amount());
        for (int i=0; i<10; i++) menu.advance(true,.016f);
        for (int i=0; i<20; i++) side.advance(false,.008f);
        assertEquals(.5f,menu.amount(),.0001f);
        assertEquals(menu.amount(),side.amount(),.0001f);
        menu.advance(false,.016f);
        assertTrue(menu.amount()>.4f && menu.amount()<.5f);
        menu.advance(false,.25f);
        side.advance(true,.25f);
        assertEquals(0f,menu.amount());
        assertEquals(1f,side.amount());
    }

    @Test void sidePanelStaysInsideSmallAndWideScreens() {
        for (int w : new int[]{320, 720, 1280, 1920}) {
            for (int h : new int[]{200, 450, 720}) {
                var t = AtmosphereEditor.sideTransform(w,h,140);
                assertTrue(t.localX(w) >= (w + 464) / 2f);
                assertTrue(t.localX(w*.3f) < (w - 464) / 2f);
                assertTrue(t.localY(0) < (h - 436) / 2f);
                assertTrue(t.localY(h) > (h + 436) / 2f);
            }
        }
    }

    @Test
    void staggeredRowsFinishTogetherAndNeverReverse() {
        for (float delay : new float[]{0, .055f, .3f, .45f}) {
            float previous = 0;
            for (int i = 0; i <= 100; i++) {
                float t = PulseClickGuiScreen.stagger(i / 100f, delay);
                assertTrue(t >= previous && t <= 1);
                previous = t;
            }
            assertEquals(1, previous);
            assertEquals(0, PulseClickGuiScreen.stagger(delay, delay));
        }
    }

    @Test void scalePersistsAndOldConfigsKeepDefaultSize() {
        var theme=dev.workutadlc.theme.M3ThemeManager.getInstance();
        var config=dev.workutadlc.config.PulseConfig.getInstance();
        var original=config.serialize(false);
        try {
            theme.setClickGuiScale(10);
            assertEquals(50,theme.getClickGuiScale());
            theme.setClickGuiScale(127);
            assertEquals(125,theme.getClickGuiScale());
            var saved=config.serialize(false);
            theme.setClickGuiScale(200);
            assertEquals(150,theme.getClickGuiScale());
            config.deserialize(saved,false);
            assertEquals(125,theme.getClickGuiScale());
            saved.getAsJsonObject("theme").remove("clickGuiScale");
            config.deserialize(saved,false);
            assertEquals(100,theme.getClickGuiScale());
        } finally {
            config.deserialize(original,false);
        }
    }

    @Test void scaledMouseAndViewportStayAligned() {
        for (boolean panels:new boolean[]{false,true}) {
            float span=panels?880:720;
            for(int percent=50;percent<=150;percent+=5) {
                float scale=PulseClickGuiScreen.baseFit(854,480,span,panels)*percent/100f;
                var tr=PulseClickGuiScreen.windowTransform(panels,854,480,span,scale,1,0,35,-20);
                assertEquals(527,tr.localX(427+tr.offsetX()+100*scale),.001);
                assertEquals(180,tr.localY(240+tr.offsetY()-60*scale),.001);
                assertTrue(PulseClickGuiScreen.dialogScale(854,480,percent)*420<=460.01f);
            }
        }
        assertEquals(.75f,PulseClickGuiScreen.dialogScale(854,480,100));
        assertEquals(0,PulseClickGuiScreen.edgePan(50,0,854,800,.04f));
        assertEquals(179,PulseClickGuiScreen.edgePan(0,0,854,1200,1));
        assertEquals(-179,PulseClickGuiScreen.edgePan(0,854,854,1200,1));
    }

    @Test
    void inlineSettingsOnlyMoveFollowingCardsInTheirColumn() {
        var grid = PulseClickGuiScreen.ModuleGrid.fit(505, 1, 150);
        assertEquals(2, grid.columns());
        assertEquals(6, grid.top(0));
        assertEquals(6, grid.top(1));
        assertEquals(41, grid.top(2));
        assertEquals(191, grid.top(3));
        assertEquals(191, grid.height(3));
        assertEquals(226, grid.height(5));
        assertEquals(111, PulseClickGuiScreen.ModuleGrid.fit(505, -1, 150).height(5));
        assertEquals(261, PulseClickGuiScreen.ModuleGrid.fit(300, 2, 150).height(3));
    }

    @Test
    void originalOrderAndContent() {
        assertEquals(List.of(NavTab.COMBAT, NavTab.MOVEMENT, NavTab.RENDER, NavTab.PLAYER,
                NavTab.MISC, NavTab.COSMETICS), RAIL_TABS);
        for (Category category : Category.values()) {
            NavTab tab = RAIL_TABS.get(category.ordinal());
            assertSame(category, tab.category);
            assertEquals(PulseLocalization.categoryName(category), tab.getTitle());
        }
    }

    @Test
    void sixTabsLeaveRoomForProfileAtEveryGuiScale() {
        for (int height = 231; height <= 452; height++) {
            RailLayout rail = RailLayout.fit(0, height);
            float half = .45f * rail.step();
            float bottom = rail.top() + .30f * rail.step() + 7;
            for (NavTab tab : RAIL_TABS) {
                assertTrue(rail.center(tab) - half > bottom);
                bottom = rail.center(tab) + half;
            }
            assertTrue(bottom < rail.profileTop());
        }
    }

    @Test
    void panelsStayCenteredEvenWithAnOldWindowOffset() {
        for (boolean drawer : new boolean[]{true,false}) {
            for (boolean preview : new boolean[]{true,false}) {
                float span=PulseClickGuiScreen.panelWidth(drawer,preview);
                assertEquals(4*178+(preview?208:168),span);
                for(float width:new float[]{320,640,854,1280,1920}) {
                    float scale=Math.min(.95f,width/(span+30));
                    var tr=PulseClickGuiScreen.windowTransform(true,width,540,span,scale,1,0,180,-90);
                    assertEquals(0,tr.offsetX());
                    assertEquals(0,tr.offsetY());
                    assertTrue(tr.localX(0)<(width-span)/2);
                    assertTrue(tr.localX(width)>(width+span)/2);
                }
            }
        }
        var classic=PulseClickGuiScreen.windowTransform(false,1280,720,720,.95f,1,0,160,-80);
        assertEquals(160,classic.offsetX());
        assertEquals(-80,classic.offsetY());
    }
}
