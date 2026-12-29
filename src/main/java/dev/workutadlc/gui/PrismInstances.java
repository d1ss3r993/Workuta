package dev.workutadlc.gui;

import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Read instance metadata only. Account selection and sign-in stay in Prism Launcher. */
record PrismInstances(Path executable, Path root) {
    record Instance(String id, String version) {}

    static PrismInstances installed() {
        Path home = Path.of(System.getProperty("user.home"));
        String local = System.getenv("LOCALAPPDATA"), roaming = System.getenv("APPDATA");
        if (local != null && roaming != null) {
            Path exe = Path.of(local, "Programs", "PrismLauncher", "prismlauncher.exe");
            if (!Files.isRegularFile(exe) && System.getenv("ProgramFiles") != null)
                exe = Path.of(System.getenv("ProgramFiles"), "PrismLauncher", "prismlauncher.exe");
            return new PrismInstances(exe, Path.of(roaming, "PrismLauncher"));
        }
        if (System.getProperty("os.name").startsWith("Mac"))
            return new PrismInstances(Path.of("/Applications/Prism Launcher.app/Contents/MacOS/prismlauncher"),
                    home.resolve("Library/Application Support/PrismLauncher"));
        return new PrismInstances(Path.of("/usr/bin/prismlauncher"), home.resolve(".local/share/PrismLauncher"));
    }

    List<Instance> scan() {
        Path folder = root.resolve("instances");
        if (!Files.isDirectory(folder)) return List.of();
        var found = new ArrayList<Instance>();
        try (var paths = Files.list(folder)) {
            for (Path dir : paths.sorted().toList()) {
                String id = dir.getFileName().toString();
                if (id.startsWith("-") || !Files.isRegularFile(dir.resolve("instance.cfg"))) continue;
                try (var reader = Files.newBufferedReader(dir.resolve("mmc-pack.json"))) {
                    for (var part : JsonParser.parseReader(reader).getAsJsonObject().getAsJsonArray("components")) {
                        var obj = part.getAsJsonObject();
                        if (!"net.minecraft".equals(obj.get("uid").getAsString())) continue;
                        String version = obj.get("version").getAsString();
                        if (!version.isBlank()) found.add(new Instance(id, version));
                        break;
                    }
                } catch (IOException | RuntimeException badMetadata) {
                    // An incomplete installation shouldn't hide other instances.
                }
            }
        } catch (IOException | java.io.UncheckedIOException unavailable) {
            return List.of();
        }
        return List.copyOf(found);
    }

    List<String> command(Instance instance, String profile) {
        var args = new ArrayList<>(List.of(executable.toString(), "--dir", root.toString(), "--launch", instance.id()));
        if (profile != null) {
            if (!SessionNickname.valid(profile)) throw new IllegalArgumentException("Invalid profile name");
            args.add("--profile");
            args.add(profile);
        }
        return args;
    }

    void start(Instance instance, String profile) throws IOException {
        if (!Files.isRegularFile(executable) || !scan().contains(instance)) throw new IOException("Instance unavailable");
        new ProcessBuilder(command(instance, profile)).redirectOutput(ProcessBuilder.Redirect.DISCARD)
                .redirectError(ProcessBuilder.Redirect.DISCARD).start();
    }
}
