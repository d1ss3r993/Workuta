package dev.workutadlc.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.workutadlc.gui.HudDragManager;
import dev.workutadlc.module.Module;
import dev.workutadlc.module.ModuleManager;
import dev.workutadlc.theme.M3ThemeManager;
import dev.workutadlc.theme.M3ThemePreset;
import dev.workutadlc.theme.TonalPalette;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.function.Consumer;
import java.util.stream.Stream;

/**
 * Manages AES-256-GCM encrypted configuration profiles ({@code config/workutadlc/configs/*.fcfg})
 * with embedded author attribution so profiles cannot be viewed or edited outside the client.
 */
public final class ConfigManager {
    private static final ConfigManager INSTANCE = new ConfigManager();
    private static final Gson GSON = new GsonBuilder().create();
    public static final String CONFIG_EXT = ".fcfg";
    public static final String CIPHER_PREFIX = "FLMCFG1.";
    private static final int GCM_IV_BYTES = 12;
    private static final int GCM_TAG_BITS = 128;
    private static final SecureRandom RNG = new SecureRandom();
    // Fixed v1 format key. Keep it independent of product and package names.
    private static final SecretKeySpec CONFIG_AES_KEY = new SecretKeySpec(
            Base64.getDecoder().decode("3fxuLefJJEBZdvd2VnTfMsLbfM7VtuFwVyci2hOIQn8="), "AES");

    public record ConfigEntry(String name, String author, long lastModifiedMillis, long sizeBytes) {
    }

    private volatile String activeConfigName = "";
    private List<ConfigEntry> cachedConfigs = List.of();
    private boolean cacheLoaded = false;
    private final ConcurrentLinkedQueue<Runnable> pendingUiActions = new ConcurrentLinkedQueue<>();

    private ConfigManager() {
    }

    public static ConfigManager getInstance() {
        return INSTANCE;
    }

