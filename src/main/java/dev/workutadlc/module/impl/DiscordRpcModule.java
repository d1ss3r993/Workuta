package dev.workutadlc.module.impl;

import com.google.gson.JsonObject;
import dev.workutadlc.WorkutaDLCClient;
import dev.workutadlc.bind.Bind;
import dev.workutadlc.config.PulseConfig;
import dev.workutadlc.module.Category;
import dev.workutadlc.module.Module;
import dev.workutadlc.module.setting.BooleanSetting;
import dev.workutadlc.module.setting.ModeSetting;
import dev.workutadlc.theme.M3ThemeManager;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.network.chat.Component;

import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.net.InetSocketAddress;
import java.net.SocketAddress;
import java.net.StandardProtocolFamily;
import java.net.UnixDomainSocketAddress;
import java.net.URLEncoder;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.SocketChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Misc module: pure-Java cross-platform Discord Rich Presence client over Windows named pipes
 * and Linux/macOS Unix domain sockets.
 */
public final class DiscordRpcModule extends Module {
    public static final String DEFAULT_CLIENT_ID = "450485984333660181";
    static final String ACTIVITY_NAME = activityName(FabricLoader.getInstance()
            .getModContainer(WorkutaDLCClient.MOD_ID)
            .map(mod -> mod.getMetadata().getVersion().getFriendlyString())
            .orElse("1.0"));

    static String activityName(String version) {
        // Display 1.0.0 as 1.0, retaining nonzero patches and pre-release suffixes.
        String display = version.matches("[0-9]+[.][0-9]+[.]0")
                ? version.substring(0, version.length() - 2) : version;
        return "WorkutaDLC " + display;
    }

    private static final int IPC_OP_HANDSHAKE = 0;
    private static final int IPC_OP_FRAME = 1;
    private static final int IPC_OP_CLOSE = 2;
    private static final int IPC_OP_PING = 3;
    private static final int IPC_OP_PONG = 4;
    private static final int MAX_IPC_FRAME_BYTES = 1_048_576;

    public record IpcFrame(int opcode, String payload) {
    }

    private interface IpcTransport extends AutoCloseable {
        void write(byte[] data) throws IOException;
        void readFully(byte[] dst) throws IOException;
        @Override
        void close() throws IOException;
    }

    private record WindowsPipeTransport(RandomAccessFile raf) implements IpcTransport {
        @Override
        public void write(byte[] data) throws IOException {
            raf.write(data);
        }

        @Override
        public void readFully(byte[] dst) throws IOException {
            raf.readFully(dst);
        }

        @Override
        public void close() throws IOException {
            raf.close();
        }
    }

    private record UnixSocketTransport(SocketChannel channel) implements IpcTransport {
        @Override
        public void write(byte[] data) throws IOException {
            ByteBuffer buf = ByteBuffer.wrap(data);
            while (buf.hasRemaining()) {
                channel.write(buf);
            }
        }

        @Override
        public void readFully(byte[] dst) throws IOException {
            ByteBuffer buf = ByteBuffer.wrap(dst);
            while (buf.hasRemaining()) {
                int r = channel.read(buf);
                if (r < 0) {
                    throw new EOFException("Discord IPC socket closed");
                }
            }
        }

        @Override
        public void close() throws IOException {
            channel.close();
        }
    }

    private record PresenceSnapshot(
            String details,
            String state,
            String largeImage,
            String largeText,
            String smallImage,
            String smallText,
            boolean includeTimer
    ) {
        String fingerprint() {
            return String.join("|",
                    Objects.toString(details, ""),
                    Objects.toString(state, ""),
                    Objects.toString(largeImage, ""),
                    Objects.toString(largeText, ""),
                    Objects.toString(smallImage, ""),
                    Objects.toString(smallText, ""),
                    Boolean.toString(includeTimer)
            );
        }
    }

