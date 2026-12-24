package dev.workutadlc.util;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.scores.DisplaySlot;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.PlayerScoreEntry;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.ReadOnlyScoreInfo;
import net.minecraft.world.scores.Scoreboard;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Resolves real opponent health from server Scoreboards (SIDEBAR lines like "sashxzq 20♥",
 * BELOW_NAME, and LIST objectives), falling back cleanly to LivingEntity#getHealth().
 */
public final class HealthResolver {
    public record ResolvedHealth(float health, float absorption, float maxHealth, boolean fromScoreboard) {
        public float total() {
            return health + absorption;
        }

        public float ratio() {
            return Mth.clamp(health / Math.max(1.0f, maxHealth), 0.0f, 1.0f);
        }

        public float goldenHearts() {
            return absorption * 0.5f;
        }
    }

    public record ParsedSidebarHealth(float health, float absorption, boolean hasExplicitBonus) {
        public float total() {
            return health + absorption;
        }
    }

    private static final Pattern HEART_AFTER_NUM = Pattern.compile(
            "(?iu)(\\d+(?:[.,]\\d+)?)(?:\\s*\\+\\s*(\\d+(?:[.,]\\d+)?))?\\s*(?:[♥❤♡❥❣]|hp\\b|хп)"
    );
    private static final Pattern HEART_BEFORE_NUM = Pattern.compile(
            "(?iu)(?:[♥❤♡❥❣]|hp\\s*[:=]?)\\s*(\\d+(?:[.,]\\d+)?)(?:\\s*\\+\\s*(\\d+(?:[.,]\\d+)?))?"
    );
    private static final Pattern SEP_ONLY_NUM = Pattern.compile(
            "^[:\\-|\\s]*(\\d+(?:[.,]\\d+)?)\\s*$"
    );

    private static final ParsedSidebarHealth NO_SCOREBOARD_HP = new ParsedSidebarHealth(-1.0f, 0.0f, false);
    private static WeakReference<Level> cachedLevelRef = new WeakReference<>(null);
    private static long cachedGameTime = Long.MIN_VALUE;
    private static long cachedWallMs = 0L;
    private static final List<String> cachedSidebarNumericLines = new ArrayList<>();
    private static WeakReference<Objective> cachedBelowNameObjRef = new WeakReference<>(null);
    private static boolean cachedBelowNameIsHealth;
    private static boolean cachedBelowNameIsPercent;
    private static WeakReference<Objective> cachedListObjRef = new WeakReference<>(null);
    private static boolean cachedListIsHealth;
    private static boolean cachedListIsPercent;
    private static final Map<UUID, ParsedSidebarHealth> cachedPlayerResults = new HashMap<>();

    private HealthResolver() {
    }

    public static String stripFormatting(String raw) {
        if (raw == null || raw.isEmpty()) {
            return "";
        }
        int first = raw.indexOf('§');
        if (first < 0) {
            return raw;
        }
        int len = raw.length();
        StringBuilder sb = new StringBuilder(len);
        sb.append(raw, 0, first);
        for (int i = first; i < len; i++) {
            char c = raw.charAt(i);
            if (c == '§' && i + 1 < len) {
                char code = raw.charAt(i + 1);
                if (isFormatCodeChar(code)) {
                    i++;
                    continue;
                }
            }
            sb.append(c);
        }
        return sb.toString();
    }

    private static boolean isFormatCodeChar(char c) {
        return (c >= '0' && c <= '9')
                || (c >= 'a' && c <= 'f')
                || (c >= 'A' && c <= 'F')
                || (c >= 'k' && c <= 'o')
                || (c >= 'K' && c <= 'O')
                || c == 'r' || c == 'R'
                || c == 'x' || c == 'X';
    }

    private static boolean containsAsciiDigit(String s) {
        for (int i = 0, n = s.length(); i < n; i++) {
            char c = s.charAt(i);
            if (c >= '0' && c <= '9') {
                return true;
            }
        }
        return false;
    }

