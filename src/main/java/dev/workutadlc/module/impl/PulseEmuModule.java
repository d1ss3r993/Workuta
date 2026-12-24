package dev.workutadlc.module.impl;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.Blaze3D;
import dev.workutadlc.bind.Bind;
import dev.workutadlc.module.Category;
import dev.workutadlc.module.Module;
import dev.workutadlc.module.ModuleTier;
import dev.workutadlc.module.setting.BooleanSetting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.WebSocket;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

/**
 * Port of Dimasik's PulseEmu module.
 *
 * <p>Integrates with the Pulse Cosmetics service (pulsevisuals.pro): performs device-code sign-in,
 * keeps a websocket connection to the primary/backup Pulse cosmetics endpoints and publishes the
 * current tab player list. Other Pulse users then render the badge/cosmetics for listed players.
 * Also performs automatic list-format/server-format probing when the server reports resync
 * mismatches, and requests targeted resyncs via a 1-second rate-limited message.</p>
 */
public final class PulseEmuModule extends Module {
    private static final String API_BASE = "https://api.pulsevisuals.pro";
    private static final String ORIGIN = "https://pulsevisuals.pro";
    private static final String USER_AGENT = "PulseCosmetics/0.1.0";
    private static final String PROTOCOL_VERSION = "0.1.0";
    private static final String[] WS_ENDPOINTS = {
            "wss://cosmetics.pulsevisuals.pro/ws",
            "wss://cosmetics-eu.pulsevisuals.pro/ws"
    };

    private static final String AUTH_DIR = "WorkutaDLC";
    private static final String LEGACY_AUTH_DIR = "Dimasik";
    private static final String AUTH_FILE = "pulse-auth.json";

    private static final String CHAT_PREFIX = "[PulseEmu] ";
    private static final String DEFAULT_STATUS = "Not signed in";

    private static final int MAX_PLAYERS = 1024;
    private static final int MAX_RESPONSE_CHARS = 1024 * 1024;
    private static final int DEBUG_TEXT_LIMIT = 120;

    private static final long CONNECT_TIMEOUT_SECONDS = 8L;
    private static final long HTTP_TIMEOUT_SECONDS = 10L;
    private static final long RETRY_DELAY_MS = 2000L;
    private static final long HEARTBEAT_INTERVAL_MS = 15000L;
    private static final long FAILOVER_DELAY_MS = 15000L;
    private static final long RESYNC_MIN_INTERVAL_MS = 1000L;
    private static final long DEVICE_POLL_INTERVAL_MS = 2000L;
    private static final long DEVICE_CODE_TTL_MS = 180000L;

    private final BooleanSetting signIn = addSetting(new BooleanSetting(
            "Sign in to Pulse",
            "Starts Pulse device sign-in and opens the confirmation page in your browser",
            false
    ));
    private final BooleanSetting signOut = addSetting(new BooleanSetting(
            "Sign out of Pulse",
            "Deletes the saved Pulse token and disconnects from the service",
            false
    ));

    private volatile String token = "";
    private volatile long authGeneration;
    private volatile boolean authPending;
    private volatile String lastChatMessage = DEFAULT_STATUS;