    private final ModeSetting statusMode = addSetting(new ModeSetting(
            "Status", "Presence status layout",
            List.of("Server First", "Player First", "Minimal", "Private"), "Server First"
    ));
    private final BooleanSetting showServer = addSetting(new BooleanSetting(
            "Show Server", "Display current server IP or Singleplayer", true
    ));
    private final BooleanSetting showTimer = addSetting(new BooleanSetting(
            "Show Timer", "Display elapsed session timer in Discord", true
    ));
    private final BooleanSetting showNickname = addSetting(new BooleanSetting(
            "Show Nickname", "Display your Minecraft nickname in Discord", true
    ));
    private final BooleanSetting showUid = addSetting(new BooleanSetting(
            "Show UID", "Show the loader UID in Discord", true
    ));
    private final BooleanSetting showHead = addSetting(new BooleanSetting(
            "Show Skin Head", "Request your skin head by nickname from mc-heads.net", false
    ));
    private final BooleanSetting clientLogo = addSetting(new BooleanSetting(
            "Theme Avatar", "Show the WorkutaDLC logo in Discord", true
    ));

    public static final String ANIMATED_LOGO = "https://files.catbox.moe/5e859d.gif";
    public static final String UID_KEY = "User_uid";
    public static final String LOGO_KEY = "workutadlc_logo";
    private volatile String logoAsset = LOGO_KEY;

    public String getLogoAsset() { return logoAsset; }

    public String effectiveLogo() {
        String asset = logoAsset;
        return LOGO_KEY.equals(asset) ? ANIMATED_LOGO : asset;
    }

