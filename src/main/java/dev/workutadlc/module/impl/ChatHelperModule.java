package dev.workutadlc.module.impl;

import dev.workutadlc.bind.Bind;
import dev.workutadlc.friend.FriendManager;
import dev.workutadlc.module.Category;
import dev.workutadlc.module.Module;
import dev.workutadlc.module.ModuleManager;
import dev.workutadlc.module.setting.BooleanSetting;
import dev.workutadlc.render.ColorUtil;
import dev.workutadlc.render.PulseDrawContext;
import dev.workutadlc.render.WorldProjection;
import dev.workutadlc.theme.M3ColorScheme;
import dev.workutadlc.theme.M3ThemeManager;
import dev.workutadlc.util.HealthResolver;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.scores.DisplaySlot;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.PlayerScoreEntry;
import net.minecraft.world.scores.Scoreboard;
import org.joml.Matrix4f;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Misc module (Chat Helper): ah me, pay full, Телепорт к пати, Больше истории чата, GPS координаты.
 */
public final class ChatHelperModule extends Module {
    private static final Pattern BALANCE_PATTERN = Pattern.compile(
            "(?iu)(?:баланс|balance|bal|монет|money|coins|\\$)[\\s:]*([0-9][0-9.,_\\s]{0,14})(k|к|m|м)?|\\$?([0-9][0-9.,_]{1,14})(k|к|m|м)?\\s*(?:\\$|монет|coins)"
    );
    private static final Pattern SPACE_MERGE_CHECK = Pattern.compile("\\d\\s+\\d");
    private static final Pattern MULTI_DOT_THOUSANDS = Pattern.compile("^\\d{1,3}(?:\\.\\d{3})+$");
    private static final Pattern COORDS_LABEL_PATTERN = Pattern.compile(
            "(?i)x\\s*[:=]?\\s*(-?\\d{1,6})\\s*[,;\\s]+(?:y\\s*[:=]?\\s*(-?\\d{1,4})\\s*[,;\\s]+)?z\\s*[:=]?\\s*(-?\\d{1,6})"
    );
    private static final Pattern COORDS_TRIPLE_PATTERN = Pattern.compile(
            "(?<![\\w.-])(-?\\d{1,6})\\s+\\s*(-?\\d{1,3})\\s+(-?\\d{1,6})(?![\\w.-])"
    );

    private final BooleanSetting ahMe = addSetting(new BooleanSetting(
            "ah me", "Rewrite /ah me into /ah <your nick>", true
    ));
    private final BooleanSetting payFull = addSetting(new BooleanSetting(
            "pay full", "Rewrite /pay <nick> full into your tracked balance", true
    ));
    private final BooleanSetting partyTp = addSetting(new BooleanSetting(
            "Телепорт к пати", "Auto-accept friend/party teleport & /ptp shortcut", true
    ));
    private final BooleanSetting moreHistory = addSetting(new BooleanSetting(
            "Больше истории чата", "Expand chat history limit from 100 to 1000 lines", true
    ));
    private final BooleanSetting gpsCoords = addSetting(new BooleanSetting(
            "GPS координаты", "Auto-detect coordinates in chat & show 3D GPS marker (.gps)", true
    ));

    private long lastKnownBalance = -1L;
    private long lastAutoAcceptMs = 0L;
    private Vec3 gpsTarget;
    private String gpsLabel = "";
    private boolean gpsManual = false;
    private ClientLevel lastLevel = null;

    public ChatHelperModule() {
        super("chat_helper", "Chat Helper", "ah me, pay full, party TP, 1000-line chat history & GPS waypoint",
                Category.MISC, Bind.NONE, false);
    }

    public boolean isMoreHistoryEnabled() {
        return isEnabled() && moreHistory.get();
    }

    public static String rewriteCommandPure(
            String command,
            String playerName,
            long knownBalance,
            boolean ahMeOn,
            boolean payFullOn
    ) {
        if (command == null) {
            return null;
        }
        String trimmed = command.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        String[] parts = trimmed.split("\\s+");

        if (ahMeOn && parts.length >= 2 && parts[0].equalsIgnoreCase("ah") && parts[1].equalsIgnoreCase("me")) {
            StringBuilder sb = new StringBuilder("ah ").append(playerName);
            for (int i = 2; i < parts.length; i++) {
                sb.append(' ').append(parts[i]);
            }
            return sb.toString();
        }

        if (payFullOn && parts.length == 3 && parts[0].equalsIgnoreCase("pay")
                && (parts[2].equalsIgnoreCase("full") || parts[2].equalsIgnoreCase("all"))) {
            if (knownBalance <= 0L) {
                return "";
            }
            return "pay " + parts[1] + " " + knownBalance;
        }
        return null;
    }

