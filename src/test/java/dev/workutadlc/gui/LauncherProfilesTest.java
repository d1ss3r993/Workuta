package dev.workutadlc.gui;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.*;

class LauncherProfilesTest {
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

    @Test void nativeLaunchUsesTheInstanceIdAndOnlyTheRequestedPrismProfile() throws IOException {
        var launcher = new PrismInstances(dir.resolve("Prism Launcher"), dir);
        Path instance = Files.createDirectories(dir.resolve("instances/Test Fabric"));
        Path broken = Files.createDirectories(dir.resolve("instances/Broken"));
        Files.createFile(instance.resolve("instance.cfg"));
        Files.createFile(broken.resolve("instance.cfg"));
        Files.writeString(broken.resolve("mmc-pack.json"), "{");
        Files.writeString(instance.resolve("mmc-pack.json"), """
                {"components":[{"uid":"net.fabricmc.fabric-loader","version":"0.18"},
                               {"uid":"net.minecraft","version":"1.21.11"}]}
                """);
        var entry = new PrismInstances.Instance("Test Fabric","1.21.11");
        assertEquals(List.of(entry), launcher.scan());
        var cmd = launcher.command(entry,null);
        assertEquals(List.of(launcher.executable().toString(),"--dir",dir.toString(),"--launch","Test Fabric"),cmd);
        assertEquals(List.of("--profile","SnowWolf"),launcher.command(entry,"SnowWolf").subList(cmd.size(),cmd.size()+2));
        assertThrows(IllegalArgumentException.class, () -> launcher.command(entry, "--offline"));
        assertThrows(IOException.class, () -> launcher.start(entry,null));
    }
}
