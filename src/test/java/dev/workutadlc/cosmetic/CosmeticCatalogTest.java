package dev.workutadlc.cosmetic;

import org.junit.jupiter.api.Test;
import static dev.workutadlc.cosmetic.CosmeticCatalog.*;
import static org.junit.jupiter.api.Assertions.*;

class CosmeticCatalogTest {
    @Test void comparePresetsByEquippedItemsRegardlessOfOrder() {
        var previous = save();
        try {
            apply(Audience.SELF, java.util.List.of(28, 63, 206));
            savePreset(Audience.SELF, 0);
            var saved = preset(Audience.SELF, 0);
            apply(Audience.SELF, java.util.List.of(206, 63, 28));
            assertTrue(sameOutfit(saved, selection(Audience.SELF, null)));
            toggle(Audience.SELF, get(64));
            assertFalse(sameOutfit(saved, selection(Audience.SELF, null)));
            toggle(Audience.SELF, get(64));
            assertFalse(sameOutfit(saved, selection(Audience.SELF, null)));
        } finally {
            load(previous);
        }
    }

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
            assertEquals(LIMIT, samples.size());
            var who = Audience.SELF;
            apply(who, samples.stream().filter(item -> !item.type.equals("watch")).map(item -> item.index).toList());
            var full = selection(who, null);
            assertEquals(LIMIT - 1, full.size());
            var preview = selection(who, get(200));
            assertEquals(LIMIT, preview.size());
            assertEquals(full, selection(who, null));
            assertTrue(toggle(who, get(200)));
            assertEquals(preview, selection(who, null));
            assertTrue(toggle(who, get(205)));
            assertTrue(selection(who, null).containsAll(full));
            assertEquals(205, ownWatch());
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

    @Test void masksHaveTheirOwnSlotInPreviewsPresetsAndSavedOutfits() {
        var before = save();
        try {
            var five = java.util.List.of(83, 102, 42, 27, 69);
            for (var who : Audience.values()) {
                apply(who, five);
                assertTrue(toggle(who, get(200)));
                var withWatch = selection(who, null);
                assertTrue(withWatch.containsAll(five));
                assertEquals(6, withWatch.size());
                for (int id : new int[]{63, 66, 65, 64}) {
                    var mask = get(id);
                    assertEquals("mask", mask.type);
                    var preview = selection(who, mask);
                    assertEquals(LIMIT, preview.size());
                    assertTrue(preview.containsAll(five));
                    assertTrue(preview.contains(id));
                    assertFalse(equipped(who, mask));
                    assertTrue(toggle(who, mask));
                    assertEquals(preview, selection(who, null));
                    assertTrue(equipped(who, get(69)));
                }
                savePreset(who, 0);
                var stored = save();
                clear(who);
                load(stored);
                assertEquals(preset(who, 0), selection(who, null));
                assertTrue(equipped(who, get(64)));
                assertTrue(toggle(who, get(64)));
                assertEquals(withWatch, selection(who, null));
                apply(who, java.util.List.of(63, 83, 102, 42, 27, 200, 69));
                assertEquals(LIMIT, selection(who, null).size());
            }
        } finally { load(before); }
    }

    @Test void bowlerBrimCoversTheTopOfTheMask() {
        var hat = get(102);
        var mask = get(66);
        for (boolean helmet : new boolean[]{true, false}) {
            float maskTop = mask.mountedY(helmet) + 10f/16 * mask.modelScale(helmet);
            float brim = hat.mountedY(helmet) + hat.bowlerLift(helmet) + 5f/16;
            assertTrue(brim < maskTop && maskTop < brim + 1f/16);
        }
        assertTrue(previewBounds(java.util.List.of(102,66)).height() >
                previewBounds(java.util.List.of(102)).height());
    }

    @Test void faceMasksClearTheOuterHeadLayerAndHelmet() {
        for (int id = 63; id <= 66; id++) {
            var mask = get(id);
            assertEquals(AttachPos.HEAD, mask.pos);
            for (boolean helmet : new boolean[]{true, false}) {
                float extent = 5 * mask.modelScale(helmet) / 16f;
                assertTrue(extent > (helmet ? 5f : 4.5f) / 16);
                assertEquals(.25f, mask.mountedY(helmet) + extent, .0001f);
            }
        }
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
        assertEquals(9, entries().stream().filter(e -> "watch".equals(e.type)).count());
        assertTrue(entries().stream().allMatch(e -> (e.index >= 14 && e.index <= 168) || (e.index>=200 && e.index<WristWatch.FIRST+WristWatch.NAMES.size())));
    }

    @Test void newWatchesShareOneSlotAndKeepExistingIds() {
        var before = save();
        try {
            var who = Audience.SELF;
            apply(who, java.util.List.of(14,205));
            for (int id=206; id<=208; id++) {
                assertTrue(toggle(who,get(id)));
                assertEquals(id,ownWatch());
                load(save());
                assertEquals(java.util.List.of(14,id),selection(who,null));
            }
            assertEquals("Графит",get(205).displayName);
        } finally { load(before); }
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

    @Test void postKeyframesDriveActualWingsAndDoNotLeakBetweenClips() {
        var wings = model(19);
        var bone = wings.findBone("left_wing_el_1");
        CosmeticAnimations.apply(19, get(19), wings, CosmeticAnimations.Motion.IDLE, 0);
        float start = bone.getRotationZ();
        CosmeticAnimations.apply(19, get(19), wings, CosmeticAnimations.Motion.IDLE, 1_000_000_000L);
        assertEquals(Math.toRadians(25), bone.getRotationZ() - start, .0001);
        CosmeticAnimations.apply(19, get(19), wings, CosmeticAnimations.Motion.FLY, 250_000_000L);
        CosmeticAnimations.apply(19, get(19), wings, CosmeticAnimations.Motion.IDLE, 0);
        assertEquals(start, bone.getRotationZ(), .0001);
    }

    @Test void incomingAndOutgoingKeysRemainDistinct() {
        var track = new java.util.TreeMap<Float,CosmeticAnimations.Key>();
        CosmeticAnimations.parseKeyframes(com.google.gson.JsonParser.parseString("""
                {"0":[1,1,1],"1":{"pre":[3,3,3],"post":[8,8,8]},"2":{"invalid":true}}
                """), track);
        assertEquals(2, track.size());
        assertEquals(2f,CosmeticAnimations.interpolate(track,.5f)[0]);
        assertEquals(8f,CosmeticAnimations.interpolate(track,1f)[0]);
        assertEquals(8f,CosmeticAnimations.interpolate(track,2f)[0]);
    }

    @Test void allMotionVariantsLoadForEveryModel() {
        for (var item : entries()) {
            if (item.animationJson == null) continue;
            for (var motion : CosmeticAnimations.Motion.values()) {
                CosmeticAnimations.apply(item.index, item, model(item.index), motion, 537_000_000L);
                for (var bone : model(item.index).topLevelBones) {
                    assertTrue(Float.isFinite(bone.getRotationZ()),item.name);
                    assertTrue(Float.isFinite(bone.getScaleX()),item.name);
                }
            }
        }
    }
}
