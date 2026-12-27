package dev.workutadlc.config;

import com.google.gson.JsonParser;
import dev.workutadlc.theme.M3ThemeManager;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class ConfigFilesTest {
    @TempDir Path dir;

    @Test void replacesOnlyTheDestinationAndCleansUpIfTheMoveFails() throws IOException {
        Path file = dir.resolve("каталог/настройки.json");
        ConfigFiles.write(file, "один");
        ConfigFiles.write(file, "два");
        assertEquals("два", Files.readString(file));
        assertThrows(IOException.class, () -> ConfigFiles.write(file.getParent(), "cannot replace directory"));
        assertEquals("два", Files.readString(file));
        try (var siblings = Files.list(dir)) {
            assertEquals(1, siblings.count());
        }
        try (var files = Files.list(file.getParent())) {
            assertEquals(1, files.count());
        }
    }

    @Test void lastSaveWinsEvenWithOutstandingAutosaves() throws IOException {
        var config = PulseConfig.getInstance();
        var theme = M3ThemeManager.getInstance();
        int previous = theme.motion();
        Path file = dir.resolve("settings.json");
        try {
            for (int i=0; i<8; i++) {
                theme.setMotion(90 + i);
                config.enqueueSave(file);
            }
            theme.setMotion(150);
            config.save(file);
            assertEquals(150, JsonParser.parseString(Files.readString(file)).getAsJsonObject()
                    .getAsJsonObject("theme").get("motion").getAsInt());
        } finally {
            theme.setMotion(previous);
        }
    }

    @Test void damagedOrMissingConfigRecoversWithoutReplacingTheGoodBackup() throws IOException {
        var config = PulseConfig.getInstance();
        var theme = M3ThemeManager.getInstance();
        var original = config.serialize(true);
        Path file = dir.resolve("settings.json");
        try {
            theme.setMotion(135);
            config.save(file);
            String before = Files.readString(file);
            config.load(file);
            Files.writeString(file, "{truncated");
            theme.setMotion(85);
            config.load(file);
            assertEquals(135, theme.motion());
            assertEquals(before, Files.readString(dir.resolve("settings.json.bak")));
            assertEquals("{truncated", Files.readString(dir.resolve("settings.json.corrupt.bak")));
            Files.delete(file);
            theme.setMotion(90);
            config.load(file);
            assertEquals(135, theme.motion());
        } finally {
            config.deserialize(original, true);
        }
    }
}
