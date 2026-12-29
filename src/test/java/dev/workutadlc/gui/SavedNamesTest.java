package dev.workutadlc.gui;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.*;

class SavedNamesTest {
    @TempDir Path dir;

    @Test void namesPersistIndependentlyOfCaseAndRejectInvalidInput() throws IOException {
        Path file = dir.resolve("config/names.txt");
        var names = new SavedNames(file);
        names.load();
        names.update("SnowWolf", true);
        names.update("BlueFox", true);
        names.update("snowwolf", true);
        names.update("proxy:9999:foo:bar", true);
        assertEquals(List.of("snowwolf", "BlueFox"), Files.readAllLines(file));
        var reopened = new SavedNames(file);
        reopened.load();
        assertEquals(names.list(), reopened.list());
        reopened.update("SNOWWOLF", false);
        assertEquals(List.of("BlueFox"), Files.readAllLines(file));
    }
}
