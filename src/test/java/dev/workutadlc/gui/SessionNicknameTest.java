package dev.workutadlc.gui;

import java.util.Random;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class SessionNicknameTest {
    @Test void generatesValidDistinctSuggestions() {
        var rng = new Random(987);
        String previous="";
        for (int i=0;i<10000;i++) {
            var name = SessionNickname.generate(rng,previous);
            assertTrue(SessionNickname.valid(name));
            assertFalse(name.equalsIgnoreCase(previous));
            previous=name;
        }
        assertFalse(SessionNickname.valid("a!x"));
        assertFalse(SessionNickname.valid("ab"));
        assertFalse(SessionNickname.valid("12345678901234567"));
    }

    @Test void aliasIsScopedToOneSessionEvenWhenSigningBackIntoTheSameProfile() {
        var id = java.util.UUID.randomUUID();
        var empty = java.util.Optional.<String>empty();
        var first = new net.minecraft.client.User("Profile", id, "", empty, empty);
        var next = new net.minecraft.client.User("Profile", id, "", empty, empty);
        try {
            SessionNickname.apply(first, "SkyWolf");
            assertEquals("SkyWolf", SessionNickname.alias(first));
            assertNull(SessionNickname.alias(next));
            assertEquals("Profile", SessionNickname.original(next));
            SessionNickname.apply(next, "NewAlias");
            assertNull(SessionNickname.alias(first));
            SessionNickname.apply(next, "Profile");
            assertNull(SessionNickname.alias(next));
        } finally {
            SessionNickname.apply(next, "Profile");
        }
    }

    @Test void proxyInputIsOptionalAndMasked() throws Exception {
        assertNull(GameProxy.parse(""));
        assertNotNull(GameProxy.parse("127.0.0.1:1080"));
        assertNotNull(GameProxy.parse("[::1]:1080:test:demo"));
        assertFalse(GameProxy.masked("[::1]:1080:test:demo").contains("demo"));
        assertThrows(IllegalArgumentException.class,()->GameProxy.parse("host:65536"));
        assertThrows(IllegalArgumentException.class,()->GameProxy.parse("host:1080:user"));
    }
}