    private static boolean isHealthObjectiveCombined(String combinedLower) {
        return combinedLower.contains("♥")
                || combinedLower.contains("❤")
                || combinedLower.contains("♡")
                || combinedLower.contains("❥")
                || combinedLower.contains("❣")
                || containsWord(combinedLower, "hp")
                || containsWord(combinedLower, "хп")
                || combinedLower.contains("health")
                || combinedLower.contains("здоров");
    }

    private static boolean containsWord(String text, String word) {
        int len = word.length();
        int from = 0;
        while (true) {
            int idx = text.indexOf(word, from);
            if (idx < 0) {
                return false;
            }
            boolean leftOk = idx == 0 || !isWordChar(text.charAt(idx - 1));
            int end = idx + len;
            boolean rightOk = end >= text.length() || !isWordChar(text.charAt(end));
            if (leftOk && rightOk) {
                return true;
            }
            from = idx + 1;
        }
    }

    public static String formatSidebarLine(Scoreboard scoreboard, PlayerScoreEntry entry) {
        if (entry == null) {
            return "";
        }
        if (entry.display() != null) {
            return stripFormatting(entry.display().getString());
        }
        String owner = entry.owner();
        PlayerTeam team = scoreboard != null ? scoreboard.getPlayersTeam(owner) : null;
        if (team != null) {
            return stripFormatting(PlayerTeam.formatNameForTeam(team, Component.literal(owner)).getString());
        }
        return stripFormatting(owner);
    }

    public static float parseHealthFromSidebarLine(String rawLine, String playerName) {
        ParsedSidebarHealth pair = parseHealthPairFromSidebarLine(rawLine, playerName);
        return pair != null ? pair.total() : -1.0f;
    }

    public static ParsedSidebarHealth parseHealthPairFromSidebarLine(String rawLine, String playerName) {
        if (rawLine == null || playerName == null || playerName.isBlank()) {
            return null;
        }
        String clean = stripFormatting(rawLine).trim();
        return parseHealthPairFromCleanLine(clean, playerName);
    }

    private static ParsedSidebarHealth parseHealthPairFromCleanLine(String clean, String playerName) {
        if (clean == null || clean.isEmpty() || playerName == null || playerName.isBlank()) {
            return null;
        }

        int idx = indexOfPlayerName(clean, playerName);
        if (idx < 0) {
            return null;
        }

        String before = clean.substring(0, idx);
        String after = clean.substring(idx + playerName.length());

        ParsedSidebarHealth hp = extractExplicitHeartOrHpPair(after);
        if (hp != null) {
            return hp;
        }

        hp = extractExplicitHeartOrHpPair(before);
        if (hp != null) {
            return hp;
        }

        Matcher sep = SEP_ONLY_NUM.matcher(after);
        if (sep.matches()) {
            return parseValidHpPair(sep.group(1), null);
        }
        return null;
    }

    public static float parseObjectiveHealth(String objectiveName, String displayName, int rawScore, float maxHealth) {
        String combined = (stripFormatting(objectiveName) + " " + stripFormatting(displayName)).toLowerCase(Locale.ROOT);
        if (!isHealthObjectiveCombined(combined)) {
            return -1.0f;
        }
        return scaleObjectiveScore(rawScore, combined.contains("%"), maxHealth);
    }

    private static float scaleObjectiveScore(int rawScore, boolean isPercent, float maxHealth) {
        float val = rawScore;
        if (isPercent) {
            if (rawScore < 0 || rawScore > 200) {
                return -1.0f;
            }
            val = (rawScore / 100.0f) * Math.max(1.0f, maxHealth);
        }
        if (!Float.isFinite(val) || val < 0.0f || val > 2048.0f) {
            return -1.0f;
        }
        return val;
    }