    public boolean setLogoAsset(String asset) {
        if (asset == null || asset.isBlank() || asset.length() > 512) return false;
        if (!asset.matches("[a-zA-Z0-9_-]{1,128}")) {
            try {
                var uri = java.net.URI.create(asset);
                if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost()==null || uri.getRawUserInfo()!=null) return false;
            } catch (IllegalArgumentException ex) {
                return false;
            }
        }
        logoAsset = asset;
        snapshotCooldownTicks = 0;
        return true;
    }

    private static final PresenceSnapshot FALLBACK_SNAPSHOT = new PresenceSnapshot(
            ACTIVITY_NAME, "Active", ANIMATED_LOGO, ACTIVITY_NAME, null, null, false
    );

    private volatile boolean running;
    private volatile boolean forceReconnect;
    private volatile long sessionStartEpochSec;
    private volatile String customClientId = "";
    private volatile String connectionStatus = "Выключено";
    private volatile Thread workerThread;
    private volatile IpcTransport transport;
    private volatile PresenceSnapshot tickSnapshot;
    private int snapshotCooldownTicks;

    public DiscordRpcModule() {
        super("discord_rpc", "DiscordRPC", "Displays WorkutaDLC 26.3 Rich Presence in Discord via native IPC",
                Category.MISC, Bind.NONE, false);
        showHead.setVisibility(showNickname::get);
    }

    public String getCustomClientId() {
        return customClientId;
    }

    public void setCustomClientIdQuiet(String id) {
        String sanitized = sanitizeClientId(id);
        this.customClientId = sanitized != null ? sanitized : "";
    }

    public boolean setCustomClientId(String id) {
        if (id == null || id.isBlank()) {
            this.customClientId = "";
            PulseConfig.getInstance().markDirty();
            if (isEnabled()) {
                reconnect();
            }
            return true;
        }
        String sanitized = sanitizeClientId(id);
        if (sanitized == null) {
            return false;
        }
        this.customClientId = sanitized;
        PulseConfig.getInstance().markDirty();
        if (isEnabled()) {
            reconnect();
        }
        return true;
    }

    private static String sanitizeClientId(String id) {
        if (id == null) {
            return null;
        }
        String trimmed = id.trim();
        if (trimmed.isEmpty()) {
            return "";
        }
        if (trimmed.length() < 17 || trimmed.length() > 22) {
            return null;
        }
        for (int i = 0; i < trimmed.length(); i++) {
            if (!Character.isDigit(trimmed.charAt(i))) {
                return null;
            }
        }
        return trimmed;
    }

    public String getEffectiveClientId() {
        String custom = customClientId;
        return (custom != null && !custom.isBlank()) ? custom : DEFAULT_CLIENT_ID;
    }

    public String getConnectionStatus() {
        return connectionStatus;
    }

    public void reconnect() {
        forceReconnect = true;
        Thread t = workerThread;
        if (t != null) {
            t.interrupt();
        }
    }

    @Override
    protected void onEnable() {
        snapshotCooldownTicks = 0;
        Minecraft mc = Minecraft.getInstance();
        if (mc != null) {
            tickSnapshot = capturePresenceSnapshotOnClientThread(mc);
        }
        startWorker();
    }

    @Override
    protected void onDisable() {
        shutdown();
    }

    @Override
    public void onTick(Minecraft mc) {
        if (isEnabled() && snapshotCooldownTicks-- <= 0) {
            snapshotCooldownTicks = 9;
            tickSnapshot = capturePresenceSnapshotOnClientThread(mc);
        }
    }

    public void shutdown() {
        final Thread t;
        final IpcTransport activeTransport;
        synchronized (this) {
            running = false;
            forceReconnect = false;
            connectionStatus = "Выключено";
            t = workerThread;
            workerThread = null;
            activeTransport = this.transport;
            this.transport = null;
            tickSnapshot = null;
        }
        if (t != null) {
            t.interrupt();
        }
        if (activeTransport != null) {
            Thread killer = new Thread(() -> {
                try {
                    String nonce = UUID.randomUUID().toString();
                    JsonObject clearPayload = buildActivityPayload(
                            ProcessHandle.current().pid(),
                            null, null, 0L, false,
                            null, null, null, null,
                            nonce
                    );
                    activeTransport.write(encodeIpcFrame(IPC_OP_FRAME, clearPayload.toString()));
                } catch (Exception ignored) {
                }
                try {
                    activeTransport.close();
                } catch (IOException ignored) {
                }
            }, "WorkutaDLC-DiscordRPC-Close");
            killer.setDaemon(true);
            killer.start();
        }
    }

    private synchronized void startWorker() {
        if (running) {
            return;
        }
        running = true;
        forceReconnect = false;
        sessionStartEpochSec = System.currentTimeMillis() / 1000L;
        connectionStatus = "Подключение...";
        workerThread = new Thread(this::ipcLoop, "WorkutaDLC-DiscordRPC");
        workerThread.setDaemon(true);
        workerThread.start();
    }

    private void ipcLoop() {
        try {
            long retryMs=2500L;
            while (running && isEnabled()) {
                forceReconnect = false;
                try (IpcTransport connected = openDiscordTransport()) {
                    if (connected == null) {
                        connectionStatus = "Discord не найден";
                        sleepChecked(retryMs);
                        retryMs=Math.min(30000L,retryMs*2);
                        continue;
                    }
                    this.transport = connected;
                    String clientId = getEffectiveClientId();
                    JsonObject handshake = new JsonObject();
                    handshake.addProperty("v", 1);
                    handshake.addProperty("client_id", clientId);
                    connected.write(encodeIpcFrame(IPC_OP_HANDSHAKE, handshake.toString()));

                    IpcFrame ready = readIpcFrame(connected);
                    if (ready.opcode() == IPC_OP_CLOSE || ready.payload().contains("\"evt\":\"ERROR\"")) {
                        WorkutaDLCClient.LOGGER.warn("Discord RPC handshake rejected (opcode={}): {}", ready.opcode(), ready.payload());
                        connectionStatus = "Ошибка подключения";
                        sleepChecked(8000L);
                        continue;
                    }

                    connectionStatus = "Подключено";
                    WorkutaDLCClient.LOGGER.info("Discord RPC connected (client_id={})", clientId);

                    String rejectedImage = null;
                    retryMs=2500L;
                    String lastFingerprint = null;
                    long lastPushMs = 0L;

                    while (running && isEnabled() && !forceReconnect) {
                        PresenceSnapshot snap = buildPresenceSnapshot();
                        if (!Objects.equals(rejectedImage, snap.largeImage())) rejectedImage = null;
                        String image = rejectedImage == null ? snap.largeImage()
                                : DEFAULT_CLIENT_ID.equals(clientId) ? "grass" : null;
                        String fp = snap.fingerprint() + "|" + image;
                        long now = System.currentTimeMillis();
                        if (lastFingerprint==null || (!fp.equals(lastFingerprint) && now-lastPushMs>=2_000L) || now-lastPushMs>=60_000L) {
                            String nonce = UUID.randomUUID().toString();
                            JsonObject activity = buildActivityPayload(
                                    ProcessHandle.current().pid(),
                                    snap.details(),
                                    snap.state(),
                                    sessionStartEpochSec,
                                    snap.includeTimer(),
                                    image,
                                    snap.largeText(),
                                    snap.smallImage(),
                                    snap.smallText(),
                                    nonce
                            );
                            connected.write(encodeIpcFrame(IPC_OP_FRAME, activity.toString()));

                            boolean closeRequested = false;
                            for (int tries = 0; tries < 6; tries++) {
                                IpcFrame resp = readIpcFrame(connected);
                                if (resp.opcode() == IPC_OP_PING) {
                                    connected.write(encodeIpcFrame(IPC_OP_PONG, resp.payload()));
                                    continue;
                                }
                                if (resp.opcode() == IPC_OP_CLOSE) {
                                    WorkutaDLCClient.LOGGER.warn("Discord RPC pipe closed by Discord: {}", resp.payload());
                                    closeRequested = true;
                                    break;
                                }
                                if (resp.payload().contains("\"evt\":\"ERROR\"")) {
                                    WorkutaDLCClient.LOGGER.warn("Discord RPC SET_ACTIVITY error: {}", resp.payload());
                                }
                                if (image != null && image.startsWith("https://") && rejectedLogo(resp.payload(), nonce)) {
                                    rejectedImage = image;
                                    connectionStatus = "Подключено (резервная иконка)";
                                }
                                if (resp.payload().contains(nonce) || !resp.payload().contains("\"nonce\"")) {
                                    break;
                                }
                            }
                            if (closeRequested) {
                                break;
                            }
                            lastFingerprint = fp;
                            lastPushMs = now;
                        }
                        sleepChecked(600L);
                    }
                } catch (InterruptedException ignored) {
                    if (!running || !isEnabled()) {
                        break;
                    }
                } catch (Exception e) {
                    if (running && isEnabled()) {
                        WorkutaDLCClient.LOGGER.warn("Discord RPC loop error: {}", e.getMessage());
                        connectionStatus = "Ошибка подключения";
                        try {
                            sleepChecked(retryMs);
                        retryMs=Math.min(30000L,retryMs*2);
                        } catch (InterruptedException ie) {
                            if (!running || !isEnabled()) {
                                break;
                            }
                        }
                    }
                } finally {
                    if (workerThread == Thread.currentThread()) {
                        this.transport = null;
                    }
                }
            }
        } finally {
            synchronized (this) {
                if (workerThread == Thread.currentThread()) {
                    running = false;
                    workerThread = null;
                }
            }
        }
    }

    private void sleepChecked(long millis) throws InterruptedException {
        long deadline = System.currentTimeMillis() + millis;
        while (running && isEnabled() && !forceReconnect) {
            long rem = deadline - System.currentTimeMillis();
            if (rem <= 0L) {
                return;
            }
            Thread.sleep(Math.min(250L, rem));
        }
    }

    private PresenceSnapshot buildPresenceSnapshot() {
        PresenceSnapshot cached = this.tickSnapshot;
        return cached != null ? cached : FALLBACK_SNAPSHOT;
    }

    private PresenceSnapshot capturePresenceSnapshotOnClientThread(Minecraft mc) {
        if(statusMode.is("Private")) {
            return new PresenceSnapshot("WorkutaDLC",mc!=null && mc.level!=null ? "В игре" : "Главное меню",
                    clientLogo.get()?effectiveLogo():null, "WorkutaDLC • Fabric 26.3", null,null,showTimer.get());
        }
        String nick = "";
        boolean inWorld = false;
        boolean singleplayer = false;
        String serverIp = null;
        if (mc != null) {
            var player = mc.player;
            var level = mc.level;
            nick = player != null ? player.getGameProfile().name() : "";
            inWorld = level != null;
            singleplayer = inWorld && mc.hasSingleplayerServer();
            if (inWorld && !singleplayer && showServer.get()) {
                ServerData sd = mc.getCurrentServer();
                if (sd != null && sd.ip != null && !sd.ip.isBlank()) {
                    serverIp = sd.ip;
                } else {
                    var connListener = mc.getConnection();
                    var conn = connListener != null ? connListener.getConnection() : null;
                    if (conn != null) {
                        SocketAddress addr = conn.getRemoteAddress();
                        if (addr instanceof InetSocketAddress inet) {
                            String host = inet.getHostString();
                            int port = inet.getPort();
                            serverIp = port == 25565 ? host : (host + ":" + port);
                        }
                    }
                }
            }
        }
        String identity = playerLabel(nick, showUid.get() ? loaderUid() : null, showNickname.get(), showUid.get());
        String serverLabel = resolveServerLabel(inWorld, showServer.get(), singleplayer, serverIp);

        M3ThemeManager themeMgr = M3ThemeManager.getInstance();
        String themeName = themeMgr.getActiveThemeDisplayName();
        String largeImg = clientLogo.get() ? effectiveLogo() : null;
        String largeTxt = ACTIVITY_NAME + " • " + themeName;
        String encodedNick = !nick.isEmpty() ? URLEncoder.encode(nick, StandardCharsets.UTF_8).replace("+", "%20") : "";
        String smallImg = (showHead.get() && showNickname.get() && !encodedNick.isEmpty()) ? "https://mc-heads.net/avatar/" + encodedNick + "/128" : null;
        String smallTxt = (showNickname.get() && !nick.isEmpty()) ? nick : null;

        String[] lines = presenceLines(statusMode.get(), identity, serverLabel, largeTxt);
        return new PresenceSnapshot(lines[0], lines[1], largeImg, largeTxt, smallImg, smallTxt, showTimer.get());
    }

    // Loader contract: JVM -DUser_uid=123 or process environment User_uid=123.
    public static String loaderUid() {
        return resolveUid(System.getProperty(UID_KEY), System.getenv(UID_KEY));
    }

    static String resolveUid(String property, String environment) {
        String raw = property == null || property.isBlank() ? environment : property;
        if (raw == null) return "0";
        String uid = raw.strip();
        return uid.matches("[0-9]{1,32}") ? uid : "0";
    }

    public static String playerLabel(String nick, String id, boolean showNick, boolean showId) {
        List<String> parts = new ArrayList<>(2);
        if (showNick && nick != null && !nick.isBlank()) parts.add(nick);
        if (showId) parts.add("UID " + resolveUid(id, null));
        return String.join(" • ", parts);
    }

    public static String[] presenceLines(String mode, String identity, String server, String brand) {
        String player = identity.isEmpty() ? brand : identity;
        return switch (mode) {
            case "Player First" -> new String[]{player, server};
            case "Minimal" -> new String[]{server, identity.isEmpty() ? null : identity};
            default -> new String[]{server, player};
        };
    }

    static boolean rejectedLogo(String payload, String nonce) {
        try {
            var root = com.google.gson.JsonParser.parseString(payload).getAsJsonObject();
            if (!root.has("nonce") || !nonce.equals(root.get("nonce").getAsString())) return false;
            if (root.has("evt") && !root.get("evt").isJsonNull() && "ERROR".equals(root.get("evt").getAsString())) return true;
            if (!root.has("data") || !root.get("data").isJsonObject()) return false;
            var data = root.getAsJsonObject("data");
            if (!data.has("type") && !data.has("assets")) return false;
            if (!data.has("assets") || !data.get("assets").isJsonObject()) return true;
            var image = data.getAsJsonObject("assets").get("large_image");
            return image == null || image.isJsonNull() || image.getAsString().isBlank();
        } catch (RuntimeException malformed) {
            return false;
        }
    }

    public static String resolveServerLabel(boolean inWorld, boolean showServer, boolean singleplayer, String serverIp) {
        if (!inWorld) {
            return "В главном меню";
        }
        if (!showServer) {
            return "В игре";
        }
        if (singleplayer) {
            return "Одиночная игра";
        }
        if (serverIp != null && !serverIp.isBlank()) {
            String cleanIp = serverIp.trim();
            if (cleanIp.endsWith(":25565") && cleanIp.length() > 6) {
                cleanIp = cleanIp.substring(0, cleanIp.length() - 6);
            }
            return "Сервер: " + cleanIp;
        }
        return "Мультиплеер";
    }

    private static IpcTransport openDiscordTransport() {
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        if (os.contains("win")) {
            for (int i = 0; i < 10; i++) {
                String path = "\\\\.\\pipe\\discord-ipc-" + i;
                try {
                    return new WindowsPipeTransport(new RandomAccessFile(path, "rw"));
                } catch (IOException ignored) {
                }
            }
            return null;
        }
        for (Path sockPath : resolveUnixSocketCandidates(System.getenv())) {
            if (!Files.exists(sockPath)) {
                continue;
            }
            try {
                SocketChannel ch = SocketChannel.open(StandardProtocolFamily.UNIX);
                ch.connect(UnixDomainSocketAddress.of(sockPath));
                return new UnixSocketTransport(ch);
            } catch (IOException ignored) {
            }
        }
        return null;
    }

    public static List<Path> resolveUnixSocketCandidates(Map<String, String> env) {
        Set<Path> dirs = new LinkedHashSet<>();
        if (env != null) {
            String xdg = env.get("XDG_RUNTIME_DIR");
            if (xdg != null && !xdg.isBlank()) {
                Path xdgDir = Path.of(xdg.trim());
                dirs.add(xdgDir);
                dirs.add(xdgDir.resolve("app/com.discordapp.Discord"));
                dirs.add(xdgDir.resolve("snap.discord"));
            }
            for (String var : new String[]{"TMPDIR", "TMP", "TEMP"}) {
                String v = env.get(var);
                if (v != null && !v.isBlank()) {
                    dirs.add(Path.of(v.trim()));
                }
            }
        }
        dirs.add(Path.of("/tmp"));

        List<Path> out = new ArrayList<>(dirs.size() * 10);
        for (Path dir : dirs) {
            for (int i = 0; i < 10; i++) {
                out.add(dir.resolve("discord-ipc-" + i));
            }
        }
        return List.copyOf(out);
    }

    public static int[] decodeIpcHeader(byte[] header8) {
        if (header8 == null || header8.length < 8) {
            throw new IllegalArgumentException("IPC header must be 8 bytes");
        }
        ByteBuffer buf = ByteBuffer.wrap(header8, 0, 8).order(ByteOrder.LITTLE_ENDIAN);
        int opcode = buf.getInt();
        int length = buf.getInt();
        return new int[]{opcode, length};
    }

    private static IpcFrame readIpcFrame(IpcTransport t) throws IOException {
        byte[] header = new byte[8];
        t.readFully(header);
        int[] parsed = decodeIpcHeader(header);
        int opcode = parsed[0];
        int length = parsed[1];
        if (length < 0 || length > MAX_IPC_FRAME_BYTES) {
            throw new IOException("Invalid IPC frame length: " + length);
        }
        byte[] body = new byte[length];
        if (length > 0) {
            t.readFully(body);
        }
        return new IpcFrame(opcode, new String(body, StandardCharsets.UTF_8));
    }

    public static JsonObject buildActivityPayload(
            long pid,
            String details,
            String state,
            long startEpochSec,
            boolean includeTimer,
            String nonce
    ) {
        return buildActivityPayload(pid, details, state, startEpochSec, includeTimer, null, null, null, null, nonce);
    }

    public static JsonObject buildActivityPayload(
            long pid,
            String details,
            String state,
            long startEpochSec,
            boolean includeTimer,
            String largeImage,
            String largeText,
            String smallImage,
            String smallText,
            String nonce
    ) {
        JsonObject root = new JsonObject();
        root.addProperty("cmd", "SET_ACTIVITY");
        root.addProperty("nonce", nonce);

        JsonObject args = new JsonObject();
        args.addProperty("pid", pid);

        if (details != null || state != null) {
            JsonObject activity = new JsonObject();
            activity.addProperty("name", ACTIVITY_NAME);
            activity.addProperty("type", 0);

            String clampedDetails = clampDiscordString(details);
            if (clampedDetails != null) {
                activity.addProperty("details", clampedDetails);
            }
            String clampedState = clampDiscordString(state);
            if (clampedState != null) {
                activity.addProperty("state", clampedState);
            }
            if (includeTimer && startEpochSec > 0L) {
                JsonObject timestamps = new JsonObject();
                timestamps.addProperty("start", startEpochSec);
                activity.add("timestamps", timestamps);
            }

            JsonObject assets = new JsonObject();
            boolean hasLarge = largeImage != null && !largeImage.isBlank();
            if (hasLarge) {
                assets.addProperty("large_image", largeImage);
                String resolvedLargeText = clampDiscordString(
                        (largeText != null && !largeText.isBlank()) ? largeText : ACTIVITY_NAME + " • Material You"
                );
                if (resolvedLargeText != null) {
                    assets.addProperty("large_text", resolvedLargeText);
                }
            }
            if (smallImage != null && !smallImage.isBlank()) {
                assets.addProperty("small_image", smallImage);
                String clampedSmall = clampDiscordString(smallText);
                if (clampedSmall != null) {
                    assets.addProperty("small_text", clampedSmall);
                }
            }
            if (assets.size() > 0) {
                activity.add("assets", assets);
            }
            args.add("activity", activity);
        } else {
            args.add("activity", com.google.gson.JsonNull.INSTANCE);
        }

        root.add("args", args);
        return root;
    }

    private static String clampDiscordString(String s) {
        if (s == null) {
            return null;
        }
        String trimmed = s.trim();
        if (trimmed.length() < 2) {
            return null;
        }
        return trimmed.length() > 128 ? trimmed.substring(0, 128) : trimmed;
    }

    public static byte[] encodeIpcFrame(int opcode, String jsonPayload) {
        byte[] payloadBytes = jsonPayload.getBytes(StandardCharsets.UTF_8);
        ByteBuffer header = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN);
        header.putInt(opcode);
        header.putInt(payloadBytes.length);

        ByteArrayOutputStream out = new ByteArrayOutputStream(8 + payloadBytes.length);
        out.writeBytes(header.array());
        out.writeBytes(payloadBytes);
        return out.toByteArray();
    }

    public boolean handleChatCommand(String raw) {
        if (raw == null) {
            return false;
        }
        String trimmed = raw.trim();
        String lower = trimmed.toLowerCase(Locale.ROOT);
        if (!lower.equals(".rpc") && !lower.startsWith(".rpc ")) {
            return false;
        }
        String[] parts = trimmed.split("\\s+");
        if (parts.length < 2) {
            sendLocal("§b[WorkutaDLC RPC]§r Команды: §e.rpc status §7| §eid <appId> §7| §elogo <https://…> §7| §ereset §7| §ereconnect");
            return true;
        }
        String sub = parts[1].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "status" -> {
                String themeName = M3ThemeManager.getInstance().getActiveThemeDisplayName();
                sendLocal("§b[WorkutaDLC RPC]§r Статус: §f" + connectionStatus
                        + " §7| ID: §f" + getEffectiveClientId()
                        + " §7| Тема: §f" + themeName);
                PresenceSnapshot preview = capturePresenceSnapshotOnClientThread(Minecraft.getInstance());
                sendLocal("§b[WorkutaDLC RPC]§r " + preview.details() + (preview.state() == null ? "" : " §7| §f" + preview.state()));
            }
            case "logo" -> {
                if (parts.length != 3 || !setLogoAsset(parts[2].equalsIgnoreCase("reset") ? LOGO_KEY : parts[2])) {
                    sendLocal("§e.rpc logo <HTTPS-ссылка или ключ картинки> §7/ §e.rpc logo reset");
                } else {
                    clientLogo.setValue(true);
                    PulseConfig.getInstance().save();
                    sendLocal("§a[WorkutaDLC RPC]§r Настройка логотипа сохранена.");
                }
            }
            case "id" -> {
                if (parts.length < 3) {
                    sendLocal("§c[WorkutaDLC RPC]§r Укажи Application ID: §e.rpc id <17-22 цифры>");
                } else if (setCustomClientId(parts[2])) {
                    PulseConfig.getInstance().save();
                    sendLocal("§a[WorkutaDLC RPC]§r Client ID установлен: §f" + getEffectiveClientId());
                } else {
                    sendLocal("§c[WorkutaDLC RPC]§r Некорректный ID (нужно 17-22 цифры).");
                }
            }
            case "reset" -> {
                setCustomClientId("");
                PulseConfig.getInstance().save();
                sendLocal("§a[WorkutaDLC RPC]§r Client ID сброшен на стандартный: §f" + DEFAULT_CLIENT_ID);
            }
            case "reconnect" -> {
                if (isEnabled()) {
                    reconnect();
                    sendLocal("§a[WorkutaDLC RPC]§r Переподключение к Discord IPC...");
                } else {
                    sendLocal("§e[WorkutaDLC RPC]§r Сначала включи модуль DiscordRPC.");
                }
            }
            default -> sendLocal("§b[WorkutaDLC RPC]§r Команды: §e.rpc status §7| §eid <appId> §7| §elogo <https://…> §7| §ereset §7| §ereconnect");
        }
        return true;
    }

    private static void sendLocal(String msg) {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.player != null) {
            mc.player.sendSystemMessage(Component.literal(msg));
        }
    }
}
