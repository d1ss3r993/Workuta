package dev.workutadlc.cosmetic;

import org.junit.jupiter.api.Test;
import static dev.workutadlc.cosmetic.CosmeticCatalog.*;
import static org.junit.jupiter.api.Assertions.*;

class CosmeticCatalogTest {
    @Test void presetsAreIndependentSnapshotsAndFavoritesRoundTrip() {
        var previous = save();
        try {
            load(new com.google.gson.JsonObject());
            toggle(Audience.SELF, get(14));
            toggleFavorite(get(168));
            savePreset(Audience.SELF, 0);
            toggle(Audience.SELF, get(15));
            savePreset(Audience.SELF, 1);
            var stored = save();
            load(new com.google.gson.JsonObject());
            assertFalse(favorite(get(168)));
            load(stored);
            assertTrue(favorite(get(168)));
            assertTrue(preset(Audience.FRIENDS, 0).isEmpty());
            assertEquals(java.util.List.of(14), preset(Audience.SELF, 0));
            assertEquals(java.util.List.of(15), preset(Audience.SELF, 1));
            apply(Audience.FRIENDS, preset(Audience.SELF, 0));
            assertTrue(equipped(Audience.FRIENDS, get(14)));
            assertTrue(equipped(Audience.SELF, get(15)));
            assertThrows(UnsupportedOperationException.class, () -> preset(Audience.SELF, 0).clear());
        } finally { load(previous); }
    }

    @Test void oldAndDamagedConfigsRemainUsable() {
        var previous = save();
        try {
            load(com.google.gson.JsonParser.parseString("""
                    {"SELF":[14, null, 2000, 15, -1, 14.8, 1e50], "FRIENDS":[14],
                     "presets":{"SELF":[{},[null,168]], "OTHERS":false}, "favorites":[99.5,null]}
                    """).getAsJsonObject());
            assertEquals(java.util.List.of(15), selection(Audience.SELF, null));
            assertTrue(preset(Audience.SELF, 0).isEmpty());
            assertEquals(java.util.List.of(168), preset(Audience.SELF, 1));
            assertEquals(java.util.List.of(14), selection(Audience.FRIENDS, null));
            assertNull(model(2000));
        } finally { load(previous); }
    }

    @Test void previewAndCommitAgreeAtTheLimit() {
        var previous = save();
        try {
            var unique = new java.util.LinkedHashMap<String,CosmeticDef>();
            for (var item : entries()) unique.putIfAbsent(item.type,item);
            var samples = java.util.List.copyOf(unique.values());
            assertTrue(samples.size() > LIMIT);
            var who = Audience.SELF;
            apply(who, samples.stream().limit(LIMIT).map(item -> item.index).toList());
            var full = selection(who, null);
            assertEquals(LIMIT,full.size());
            assertSame(full, selection(who, samples.get(LIMIT)));
            assertFalse(toggle(who, samples.get(LIMIT)));
            assertTrue(canEquip(who, samples.getFirst()));
            assertEquals(full, selection(who, null));
        } finally { load(previous); }
    }

    @Test void authoredScaleAndAnchorStayPaired() {
        var hat = get(102);
        assertEquals(-1f, hat.modelScale());
        assertEquals(-.0425f, hat.anchorY(), .0001f);
        assertEquals(.5f, get(57).anchorY(), .001f);
        for (int id : new int[]{79,80,82,83}) {
            var wings = get(id);
            assertTrue(wings.modelScale() < 0);
            assertEquals(wings.y - .30f, wings.anchorY(), .0001f);
        }
    }

    @Test void brimClearsTheEyesAndTheHelmet() {
        var hat = get(102);
        float brim = 5f/16;
        assertTrue(hat.mountedY(false) + brim > 5f/16);
        assertTrue(hat.mountedY(true) + brim > 7f/16);
        assertEquals(get(94).mountedY(true), get(94).mountedY(false));
        for (int id : new int[]{163,164}) {
            var nose = get(id);
            assertTrue(nose.mountedY(false) + Math.abs(nose.modelScale()) / 16 < .2f);
            assertEquals(nose.mountedY(false), nose.mountedY(true));
        }
    }