    public static long parseBalanceFromText(String text) {
        if (text == null || text.isEmpty()) {
            return -1L;
        }
        String clean = stripFormatting(text);
        Matcher m = BALANCE_PATTERN.matcher(clean);
        while (m.find()) {
            String numRaw = m.group(1) != null ? m.group(1) : m.group(3);
            String suffix = m.group(2) != null ? m.group(2) : m.group(4);
            if (numRaw == null) {
                continue;
            }
            String trimmedRaw = numRaw.trim();
            if (SPACE_MERGE_CHECK.matcher(trimmedRaw).find()) {
                trimmedRaw = trimmedRaw.split("\\s+")[0];
            }
            String normalized = trimmedRaw.replace(",", "").replace("_", "").replace(" ", "").trim();
            if (MULTI_DOT_THOUSANDS.matcher(normalized).matches()) {
                normalized = normalized.replace(".", "");
            } else {
                int lastDot = normalized.lastIndexOf('.');
                if (lastDot > 0) {
                    normalized = normalized.substring(0, lastDot).replace(".", "") + normalized.substring(lastDot);
                }
            }
            if (normalized.isEmpty()) {
                continue;
            }
            try {
                double val = Double.parseDouble(normalized);
                if (suffix != null) {
                    String s = suffix.toLowerCase(Locale.ROOT);
                    if (s.equals("k") || s.equals("к")) val *= 1_000.0;
                    else if (s.equals("m") || s.equals("м")) val *= 1_000_000.0;
                }
                long rounded = Math.round(val);
                if (rounded > 0L) {
                    return rounded;
                }
            } catch (NumberFormatException ignored) {
            }
        }
        return -1L;
    }

    public static int[] parseCoordinatesFromText(String text) {
        if (text == null || text.isEmpty()) {
            return null;
        }
        String clean = stripFormatting(text);
        Matcher labeled = COORDS_LABEL_PATTERN.matcher(clean);
        if (labeled.find()) {
            try {
                int x = Integer.parseInt(labeled.group(1));
                int y = labeled.group(2) != null ? Integer.parseInt(labeled.group(2)) : 80;
                int z = Integer.parseInt(labeled.group(3));
                if (y >= -64 && y <= 320 && Math.abs(x) <= 300000 && Math.abs(z) <= 300000) {
                    return new int[]{x, y, z};
                }
            } catch (NumberFormatException ignored) {
            }
        }

        Matcher triple = COORDS_TRIPLE_PATTERN.matcher(clean);
        while (triple.find()) {
            try {
                int x = Integer.parseInt(triple.group(1));
                int y = Integer.parseInt(triple.group(2));
                int z = Integer.parseInt(triple.group(3));
                if (y >= -64 && y <= 320 && (Math.abs(x) >= 15 || Math.abs(z) >= 15)) {
                    return new int[]{x, y, z};
                }
            } catch (NumberFormatException ignored) {
            }
        }
        return null;
    }

    private static String stripFormatting(String s) {
        return HealthResolver.stripFormatting(s);
    }

    @Override
    protected void onDisable() {
        lastKnownBalance = -1L;
        gpsTarget = null;
        gpsLabel = "";
        gpsManual = false;
        lastLevel = null;
    }

    @Override
    public void onTick(Minecraft mc) {
        ClientLevel curLevel = mc != null ? mc.level : null;
        if (mc == null || mc.player == null || curLevel == null) {
            if (lastLevel != null) {
                lastKnownBalance = -1L;
                gpsTarget = null;
                gpsLabel = "";
                gpsManual = false;
                lastLevel = null;
            }
            return;
        }
        if (lastLevel != null && lastLevel != curLevel) {
            lastKnownBalance = -1L;
            gpsTarget = null;
            gpsLabel = "";
            gpsManual = false;
        }
        lastLevel = curLevel;
    }

    public String rewriteOutgoingCommand(String command) {
        if (!isEnabled() || command == null) {
            return null;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null) {
            return null;
        }
        String playerName = mc.player.getName().getString();
        String trimmed = command.trim();
        if (partyTp.get()) {
            String[] p = trimmed.split("\\s+");
            if (p[0].equalsIgnoreCase("ptp")) {
                if (p.length >= 2) {
                    return "tpa " + p[1];
                }
                for (String friend : FriendManager.getInstance().getFriends()) {
                    return "tpa " + friend;
                }
            }
        }

        if (payFull.get()) {
            long sbBal = scanScoreboardBalance(mc);
            if (sbBal > 0L) {
                lastKnownBalance = sbBal;
            }
        }

        String rewritten = rewriteCommandPure(command, playerName, lastKnownBalance, ahMe.get(), payFull.get());
        if ("".equals(rewritten)) {
            mc.player.sendSystemMessage(Component.literal("§c[WorkutaDLC] §fUnknown balance for /pay full — open /bal once first."));
            return "";
        }
        return rewritten;
    }

