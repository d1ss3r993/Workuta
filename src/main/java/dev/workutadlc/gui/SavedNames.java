package dev.workutadlc.gui;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;

/** Deliberately separate from shared configs, proxy settings and launcher accounts. */
final class SavedNames {
    private final Path file;
    private final List<String> names = new ArrayList<>();

    SavedNames(Path file) { this.file = file; }

    void load() throws IOException {
        names.clear();
        if (Files.notExists(file)) return;
        try (var in = Files.newBufferedReader(file)) {
            String line;
            while ((line = in.readLine()) != null) {
                String name = line.strip();
                if (SessionNickname.valid(name) && names.stream().noneMatch(name::equalsIgnoreCase))
                    names.add(name);
            }
        }
    }

    List<String> list() { return List.copyOf(names); }

    void update(String name, boolean save) throws IOException {
        if (!SessionNickname.valid(name)) return;
        var next = new ArrayList<>(names);
        next.removeIf(name::equalsIgnoreCase);
        if (save) next.addFirst(name);
        Files.createDirectories(file.getParent());
        Path temp = Files.createTempFile(file.getParent(), "names-", ".tmp");
        try {
            Files.write(temp, next);
            Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
            names.clear();
            names.addAll(next);
        } finally {
            Files.deleteIfExists(temp);
        }
    }
}