    private final Set<String> pulsePlayers = ConcurrentHashMap.newKeySet();
    private final Set<String> vanishedPlayers = new HashSet<>();

    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(CONNECT_TIMEOUT_SECONDS))
            .build();

    private volatile WebSocket webSocket;
    private volatile boolean connecting;
    private volatile boolean ready;
    private volatile long connectionGeneration;
    private volatile String lastSessionKey = "";
    private volatile long nextConnectAt;
    private volatile long nextHeartbeatAt;
    private CompletableFuture<?> sendChain = CompletableFuture.completedFuture(null);

    private volatile int tabEpoch;
    private volatile int endpointIndex;
    private volatile long lastResyncRequestAt;

    /** 0 = plain names, 1 = lowercase names, 2 = {"nick","uuid"} objects. */
    private volatile int listStyle;
    /** 0 = raw server ip, 1 = lowercase without port, 2 = lowercase with port. */
    private volatile int serverVariant;
    private volatile int savedListStyle;
    private volatile int savedServerVariant;

    private volatile boolean needResyncPrev;
    private volatile boolean formatSearchExhausted;
    private volatile boolean serverVariantSwitched;

    public PulseEmuModule() {
        super("pulse_emu", "PulseEmu",
                "Shows a badge for players confirmed by the Pulse service",
                Category.MISC, Bind.NONE, false, ModuleTier.LEGIT);
    }

    @Override
    protected void onEnable() {
        try {
            Path existing = findAuthFileForRead();
            if (existing != null && Files.isRegularFile(existing)) {
                JsonObject root = JsonParser.parseString(Files.readString(existing)).getAsJsonObject();
                if (root.has("token") && root.get("token").isJsonPrimitive()) {
                    token = root.get("token").getAsString();
                }
            }
        } catch (Exception e) {
            token = "";
        }

        if (token.isBlank()) {
            startDeviceSignIn();
        } else {
            notifyChat("Token loaded. Waiting for server connection.");
        }
    }

    @Override
    protected void onDisable() {
        authGeneration++;
        authPending = false;
        disconnectWebSocket();
    }

    @Override
    public void onTick(Minecraft mc) {
        if (mc == null) {
            return;
        }

        if (signIn.get()) {
            signIn.setValue(false);
            startDeviceSignIn();
        }

        if (signOut.get()) {
            signOut.setValue(false);
            authGeneration++;
            authPending = false;
            token = "";
            disconnectWebSocket();
            try {
                Files.deleteIfExists(authFilePath());
                Files.deleteIfExists(legacyAuthFilePath());
            } catch (Exception e) {
                notifyChat("Failed to delete the saved token.");
            }
            notifyChat("Signed out of Pulse.");
        }

        if (token.isBlank()) {
            return;
        }

        if (mc.player != null && mc.getConnection() != null && mc.getCurrentServer() != null) {
            String nick = mc.player.getGameProfile().name();
            String rawIp = mc.getCurrentServer().ip;
            String server = switch (serverVariant) {
                case 1 -> rawIp.toLowerCase(Locale.ROOT).replaceFirst(":\\d+$", "");
                case 2 -> rawIp.toLowerCase(Locale.ROOT);
                default -> rawIp;
            };

            String sessionKey = nick + "\n" + server + "\n" + serverVariant;
            if (!lastSessionKey.equals(sessionKey)) {
                disconnectWebSocket();
                lastSessionKey = sessionKey;
                nextConnectAt = 0L;
                tabEpoch = 0;
                if (!serverVariantSwitched) {
                    listStyle = savedListStyle;
                    serverVariant = savedServerVariant;
                }
                serverVariantSwitched = false;
            }

            long now = System.currentTimeMillis();
            if (now >= nextConnectAt) {
                nextConnectAt = now + RETRY_DELAY_MS;
                WebSocket ws = webSocket;
                if (ws == null) {
                    if (!connecting) {
                        connectWebSocket(nick, server);
                    }
                } else if (ready) {
                    checkVanished(mc);

                    if (now >= nextHeartbeatAt) {
                        nextHeartbeatAt = now + HEARTBEAT_INTERVAL_MS;
                        JsonObject heartbeat = new JsonObject();
                        heartbeat.addProperty("t", "hb");
                        sendJson(ws, heartbeat, connectionGeneration);
                    }

                    JsonObject tab = new JsonObject();
                    tab.addProperty("t", "tab");
                    tab.addProperty("epoch", ++tabEpoch);
                    JsonArray players = new JsonArray();
                    int count = 0;
                    for (PlayerInfo info : mc.getConnection().getListedOnlinePlayers()) {
                        if (count >= MAX_PLAYERS) {
                            break;
                        }
                        String playerName = info.getProfile().name();
                        switch (listStyle) {
                            case 1 -> players.add(playerName.toLowerCase(Locale.ROOT));
                            case 2 -> {
                                JsonObject entry = new JsonObject();
                                entry.addProperty("nick", playerName);
                                entry.addProperty("uuid", info.getProfile().id().toString());
                                players.add(entry);
                            }
                            default -> players.add(playerName);
                        }
                        count++;
                    }
                    tab.add("players", players);

                    if (tabEpoch == 1) {
                        notifyChat("[debug] sent tab, style " + listStyle
                                + ", server variant " + serverVariant + ", players " + count);
                    }

                    sendJson(ws, tab, connectionGeneration);
                }
            }
        } else {
            if (!lastSessionKey.isEmpty() || connecting) {
                disconnectWebSocket();
            }
            if (mc.player != null && mc.getCurrentServer() == null) {
                notifyChat("Signed in. To check badges, join a multiplayer server.");
            }
        }
    }

    /**
     * Returns the live set of lowercase nicknames currently confirmed as Pulse users.
     */
    public Set<String> getPulsePlayers() {
        return pulsePlayers;
    }

    /**
     * Returns true while enabled, connected to the Pulse service and the given player is listed.
     */
    public boolean isPulsePlayer(Player player) {
        return isEnabled() && ready && player != null
                && pulsePlayers.contains(player.getGameProfile().name().toLowerCase(Locale.ROOT));
    }

    // ---------------------------------------------------------------------------------------------
    // Device-code authentication
    // ---------------------------------------------------------------------------------------------

    private synchronized void startDeviceSignIn() {
        if (authPending) {
            return;
        }
        authPending = true;
        long generation = ++authGeneration;
        String state = UUID.randomUUID().toString();
        notifyChat("Requesting Pulse sign-in...");

        httpGetJson("/api/auth/device/init?state=" + state + "&scope=cosmetics").whenComplete((response, error) -> {
            if (generation != authGeneration) {
                return;
            }
            if (error != null || response == null
                    || (response.has("success") && !response.get("success").getAsBoolean())) {
                authPending = false;
                notifyChat("Failed to start sign-in. Try again via the \"Sign in to Pulse\" setting.");
                return;
            }

            Minecraft.getInstance().execute(() -> {
                if (generation != authGeneration) {
                    return;
                }
                try {
                    Blaze3D.openUri(URI.create("https://pulsevisuals.pro/auth/device?state=" + state));
                } catch (Exception e) {
                    authPending = false;
                    notifyChat("Failed to open the browser.");
                }
            });

            notifyChat("Confirm sign-in on the opened Pulse page.");
            pollDeviceSignIn(state, generation, System.currentTimeMillis() + DEVICE_CODE_TTL_MS);
        });
    }

    private void pollDeviceSignIn(String state, long generation, long deadline) {
        CompletableFuture.delayedExecutor(DEVICE_POLL_INTERVAL_MS, TimeUnit.MILLISECONDS).execute(() -> {
            if (generation != authGeneration || !authPending) {
                return;
            }
            if (System.currentTimeMillis() >= deadline) {
                authPending = false;
                notifyChat("Sign-in confirmation timed out.");
                return;
            }

            httpGetJson("/api/auth/device/poll?state=" + state).whenComplete((response, error) -> {
                if (generation != authGeneration) {
                    return;
                }
                if (error != null || response == null) {
                    pollDeviceSignIn(state, generation, deadline);
                    return;
                }

                String status = response.has("status") ? response.get("status").getAsString() : "";
                if ("cancelled".equals(status)) {
                    authPending = false;
                    notifyChat("Sign-in cancelled.");
                } else if (!"confirmed".equals(status)) {
                    pollDeviceSignIn(state, generation, deadline);
                } else if (response.has("token")
                        && response.get("token").isJsonPrimitive()
                        && !response.get("token").getAsString().isBlank()) {
                    token = response.get("token").getAsString();
                    authPending = false;
                    try {
                        Path path = authFilePath();
                        Files.createDirectories(path.getParent());
                        JsonObject saved = new JsonObject();
                        saved.addProperty("token", token);
                        Files.writeString(path, saved.toString());
                    } catch (Exception e) {
                        notifyChat("Signed in, but failed to save the token.");
                    }
                    Minecraft.getInstance().execute(() -> {
                        disconnectWebSocket();
                        nextConnectAt = 0L;
                        notifyChat("Signed in. Waiting to join a multiplayer server.");
                    });
                } else {
                    authPending = false;
                    notifyChat("The service confirmed sign-in but did not return a token.");
                }
            });
        });
    }

    private CompletableFuture<JsonObject> httpGetJson(String path) {
        HttpRequest request = HttpRequest.newBuilder(URI.create(API_BASE + path))
                .timeout(Duration.ofSeconds(HTTP_TIMEOUT_SECONDS))
                .header("User-Agent", USER_AGENT)
                .GET()
                .build();
        return http.sendAsync(request, HttpResponse.BodyHandlers.ofString()).thenApply(response -> {
            if (response.statusCode() != 200) {
                throw new IllegalStateException("HTTP " + response.statusCode());
            }
            return JsonParser.parseString(response.body()).getAsJsonObject();
        });
    }

    private static Path authFilePath() {
        return Minecraft.getInstance().gameDirectory.toPath().resolve(AUTH_DIR).resolve(AUTH_FILE);
    }

    private static Path legacyAuthFilePath() {
        return Minecraft.getInstance().gameDirectory.toPath().resolve(LEGACY_AUTH_DIR).resolve(AUTH_FILE);
    }

    private static Path findAuthFileForRead() {
        Path current = authFilePath();
        if (Files.isRegularFile(current)) {
            return current;
        }
        Path legacy = legacyAuthFilePath();
        return Files.isRegularFile(legacy) ? legacy : null;
    }

    // ---------------------------------------------------------------------------------------------
    // WebSocket connection
    // ---------------------------------------------------------------------------------------------

    private void connectWebSocket(final String nick, final String server) {
        connecting = true;
        notifyChat("Connecting to Pulse via the "
                + (endpointIndex == 0 ? "primary" : "backup") + " address...");
        final long generation = connectionGeneration;

        http.newWebSocketBuilder()
                .connectTimeout(Duration.ofSeconds(CONNECT_TIMEOUT_SECONDS))
                .header("Origin", ORIGIN)
                .header("User-Agent", USER_AGENT)
                .header("Authorization", "Bearer " + token)
                .buildAsync(URI.create(WS_ENDPOINTS[endpointIndex]), new WebSocket.Listener() {
                    private final StringBuilder textBuffer = new StringBuilder();

                    @Override
                    public CompletionStage<?> onClose(WebSocket ws, int statusCode, String reason) {
                        onConnectionFailure(generation, "connection closed, code " + statusCode);
                        return null;
                    }

                    private CompletionStage<?> handleText(WebSocket ws, String text, boolean last) {
                        if (generation != connectionGeneration) {
                            ws.abort();
                            return null;
                        }
                        if (textBuffer.length() + text.length() > MAX_RESPONSE_CHARS) {
                            onConnectionFailure(generation, "service response too large");
                            return null;
                        }
                        textBuffer.append(text);
                        if (last) {
                            try {
                                handleIncomingMessage(
                                        JsonParser.parseString(textBuffer.toString()).getAsJsonObject(),
                                        generation
                                );
                            } catch (RuntimeException e) {
                                onConnectionFailure(generation, "response error: " + errorMessage(e));
                            }
                            textBuffer.setLength(0);
                        }
                        ws.request(1L);
                        return null;
                    }

                    @Override
                    public CompletionStage<?> onText(WebSocket ws, CharSequence data, boolean last) {
                        return handleText(ws, data.toString(), last);
                    }

                    @Override
                    public CompletionStage<?> onBinary(WebSocket ws, ByteBuffer data, boolean last) {
                        return handleText(ws, StandardCharsets.UTF_8.decode(data).toString(), last);
                    }

                    @Override
                    public void onError(WebSocket ws, Throwable error) {
                        onConnectionFailure(generation, errorMessage(error));
                    }

                    @Override
                    public void onOpen(WebSocket ws) {
                        synchronized (PulseEmuModule.this) {
                            if (generation != connectionGeneration || !isEnabled()) {
                                ws.abort();
                                return;
                            }
                            webSocket = ws;
                            connecting = false;
                        }

                        JsonObject hello = new JsonObject();
                        hello.addProperty("t", "hello");
                        hello.addProperty("v", PROTOCOL_VERSION);
                        hello.addProperty("nick", nick);
                        hello.addProperty("token", token);

                        JsonObject serverInfo = new JsonObject();
                        serverInfo.addProperty("t", "server");
                        serverInfo.addProperty("server", server);
                        serverInfo.addProperty("nick", nick);

                        sendJson(ws, hello, generation);
                        sendJson(ws, serverInfo, generation);
                        ws.request(1L);
                    }
                })
                .exceptionally(error -> {
                    onConnectionFailure(generation, errorMessage(error));
                    return null;
                });
    }

    private synchronized void sendJson(WebSocket ws, JsonObject payload, long generation) {
        if (ws == null) {
            return;
        }
        sendChain = sendChain.<Object>handle((ignored, error) -> null)
                .thenCompose(ignored -> generation != connectionGeneration
                        ? CompletableFuture.<WebSocket>completedFuture(ws)
                        : ws.sendText(payload.toString(), true))
                .whenComplete((ignored, error) -> {
                    if (error != null) {
                        onConnectionFailure(generation, "send: " + errorMessage(error));
                    }
                });
    }

    private synchronized void onConnectionFailure(long generation, String reason) {
        if (generation != connectionGeneration) {
            return;
        }
        WebSocket ws = webSocket;
        webSocket = null;
        connecting = false;
        ready = false;
        pulsePlayers.clear();
        connectionGeneration++;
        endpointIndex = (endpointIndex + 1) % WS_ENDPOINTS.length;
        nextConnectAt = System.currentTimeMillis() + FAILOVER_DELAY_MS;
        if (ws != null) {
            ws.abort();
        }
        notifyChat("Pulse: " + reason + ". Trying the "
                + (endpointIndex == 0 ? "primary" : "backup") + " address in 15 seconds.");
    }

    private synchronized void disconnectWebSocket() {
        connectionGeneration++;
        WebSocket ws = webSocket;
        webSocket = null;
        ready = false;
        connecting = false;
        lastSessionKey = "";
        pulsePlayers.clear();
        needResyncPrev = false;
        if (ws != null) {
            ws.abort();
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Protocol messages
    // ---------------------------------------------------------------------------------------------

    private synchronized void handleIncomingMessage(JsonObject json, long generation) {
        if (generation != connectionGeneration) {
            return;
        }
        if (!json.has("t")) {
            notifyChat("[debug] packet without type: " + truncate(json.toString()));
        } else if (!json.get("t").getAsString().equals("batch")) {
            handleServiceMessage(json, generation);
        } else if (json.has("e") && json.get("e").isJsonArray()) {
            for (JsonElement element : json.getAsJsonArray("e")) {
                if (element.isJsonObject()) {
                    handleServiceMessage(element.getAsJsonObject(), generation);
                }
            }
        }
    }

    private synchronized void handleServiceMessage(JsonObject message, long generation) {
        if (!message.has("t")) {
            notifyChat("[debug] packet without type: " + truncate(message.toString()));
            return;
        }

        if (message.has("needResync") && message.get("needResync").getAsBoolean()) {
            long now = System.currentTimeMillis();
            if (now - lastResyncRequestAt >= RESYNC_MIN_INTERVAL_MS) {
                lastResyncRequestAt = now;
                nextConnectAt = 0L;
                JsonObject resync = new JsonObject();
                resync.addProperty("t", "resync");
                resync.addProperty("epoch", tabEpoch);
                sendJson(webSocket, resync, generation);
            }
        }

        String type = message.get("t").getAsString();
        switch (type) {
            case "hello_ok" -> {
                ready = true;
                endpointIndex = 0;
                serverVariantSwitched = false;
                notifyChat("Pulse service connected. Waiting for player list.");
            }
            case "hb_ok" -> {
                boolean needResync = message.has("needResync") && message.get("needResync").getAsBoolean();
                if (needResync && needResyncPrev && pulsePlayers.isEmpty() && !formatSearchExhausted) {
                    if (listStyle < 2) {
                        listStyle++;
                        tabEpoch = 0;
                        notifyChat("[debug] mismatch - changing list format, style " + listStyle);
                    } else if (serverVariant < 2) {
                        serverVariant++;
                        listStyle = 0;
                        tabEpoch = 0;
                        serverVariantSwitched = true;
                        notifyChat("[debug] list formats exhausted - changing server address format, variant "
                                + serverVariant);
                    } else {
                        formatSearchExhausted = true;
                        listStyle = savedListStyle;
                        serverVariant = savedServerVariant;
                        serverVariantSwitched = true;
                        notifyChat("[debug] format search finished - returning to the remembered working format");
                    }
                }
                needResyncPrev = needResync;
            }
            case "tab_ok" -> {
                // Tab list accepted.
            }
            case "bulk_sync" -> {
                if (!message.has("players") || !message.get("players").isJsonArray()) {
                    notifyChat("[debug] bulk_sync without players array: " + truncate(message.toString()));
                    return;
                }

                HashSet<String> incoming = new HashSet<>();
                for (JsonElement element : message.getAsJsonArray("players")) {
                    if (element.isJsonPrimitive()) {
                        incoming.add(element.getAsString().toLowerCase(Locale.ROOT));
                    } else if (element.isJsonObject()) {
                        JsonObject entry = element.getAsJsonObject();
                        String name = null;
                        for (String key : List.of("nick", "name", "username", "player")) {
                            if (entry.has(key) && !entry.get(key).isJsonNull()) {
                                String candidate = entry.get(key).getAsString();
                                if (!candidate.isBlank()) {
                                    name = candidate;
                                    break;
                                }
                            }
                        }
                        if (name != null) {
                            incoming.add(name.toLowerCase(Locale.ROOT));
                        }
                    }
                }

                boolean changed = !incoming.equals(pulsePlayers);
                pulsePlayers.clear();
                pulsePlayers.addAll(incoming);
                savedListStyle = listStyle;
                savedServerVariant = serverVariant;
                if (changed) {
                    notifyChat("Pulse list (" + incoming.size() + "): "
                            + truncate(String.join(", ", incoming)));
                }
            }
            case "joined" -> {
                if (message.has("nick")) {
                    pulsePlayers.add(message.get("nick").getAsString().toLowerCase(Locale.ROOT));
                }
            }
            case "left" -> {
                if (message.has("nick")) {
                    pulsePlayers.remove(message.get("nick").getAsString().toLowerCase(Locale.ROOT));
                }
            }
            case "resync", "needResync" -> {
                pulsePlayers.clear();
                nextConnectAt = 0L;
            }
            case "error", "bye" -> onConnectionFailure(generation, "service rejected the connection"
                    + (message.has("reason") ? ": " + message.get("reason").getAsString() : ""));
            default -> notifyChat("[debug] server sent type '" + message.get("t").getAsString()
                    + "': " + truncate(message.toString()));
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Vanish detection and helpers
    // ---------------------------------------------------------------------------------------------

    private void checkVanished(Minecraft mc) {
        if (mc.player != null && mc.getConnection() != null && !pulsePlayers.isEmpty()) {
            HashSet<String> listed = new HashSet<>();
            for (PlayerInfo info : mc.getConnection().getListedOnlinePlayers()) {
                listed.add(info.getProfile().name().toLowerCase(Locale.ROOT));
            }

            vanishedPlayers.removeIf(name -> !pulsePlayers.contains(name));

            for (String name : pulsePlayers) {
                boolean missing = !listed.contains(name);
                if (missing && vanishedPlayers.add(name)) {
                    notifyChat("Vanished (Pulse): " + name);
                }
                if (!missing) {
                    vanishedPlayers.remove(name);
                }
            }
        } else {
            vanishedPlayers.clear();
        }
    }

    private synchronized void notifyChat(String message) {
        if (message.equals(lastChatMessage)) {
            return;
        }
        lastChatMessage = message;
        if (!shouldShowChat()) {
            return;
        }
        Minecraft.getInstance().execute(() -> {
            Minecraft mc = Minecraft.getInstance();
            if (mc.player != null && mc.gui != null && mc.gui.hud != null && mc.gui.hud.getChat() != null) {
                mc.gui.hud.getChat().addClientSystemMessage(Component.literal(CHAT_PREFIX + message));
            }
        });
    }

    /**
     * Dimasik only printed service feedback for Pulse ADMIN profiles or whenever the game ran from
     * a dev workspace. WorkutaDLC is a private single-operator build with no Pulse admin identity,
     * so the gate is treated as satisfied and feedback is always shown.
     */
    private static boolean shouldShowChat() {
        return true;
    }

    private static String truncate(String value) {
        return value.length() > DEBUG_TEXT_LIMIT ? value.substring(0, DEBUG_TEXT_LIMIT - 3) + "..." : value;
    }

    private static String errorMessage(Throwable throwable) {
        Throwable cause = throwable;
        while (cause.getCause() != null) {
            cause = cause.getCause();
        }
        String simpleName = cause.getClass().getSimpleName();
        String message = cause.getMessage();
        if (message != null && !message.isBlank()) {
            if (message.length() > DEBUG_TEXT_LIMIT) {
                message = message.substring(0, DEBUG_TEXT_LIMIT);
            }
            return simpleName + ": " + message.replace('\n', ' ').replace('\r', ' ');
        }
        return simpleName;
    }
}