    private static long scanScoreboardBalance(Minecraft mc) {
        if (mc.level == null) {
            return -1L;
        }
        Scoreboard sb = mc.level.getScoreboard();
        Objective obj = sb.getDisplayObjective(DisplaySlot.SIDEBAR);
        if (obj == null) {
            return -1L;
        }
        for (PlayerScoreEntry entry : sb.listPlayerScores(obj)) {
            String line = HealthResolver.formatSidebarLine(sb, entry);
            long parsed = parseBalanceFromText(line);
            if (parsed > 0L) {
                return parsed;
            }
        }
        return -1L;
    }

    public boolean handleClientChatCommand(String raw) {
        if (!isEnabled() || !gpsCoords.get() || raw == null) {
            return false;
        }
        String trimmed = raw.trim();
        String lower = trimmed.toLowerCase(Locale.ROOT);
        if (!lower.equals(".gps") && !lower.startsWith(".gps ")) {
            return false;
        }
        String[] parts = trimmed.split("\\s+");
        Minecraft mc = Minecraft.getInstance();
        if (parts.length == 2 && (parts[1].equalsIgnoreCase("clear") || parts[1].equalsIgnoreCase("off"))) {
            gpsTarget = null;
            gpsLabel = "";
            gpsManual = false;
            if (mc != null && mc.player != null) {
                mc.player.sendSystemMessage(Component.literal("§e[WorkutaDLC] §fGPS waypoint cleared."));
            }
            return true;
        }
        try {
            if (parts.length >= 4) {
                int x = Integer.parseInt(parts[1]);
                int y = Integer.parseInt(parts[2]);
                int z = Integer.parseInt(parts[3]);
                setGpsTarget(x, y, z, "Custom", true);
                return true;
            } else if (parts.length == 3) {
                int x = Integer.parseInt(parts[1]);
                int y = (mc != null && mc.player != null) ? (int) Math.round(mc.player.getY()) : 64;
                int z = Integer.parseInt(parts[2]);
                setGpsTarget(x, y, z, "Custom", true);
                return true;
            }
        } catch (NumberFormatException ignored) {
        }
        if (mc != null && mc.player != null) {
            mc.player.sendSystemMessage(Component.literal("§e[WorkutaDLC] §7Usage: .gps <x> [y] <z> | .gps clear"));
        }
        return true;
    }

    public void setGpsTarget(int x, int y, int z, String source) {
        setGpsTarget(x, y, z, source, true);
    }

    private void setGpsTarget(int x, int y, int z, String source, boolean manual) {
        this.gpsTarget = new Vec3(x + 0.5, y + 0.5, z + 0.5);
        this.gpsLabel = x + ", " + y + ", " + z;
        this.gpsManual = manual;
        InterfaceModule ui = ModuleManager.getInstance().getInterfaceModule();
        if (ui != null) {
            ui.pushInfoNotice("GPS " + gpsLabel, source, true);
        }
    }

    public void onIncomingChat(Component message) {
        onIncomingChat(message, false);
    }

    public void onIncomingChat(Component message, boolean isPlayerChat) {
        if (!isEnabled() || message == null) {
            return;
        }
        String clean = stripFormatting(message.getString());
        if (clean.isEmpty()) {
            return;
        }
        boolean looksLikePlayerMsg = isPlayerChat || looksLikePlayerChatPrefix(clean);

        if (!looksLikePlayerMsg) {
            long parsedBal = parseBalanceFromText(clean);
            if (parsedBal > 0L) {
                lastKnownBalance = parsedBal;
            }
        }

        if (gpsCoords.get() && !gpsManual && !looksLikePlayerMsg) {
            int[] coords = parseCoordinatesFromText(clean);
            if (coords != null) {
                setGpsTarget(coords[0], coords[1], coords[2], "CHAT GPS", false);
            }
        }

        if (partyTp.get() && !looksLikePlayerMsg) {
            long now = System.currentTimeMillis();
            if (now - lastAutoAcceptMs >= 3000L) {
                String lower = clean.toLowerCase(Locale.ROOT);
                boolean mentionsFriend = false;
                for (String friend : FriendManager.getInstance().getFriends()) {
                    if (friend != null && !friend.isEmpty() && containsWordIgnoreCase(lower, friend)) {
                        mentionsFriend = true;
                        break;
                    }
                }
                if (mentionsFriend) {
                    boolean isPartyTp = lower.contains("/tpaccept") || lower.contains("телепорт") || lower.contains("teleport");
                    boolean isPartyInvite = lower.contains("/party accept") || lower.contains("/p accept") || lower.contains("пригласил вас в пати");
                    Minecraft mc = Minecraft.getInstance();
                    ClientPacketListener conn = mc != null ? mc.getConnection() : null;
                    if (conn != null) {
                        if (isPartyInvite) {
                            lastAutoAcceptMs = now;
                            conn.sendCommand("party accept");
                        } else if (isPartyTp) {
                            lastAutoAcceptMs = now;
                            conn.sendCommand("tpaccept");
                        }
                    }
                }
            }
        }
    }