    @Test void wingsUseTheWearableClipInsteadOfTheIconPose() {
        for (int id : new int[]{21,25}) {
            var def = get(id);
            var model = CosmeticCatalog.model(id);
            CosmeticAnimations.apply(id, def, model);
            var root = model.topLevelBones.getFirst();
            assertEquals(0f, root.getPositionX(), .01f);
            assertEquals(1f, root.getScaleX(), .01f);
        }
    }

    @Test void fittingIncludesWornWingsEvenWhenTryingOnAHat() {
        var who = Audience.SELF;
        var old = selection(who, null);
        try {
            apply(who, java.util.List.of(80, 42, 57));
            var outfit = previewBounds(selection(who, get(102)));
            var wings = previewBounds(java.util.List.of(80));
            assertTrue(wings.radius() > 1);
            assertTrue(outfit.radius() >= wings.radius());
            assertTrue(outfit.height() >= previewBounds(java.util.List.of(102)).height());
            assertTrue(outfit.fit(180, 218) < 1);
            assertTrue(equipped(who, get(57)));
            for (var item : entries()) {
                var bounds = previewBounds(java.util.List.of(item.index));
                float fit = bounds.fit(180, 218);
                assertTrue(fit > 0 && fit <= 1, item.name);
                assertTrue(bounds.radius()*fit*218*.39f <= 90, item.name);
                assertTrue(bounds.height()*fit*218*.39f <= 109, item.name);
            }
        } finally { apply(who, old); }
    }

    @Test void everyWearableHasGeometryTextureAndIcon() {
        assertTrue(entries().size() >= 145, "original Warecode cosmetics must stay in catalog");
        assertEquals(entries().size(), entries().stream().map(e -> e.index).distinct().count());
        for (var item : entries()) {
            if ("watch".equals(item.type)) {
                assertEquals(AttachPos.RIGHT_ARM,item.pos);
                assertEquals(WristWatch.NAMES.get(item.index-WristWatch.FIRST),item.displayName);
                continue; // Procedural geometry and dial icon, no texture atlas.
            }
            assertNotNull(model(item.index), item.name);
            assertFalse(model(item.index).topLevelBones.isEmpty(), item.name);
            CosmeticAnimations.apply(item.index, item, model(item.index));
            String root = "/assets/workutadlc/textures/cosmetics/";
            assertNotNull(getClass().getResource(root + "cosmetic_" + item.index + ".png"), item.name);
            assertNotNull(getClass().getResource(root + "icons/" + item.index + ".png"), item.name);
        }
    }

    @Test void importedPackContentIsAbsent() {
        assertEquals(146, entries().stream().filter(e -> !"watch".equals(e.type)).count());
        assertEquals(6, entries().stream().filter(e -> "watch".equals(e.type)).count());
        assertTrue(entries().stream().allMatch(e -> (e.index >= 14 && e.index <= 168) || (e.index>=200 && e.index<=205)));
    }

    @Test void watchReplacesOnlyTheWristAndSurvivesReload() {
        var before=save();
        try {
            apply(Audience.SELF,java.util.List.of(14,202));
            assertEquals(202,ownWatch());
            toggle(Audience.SELF,get(205));
            savePreset(Audience.SELF,0);
            var stored=save();
            clear(Audience.SELF);
            assertEquals(-1,ownWatch());
            load(stored);
            assertEquals(205,ownWatch());
            assertEquals(java.util.List.of(14,205),preset(Audience.SELF,0));
            assertEquals(java.util.List.of(14,205),selection(Audience.SELF,null));
        } finally { load(before); }
    }

    @Test void hoverDoesNotChangeEquippedItemsAndSelectionsRoundTrip() {
        var previous = save();
        try {
            for (var a : Audience.values()) clear(a);
            var me = Audience.SELF;
            assertTrue(toggle(me, get(14)));
            assertEquals(java.util.List.of(15), selection(me, get(15)));
            assertTrue(equipped(me, get(14)));
            assertTrue(toggle(me, get(15)));
            assertFalse(equipped(me, get(14)));
            assertTrue(selection(Audience.FRIENDS, null).isEmpty());
            var stored = save();
            clear(me);
            load(stored);
            assertTrue(equipped(me, get(15)));
        } finally {
            load(previous);
        }
    }
}