    public static ResolvedHealth combineScoreboardHealth(ParsedSidebarHealth parsed, float vanillaAbs, float maxHp) {
        float safeMax = Math.max(1.0f, maxHp);
        float safeVanillaAbs = Math.max(0.0f, vanillaAbs);
        if (parsed.hasExplicitBonus()) {
            float hp = Math.min(safeMax, Math.max(0.0f, parsed.health()));
            float overflow = Math.max(0.0f, parsed.health() - safeMax);
            float abs = Math.max(0.0f, parsed.absorption()) + overflow;
            return new ResolvedHealth(hp, abs, safeMax, true);
        }
        float sbHp = Math.max(0.0f, parsed.health());
        if (sbHp > safeMax) {
            return new ResolvedHealth(safeMax, Math.max(sbHp - safeMax, safeVanillaAbs), safeMax, true);
        }
        return new ResolvedHealth(sbHp, safeVanillaAbs, safeMax, true);
    }

    public static ResolvedHealth resolve(LivingEntity entity) {
        if (entity == null) {
            return new ResolvedHealth(0.0f, 0.0f, 20.0f, false);
        }
        float maxHp = Math.max(1.0f, entity.getMaxHealth());
        float vanillaHp = Math.max(0.0f, entity.getHealth());
        float vanillaAbs = Math.max(0.0f, entity.getAbsorptionAmount());

        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.level == null || entity == mc.player || !(entity instanceof Player player)) {
            return new ResolvedHealth(vanillaHp, vanillaAbs, maxHp, false);
        }

        Scoreboard sb = mc.level.getScoreboard();
        ensureTickCache(mc.level, sb);

        UUID uuid = player.getUUID();
        ParsedSidebarHealth cached = cachedPlayerResults.get(uuid);
        if (cached != null) {
            if (cached == NO_SCOREBOARD_HP) {
                return new ResolvedHealth(vanillaHp, vanillaAbs, maxHp, false);
            }
            return combineScoreboardHealth(cached, vanillaAbs, maxHp);
        }

        ParsedSidebarHealth sbParsed = null;
        if (!cachedSidebarNumericLines.isEmpty()) {
            String playerName = player.getName().getString();
            for (int i = 0, n = cachedSidebarNumericLines.size(); i < n; i++) {
                ParsedSidebarHealth parsed = parseHealthPairFromCleanLine(cachedSidebarNumericLines.get(i), playerName);
                if (parsed != null) {
                    sbParsed = parsed;
                    break;
                }
            }
        }

        Objective belowNameObj = cachedBelowNameObjRef.get();
        if (sbParsed == null && cachedBelowNameIsHealth && belowNameObj != null) {
            float val = resolveFromCachedObjective(sb, belowNameObj, cachedBelowNameIsPercent, player, maxHp);
            if (val >= 0.0f) {
                sbParsed = new ParsedSidebarHealth(val, 0.0f, false);
            }
        }
        Objective listObj = cachedListObjRef.get();
        if (sbParsed == null && cachedListIsHealth && listObj != null) {
            float val = resolveFromCachedObjective(sb, listObj, cachedListIsPercent, player, maxHp);
            if (val >= 0.0f) {
                sbParsed = new ParsedSidebarHealth(val, 0.0f, false);
            }
        }