    public static boolean looksLikePlayerChatPrefix(String clean) {
        if (clean == null || clean.isEmpty()) {
            return false;
        }
        String trimmed = clean.trim();
        if (trimmed.startsWith("<")) {
            return true;
        }
        // Reject typical server player chat formats like "[G] Nick: text" or "Nick -> me: text"
        int colonIdx = trimmed.indexOf(':');
        if (colonIdx > 0 && colonIdx < 48) {
            String prefix = trimmed.substring(0, colonIdx).toLowerCase(Locale.ROOT);
            if (!prefix.contains("баланс") && !prefix.contains("balance") && !prefix.contains("коорд")
                    && !prefix.contains("teleport") && !prefix.contains("телепорт") && !prefix.contains("пати")) {
                return true;
            }
        }
        return false;
    }

    public static boolean containsWordIgnoreCase(String text, String word) {
        if (text == null || word == null || word.isEmpty()) {
            return false;
        }
        String t = text.toLowerCase(Locale.ROOT);
        String w = word.toLowerCase(Locale.ROOT);
        int from = 0;
        while (true) {
            int idx = t.indexOf(w, from);
            if (idx < 0) {
                return false;
            }
            boolean leftOk = idx == 0 || !isIdentChar(t.charAt(idx - 1));
            int end = idx + w.length();
            boolean rightOk = end >= t.length() || !isIdentChar(t.charAt(end));
            if (leftOk && rightOk) {
                return true;
            }
            from = idx + 1;
        }
    }

    private static boolean isIdentChar(char c) {
        return Character.isLetterOrDigit(c) || c == '_';
    }

    @Override
    public void onHudRender(PulseDrawContext ctx, DeltaTracker deltaTracker, float dt) {
        if (!isEnabled() || !gpsCoords.get() || gpsTarget == null) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null || mc.gameRenderer == null || mc.gui.screen() != null) {
            return;
        }
        double dist = mc.player.position().distanceTo(gpsTarget);
        if (dist <= 4.0) {
            gpsTarget = null;
            gpsLabel = "";
            return;
        }

        Vec3 camPos = ctx.getCameraPos();
        Matrix4f viewProj = ctx.getViewProjMatrix();
        float lw = ctx.getLogicalWidth();
        float lh = ctx.getLogicalHeight();
        M3ColorScheme scheme = M3ThemeManager.getInstance().getScheme();

        WorldProjection.Projected p = WorldProjection.project(gpsTarget.x, gpsTarget.y, gpsTarget.z, camPos, viewProj, lw, lh);
        String label = String.format(Locale.ROOT, "GPS %s • %.0fm", gpsLabel, dist);
        if (p != null) {
            float sx = Mth.clamp(p.x(), 40.0f, lw - 40.0f);
            float sy = Mth.clamp(p.y(), 24.0f, lh - 24.0f);
            float pw = ctx.measureBoldText(label, 7.2f) + 14.0f;
            float ph = 15.0f;
            float rx = sx - pw * 0.5f;
            float ry = sy - ph - 7.0f;
            ctx.fillCircle(sx, sy, 3.2f, scheme.primary());
            ctx.strokeCircle(sx, sy, 5.2f, 0.7f, ColorUtil.scaleAlpha(scheme.primary(), 0.45f));
            ctx.fillRoundedRect(rx, ry, pw, ph, 5.0f, ColorUtil.scaleAlpha(scheme.surface(), 0.86f));
            ctx.strokeRoundedRect(rx, ry, pw, ph, 5.0f, 0.7f, ColorUtil.scaleAlpha(scheme.onSurface(), 0.14f));
            ctx.drawGlassSheen(rx, ry, pw, ph, 5.0f, 0.25f);
            ctx.drawCenteredText(label, sx, ry + ph * 0.5f, 7.2f, scheme.onSurface(), true);
        } else {
            float pw = ctx.measureBoldText(label, 7.2f) + 14.0f;
            float ph = 15.0f;
            float x = (lw - pw) * 0.5f;
            ctx.fillRoundedRect(x, 12.0f, pw, ph, 5.0f, ColorUtil.scaleAlpha(scheme.surface(), 0.86f));
            ctx.strokeRoundedRect(x, 12.0f, pw, ph, 5.0f, 0.7f, ColorUtil.scaleAlpha(scheme.onSurface(), 0.14f));
            ctx.drawGlassSheen(x, 12.0f, pw, ph, 5.0f, 0.25f);
            ctx.drawCenteredText(label, lw * 0.5f, 12.0f + ph * 0.5f, 7.2f, scheme.onSurface(), true);
        }
    }
}
