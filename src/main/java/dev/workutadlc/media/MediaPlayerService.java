package dev.workutadlc.media;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.NativeImage;
import dev.workutadlc.WorkutaDLCClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Cross-platform Media Player backend: polls Windows SMTC, Linux MPRIS2 (playerctl), or macOS
 * Spotify/Music AppleScript, decodes rounded album cover art onto a DynamicTexture, and fetches
 * synchronized lyrics automatically from LRCLIB (with validated iTunes/Deezer artwork fallback).
 */
public final class MediaPlayerService {
    private static final MediaPlayerService INSTANCE = new MediaPlayerService();

    public static final Identifier COVER_TEXTURE_ID = Identifier.fromNamespaceAndPath("workutadlc", "media_cover");
    public static final int COVER_SIZE = 96;
    private static final int MAX_COVER_BYTES = 5 * 1024 * 1024;
    private static final String USER_AGENT = "WorkutaDLC/1.0";
    private static final Pattern LRC_TIMESTAMP = Pattern.compile("\\[(\\d{1,3}):(\\d{2})(?:\\.(\\d{1,3}))?]");
    private static final Pattern ENHANCED_WORD_TAG = Pattern.compile("<(\\d{1,3}):(\\d{2})(?:\\.(\\d{1,3}))?>");
    private static final Pattern STRIP_PARENS = Pattern.compile(
            "\\s*[(\\[](?:[^)\\]]*(?:slowed|reverb|speed\\s*up|sped\\s*up|nightcore|official|video|audio|lyrics|lyric|feat\\.?|ft\\.?|prod\\.?|remix|edit|version|live)[^)\\]]*)[)\\]]",
            Pattern.CASE_INSENSITIVE
    );
    private static final Pattern ARTIST_NOISE_SUFFIX = Pattern.compile(
            "(?i)(?:\\s*(?:-+|—|–)?\\s*(?:topic|vevo|official(?:\\s+(?:channel|artist|music))?))+$"
    );
    private static final Pattern TITLE_PIPE_SUFFIX = Pattern.compile("\\s*\\|\\s*[^|]+$");
    private static final Pattern TRAILING_FEAT = Pattern.compile("(?i)\\s+(?:feat\\.?|ft\\.?)\\s+.+$");
    private static final Pattern MULTI_ARTIST_SPLIT = Pattern.compile(
            "(?i)\\s*(?:,|&|/|;|\\+|×|\\bx\\b|\\bfeat\\.?|\\bft\\.?)\\s*"
    );

    public record TrackQuery(String title, String artist) {
    }

    public record LyricWord(long startMs, long endMs, String text) {
    }

    public record LyricLine(long timeMs, long endMs, String text, List<LyricWord> words) {
        public LyricLine(long timeMs, String text) {
            this(timeMs, -1L, text, List.of());
        }

        public boolean hasWordSync() {
            return words != null && !words.isEmpty();
        }
    }

    public record LyricContext(
            String prevLine,
            String currentLine,
            String nextLine,
            List<LyricWord> currentWords,
            long posMs,
            String title,
            String artist,
            boolean active,
            boolean playing
    ) {
        public static final LyricContext EMPTY =
                new LyricContext("", "", "", List.of(), 0L, "", "", false, false);

        public boolean hasWordSync() {
            return currentWords != null && !currentWords.isEmpty();
        }
    }

    public record ParsedMedia(
            boolean active,
            String title,
            String artist,
            boolean playing,
            long posMs,
            long durMs,
            String artUrl
    ) {
        public static final ParsedMedia INACTIVE = new ParsedMedia(false, "", "", false, 0L, 0L, "");
    }

    public record LyricsData(List<LyricLine> synced, List<String> plain, boolean loading, boolean notFound) {
        public static final LyricsData EMPTY = new LyricsData(List.of(), List.of(), false, false);
        public static final LyricsData LOADING = new LyricsData(List.of(), List.of(), true, false);
        public static final LyricsData NOT_FOUND = new LyricsData(List.of(), List.of(), false, true);
    }

    public record MediaSnapshot(
            boolean active,
            String title,
            String artist,
            boolean playing,
            long posMs,
            long durMs,
            double rate,
            long capturedAtMs
    ) {
        public MediaSnapshot(
                boolean active,
                String title,
                String artist,
                boolean playing,
                long posMs,
                long durMs,
                long capturedAtMs
        ) {
            this(active, title, artist, playing, posMs, durMs, 1.0, capturedAtMs);
        }

        public static final MediaSnapshot INACTIVE = new MediaSnapshot(false, "", "", false, 0L, 0L, 1.0, 0L);

        public long interpolatedPosMs(long nowMs) {
            long base = Math.max(0L, posMs);
            if (!playing) {
                return base;
            }
            double effectiveRate = rate > 0.0 ? rate : 1.0;
            long delta = Math.round(Math.max(0L, nowMs - capturedAtMs) * effectiveRate);
            long advanced = base + delta;
            return durMs > 0L ? Math.min(durMs, advanced) : advanced;
        }
    }