        cachedPlayerResults.put(uuid, sbParsed != null ? sbParsed : NO_SCOREBOARD_HP);
        if (sbParsed != null) {
            return combineScoreboardHealth(sbParsed, vanillaAbs, maxHp);
        }
        return new ResolvedHealth(vanillaHp, vanillaAbs, maxHp, false);
    }

    private static void ensureTickCache(Level level, Scoreboard sb) {
        long gameTime = level.getGameTime();
        long nowMs = System.currentTimeMillis();
        if (cachedLevelRef.get() == level && cachedGameTime == gameTime && (nowMs - cachedWallMs) <= 60L) {
            return;
        }
        cachedLevelRef = new WeakReference<>(level);
        cachedGameTime = gameTime;
        cachedWallMs = nowMs;
        cachedSidebarNumericLines.clear();
        cachedPlayerResults.clear();

        Objective sidebar = sb.getDisplayObjective(DisplaySlot.SIDEBAR);
        if (sidebar != null) {
            for (PlayerScoreEntry entry : sb.listPlayerScores(sidebar)) {
                String line = formatSidebarLine(sb, entry);
                if (!line.isEmpty() && containsAsciiDigit(line)) {
                    cachedSidebarNumericLines.add(line);
                }
            }
        }

        Objective belowNameObj = sb.getDisplayObjective(DisplaySlot.BELOW_NAME);
        cachedBelowNameObjRef = new WeakReference<>(belowNameObj);
        if (belowNameObj != null) {
            String combined = (stripFormatting(belowNameObj.getName()) + " "
                    + stripFormatting(belowNameObj.getDisplayName().getString())).toLowerCase(Locale.ROOT);
            cachedBelowNameIsHealth = isHealthObjectiveCombined(combined);
            cachedBelowNameIsPercent = cachedBelowNameIsHealth && combined.contains("%");
        } else {
            cachedBelowNameIsHealth = false;
            cachedBelowNameIsPercent = false;
        }

        Objective listObj = sb.getDisplayObjective(DisplaySlot.LIST);
        cachedListObjRef = new WeakReference<>(listObj);
        if (listObj != null) {
            String combined = (stripFormatting(listObj.getName()) + " "
                    + stripFormatting(listObj.getDisplayName().getString())).toLowerCase(Locale.ROOT);
            cachedListIsHealth = isHealthObjectiveCombined(combined);
            cachedListIsPercent = cachedListIsHealth && combined.contains("%");
        } else {
            cachedListIsHealth = false;
            cachedListIsPercent = false;
        }
    }

    private static float resolveFromCachedObjective(Scoreboard sb, Objective objective, boolean isPercent, Player player, float maxHp) {
        ReadOnlyScoreInfo info = sb.getPlayerScoreInfo(player, objective);
        if (info == null) {
            return -1.0f;
        }
        return scaleObjectiveScore(info.value(), isPercent, maxHp);
    }

    public static int indexOfPlayerName(String line, String playerName) {
        if (line == null || playerName == null || playerName.isEmpty()) {
            return -1;
        }
        int lineLen = line.length();
        int nameLen = playerName.length();
        for (int pos = 0; pos <= lineLen - nameLen; pos++) {
            if (!line.regionMatches(true, pos, playerName, 0, nameLen)) {
                continue;
            }
            boolean leftOk = (pos == 0) || !isWordChar(line.charAt(pos - 1));
            int end = pos + nameLen;
            boolean rightOk = (end == lineLen) || !isWordChar(line.charAt(end));
            if (leftOk && rightOk) {
                return pos;
            }
        }
        return -1;
    }

    private static boolean isWordChar(char c) {
        return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9') || c == '_';
    }

    private static ParsedSidebarHealth extractExplicitHeartOrHpPair(String segment) {
        if (segment == null || segment.isEmpty()) {
            return null;
        }
        Matcher mAfter = HEART_AFTER_NUM.matcher(segment);
        if (mAfter.find()) {
            return parseValidHpPair(mAfter.group(1), mAfter.group(2));
        }
        Matcher mBefore = HEART_BEFORE_NUM.matcher(segment);
        if (mBefore.find()) {
            return parseValidHpPair(mBefore.group(1), mBefore.group(2));
        }
        return null;
    }

    private static ParsedSidebarHealth parseValidHpPair(String mainRaw, String bonusRaw) {
        try {
            float main = Float.parseFloat(mainRaw.replace(',', '.'));
            if (bonusRaw != null && !bonusRaw.isEmpty()) {
                float bonus = Float.parseFloat(bonusRaw.replace(',', '.'));
                if (Float.isFinite(main) && Float.isFinite(bonus) && main >= 0.0f && bonus >= 0.0f && (main + bonus) <= 2048.0f) {
                    return new ParsedSidebarHealth(main, bonus, true);
                }
                return null;
            }
            if (Float.isFinite(main) && main >= 0.0f && main <= 2048.0f) {
                return new ParsedSidebarHealth(main, 0.0f, false);
            }
        } catch (NumberFormatException ignored) {
        }
        return null;
    }
}
