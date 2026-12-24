package dev.workutadlc.module.impl;


import org.junit.jupiter.api.Test;
import static dev.workutadlc.module.impl.DiscordRpcModule.*;
import static org.junit.jupiter.api.Assertions.*;

class DiscordPresenceTest {
    @Test void loaderUidAndLogoDefaults() {
        assertEquals("User_uid", UID_KEY);
        assertEquals("0", resolveUid(null, null));
        assertEquals("0", resolveUid("bad", null));
        assertEquals("12", resolveUid(" 12 ", "89"));
        assertEquals("89", resolveUid("", "89"));
        DiscordRpcModule rpc = new DiscordRpcModule();
        assertEquals(ANIMATED_LOGO, rpc.effectiveLogo());
        assertTrue(rpc.setLogoAsset("custom"));
        assertEquals("custom", rpc.effectiveLogo());
        assertTrue(rpc.setLogoAsset(LOGO_KEY));
        assertEquals(ANIMATED_LOGO, rpc.effectiveLogo());
    }

    @Test void missingImageTriggersFallbackForMatchingResponseOnly() {
        String missing = "{\"nonce\":\"n\",\"data\":{\"type\":0,\"assets\":{}}}";
        assertTrue(rejectedLogo(missing, "n"));
        assertFalse(rejectedLogo(missing, "other"));
        assertFalse(rejectedLogo(missing.replace("{}", "{\"large_image\":\"mp:external/test\"}"), "n"));
    }

    @Test void identitySwitchesAreIndependent() {
        String id = "157";
        assertEquals("UID 0", playerLabel("", null, true, true));
        assertEquals("", playerLabel("Alex", id, false, false));
        assertEquals("Alex", playerLabel("Alex", id, true, false));
        assertEquals("UID 157", playerLabel("Alex", id, false, true));
        assertEquals("Alex • UID 157", playerLabel("Alex", id, true, true));
    }

    @Test void activityTitleUsesClientVersion() {
        assertEquals("WorkutaDLC 1.0", activityName("1.0.0"));
        assertEquals("WorkutaDLC 1.0.2", activityName("1.0.2"));
        assertEquals("WorkutaDLC 2.1.0-beta", activityName("2.1.0-beta"));
        var clear = buildActivityPayload(1, null, null, 0, false, "clear");
        assertTrue(clear.getAsJsonObject("args").get("activity").isJsonNull());
    }

    @Test void serverAndIdentityReachDiscordInEveryLayout() {
        String server = resolveServerLabel(true, true, false, "play.example.org:25567");
        String identity = "Alex • UID 157";
        for (String mode : new String[]{"Server First", "Player First", "Minimal"}) {
            String[] lines = presenceLines(mode, identity, server, "WorkutaDLC");
            var activity = buildActivityPayload(1, lines[0], lines[1], 0, false,
                    ANIMATED_LOGO, "WorkutaDLC", null, null, "test")
                    .getAsJsonObject("args").getAsJsonObject("activity");
            assertEquals(ACTIVITY_NAME, activity.get("name").getAsString());
            assertTrue(activity.toString().contains("play.example.org:25567"));
            assertTrue(activity.toString().contains(identity));
            assertFalse(activity.toString().contains("мод."));
            assertEquals(ANIMATED_LOGO, activity.getAsJsonObject("assets").get("large_image").getAsString());
            assertFalse(activity.getAsJsonObject("assets").has("small_image"));
        }
    }
}
