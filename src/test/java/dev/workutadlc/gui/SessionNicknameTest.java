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

    @Test void proxyInputIsOptionalAndMasked() throws Exception {
        assertNull(GameProxy.parse(""));
        assertNotNull(GameProxy.parse("127.0.0.1:1080"));
        assertNotNull(GameProxy.parse("[::1]:1080:test:demo"));
        assertFalse(GameProxy.masked("[::1]:1080:test:demo").contains("demo"));
        assertThrows(IllegalArgumentException.class,()->GameProxy.parse("host:65536"));
        assertThrows(IllegalArgumentException.class,()->GameProxy.parse("host:1080:user"));
    }
}