    private final Map<String, LyricsData> lyricsCache = Collections.synchronizedMap(
            new LinkedHashMap<>(64, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, LyricsData> eldest) {
                    return size() > 64;
                }
            }
    );

    public enum Playback { PREVIOUS, TOGGLE, NEXT }
    private long lastPlaybackRequest;

    public boolean supportsPlayback() {
        return System.getProperty("os.name","").toLowerCase(Locale.ROOT).startsWith("win");
    }

    public synchronized void control(Playback action) {
        Process worker = psProcess;
        long now = System.nanoTime();
        if (!supportsPlayback() || !running || !snapshot.active() || worker == null || !worker.isAlive()
                || (lastPlaybackRequest != 0 && now - lastPlaybackRequest < 400_000_000L)) return;
        lastPlaybackRequest = now;
        Thread.ofVirtual().start(() -> {
            if (worker != psProcess || !running) return;
            try {
                var commands = worker.getOutputStream();
                commands.write((action.name() + "\n").getBytes(StandardCharsets.US_ASCII));
                commands.flush();
            } catch (java.io.IOException e) {
                WorkutaDLCClient.LOGGER.debug("Media session closed", e);
            }
        });
    }

    private volatile MediaSnapshot snapshot = MediaSnapshot.INACTIVE;
    private volatile String currentTrackKey = "";
    private volatile String currentArtUrl = "";
    private volatile String lastLoadedArtSig = "";
    private final AtomicInteger trackEpoch = new AtomicInteger(0);
    private final AtomicInteger smtcCoverEpoch = new AtomicInteger(-1);
    private final AtomicInteger workerGen = new AtomicInteger(0);

    private record PendingCover(int[] pixels, int epoch) {
    }

    private volatile PendingCover pendingCover;
    private volatile boolean clearCoverRequested;
    private volatile boolean hasUploadedCover;
    private DynamicTexture uploadedTexture;

    private volatile boolean running;
    private Thread smtcThread;
    private volatile Process psProcess;
    private ExecutorService netExecutor;
    private volatile HttpClient httpClient;
    private final Object httpClientLock = new Object();

    private MediaPlayerService() {
    }

    public static MediaPlayerService getInstance() {
        return INSTANCE;
    }

    public MediaSnapshot getSnapshot() {
        return snapshot;
    }

    public synchronized void ensureStarted() {
        if (running) {
            return;
        }
        int gen = workerGen.incrementAndGet();
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        Runnable worker;
        String threadName;
        if (os.contains("win")) {
            worker = () -> smtcLoop(gen);
            threadName = "WorkutaDLC-MediaSMTC";
        } else if (os.contains("mac") || os.contains("darwin")) {
            worker = () -> macOsMediaLoop(gen);
            threadName = "WorkutaDLC-MediaMac";
        } else {
            worker = () -> linuxMprisLoop(gen);
            threadName = "WorkutaDLC-MediaMPRIS";
        }
        running = true;
        if (netExecutor == null || netExecutor.isShutdown()) {
            netExecutor = Executors.newFixedThreadPool(2, r -> {
                Thread t = new Thread(r, "WorkutaDLC-MediaNet");
                t.setDaemon(true);
                return t;
            });
        }
        smtcThread = new Thread(worker, threadName);
        smtcThread.setDaemon(true);
        smtcThread.start();
    }

    public synchronized void shutdown() {
        if (!running && psProcess == null && smtcThread == null && netExecutor == null
                && !hasUploadedCover && pendingCover == null && !clearCoverRequested) {
            return;
        }
        running = false;
        workerGen.incrementAndGet();
        Process proc = this.psProcess;
        this.psProcess = null;
        if (proc != null) {
            try {
                proc.descendants().forEach(ProcessHandle::destroyForcibly);
            } catch (Throwable ignoredDesc) {
            }
            proc.destroyForcibly();
        }
        if (smtcThread != null) {
            smtcThread.interrupt();
            smtcThread = null;
        }
        if (netExecutor != null) {
            netExecutor.shutdownNow();
            netExecutor = null;
        }
        snapshot = MediaSnapshot.INACTIVE;
        currentTrackKey = "";
        currentArtUrl = "";
        lastLoadedArtSig = "";
        smtcCoverEpoch.set(-1);
        pendingCover = null;
        if (hasUploadedCover || uploadedTexture != null) {
            clearCoverRequested = true;
            Minecraft mc = Minecraft.getInstance();
            if (mc != null) {
                final int closedEpoch = trackEpoch.get();
                mc.execute(() -> {
                    if (trackEpoch.get() == closedEpoch || !running) {
                        releaseCoverTextureNow();
                    }
                });
            }
        }
    }

    private void releaseCoverTextureNow() {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.getTextureManager() != null) {
            try {
                mc.getTextureManager().release(COVER_TEXTURE_ID);
            } catch (Exception ignored) {
            }
        }
        if (uploadedTexture != null) {
            try {
                uploadedTexture.close();
            } catch (Exception ignored) {
            }
            uploadedTexture = null;
        }
        hasUploadedCover = false;
        clearCoverRequested = false;
    }

    private HttpClient client() {
        HttpClient c = httpClient;
        if (c == null) {
            synchronized (httpClientLock) {
                c = httpClient;
                if (c == null) {
                    c = HttpClient.newBuilder()
                            .connectTimeout(Duration.ofSeconds(5))
                            .followRedirects(HttpClient.Redirect.NORMAL)
                            .build();
                    httpClient = c;
                }
            }
        }
        return c;
    }

    private void smtcLoop(int gen) {
        String psScript = buildSmtcPowerShellScript();
        String encoded = Base64.getEncoder().encodeToString(psScript.getBytes(StandardCharsets.UTF_16LE));

        while (running && workerGen.get() == gen) {
            Process proc = null;
            try {
                ProcessBuilder pb = new ProcessBuilder(
                        "powershell.exe",
                        "-NoProfile",
                        "-NonInteractive",
                        "-WindowStyle", "Hidden",
                        "-EncodedCommand", encoded
                );
                pb.redirectError(ProcessBuilder.Redirect.DISCARD);
                proc = pb.start();
                this.psProcess = proc;

                try (BufferedReader reader = new BufferedReader(
                        new InputStreamReader(proc.getInputStream(), StandardCharsets.UTF_8))) {
                    String line;
                    while (running && workerGen.get() == gen && (line = reader.readLine()) != null) {
                        if (!line.isBlank() && line.startsWith("{")) {
                            handleSmtcLine(line);
                        }
                    }
                }
            } catch (Exception e) {
                if (running && workerGen.get() == gen) {
                    WorkutaDLCClient.LOGGER.warn("MediaPlayer SMTC worker error: {}", e.getMessage());
                }
            } finally {
                if (proc != null) {
                    try {
                        proc.descendants().forEach(ProcessHandle::destroyForcibly);
                    } catch (Throwable ignoredDesc) {
                    }
                    proc.destroyForcibly();
                }
                if (this.psProcess == proc) {
                    this.psProcess = null;
                }
            }

            if (!running || workerGen.get() != gen) {
                return;
            }
            try {
                Thread.sleep(3000L);
            } catch (InterruptedException ignored) {
                break;
            }
        }
    }

    private void linuxMprisLoop(int gen) {
        String cmd = "while true; do "
                + "playerctl metadata --format '{{status}}\t{{title}}\t{{artist}}\t{{position}}\t{{mpris:length}}\t{{mpris:artUrl}}' 2>/dev/null "
                + "|| echo '__INACTIVE__'; "
                + "sleep 0.45; "
                + "done";
        while (running && workerGen.get() == gen) {
            Process proc = null;
            try {
                ProcessBuilder pb = new ProcessBuilder("sh", "-c", cmd);
                pb.redirectError(ProcessBuilder.Redirect.DISCARD);
                proc = pb.start();
                this.psProcess = proc;

                try (BufferedReader reader = new BufferedReader(
                        new InputStreamReader(proc.getInputStream(), StandardCharsets.UTF_8))) {
                    String line;
                    while (running && workerGen.get() == gen && (line = reader.readLine()) != null) {
                        if ("__INACTIVE__".equals(line.trim())) {
                            applyExternalMediaUpdate(ParsedMedia.INACTIVE);
                        } else if (!line.isBlank()) {
                            applyExternalMediaUpdate(parseMprisLine(line));
                        }
                    }
                }
            } catch (Exception ignored) {
            } finally {
                if (proc != null) {
                    try {
                        proc.descendants().forEach(ProcessHandle::destroyForcibly);
                    } catch (Throwable ignoredDesc) {
                    }
                    proc.destroyForcibly();
                }
                if (this.psProcess == proc) {
                    this.psProcess = null;
                }
            }
            if (running && workerGen.get() == gen) {
                try {
                    Thread.sleep(3000L);
                } catch (InterruptedException ignored) {
                    break;
                }
            }
        }
    }

    private void macOsMediaLoop(int gen) {
        String script = """
                if application "Spotify" is running then
                    tell application "Spotify"
                        if player state is stopped then return "__INACTIVE__"
                        set st to (player state as string)
                        set tr to current track
                        set nm to name of tr
                        set ar to artist of tr
                        set ps to (player position as string)
                        set dr to ((duration of tr) / 1000.0 as string)
                        set au to artwork url of tr
                        return st & tab & nm & tab & ar & tab & ps & tab & dr & tab & au
                    end tell
                else if application "Music" is running then
                    tell application "Music"
                        if player state is stopped then return "__INACTIVE__"
                        set st to (player state as string)
                        set tr to current track
                        set nm to name of tr
                        set ar to artist of tr
                        set ps to (player position as string)
                        set dr to (duration of tr as string)
                        return st & tab & nm & tab & ar & tab & ps & tab & dr & tab & ""
                    end tell
                else
                    return "__INACTIVE__"
                end if
                """;
        while (running && workerGen.get() == gen) {
            Process proc = null;
            try {
                ProcessBuilder pb = new ProcessBuilder("osascript", "-e", script);
                pb.redirectError(ProcessBuilder.Redirect.DISCARD);
                proc = pb.start();
                this.psProcess = proc;
                String out = new String(proc.getInputStream().readAllBytes(), StandardCharsets.UTF_8).trim();
                if (proc.waitFor(2, TimeUnit.SECONDS)) {
                    if (out.isEmpty() || "__INACTIVE__".equals(out)) {
                        applyExternalMediaUpdate(ParsedMedia.INACTIVE);
                    } else {
                        applyExternalMediaUpdate(parseMacOsLine(out));
                    }
                } else {
                    proc.destroyForcibly();
                }
            } catch (Exception ignored) {
            } finally {
                if (proc != null) {
                    try {
                        proc.descendants().forEach(ProcessHandle::destroyForcibly);
                    } catch (Throwable ignoredDesc) {
                    }
                    proc.destroyForcibly();
                }
                if (this.psProcess == proc) {
                    this.psProcess = null;
                }
            }
            if (running && workerGen.get() == gen) {
                try {
                    Thread.sleep(500L);
                } catch (InterruptedException ignored) {
                    break;
                }
            }
        }
    }

    public static ParsedMedia parseMprisLine(String line) {
        if (line == null || line.isBlank()) {
            return ParsedMedia.INACTIVE;
        }
        String[] parts = line.split("\t", -1);
        if (parts.length < 3) {
            return ParsedMedia.INACTIVE;
        }
        String status = parts[0].trim().toLowerCase(Locale.ROOT);
        if (status.isEmpty() || "stopped".equals(status)) {
            return ParsedMedia.INACTIVE;
        }
        String title = parts[1].trim();
        String artist = parts[2].trim();
        if (title.isEmpty() && artist.isEmpty()) {
            return ParsedMedia.INACTIVE;
        }
        boolean playing = "playing".equals(status);
        long posUs = parts.length > 3 ? parseLongSafe(parts[3], 0L) : 0L;
        long lenUs = parts.length > 4 ? parseLongSafe(parts[4], 0L) : 0L;
        String artUrl = parts.length > 5 ? parts[5].trim() : "";
        return new ParsedMedia(true, title, artist, playing,
                Math.max(0L, posUs / 1000L), Math.max(0L, lenUs / 1000L), artUrl);
    }

    public static ParsedMedia parseMacOsLine(String line) {
        if (line == null || line.isBlank()) {
            return ParsedMedia.INACTIVE;
        }
        String[] parts = line.split("\t", -1);
        if (parts.length < 3) {
            return ParsedMedia.INACTIVE;
        }
        String status = parts[0].trim().toLowerCase(Locale.ROOT);
        if (status.isEmpty() || "stopped".equals(status) || "__inactive__".equals(status)) {
            return ParsedMedia.INACTIVE;
        }
        String title = parts[1].trim();
        String artist = parts[2].trim();
        if (title.isEmpty() && artist.isEmpty()) {
            return ParsedMedia.INACTIVE;
        }
        boolean playing = "playing".equals(status);
        double posSec = parts.length > 3 ? parseDoubleSafe(parts[3], 0.0) : 0.0;
        double durSec = parts.length > 4 ? parseDoubleSafe(parts[4], 0.0) : 0.0;
        String artUrl = parts.length > 5 ? parts[5].trim() : "";
        return new ParsedMedia(true, title, artist, playing,
                Math.max(0L, Math.round(posSec * 1000.0)),
                Math.max(0L, Math.round(durSec * 1000.0)),
                artUrl);
    }

    private static long parseLongSafe(String raw, long def) {
        if (raw == null || raw.isBlank()) {
            return def;
        }
        try {
            return Long.parseLong(raw.trim());
        } catch (NumberFormatException ignored) {
            return def;
        }
    }

    private static double parseDoubleSafe(String raw, double def) {
        if (raw == null || raw.isBlank()) {
            return def;
        }
        try {
            return Double.parseDouble(raw.trim().replace(',', '.'));
        } catch (NumberFormatException ignored) {
            return def;
        }
    }

    private void applyExternalMediaUpdate(ParsedMedia m) {
        if (m == null || !m.active()) {
            if (!currentTrackKey.isEmpty()) {
                currentTrackKey = "";
                currentArtUrl = "";
                lastLoadedArtSig = "";
                trackEpoch.incrementAndGet();
                smtcCoverEpoch.set(-1);
                clearCoverRequested = true;
                pendingCover = null;
                hasUploadedCover = false;
            }
            snapshot = MediaSnapshot.INACTIVE;
            return;
        }

        snapshot = new MediaSnapshot(
                true, m.title(), m.artist(), m.playing(),
                m.posMs(), m.durMs(), 1.0, System.currentTimeMillis()
        );
        String newKey = m.title() + "|" + m.artist();
        String artUrl = m.artUrl() == null ? "" : m.artUrl().trim();
        if (!newKey.equals(currentTrackKey)) {
            currentTrackKey = newKey;
            currentArtUrl = artUrl;
            lastLoadedArtSig = "";
            int epoch = trackEpoch.incrementAndGet();
            clearCoverRequested = true;
            pendingCover = null;
            hasUploadedCover = false;

            ExecutorService exec = this.netExecutor;
            if (exec != null && !exec.isShutdown()) {
                exec.submit(() -> resolveExternalCover(epoch, m.title(), m.artist(), artUrl));
                if (!lyricsCache.containsKey(newKey)) {
                    lyricsCache.put(newKey, LyricsData.LOADING);
                    exec.submit(() -> fetchAndCacheLyrics(epoch, newKey, m.title(), m.artist(), m.durMs()));
                }
            }
        } else if (!artUrl.isEmpty() && !artUrl.equals(currentArtUrl)) {
            currentArtUrl = artUrl;
            int epoch = trackEpoch.get();
            ExecutorService exec = this.netExecutor;
            if (exec != null && !exec.isShutdown()) {
                exec.submit(() -> resolveExternalCover(epoch, m.title(), m.artist(), artUrl));
            }
        }
    }

    private void resolveExternalCover(int epoch, String title, String artist, String artUrl) {
        try {
            byte[] imgBytes = null;
            if (artUrl != null && !artUrl.isEmpty()) {
                if (artUrl.startsWith("file://")) {
                    String safeUri = artUrl.replace(" ", "%20");
                    Path p = Path.of(URI.create(safeUri));
                    if (Files.isRegularFile(p) && Files.size(p) < 5_242_880L) {
                        imgBytes = Files.readAllBytes(p);
                    }
                } else if (artUrl.startsWith("http://") || artUrl.startsWith("https://")) {
                    HttpRequest req = HttpRequest.newBuilder(URI.create(artUrl))
                            .timeout(Duration.ofSeconds(5))
                            .header("User-Agent", USER_AGENT)
                            .GET()
                            .build();
                    HttpResponse<byte[]> resp = client().send(req, HttpResponse.BodyHandlers.ofByteArray());
                    if (resp.statusCode() == 200) {
                        imgBytes = resp.body();
                    }
                }
            }
            if (imgBytes != null && imgBytes.length > 0 && epoch == trackEpoch.get()) {
                String sig = sha256Base64(imgBytes);
                if (!sig.equals(lastLoadedArtSig)) {
                    lastLoadedArtSig = sig;
                    smtcCoverEpoch.set(epoch);
                    stageCoverBytes(epoch, imgBytes);
                    return;
                }
            }
            resolveDelayedFallbackCover(epoch, title, artist);
        } catch (Exception ignored) {
        }
    }

    private static String sha256Base64(byte[] bytes) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(bytes);
            return Base64.getEncoder().encodeToString(digest);
        } catch (Exception ignored) {
            return "";
        }
    }

    private void handleSmtcLine(String jsonLine) {
        try {
            JsonObject obj = JsonParser.parseString(jsonLine).getAsJsonObject();
            boolean active = obj.has("active") && obj.get("active").getAsBoolean();
            if (!active) {
                if (!currentTrackKey.isEmpty()) {
                    currentTrackKey = "";
                    trackEpoch.incrementAndGet();
                    smtcCoverEpoch.set(-1);
                    clearCoverRequested = true;
                    pendingCover = null;
                    hasUploadedCover = false;
                }
                snapshot = MediaSnapshot.INACTIVE;
                return;
            }

            String title = obj.has("title") && !obj.get("title").isJsonNull() ? obj.get("title").getAsString().trim() : "";
            String artist = obj.has("artist") && !obj.get("artist").isJsonNull() ? obj.get("artist").getAsString().trim() : "";
            boolean playing = obj.has("playing") && obj.get("playing").getAsBoolean();
            long rawPosMs = obj.has("posMs") ? Math.max(0L, obj.get("posMs").getAsLong()) : 0L;
            long durMs = obj.has("durMs") ? Math.max(0L, obj.get("durMs").getAsLong()) : 0L;
            long lastUpdMs = obj.has("lastUpdMs") && !obj.get("lastUpdMs").isJsonNull()
                    ? obj.get("lastUpdMs").getAsLong() : 0L;
            long nowUtcMs = obj.has("nowUtcMs") && !obj.get("nowUtcMs").isJsonNull()
                    ? obj.get("nowUtcMs").getAsLong() : 0L;
            double rate = obj.has("rate") && !obj.get("rate").isJsonNull()
                    ? obj.get("rate").getAsDouble() : 1.0;
            if (rate <= 0.0 || !Double.isFinite(rate)) {
                rate = 1.0;
            }
            String thumbB64 = obj.has("thumbB64") && !obj.get("thumbB64").isJsonNull()
                    ? obj.get("thumbB64").getAsString() : "";

            if (title.isEmpty() && artist.isEmpty()) {
                snapshot = MediaSnapshot.INACTIVE;
                return;
            }

            long realPosMs = computeRealPositionMs(rawPosMs, lastUpdMs, nowUtcMs, durMs, playing, rate);
            snapshot = new MediaSnapshot(true, title, artist, playing, realPosMs, durMs, rate, System.currentTimeMillis());
            String newKey = title + "|" + artist;
            if (!newKey.equals(currentTrackKey)) {
                currentTrackKey = newKey;
                int epoch = trackEpoch.incrementAndGet();
                clearCoverRequested = true;
                pendingCover = null;
                hasUploadedCover = false;

                ExecutorService exec = this.netExecutor;
                if (exec != null && !exec.isShutdown()) {
                    if (!thumbB64.isEmpty()) {
                        smtcCoverEpoch.set(epoch);
                        exec.submit(() -> stageCoverFromBase64(epoch, thumbB64));
                    } else {
                        exec.submit(() -> resolveDelayedFallbackCover(epoch, title, artist));
                    }
                    if (!lyricsCache.containsKey(newKey)) {
                        lyricsCache.put(newKey, LyricsData.LOADING);
                        exec.submit(() -> fetchAndCacheLyrics(epoch, newKey, title, artist, durMs));
                    }
                }
            } else if (!thumbB64.isEmpty()) {
                int epoch = trackEpoch.get();
                smtcCoverEpoch.set(epoch);
                ExecutorService exec = this.netExecutor;
                if (exec != null && !exec.isShutdown()) {
                    exec.submit(() -> stageCoverFromBase64(epoch, thumbB64));
                }
            }
        } catch (Exception ignored) {
        }
    }

    public static long computeRealPositionMs(
            long rawPosMs,
            long lastUpdatedUtcMs,
            long nowUtcMs,
            long durMs,
            boolean playing,
            double rate
    ) {
        long base = Math.max(0L, rawPosMs);
        long res = base;
        if (playing && lastUpdatedUtcMs > 0L && nowUtcMs > lastUpdatedUtcMs) {
            double effectiveRate = (rate > 0.0 && Double.isFinite(rate)) ? rate : 1.0;
            long elapsed = Math.round((nowUtcMs - lastUpdatedUtcMs) * effectiveRate);
            if (elapsed > 0L) {
                res = base + elapsed;
            }
        }
        if (durMs > 0L && res > durMs) {
            res = durMs;
        }
        return res;
    }

    private void stageCoverFromBase64(int epoch, String thumbB64) {
        try {
            if (thumbB64 == null || thumbB64.isEmpty() || thumbB64.length() > (MAX_COVER_BYTES * 4) / 3 + 16 || epoch != trackEpoch.get()) {
                return;
            }
            byte[] imgBytes = Base64.getDecoder().decode(thumbB64);
            stageCoverBytes(epoch, imgBytes);
        } catch (Exception ignored) {
        }
    }

    private void resolveDelayedFallbackCover(int epoch, String title, String artist) {
        try {
            Thread.sleep(1800L);
            if (!running || epoch != trackEpoch.get() || smtcCoverEpoch.get() == epoch) {
                return;
            }
            byte[] imgBytes = fetchItunesCoverBytes(title, artist);
            if ((imgBytes == null || imgBytes.length == 0) && epoch == trackEpoch.get() && smtcCoverEpoch.get() != epoch) {
                imgBytes = fetchDeezerCoverBytes(title, artist);
            }
            if (imgBytes == null || imgBytes.length == 0 || epoch != trackEpoch.get() || smtcCoverEpoch.get() == epoch) {
                return;
            }
            stageCoverBytes(epoch, imgBytes);
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        } catch (Exception ignored) {
        }
    }

    private void stageCoverBytes(int epoch, byte[] imgBytes) {
        try {
            if (imgBytes == null || imgBytes.length == 0 || imgBytes.length > MAX_COVER_BYTES || epoch != trackEpoch.get()) {
                return;
            }
            BufferedImage img = ImageIO.read(new ByteArrayInputStream(imgBytes));
            if (img == null || epoch != trackEpoch.get()) {
                return;
            }
            int[] pixels = buildRoundedCoverPixels(img, COVER_SIZE, 16.0f);
            if (epoch == trackEpoch.get()) {
                pendingCover = new PendingCover(pixels, epoch);
                clearCoverRequested = false;
            }
        } catch (Exception ignored) {
        }
    }

    public static boolean isReasonableTrackMatch(
            String queryTitle, String queryArtist, String candTitle, String candArtist
    ) {
        String qt = cleanTrackTitleForSearch(queryTitle).toLowerCase(Locale.ROOT);
        String qa = queryArtist == null ? "" : queryArtist.trim().toLowerCase(Locale.ROOT);
        String ct = cleanTrackTitleForSearch(candTitle).toLowerCase(Locale.ROOT);
        String ca = candArtist == null ? "" : candArtist.trim().toLowerCase(Locale.ROOT);
        if (qt.isEmpty() || ct.isEmpty()) {
            return false;
        }
        String normQt = stripNonAlnum(qt);
        String normCt = stripNonAlnum(ct);
        boolean exactTitleOverlap = !normQt.isEmpty() && !normCt.isEmpty()
                && (normCt.contains(normQt) || normQt.contains(normCt));
        List<String> qtTokens = extractTokens(qt);
        boolean titleTokenMatch = exactTitleOverlap || hasTokenOverlap(qtTokens, ct);
        if (!titleTokenMatch) {
            return false;
        }
        if (qa.isEmpty()) {
            return true;
        }
        String normQa = stripNonAlnum(qa);
        String normCa = stripNonAlnum(ca);
        boolean artistMatch = isLyricsArtistMatch(qa, ca)
                || (!normQa.isEmpty() && !normCa.isEmpty() && (normCa.contains(normQa) || normQa.contains(normCa)));
        return ca.isEmpty() ? exactTitleOverlap : artistMatch;
    }

    public static String cleanArtistForSearch(String rawArtist) {
        if (rawArtist == null) {
            return "";
        }
        String s = rawArtist.trim();
        if (s.regionMatches(true, 0, "by ", 0, 3)) {
            s = s.substring(3).trim();
        }
        s = ARTIST_NOISE_SUFFIX.matcher(s).replaceAll("").trim();
        String lower = s.toLowerCase(Locale.ROOT);
        if (lower.isEmpty()
                || "youtube".equals(lower)
                || "youtube music".equals(lower)
                || "soundcloud".equals(lower)
                || "vk".equals(lower)
                || "vk music".equals(lower)
                || "yandex music".equals(lower)
                || "spotify".equals(lower)
                || "unknown".equals(lower)
                || "unknown artist".equals(lower)) {
            return "";
        }
        return s;
    }

    public static TrackQuery resolveTrackQuery(String rawTitle, String rawArtist) {
        String artist = cleanArtistForSearch(rawArtist);
        String title = rawTitle == null ? "" : TITLE_PIPE_SUFFIX.matcher(rawTitle.trim()).replaceAll("").trim();

        if (artist.isEmpty() && !title.isEmpty()) {
            for (String sep : List.of(" - ", " – ", " — ")) {
                int idx = title.indexOf(sep);
                if (idx > 0 && idx + sep.length() < title.length()) {
                    String left = cleanArtistForSearch(title.substring(0, idx));
                    String right = title.substring(idx + sep.length()).trim();
                    if (!left.isEmpty() && !right.isEmpty()) {
                        artist = left;
                        title = right;
                        break;
                    }
                }
            }
        }

        title = cleanTrackTitleForSearch(title);
        String noFeat = TRAILING_FEAT.matcher(title).replaceAll("").trim();
        if (!noFeat.isEmpty()) {
            title = noFeat;
        }
        return new TrackQuery(title, artist);
    }

    public static boolean isLyricsTitleMatch(String expectedTitle, String candTitle) {
        String exp = cleanTrackTitleForSearch(expectedTitle).toLowerCase(Locale.ROOT);
        String cand = cleanTrackTitleForSearch(candTitle).toLowerCase(Locale.ROOT);
        String normExp = stripNonAlnum(exp);
        String normCand = stripNonAlnum(cand);
        if (normExp.isEmpty() || normCand.isEmpty()) {
            return false;
        }
        if (normExp.equals(normCand)) {
            return true;
        }
        int minLen = Math.min(normExp.length(), normCand.length());
        int maxLen = Math.max(normExp.length(), normCand.length());
        if (minLen >= 3 && (normCand.contains(normExp) || normExp.contains(normCand)) && minLen * 2 >= maxLen) {
            return true;
        }
        List<String> expTokens = extractFlexibleTokens(exp);
        List<String> candTokens = extractFlexibleTokens(cand);
        if (expTokens.isEmpty() || candTokens.isEmpty()) {
            return false;
        }
        int matched = 0;
        for (String tok : expTokens) {
            if (candTokens.contains(tok)) {
                matched++;
            }
        }
        return matched >= 1 && ((double) matched / Math.max(expTokens.size(), candTokens.size())) >= 0.65;
    }

    public static boolean isLyricsArtistMatch(String expectedArtist, String candArtist) {
        String exp = cleanArtistForSearch(expectedArtist).toLowerCase(Locale.ROOT);
        String cand = cleanArtistForSearch(candArtist).toLowerCase(Locale.ROOT);
        String normExp = stripNonAlnum(exp);
        String normCand = stripNonAlnum(cand);
        if (normExp.isEmpty() || normCand.isEmpty()) {
            return false;
        }
        if (normExp.equals(normCand)) {
            return true;
        }
        String[] expParts = MULTI_ARTIST_SPLIT.split(exp);
        String[] candParts = MULTI_ARTIST_SPLIT.split(cand);
        for (String epRaw : expParts) {
            String ep = epRaw.trim();
            String nep = stripNonAlnum(ep);
            if (nep.isEmpty()) {
                continue;
            }
            List<String> epTokens = extractFlexibleTokens(ep);
            for (String cpRaw : candParts) {
                String cp = cpRaw.trim();
                String ncp = stripNonAlnum(cp);
                if (ncp.isEmpty()) {
                    continue;
                }
                if (nep.equals(ncp)) {
                    return true;
                }
                if (Math.min(nep.length(), ncp.length()) >= 3 && (ncp.contains(nep) || nep.contains(ncp))) {
                    return true;
                }
                List<String> cpTokens = extractFlexibleTokens(cp);
                if (!epTokens.isEmpty() && !cpTokens.isEmpty()) {
                    List<String> shorter = epTokens.size() <= cpTokens.size() ? epTokens : cpTokens;
                    List<String> longer = epTokens.size() <= cpTokens.size() ? cpTokens : epTokens;
                    boolean hasStrongToken = shorter.stream().anyMatch(t -> t.length() >= 3);
                    if (hasStrongToken && longer.containsAll(shorter)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    public static double scoreLyricsCandidate(
            String expectedTitle,
            String expectedArtist,
            long targetDurMs,
            String candTitle,
            String candArtist,
            double candDurSec,
            boolean instrumental,
            boolean hasSynced
    ) {
        if (instrumental || !isLyricsTitleMatch(expectedTitle, candTitle)) {
            return -1.0;
        }
        String cleanedExpectedArtist = cleanArtistForSearch(expectedArtist);
        boolean hasExpectedArtist = !cleanedExpectedArtist.isEmpty();
        if (hasExpectedArtist && !isLyricsArtistMatch(cleanedExpectedArtist, candArtist)) {
            return -1.0;
        }

        String normExpTitle = stripNonAlnum(cleanTrackTitleForSearch(expectedTitle).toLowerCase(Locale.ROOT));
        String normCandTitle = stripNonAlnum(cleanTrackTitleForSearch(candTitle).toLowerCase(Locale.ROOT));
        boolean exactTitle = !normExpTitle.isEmpty() && normExpTitle.equals(normCandTitle);

        double targetSec = targetDurMs > 0L ? targetDurMs / 1000.0 : -1.0;
        boolean hasDur = targetSec > 0.0 && candDurSec > 0.0 && Double.isFinite(candDurSec);
        double diff = hasDur ? Math.abs(candDurSec - targetSec) : -1.0;

        if (!hasExpectedArtist) {
            if (!exactTitle) {
                return -1.0;
            }
            if (hasDur && diff > 8.0) {
                return -1.0;
            }
        } else if (hasDur) {
            double maxDiff = Math.max(15.0, targetSec * 0.35);
            if (diff > maxDiff) {
                return -1.0;
            }
        }

        double score = 100.0;
        if (exactTitle) {
            score += 40.0;
        }
        if (hasExpectedArtist) {
            String normExpArtist = stripNonAlnum(cleanedExpectedArtist.toLowerCase(Locale.ROOT));
            String normCandArtist = stripNonAlnum(cleanArtistForSearch(candArtist).toLowerCase(Locale.ROOT));
            if (!normExpArtist.isEmpty() && normExpArtist.equals(normCandArtist)) {
                score += 30.0;
            }
        }
        if (hasSynced) {
            score += 25.0;
        }
        if (hasDur) {
            score -= Math.min(40.0, diff * 1.5);
        } else {
            score -= 15.0;
        }
        return Math.max(1.0, score);
    }

    private static List<String> extractFlexibleTokens(String s) {
        List<String> strict = extractTokens(s);
        if (strict.size() >= 2) {
            return strict;
        }
        List<String> all = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (Character.isLetterOrDigit(c)) {
                cur.append(c);
            } else if (!cur.isEmpty()) {
                all.add(cur.toString());
                cur.setLength(0);
            }
        }
        if (!cur.isEmpty()) {
            all.add(cur.toString());
        }
        return all;
    }

    private static List<String> extractTokens(String s) {
        List<String> out = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (Character.isLetterOrDigit(c)) {
                cur.append(c);
            } else if (!cur.isEmpty()) {
                if (cur.length() >= 2) {
                    out.add(cur.toString());
                }
                cur.setLength(0);
            }
        }
        if (cur.length() >= 2) {
            out.add(cur.toString());
        }
        return out;
    }

    private static boolean hasTokenOverlap(List<String> tokens, String haystack) {
        if (tokens.isEmpty() || haystack == null || haystack.isEmpty()) {
            return false;
        }
        for (String tok : tokens) {
            if (haystack.contains(tok)) {
                return true;
            }
        }
        return false;
    }

    private static String stripNonAlnum(String s) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (Character.isLetterOrDigit(c)) {
                sb.append(c);
            }
        }
        return sb.toString();
    }

    private byte[] fetchItunesCoverBytes(String title, String artist) {
        try {
            String query = ((artist.isEmpty() ? "" : artist + " ") + cleanTrackTitleForSearch(title)).trim();
            if (query.isEmpty()) {
                return null;
            }
            String url = "https://itunes.apple.com/search?term="
                    + URLEncoder.encode(query, StandardCharsets.UTF_8) + "&entity=song&limit=3";
            HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                    .timeout(Duration.ofSeconds(5))
                    .header("User-Agent", USER_AGENT)
                    .GET()
                    .build();
            HttpResponse<String> resp = client().send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (resp.statusCode() != 200) {
                return null;
            }
            JsonObject root = JsonParser.parseString(resp.body()).getAsJsonObject();
            JsonArray results = root.getAsJsonArray("results");
            if (results == null || results.isEmpty()) {
                return null;
            }
            String artUrl = null;
            for (JsonElement el : results) {
                if (!el.isJsonObject()) {
                    continue;
                }
                JsonObject cand = el.getAsJsonObject();
                String candTitle = (cand.has("trackName") && !cand.get("trackName").isJsonNull())
                        ? cand.get("trackName").getAsString() : "";
                String candArtist = (cand.has("artistName") && !cand.get("artistName").isJsonNull())
                        ? cand.get("artistName").getAsString() : "";
                if (isReasonableTrackMatch(title, artist, candTitle, candArtist)
                        && cand.has("artworkUrl100") && !cand.get("artworkUrl100").isJsonNull()) {
                    artUrl = cand.get("artworkUrl100").getAsString();
                    break;
                }
            }
            if (artUrl == null || artUrl.isBlank()) {
                return null;
            }
            artUrl = artUrl.replace("100x100bb", "300x300bb");
            HttpRequest imgReq = HttpRequest.newBuilder(URI.create(artUrl))
                    .timeout(Duration.ofSeconds(5))
                    .header("User-Agent", USER_AGENT)
                    .GET()
                    .build();
            HttpResponse<byte[]> imgResp = client().send(imgReq, HttpResponse.BodyHandlers.ofByteArray());
            return imgResp.statusCode() == 200 ? imgResp.body() : null;
        } catch (Exception ignored) {
            return null;
        }
    }

    private byte[] fetchDeezerCoverBytes(String title, String artist) {
        try {
            String query = ((artist.isEmpty() ? "" : artist + " ") + cleanTrackTitleForSearch(title)).trim();
            if (query.isEmpty()) {
                return null;
            }
            String url = "https://api.deezer.com/search?q="
                    + URLEncoder.encode(query, StandardCharsets.UTF_8) + "&limit=3";
            HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                    .timeout(Duration.ofSeconds(5))
                    .header("User-Agent", USER_AGENT)
                    .GET()
                    .build();
            HttpResponse<String> resp = client().send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (resp.statusCode() != 200) {
                return null;
            }
            JsonObject root = JsonParser.parseString(resp.body()).getAsJsonObject();
            JsonArray data = root.getAsJsonArray("data");
            if (data == null || data.isEmpty()) {
                return null;
            }
            JsonObject matched = null;
            for (JsonElement el : data) {
                if (!el.isJsonObject()) {
                    continue;
                }
                JsonObject cand = el.getAsJsonObject();
                String candTitle = (cand.has("title") && !cand.get("title").isJsonNull())
                        ? cand.get("title").getAsString() : "";
                JsonObject artistObj = (cand.has("artist") && cand.get("artist").isJsonObject())
                        ? cand.getAsJsonObject("artist") : null;
                String candArtist = (artistObj != null && artistObj.has("name") && !artistObj.get("name").isJsonNull())
                        ? artistObj.get("name").getAsString() : "";
                if (isReasonableTrackMatch(title, artist, candTitle, candArtist)) {
                    matched = cand;
                    break;
                }
            }
            if (matched == null) {
                return null;
            }
            JsonObject album = matched.has("album") && matched.get("album").isJsonObject()
                    ? matched.getAsJsonObject("album") : null;
            if (album == null) {
                return null;
            }
            String artUrl = null;
            if (album.has("cover_medium") && !album.get("cover_medium").isJsonNull()) {
                artUrl = album.get("cover_medium").getAsString();
            } else if (album.has("cover_big") && !album.get("cover_big").isJsonNull()) {
                artUrl = album.get("cover_big").getAsString();
            }
            if (artUrl == null || artUrl.isBlank()) {
                return null;
            }
            HttpRequest imgReq = HttpRequest.newBuilder(URI.create(artUrl))
                    .timeout(Duration.ofSeconds(5))
                    .header("User-Agent", USER_AGENT)
                    .GET()
                    .build();
            HttpResponse<byte[]> imgResp = client().send(imgReq, HttpResponse.BodyHandlers.ofByteArray());
            return imgResp.statusCode() == 200 ? imgResp.body() : null;
        } catch (Exception ignored) {
            return null;
        }
    }

    private void fetchAndCacheLyrics(int epoch, String trackKey, String rawTitle, String rawArtist, long durMs) {
        try {
            if (epoch != trackEpoch.get()) {
                lyricsCache.remove(trackKey, LyricsData.LOADING);
                return;
            }
            TrackQuery q = resolveTrackQuery(rawTitle, rawArtist);
            String cleanTitle = q.title();
            String cleanArtist = q.artist();
            if (cleanTitle.isEmpty()) {
                lyricsCache.put(trackKey, LyricsData.NOT_FOUND);
                return;
            }

            LyricsData found = null;
            if (!cleanArtist.isEmpty()) {
                found = queryLrclibExact(cleanTitle, cleanArtist, durMs);
                if (epoch != trackEpoch.get() || Thread.currentThread().isInterrupted()) {
                    lyricsCache.remove(trackKey, LyricsData.LOADING);
                    return;
                }
                if (found == null) {
                    String structuredUrl = "https://lrclib.net/api/search?track_name="
                            + URLEncoder.encode(cleanTitle, StandardCharsets.UTF_8)
                            + "&artist_name="
                            + URLEncoder.encode(cleanArtist, StandardCharsets.UTF_8);
                    found = queryLrclibSearch(structuredUrl, cleanTitle, cleanArtist, durMs);
                }
            }
            if (epoch != trackEpoch.get() || Thread.currentThread().isInterrupted()) {
                lyricsCache.remove(trackKey, LyricsData.LOADING);
                return;
            }
            if (found == null) {
                String[] artistParts = cleanArtist.isEmpty() ? new String[0] : MULTI_ARTIST_SPLIT.split(cleanArtist);
                String primaryArtist = artistParts.length > 0 ? artistParts[0].trim() : cleanArtist;
                String combinedQuery = (primaryArtist.isEmpty() ? cleanTitle : primaryArtist + " " + cleanTitle).trim();
                String searchUrl = "https://lrclib.net/api/search?q=" + URLEncoder.encode(combinedQuery, StandardCharsets.UTF_8);
                found = queryLrclibSearch(searchUrl, cleanTitle, cleanArtist, durMs);
            }
            if (epoch != trackEpoch.get() || Thread.currentThread().isInterrupted()) {
                lyricsCache.remove(trackKey, LyricsData.LOADING);
                return;
            }
            if (found == null && !cleanArtist.isEmpty()) {
                String titleOnlyUrl = "https://lrclib.net/api/search?q=" + URLEncoder.encode(cleanTitle, StandardCharsets.UTF_8);
                found = queryLrclibSearch(titleOnlyUrl, cleanTitle, cleanArtist, durMs);
            }
            if (found != null) {
                lyricsCache.put(trackKey, found);
            }
            // Upgrade to Apple/Musixmatch word-by-word timed lyrics via LyricsPlus when LRCLIB lacks word timing
            if (!hasAnyWordSync(found) && epoch == trackEpoch.get() && !Thread.currentThread().isInterrupted()) {
                LyricsData wordSynced = queryLyricsPlus(cleanTitle, cleanArtist, durMs);
                if (epoch == trackEpoch.get() && !Thread.currentThread().isInterrupted()) {
                    if (hasAnyWordSync(wordSynced) || (found == null && wordSynced != null)) {
                        found = wordSynced;
                    }
                }
            }
            lyricsCache.put(trackKey, found != null ? found : LyricsData.NOT_FOUND);
        } catch (Exception e) {
            lyricsCache.remove(trackKey, LyricsData.LOADING);
        }
    }

    private LyricsData queryLrclibExact(String title, String artist, long durMs) {
        try {
            StringBuilder url = new StringBuilder("https://lrclib.net/api/get?track_name=")
                    .append(URLEncoder.encode(title, StandardCharsets.UTF_8))
                    .append("&artist_name=")
                    .append(URLEncoder.encode(artist, StandardCharsets.UTF_8));
            if (durMs >= 1000L && durMs <= 3_600_000L) {
                url.append("&duration=").append(Math.round(durMs / 1000.0));
            }
            HttpRequest req = HttpRequest.newBuilder(URI.create(url.toString()))
                    .timeout(Duration.ofSeconds(5))
                    .header("User-Agent", USER_AGENT)
                    .GET()
                    .build();
            HttpResponse<String> resp = client().send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (resp.statusCode() != 200) {
                return null;
            }
            JsonObject obj = JsonParser.parseString(resp.body()).getAsJsonObject();
            LyricsData parsed = parseLyricsJsonObject(obj);
            if (parsed == null) {
                return null;
            }
            double score = scoreCandidateObject(obj, title, artist, durMs, !parsed.synced().isEmpty());
            return score >= 0.0 ? parsed : null;
        } catch (Exception ignored) {
            return null;
        }
    }

    private LyricsData queryLrclibSearch(String url, String expectedTitle, String expectedArtist, long durMs) {
        try {
            HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                    .timeout(Duration.ofSeconds(5))
                    .header("User-Agent", USER_AGENT)
                    .GET()
                    .build();
            HttpResponse<String> resp = client().send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (resp.statusCode() != 200) {
                return null;
            }
            JsonArray arr = JsonParser.parseString(resp.body()).getAsJsonArray();
            LyricsData best = null;
            double bestScore = -1.0;

            for (JsonElement el : arr) {
                if (!el.isJsonObject()) {
                    continue;
                }
                JsonObject candidate = el.getAsJsonObject();
                LyricsData parsed = parseLyricsJsonObject(candidate);
                if (parsed == null) {
                    continue;
                }
                double score = scoreCandidateObject(candidate, expectedTitle, expectedArtist, durMs, !parsed.synced().isEmpty());
                if (score >= 0.0 && score > bestScore) {
                    bestScore = score;
                    best = parsed;
                }
            }
            return best;
        } catch (Exception ignored) {
            return null;
        }
    }

    private static double scoreCandidateObject(
            JsonObject candidate, String expectedTitle, String expectedArtist, long durMs, boolean hasSynced
    ) {
        String candTitle = candidate.has("trackName") && !candidate.get("trackName").isJsonNull()
                ? candidate.get("trackName").getAsString() : "";
        String candArtist = candidate.has("artistName") && !candidate.get("artistName").isJsonNull()
                ? candidate.get("artistName").getAsString() : "";
        double candDurSec = candidate.has("duration") && !candidate.get("duration").isJsonNull()
                ? candidate.get("duration").getAsDouble() : -1.0;
        boolean instrumental = candidate.has("instrumental") && !candidate.get("instrumental").isJsonNull()
                && candidate.get("instrumental").getAsBoolean();
        return scoreLyricsCandidate(
                expectedTitle, expectedArtist, durMs, candTitle, candArtist, candDurSec, instrumental, hasSynced
        );
    }

    private static LyricsData parseLyricsJsonObject(JsonObject obj) {
        if (obj == null) {
            return null;
        }
        if (obj.has("instrumental") && !obj.get("instrumental").isJsonNull() && obj.get("instrumental").getAsBoolean()) {
            return null;
        }
        String syncedRaw = obj.has("syncedLyrics") && !obj.get("syncedLyrics").isJsonNull()
                ? obj.get("syncedLyrics").getAsString() : "";
        String plainRaw = obj.has("plainLyrics") && !obj.get("plainLyrics").isJsonNull()
                ? obj.get("plainLyrics").getAsString() : "";
        List<LyricLine> synced = parseLrc(syncedRaw);
        List<String> plain = parsePlainLyrics(plainRaw);
        if (synced.isEmpty() && plain.isEmpty()) {
            return null;
        }
        return new LyricsData(synced, plain, false, false);
    }

    public static boolean hasAnyWordSync(LyricsData data) {
        if (data == null || data.synced() == null) {
            return false;
        }
        for (LyricLine line : data.synced()) {
            if (line.hasWordSync()) {
                return true;
            }
        }
        return false;
    }

    private LyricsData queryLyricsPlus(String title, String artist, long durMs) {
        try {
            StringBuilder url = new StringBuilder("https://lyricsplus.binimum.org/v2/lyrics/get?title=")
                    .append(URLEncoder.encode(title, StandardCharsets.UTF_8))
                    .append("&artist=")
                    .append(URLEncoder.encode(artist == null ? "" : artist, StandardCharsets.UTF_8))
                    .append("&source=apple,lyricsplus,musixmatch");
            if (durMs >= 1000L && durMs <= 3_600_000L) {
                url.append("&duration=").append(Math.round(durMs / 1000.0));
            }
            HttpRequest req = HttpRequest.newBuilder(URI.create(url.toString()))
                    .timeout(Duration.ofSeconds(6))
                    .header("User-Agent", USER_AGENT)
                    .GET()
                    .build();
            HttpResponse<String> resp = client().send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (resp.statusCode() != 200) {
                return null;
            }
            return parseLyricsPlusJson(resp.body(), title, artist);
        } catch (Exception ignored) {
            return null;
        }
    }

    /**
     * Parses LyricsPlus v2 JSON payloads ({@code type: "Word"/"Line"}, {@code lyrics[].syllabus[]})
     * into timed word-level {@link LyricLine} entries, validating track metadata when present.
     */
    public static LyricsData parseLyricsPlusJson(String jsonBody, String expectedTitle, String expectedArtist) {
        if (jsonBody == null || jsonBody.isBlank()) {
            return null;
        }
        try {
            JsonElement rootEl = JsonParser.parseString(jsonBody);
            if (!rootEl.isJsonObject()) {
                return null;
            }
            JsonObject root = rootEl.getAsJsonObject();
            if (root.has("metadata") && root.get("metadata").isJsonObject()) {
                JsonObject meta = root.getAsJsonObject("metadata");
                String candTitle = meta.has("title") && !meta.get("title").isJsonNull()
                        ? meta.get("title").getAsString() : "";
                String candArtist = meta.has("artist") && !meta.get("artist").isJsonNull()
                        ? meta.get("artist").getAsString() : "";
                if (!candTitle.isEmpty() && expectedTitle != null && !expectedTitle.isEmpty()
                        && !isLyricsTitleMatch(expectedTitle, candTitle)) {
                    return null;
                }
                String cleanedExpArtist = cleanArtistForSearch(expectedArtist);
                if (!cleanedExpArtist.isEmpty() && !candArtist.isEmpty()
                        && !isLyricsArtistMatch(cleanedExpArtist, candArtist)) {
                    return null;
                }
            }

            JsonArray arr = root.has("lyrics") && root.get("lyrics").isJsonArray()
                    ? root.getAsJsonArray("lyrics") : null;
            if (arr == null || arr.isEmpty()) {
                return null;
            }

            List<LyricLine> lines = new ArrayList<>(arr.size());
            for (JsonElement el : arr) {
                if (!el.isJsonObject()) {
                    continue;
                }
                JsonObject item = el.getAsJsonObject();
                long lineTime = item.has("time") && !item.get("time").isJsonNull() ? item.get("time").getAsLong() : -1L;
                long lineDur = item.has("duration") && !item.get("duration").isJsonNull() ? item.get("duration").getAsLong() : 0L;
                String lineText = item.has("text") && !item.get("text").isJsonNull() ? item.get("text").getAsString() : "";

                List<LyricWord> words = List.of();
                if (item.has("syllabus") && item.get("syllabus").isJsonArray()) {
                    JsonArray sylArr = item.getAsJsonArray("syllabus");
                    List<LyricWord> parsedWords = new ArrayList<>(sylArr.size());
                    StringBuilder joined = new StringBuilder();
                    for (JsonElement se : sylArr) {
                        if (!se.isJsonObject()) {
                            continue;
                        }
                        JsonObject syl = se.getAsJsonObject();
                        String wt = syl.has("text") && !syl.get("text").isJsonNull() ? syl.get("text").getAsString() : "";
                        if (wt.isEmpty()) {
                            continue;
                        }
                        long wStart = syl.has("time") && !syl.get("time").isJsonNull()
                                ? syl.get("time").getAsLong() : Math.max(0L, lineTime);
                        long wDur = syl.has("duration") && !syl.get("duration").isJsonNull()
                                ? syl.get("duration").getAsLong() : 0L;
                        long wEnd = wDur > 0L ? wStart + Math.max(60L, wDur) : -1L;
                        parsedWords.add(new LyricWord(Math.max(0L, wStart), wEnd, wt));
                        joined.append(wt);
                    }
                    if (!parsedWords.isEmpty()) {
                        words = List.copyOf(parsedWords);
                        if (lineText.isBlank()) {
                            lineText = joined.toString().trim();
                        }
                        if (lineTime < 0L) {
                            lineTime = parsedWords.getFirst().startMs();
                        }
                    }
                }
                String cleanLine = lineText.trim();
                if (lineTime >= 0L && !cleanLine.isEmpty()) {
                    long lineEnd = lineDur > 0L ? lineTime + lineDur : -1L;
                    lines.add(new LyricLine(lineTime, lineEnd, cleanLine, words));
                }
            }
            if (lines.isEmpty()) {
                return null;
            }
            lines.sort(Comparator.comparingLong(LyricLine::timeMs));
            return new LyricsData(finalizeLineAndWordEndTimes(lines), List.of(), false, false);
        } catch (Exception ignored) {
            return null;
        }
    }

    /**
     * Render-thread accessor: uploads any newly decoded rounded cover bitmap into a GPU DynamicTexture.
     */
    public Identifier getUploadedCoverTexture() {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.getTextureManager() == null) {
            return null;
        }
        if (clearCoverRequested) {
            releaseCoverTextureNow();
        }
        PendingCover cover = this.pendingCover;
        if (cover != null && cover.pixels() != null && cover.pixels().length == COVER_SIZE * COVER_SIZE
                && cover.epoch() == trackEpoch.get()) {
            this.pendingCover = null;
            int[] pixels = cover.pixels();
            NativeImage img = new NativeImage(COVER_SIZE, COVER_SIZE, false);
            try {
                for (int y = 0; y < COVER_SIZE; y++) {
                    int row = y * COVER_SIZE;
                    for (int x = 0; x < COVER_SIZE; x++) {
                        img.setPixel(x, y, pixels[row + x]);
                    }
                }
                releaseCoverTextureNow();
                uploadedTexture = new DynamicTexture(() -> "workutadlc:media_cover", img);
                mc.getTextureManager().register(COVER_TEXTURE_ID, uploadedTexture);
                hasUploadedCover = true;
            } catch (Exception ignored) {
                try {
                    img.close();
                } catch (Exception ignoredClose) {
                }
            }
        }
        return hasUploadedCover ? COVER_TEXTURE_ID : null;
    }

    public String getCurrentLyricLine(long nowMs) {
        MediaSnapshot snap = this.snapshot;
        if (!snap.active()) {
            return "";
        }
        LyricsData data = lyricsCache.get(currentTrackKey);
        if (data == null || data.loading()) {
            return "Поиск текста...";
        }
        if (data.notFound()) {
            return "";
        }
        return resolveCurrentLyric(data.synced(), data.plain(), snap.interpolatedPosMs(nowMs), snap.durMs());
    }

    public LyricContext getLyricContext(long nowMs) {
        MediaSnapshot snap = this.snapshot;
        if (!snap.active()) {
            return LyricContext.EMPTY;
        }
        LyricsData data = lyricsCache.get(currentTrackKey);
        List<LyricLine> synced = data != null ? data.synced() : List.of();
        List<String> plain = data != null ? data.plain() : List.of();
        long interpPos = snap.interpolatedPosMs(nowMs);
        return resolveLyricContext(
                synced, plain, interpPos, snap.durMs(),
                snap.title(), snap.artist(), snap.active(), snap.playing()
        );
    }

    /**
     * Evaluates karaoke progress for a single timed word:
     * {@code < 0} = upcoming, {@code 0..0.999} = currently singing, {@code 1.0} = already sung.
     */
    public static float evaluateWordProgress(LyricWord word, long posMs, long fallbackEndMs) {
        if (word == null) {
            return -1.0f;
        }
        if (posMs < word.startMs()) {
            return -1.0f;
        }
        long end = word.endMs() > word.startMs()
                ? word.endMs()
                : Math.max(word.startMs() + 280L, fallbackEndMs);
        if (posMs >= end) {
            return 1.0f;
        }
        return Mth.clamp((float) (posMs - word.startMs()) / Math.max(1L, end - word.startMs()), 0.0f, 0.999f);
    }

    private static String formatTrackFallback(String title, String artist) {
        String cleanTitle = title == null ? "" : title.trim();
        String cleanArtist = artist == null ? "" : artist.trim();
        if (cleanTitle.isEmpty() && cleanArtist.isEmpty()) {
            return "";
        }
        if (cleanTitle.isEmpty()) {
            return "♪ " + cleanArtist;
        }
        if (cleanArtist.isEmpty()) {
            return "♪ " + cleanTitle;
        }
        return "♪ " + cleanTitle + " — " + cleanArtist;
    }

    public static LyricContext resolveLyricContext(
            List<LyricLine> synced, List<String> plain, long posMs, long durMs,
            String title, String artist, boolean active, boolean playing
    ) {
        if (!active) {
            return LyricContext.EMPTY;
        }
        String safeTitle = title == null ? "" : title;
        String safeArtist = artist == null ? "" : artist;
        if (synced != null && !synced.isEmpty()) {
            long targetMs = posMs + 220L;
            if (targetMs < synced.getFirst().timeMs()) {
                String fallback = formatTrackFallback(safeTitle, safeArtist);
                String cur = fallback.isEmpty() ? "•••" : fallback;
                return new LyricContext("", cur, synced.getFirst().text(), List.of(), targetMs, safeTitle, safeArtist, true, playing);
            }
            int idx = 0;
            for (int i = 0; i < synced.size(); i++) {
                if (synced.get(i).timeMs() <= targetMs) {
                    idx = i;
                } else {
                    break;
                }
            }
            String prev = idx > 0 ? synced.get(idx - 1).text() : "";
            LyricLine curLine = synced.get(idx);
            String next = idx + 1 < synced.size() ? synced.get(idx + 1).text() : "";
            List<LyricWord> curWords = curLine.words() != null ? curLine.words() : List.of();
            return new LyricContext(prev, curLine.text(), next, curWords, targetMs, safeTitle, safeArtist, true, playing);
        }
        if (plain != null && !plain.isEmpty()) {
            int idx = 0;
            if (durMs > 0L) {
                double frac = Mth.clamp((double) posMs / durMs, 0.0, 0.9999);
                idx = Math.min(plain.size() - 1, (int) (frac * plain.size()));
            }
            String prev = idx > 0 ? plain.get(idx - 1) : "";
            String cur = plain.get(idx);
            String next = idx + 1 < plain.size() ? plain.get(idx + 1) : "";
            return new LyricContext(prev, cur, next, List.of(), posMs, safeTitle, safeArtist, true, playing);
        }
        String fallback = formatTrackFallback(safeTitle, safeArtist);
        return new LyricContext("", fallback, "", List.of(), posMs, safeTitle, safeArtist, true, playing);
    }

    private static long parseTimestampGroups(String minsStr, String secsStr, String frac) {
        long mins = Long.parseLong(minsStr);
        long secs = Long.parseLong(secsStr);
        long ms = 0L;
        if (frac != null) {
            if (frac.length() == 1) ms = Long.parseLong(frac) * 100L;
            else if (frac.length() == 2) ms = Long.parseLong(frac) * 10L;
            else ms = Long.parseLong(frac);
        }
        return mins * 60_000L + secs * 1000L + ms;
    }

    public static List<LyricLine> parseLrc(String syncedLyrics) {
        if (syncedLyrics == null || syncedLyrics.isBlank()) {
            return List.of();
        }
        List<LyricLine> out = new ArrayList<>();
        String[] rawLines = syncedLyrics.split("\\R");
        for (String line : rawLines) {
            Matcher m = LRC_TIMESTAMP.matcher(line);
            List<Long> timestamps = new ArrayList<>();
            int lastEnd = 0;
            while (m.find()) {
                timestamps.add(parseTimestampGroups(m.group(1), m.group(2), m.group(3)));
                lastEnd = m.end();
            }
            if (timestamps.isEmpty()) {
                continue;
            }
            String body = line.substring(lastEnd);
            if (body.isBlank()) {
                continue;
            }
            for (long ts : timestamps) {
                Matcher wm = ENHANCED_WORD_TAG.matcher(body);
                if (!wm.find()) {
                    String cleanText = body.trim();
                    if (!cleanText.isEmpty()) {
                        out.add(new LyricLine(ts, -1L, cleanText, List.of()));
                    }
                    continue;
                }
                List<LyricWord> rawWords = new ArrayList<>();
                StringBuilder cleanBuilder = new StringBuilder();
                List<long[]> spanTimestamps = new ArrayList<>();
                wm.reset();
                while (wm.find()) {
                    spanTimestamps.add(new long[]{
                            parseTimestampGroups(wm.group(1), wm.group(2), wm.group(3)),
                            wm.start(),
                            wm.end()
                    });
                }
                if (!spanTimestamps.isEmpty()) {
                    String pre = body.substring(0, (int) spanTimestamps.getFirst()[1]);
                    if (!pre.isBlank()) {
                        rawWords.add(new LyricWord(ts, spanTimestamps.getFirst()[0], pre));
                        cleanBuilder.append(pre);
                    }
                    for (int i = 0; i < spanTimestamps.size(); i++) {
                        long[] curSpan = spanTimestamps.get(i);
                        int txtStart = (int) curSpan[2];
                        int txtEnd = (i + 1 < spanTimestamps.size()) ? (int) spanTimestamps.get(i + 1)[1] : body.length();
                        String seg = body.substring(txtStart, txtEnd);
                        long wEnd = (i + 1 < spanTimestamps.size()) ? spanTimestamps.get(i + 1)[0] : -1L;
                        if (!seg.isEmpty() && !seg.isBlank()) {
                            rawWords.add(new LyricWord(curSpan[0], wEnd, seg));
                        } else if (!seg.isEmpty() && !rawWords.isEmpty()) {
                            LyricWord last = rawWords.getLast();
                            rawWords.set(rawWords.size() - 1, new LyricWord(last.startMs(), last.endMs(), last.text() + seg));
                        }
                        cleanBuilder.append(seg);
                    }
                }
                String cleanText = cleanBuilder.toString().trim();
                if (!cleanText.isEmpty()) {
                    out.add(new LyricLine(ts, -1L, cleanText, List.copyOf(rawWords)));
                }
            }
        }
        out.sort(Comparator.comparingLong(LyricLine::timeMs));
        return finalizeLineAndWordEndTimes(out);
    }

    private static List<LyricLine> finalizeLineAndWordEndTimes(List<LyricLine> sorted) {
        if (sorted == null || sorted.isEmpty()) {
            return List.of();
        }
        List<LyricLine> result = new ArrayList<>(sorted.size());
        for (int i = 0; i < sorted.size(); i++) {
            LyricLine cur = sorted.get(i);
            long nextLineStart = (i + 1 < sorted.size()) ? sorted.get(i + 1).timeMs() : -1L;
            long lineEnd = cur.endMs() > cur.timeMs()
                    ? cur.endMs()
                    : (nextLineStart > cur.timeMs() ? nextLineStart : cur.timeMs() + 3500L);

            List<LyricWord> curWords = cur.words();
            if (curWords == null || curWords.isEmpty()) {
                result.add(new LyricLine(cur.timeMs(), lineEnd, cur.text(), List.of()));
                continue;
            }
            List<LyricWord> finalizedWords = new ArrayList<>(curWords.size());
            for (int w = 0; w < curWords.size(); w++) {
                LyricWord word = curWords.get(w);
                long wEnd = word.endMs();
                if (wEnd <= word.startMs()) {
                    if (w + 1 < curWords.size() && curWords.get(w + 1).startMs() > word.startMs()) {
                        wEnd = curWords.get(w + 1).startMs();
                    } else if (lineEnd > word.startMs()) {
                        wEnd = Math.min(lineEnd, word.startMs() + 1800L);
                    } else {
                        wEnd = word.startMs() + 650L;
                    }
                }
                finalizedWords.add(new LyricWord(word.startMs(), wEnd, word.text()));
            }
            result.add(new LyricLine(cur.timeMs(), lineEnd, cur.text(), List.copyOf(finalizedWords)));
        }
        return List.copyOf(result);
    }

    private static List<String> parsePlainLyrics(String plainLyrics) {
        if (plainLyrics == null || plainLyrics.isBlank()) {
            return List.of();
        }
        List<String> out = new ArrayList<>();
        for (String line : plainLyrics.split("\\R")) {
            String trimmed = line.trim();
            if (!trimmed.isEmpty()) {
                out.add(trimmed);
            }
        }
        return List.copyOf(out);
    }

    public static String resolveCurrentLyric(
            List<LyricLine> synced, List<String> plain, long posMs, long durMs
    ) {
        if (synced != null && !synced.isEmpty()) {
            long targetMs = posMs + 250L;
            if (targetMs < synced.getFirst().timeMs()) {
                return "•••";
            }
            String current = synced.getFirst().text();
            for (LyricLine line : synced) {
                if (line.timeMs() <= targetMs) {
                    current = line.text();
                } else {
                    break;
                }
            }
            return current;
        }
        if (plain != null && !plain.isEmpty()) {
            if (durMs > 0L) {
                double frac = Mth.clamp((double) posMs / durMs, 0.0, 0.9999);
                int idx = Math.min(plain.size() - 1, (int) (frac * plain.size()));
                return plain.get(idx);
            }
            return plain.getFirst();
        }
        return "";
    }

    public static String cleanTrackTitleForSearch(String rawTitle) {
        if (rawTitle == null) {
            return "";
        }
        String cleaned = STRIP_PARENS.matcher(rawTitle).replaceAll("").trim();
        return cleaned.isEmpty() ? rawTitle.trim() : cleaned;
    }

    /**
     * Center-crops, resizes, and masks source image into a rounded-corner ARGB pixel array.
     */
    public static int[] buildRoundedCoverPixels(BufferedImage source, int targetSize, float cornerRadius) {
        int[] out = new int[targetSize * targetSize];
        if (source == null || targetSize <= 0) {
            return out;
        }
        int sw = source.getWidth();
        int sh = source.getHeight();
        int crop = Math.min(sw, sh);
        int ox = (sw - crop) / 2;
        int oy = (sh - crop) / 2;
        float half = targetSize * 0.5f;
        float boxHalf = half - Math.max(0.0f, cornerRadius);

        for (int y = 0; y < targetSize; y++) {
            float srcY = oy + ((y + 0.5f) / targetSize) * crop - 0.5f;
            int y0 = Mth.clamp((int) Math.floor(srcY), 0, sh - 1);
            int y1 = Mth.clamp(y0 + 1, 0, sh - 1);
            float ty = Mth.clamp(srcY - y0, 0.0f, 1.0f);
            float dy = Math.abs((y + 0.5f) - half) - boxHalf;

            for (int x = 0; x < targetSize; x++) {
                float dx = Math.abs((x + 0.5f) - half) - boxHalf;
                float qx = Math.max(dx, 0.0f);
                float qy = Math.max(dy, 0.0f);
                float sdf = (float) Math.hypot(qx, qy) + Math.min(Math.max(dx, dy), 0.0f) - cornerRadius;
                float maskAlpha = Mth.clamp(0.5f - sdf, 0.0f, 1.0f);
                if (maskAlpha <= 0.005f) {
                    out[y * targetSize + x] = 0;
                    continue;
                }

                float srcX = ox + ((x + 0.5f) / targetSize) * crop - 0.5f;
                int x0 = Mth.clamp((int) Math.floor(srcX), 0, sw - 1);
                int x1 = Mth.clamp(x0 + 1, 0, sw - 1);
                float tx = Mth.clamp(srcX - x0, 0.0f, 1.0f);

                int c00 = source.getRGB(x0, y0);
                int c10 = source.getRGB(x1, y0);
                int c01 = source.getRGB(x0, y1);
                int c11 = source.getRGB(x1, y1);

                int r = bilerpChannel(c00, c10, c01, c11, 16, tx, ty);
                int g = bilerpChannel(c00, c10, c01, c11, 8, tx, ty);
                int b = bilerpChannel(c00, c10, c01, c11, 0, tx, ty);
                int a = Math.round(maskAlpha * 255.0f);
                out[y * targetSize + x] = (a << 24) | (r << 16) | (g << 8) | b;
            }
        }
        return out;
    }

    private static int bilerpChannel(int c00, int c10, int c01, int c11, int shift, float tx, float ty) {
        float v00 = (c00 >> shift) & 0xFF;
        float v10 = (c10 >> shift) & 0xFF;
        float v01 = (c01 >> shift) & 0xFF;
        float v11 = (c11 >> shift) & 0xFF;
        float top = v00 + (v10 - v00) * tx;
        float bot = v01 + (v11 - v01) * tx;
        return Mth.clamp(Math.round(top + (bot - top) * ty), 0, 255);
    }

    private static String buildSmtcPowerShellScript() {
        return """
                [Console]::OutputEncoding = [System.Text.Encoding]::UTF8
                $OutputEncoding = [System.Text.Encoding]::UTF8
                Add-Type -AssemblyName System.Runtime.WindowsRuntime
                [void][Windows.Media.Control.GlobalSystemMediaTransportControlsSessionManager,Windows.Media.Control,ContentType=WindowsRuntime]
                [void][Windows.Storage.Streams.IRandomAccessStreamWithContentType,Windows.Storage.Streams,ContentType=WindowsRuntime]
                [void][Windows.Storage.Streams.IRandomAccessStream,Windows.Storage.Streams,ContentType=WindowsRuntime]
                [void][Windows.Storage.Streams.IInputStream,Windows.Storage.Streams,ContentType=WindowsRuntime]
                $asTask = ([System.WindowsRuntimeSystemExtensions].GetMethods() | Where-Object {
                    $_.Name -eq 'AsTask' -and $_.GetParameters().Count -eq 1 -and $_.GetParameters()[0].ParameterType.Name -eq 'IAsyncOperation`1'
                })[0]
                $asStream = ([System.IO.WindowsRuntimeStreamExtensions].GetMethods() | Where-Object {
                    $_.Name -eq 'AsStreamForRead' -and $_.GetParameters().Count -eq 1 -and $_.GetParameters()[0].ParameterType.Name -eq 'IInputStream'
                })[0]
                function AwaitOp($op, $resType) {
                    $t = $asTask.MakeGenericMethod($resType).Invoke($null, @($op))
                    $t.Wait()
                    return $t.Result
                }
                $mgr = AwaitOp ([Windows.Media.Control.GlobalSystemMediaTransportControlsSessionManager]::RequestAsync()) ([Windows.Media.Control.GlobalSystemMediaTransportControlsSessionManager])
                $sha = [System.Security.Cryptography.SHA256]::Create()
                $lastTrackKey = ""
                $prevTrackThumbSig = ""
                $sentThumbSig = ""
                $trackPolls = 0
                $reader = [IO.StreamReader]::new([Console]::OpenStandardInput(), [Text.Encoding]::ASCII)
                $inputLine = $reader.ReadLineAsync()
                $previousApp = ""
                while ($true) {
                    try {
                        $s = $mgr.GetCurrentSession()
                        if ($inputLine.IsCompleted) {
                            $cmd = $inputLine.Result
                            if ($null -eq $cmd) { break }
                            $inputLine = $reader.ReadLineAsync()
                            if ($null -ne $s -and $s.SourceAppUserModelId -eq $previousApp) {
                                switch ($cmd) {
                                    "PREVIOUS" { $null = AwaitOp ($s.TrySkipPreviousAsync()) ([bool]) }
                                    "TOGGLE"   { $null = AwaitOp ($s.TryTogglePlayPauseAsync()) ([bool]) }
                                    "NEXT"     { $null = AwaitOp ($s.TrySkipNextAsync()) ([bool]) }
                                }
                            }
                        }
                        $previousApp = if ($null -eq $s) { "" } else { $s.SourceAppUserModelId }
                        if ($null -eq $s) {
                            $lastTrackKey = ""
                            $prevTrackThumbSig = ""
                            $sentThumbSig = ""
                            $trackPolls = 0
                            [Console]::WriteLine('{"active":false}')
                        } else {
                            $p = AwaitOp ($s.TryGetMediaPropertiesAsync()) ([Windows.Media.Control.GlobalSystemMediaTransportControlsSessionMediaProperties])
                            $tl = $s.GetTimelineProperties()
                            $pb = $s.GetPlaybackInfo()
                            $title = if ($null -eq $p.Title) { "" } else { [string]$p.Title }
                            $artist = if ($null -eq $p.Artist) { "" } else { [string]$p.Artist }
                            $key = "$title|$artist"
                            if ($key -ne $lastTrackKey) {
                                if ($sentThumbSig -ne "") {
                                    $prevTrackThumbSig = $sentThumbSig
                                }
                                $lastTrackKey = $key
                                $sentThumbSig = ""
                                $trackPolls = 0
                            }
                            $trackPolls++
                            $thumbB64 = ""
                            if ($null -ne $p.Thumbnail -and $sentThumbSig -eq "") {
                                $stream = $null
                                $netStream = $null
                                $ms = $null
                                try {
                                    $stream = AwaitOp ($p.Thumbnail.OpenReadAsync()) ([Windows.Storage.Streams.IRandomAccessStreamWithContentType])
                                    $netStream = $asStream.Invoke($null, @($stream))
                                    $ms = New-Object System.IO.MemoryStream
                                    $netStream.CopyTo($ms)
                                    $bytes = $ms.ToArray()
                                    if ($bytes.Length -gt 0 -and $bytes.Length -lt 5242880) {
                                        $sig = [Convert]::ToBase64String($sha.ComputeHash($bytes))
                                        if ($sig -ne $sentThumbSig) {
                                            $isStalePrev = ($prevTrackThumbSig -ne "" -and $sig -eq $prevTrackThumbSig -and $trackPolls -lt 7)
                                            if (-not $isStalePrev) {
                                                $thumbB64 = [Convert]::ToBase64String($bytes)
                                                $sentThumbSig = $sig
                                            }
                                        }
                                    }
                                } catch {} finally {
                                    if ($null -ne $ms) { try { $ms.Dispose() } catch {} }
                                    if ($null -ne $netStream) { try { $netStream.Dispose() } catch {} }
                                    if ($null -ne $stream) { try { $stream.Dispose() } catch {} }
                                }
                            }
                            $startMs = [long]$tl.StartTime.TotalMilliseconds
                            $endMs = [long]$tl.EndTime.TotalMilliseconds
                            $durMs = if ($endMs -gt $startMs) { $endMs - $startMs } else { [long]0 }
                            $rawPosMs = [Math]::Max([long]0, [long]$tl.Position.TotalMilliseconds - $startMs)
                            $lastUpdMs = if ($tl.LastUpdatedTime.Year -gt 2000) { $tl.LastUpdatedTime.ToUnixTimeMilliseconds() } else { [long]0 }
                            $nowUtcMs = [DateTimeOffset]::UtcNow.ToUnixTimeMilliseconds()
                            $rate = if ($null -ne $pb.PlaybackRate -and [double]$pb.PlaybackRate -gt 0.0) { [double]$pb.PlaybackRate } else { 1.0 }
                            $obj = @{
                                active = $true
                                title = $title
                                artist = $artist
                                playing = ($pb.PlaybackStatus -eq 'Playing')
                                posMs = $rawPosMs
                                durMs = $durMs
                                lastUpdMs = $lastUpdMs
                                nowUtcMs = $nowUtcMs
                                rate = $rate
                                thumbB64 = $thumbB64
                            }
                            [Console]::WriteLine(($obj | ConvertTo-Json -Compress))
                        }
                    } catch {
                        [Console]::WriteLine('{"active":false}')
                    }
                    [Console]::Out.Flush()
                    [void]$inputLine.Wait(400)
                }
                """;
    }
}