    public static String encryptConfigJson(String plainJson) {
        if (plainJson == null) {
            throw new IllegalArgumentException("plainJson must not be null");
        }
        try {
            byte[] iv = new byte[GCM_IV_BYTES];
            RNG.nextBytes(iv);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, CONFIG_AES_KEY, new GCMParameterSpec(GCM_TAG_BITS, iv));
            cipher.updateAAD(CIPHER_PREFIX.getBytes(StandardCharsets.US_ASCII));
            byte[] encrypted = cipher.doFinal(plainJson.getBytes(StandardCharsets.UTF_8));
            Base64.Encoder enc = Base64.getUrlEncoder().withoutPadding();
            return CIPHER_PREFIX + enc.encodeToString(iv) + "." + enc.encodeToString(encrypted);
        } catch (Exception e) {
            throw new IllegalStateException("Config encryption failed", e);
        }
    }

    public static String decryptConfigJson(String encryptedText) {
        if (encryptedText == null || encryptedText.isBlank()) {
            return null;
        }
        String trimmed = encryptedText.trim();
        if (!trimmed.startsWith(CIPHER_PREFIX)) {
            return null;
        }
        String[] parts = trimmed.split("\\.", -1);
        if (parts.length != 3 || parts[1].isEmpty() || parts[2].isEmpty()) {
            return null;
        }
        try {
            Base64.Decoder dec = Base64.getUrlDecoder();
            byte[] iv = dec.decode(parts[1]);
            byte[] cipherBytes = dec.decode(parts[2]);
            if (iv.length != GCM_IV_BYTES) {
                return null;
            }
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, CONFIG_AES_KEY, new GCMParameterSpec(GCM_TAG_BITS, iv));
            cipher.updateAAD(CIPHER_PREFIX.getBytes(StandardCharsets.US_ASCII));
            byte[] plain = cipher.doFinal(cipherBytes);
            return new String(plain, StandardCharsets.UTF_8);
        } catch (Exception ignored) {
            return null;
        }
    }

    public static String resolveCurrentAuthor() {
        try {
            Minecraft mc = Minecraft.getInstance();
            if (mc != null && mc.player != null) {
                String playerName = mc.player.getName().getString();
                if (playerName != null && !playerName.isBlank()) {
                    return playerName.trim();
                }
            }
        } catch (Throwable ignored) {
        }
        return "WorkutaDLCUser";
    }

    public Path getConfigsDir() {
        return FabricLoader.getInstance().getConfigDir().resolve("workutadlc").resolve("configs");
    }

    public String getActiveConfigName() {
        return activeConfigName;
    }

    public void setActiveConfigNameQuiet(String name) {
        String safe = sanitizeConfigName(name);
        this.activeConfigName = safe != null ? safe : "";
    }

    public static boolean isValidNameChar(char c) {
        return Character.isLetterOrDigit(c) || c == '_' || c == '-';
    }

    public static String sanitizeConfigName(String raw) {
        if (raw == null) {
            return null;
        }
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        String lower = trimmed.toLowerCase(Locale.ROOT);
        if (lower.endsWith(CONFIG_EXT)) {
            trimmed = trimmed.substring(0, trimmed.length() - CONFIG_EXT.length());
        } else if (lower.endsWith(".json")) {
            trimmed = trimmed.substring(0, trimmed.length() - 5);
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < trimmed.length(); i++) {
            char c = trimmed.charAt(i);
            if (isValidNameChar(c)) {
                sb.append(c);
                if (sb.length() >= 24) {
                    break;
                }
            }
        }
        return sb.isEmpty() ? null : sb.toString();
    }

    public List<ConfigEntry> listConfigs() {
        return listConfigs(getConfigsDir());
    }

    public List<ConfigEntry> listConfigs(Path dir) {
        if (dir == null || !Files.isDirectory(dir)) {
            return List.of();
        }
        List<ConfigEntry> entries = new ArrayList<>();
        try (Stream<Path> stream = Files.list(dir)) {
            stream.filter(Files::isRegularFile).forEach(p -> {
                String fn = p.getFileName().toString();
                if (!fn.toLowerCase(Locale.ROOT).endsWith(CONFIG_EXT)) {
                    return;
                }
                String base = fn.substring(0, fn.length() - CONFIG_EXT.length());
                String safe = sanitizeConfigName(base);
                if (safe == null || !base.equals(safe)) {
                    return;
                }
                try {
                    String raw = Files.readString(p, StandardCharsets.UTF_8);
                    String plain = decryptConfigJson(raw);
                    if (plain == null) {
                        return;
                    }
                    JsonObject obj = JsonParser.parseString(plain).getAsJsonObject();
                    String author = obj.has("configAuthor") && !obj.get("configAuthor").getAsString().isBlank()
                            ? obj.get("configAuthor").getAsString().trim()
                            : "Unknown";
                    long mtime = Files.getLastModifiedTime(p).toMillis();
                    long size = Files.size(p);
                    entries.add(new ConfigEntry(base, author, mtime, size));
                } catch (Exception ignored) {
                }
            });
        } catch (IOException ignored) {
            return List.of();
        }
        entries.sort(Comparator.comparing(e -> e.name().toLowerCase(Locale.ROOT)));
        return List.copyOf(entries);
    }

    public List<ConfigEntry> getCachedConfigs() {
        if (!cacheLoaded) {
            refreshCache();
        }
        return cachedConfigs;
    }

    public void refreshCache() {
        cachedConfigs = listConfigs(getConfigsDir());
        cacheLoaded = true;
    }

    public void invalidateCache() {
        cacheLoaded = false;
    }

    public boolean configExists(String rawName) {
        String safe = sanitizeConfigName(rawName);
        return safe != null && Files.exists(getConfigsDir().resolve(safe + CONFIG_EXT));
    }

    public boolean saveConfig(String rawName) {
        boolean ok = saveConfig(rawName, getConfigsDir());
        if (ok) {
            refreshCache();
            PulseConfig.getInstance().save();
        }
        return ok;
    }

    public boolean saveConfig(String rawName, Path dir) {
        String safe = sanitizeConfigName(rawName);
        if (safe == null || dir == null) {
            return false;
        }
        try {
            JsonObject snapshot = PulseConfig.getInstance().serialize(false);
            snapshot.addProperty("configAuthor", resolveCurrentAuthor());
            snapshot.addProperty("configSavedAt", System.currentTimeMillis());
            String encrypted = encryptConfigJson(GSON.toJson(snapshot));
            ConfigFiles.write(dir.resolve(safe + CONFIG_EXT), encrypted);
            this.activeConfigName = safe;
            invalidateCache();
            PulseConfig.getInstance().markDirty();
            return true;
        } catch (Exception ignored) {
            return false;
        }
    }

    public void queueLoadConfig(String rawName, Consumer<Boolean> callback) {
        pendingUiActions.add(() -> {
            boolean ok = loadConfig(rawName);
            if (callback != null) {
                callback.accept(ok);
            }
        });
    }

    public void queueResetToDefault(Runnable onDone) {
        pendingUiActions.add(() -> {
            resetToDefault();
            PulseConfig.getInstance().save();
            if (onDone != null) {
                onDone.run();
            }
        });
    }

    public void tickPendingActions() {
        Runnable action;
        while ((action = pendingUiActions.poll()) != null) {
            try {
                action.run();
            } catch (Throwable t) {
                dev.workutadlc.WorkutaDLCClient.LOGGER.warn("Deferred config action failed", t);
            }
        }
    }

    public boolean loadConfig(String rawName) {
        boolean ok = loadConfig(rawName, getConfigsDir());
        if (ok) {
            PulseConfig.getInstance().save();
        }
        return ok;
    }

    public boolean loadConfig(String rawName, Path dir) {
        String safe = sanitizeConfigName(rawName);
        if (safe == null || dir == null) {
            return false;
        }
        Path file = dir.resolve(safe + CONFIG_EXT);
        if (!Files.isRegularFile(file)) {
            return false;
        }
        try {
            String raw = Files.readString(file, StandardCharsets.UTF_8);
            String plain = decryptConfigJson(raw);
            if (plain == null) {
                return false;
            }
            JsonObject root = JsonParser.parseString(plain).getAsJsonObject();
            PulseConfig.getInstance().deserialize(root, false);
            this.activeConfigName = safe;
            PulseConfig.getInstance().markDirty();
            return true;
        } catch (Exception ignored) {
            return false;
        }
    }

    public boolean deleteConfig(String rawName) {
        boolean ok = deleteConfig(rawName, getConfigsDir());
        if (ok) {
            refreshCache();
            PulseConfig.getInstance().save();
        }
        return ok;
    }

    public boolean deleteConfig(String rawName, Path dir) {
        String safe = sanitizeConfigName(rawName);
        if (safe == null || dir == null) {
            return false;
        }
        try {
            boolean deleted = Files.deleteIfExists(dir.resolve(safe + CONFIG_EXT));
            if (deleted) {
                if (activeConfigName.equalsIgnoreCase(safe)) {
                    activeConfigName = "";
                }
                invalidateCache();
                PulseConfig.getInstance().markDirty();
            }
            return deleted;
        } catch (IOException ignored) {
            return false;
        }
    }

    public void resetToDefault() {
        for (Module m : ModuleManager.getInstance().getComponents()) {
            m.resetToDefaults();
        }
        HudDragManager.getInstance().resetAll();
        M3ThemeManager themeMgr = M3ThemeManager.getInstance();
        themeMgr.setBlurEnabled(true);
        themeMgr.setBlurStrength(2);
        themeMgr.setSnow(80);
        themeMgr.setMotion(100);
        themeMgr.setEdgeSoftness(3);
        themeMgr.setClickLayout(M3ThemeManager.ClickLayout.FROST);
        themeMgr.setGlassStyle(true);
        themeMgr.setSurfaceAlpha(0.88f);
        themeMgr.applyFullImmediate(
                M3ThemePreset.VIOLET_EXPRESSIVE,
                TonalPalette.SchemeVariant.EXPRESSIVE,
                true,
                M3ThemeManager.DpiScaleMode.SYNC_MC,
                1.0f,
                false,
                278.0f,
                0.82f,
                60.0f,
                0.42f
        );
        dev.workutadlc.render.HardwareProfile.getInstance().setModeQuiet(
                dev.workutadlc.render.HardwareProfile.PerformanceMode.AUTO);
        this.activeConfigName = "";
        PulseConfig.getInstance().markDirty();
    }

    public boolean openConfigsFolder() {
        Path dir = getConfigsDir();
        try {
            Files.createDirectories(dir);
            String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
            if (os.contains("win")) {
                new ProcessBuilder("explorer.exe", dir.toAbsolutePath().toString()).start();
            } else if (os.contains("mac")) {
                new ProcessBuilder("open", dir.toAbsolutePath().toString()).start();
            } else {
                new ProcessBuilder("xdg-open", dir.toAbsolutePath().toString()).start();
            }
            return true;
        } catch (Exception ignored) {
            return false;
        }
    }

    public boolean handleChatCommand(String raw) {
        if (raw == null) {
            return false;
        }
        String trimmed = raw.trim();
        String lower = trimmed.toLowerCase(Locale.ROOT);
        if (!lower.equals(".cfg") && !lower.startsWith(".cfg ")
                && !lower.equals(".config") && !lower.startsWith(".config ")) {
            return false;
        }
        String[] parts = trimmed.split("\\s+");
        if (parts.length < 2) {
            sendUsage();
            return true;
        }
        String sub = parts[1].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "list" -> {
                refreshCache();
                if (cachedConfigs.isEmpty()) {
                    sendLocal("§e[WorkutaDLC Config]§r Сохранённых конфигов нет. Сохрани: §e.cfg save <имя>");
                } else {
                    StringBuilder sb = new StringBuilder();
                    for (int i = 0; i < cachedConfigs.size(); i++) {
                        if (i > 0) sb.append("§7, ");
                        ConfigEntry e = cachedConfigs.get(i);
                        boolean isAct = e.name().equalsIgnoreCase(activeConfigName);
                        sb.append(isAct ? "§a*" + e.name() + "§r" : "§f" + e.name())
                                .append(" §7(").append(e.author()).append(")§r");
                    }
                    sendLocal("§b[WorkutaDLC Config]§r Конфиги (" + cachedConfigs.size() + "): " + sb);
                }
            }
            case "save" -> {
                if (parts.length < 3) {
                    sendLocal("§c[WorkutaDLC Config]§r Укажи имя: §e.cfg save <имя>");
                } else {
                    String safe = sanitizeConfigName(parts[2]);
                    if (safe != null && saveConfig(safe)) {
                        sendLocal("§a[WorkutaDLC Config]§r Конфиг §f" + safe + "§a сохранён (автор: §b"
                                + resolveCurrentAuthor() + "§a).");
                    } else {
                        sendLocal("§c[WorkutaDLC Config]§r Не удалось сохранить конфиг (разрешены буквы, 0-9, _, -).");
                    }
                }
            }
            case "load" -> {
                if (parts.length < 3) {
                    sendLocal("§c[WorkutaDLC Config]§r Укажи имя: §e.cfg load <имя>");
                } else {
                    String safe = sanitizeConfigName(parts[2]);
                    if (safe != null && loadConfig(safe)) {
                        sendLocal("§a[WorkutaDLC Config]§r Конфиг §f" + safe + "§a загружен.");
                    } else {
                        sendLocal("§c[WorkutaDLC Config]§r Конфиг §f" + parts[2] + "§c не найден или повреждён.");
                    }
                }
            }
            case "del", "delete", "rm" -> {
                if (parts.length < 3) {
                    sendLocal("§c[WorkutaDLC Config]§r Укажи имя: §e.cfg del <имя>");
                } else {
                    String safe = sanitizeConfigName(parts[2]);
                    if (safe != null && deleteConfig(safe)) {
                        sendLocal("§e[WorkutaDLC Config]§r Конфиг §f" + safe + "§e удалён.");
                    } else {
                        sendLocal("§c[WorkutaDLC Config]§r Конфиг §f" + parts[2] + "§c не найден.");
                    }
                }
            }
            case "reset" -> {
                resetToDefault();
                PulseConfig.getInstance().save();
                sendLocal("§a[WorkutaDLC Config]§r Настройки сброшены на стандартные.");
            }
            case "dir", "folder" -> {
                openConfigsFolder();
                sendLocal("§b[WorkutaDLC Config]§r Папка конфигов: §f" + getConfigsDir().toAbsolutePath());
            }
            default -> sendUsage();
        }
        return true;
    }

    private static void sendUsage() {
        sendLocal("§b[WorkutaDLC Config]§r Команды: §e.cfg save <имя> §7| §eload <имя> §7| §edel <имя> §7| §elist §7| §ereset §7| §edir");
    }

    private static void sendLocal(String msg) {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.player != null) {
            mc.player.sendSystemMessage(Component.literal(msg));
        }
    }
}
