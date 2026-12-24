package dev.workutadlc.util;

import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Parses RU/EN server kill, duel, actionbar and title/subtitle messages into structured KillEvents
 * while rejecting spoofed player chat messages and self-death/defeat announcements.
 */
public final class KillFeedParser {
    public record KillEvent(String killer, String victim, boolean selfIsKiller) {
    }

    private static final Pattern HEX_AMPERSAND = Pattern.compile("(?i)&#[0-9a-f]{6}");
    private static final Pattern HEX_SECTION = Pattern.compile("(?i)§x(?:§[0-9a-f]){6}");
    private static final Pattern LEGACY_COLOR = Pattern.compile("(?i)[§&][0-9a-fk-or]");
    private static final Pattern BRACKET_TAG = Pattern.compile("\\[[^\\]]{1,24}]|<[^>]{1,20}>|\\([^)]{1,20}\\)");
    private static final Pattern MC_NAME = Pattern.compile("[A-Za-z0-9_]{2,16}");
    private static final Pattern PLAYER_CHANNEL_PREFIX = Pattern.compile(
            "(?iu)^(?:\\[(?:G|L|Г|Л|Global|Local|Мир|Локал(?:ьный)?|Торг|Trade|Клановый?|Clan|Admin|Mod|Help)]\\s+)[A-Za-z0-9_\\[\\]<>()\\s-]{1,32}[:»>]"
    );

    private static final Set<String> SYSTEM_COLON_KEYWORDS = Set.of(
            "победител", "winner", "дуэл", "duel", "убийств", "kill",
            "смерт", "death", "pvp", "пвп", "арен", "arena",
            "бой", "fight", "матч", "match", "итог", "result",
            "сервер", "server", "system", "система", "раунд", "round",
            "клан", "clan", "инфо", "info", "убит", "eliminat", "defeat"
    );

    private static final Set<String> NAME_STOP_WORDS = Set.of(
            "by", "the", "was", "using", "with", "from", "a", "an", "you", "your", "player", "to", "into", "of",
            "игрок", "игроком", "игрока", "игроку", "от", "рук", "вы", "вас", "вам", "в", "на", "с", "со",
            "из", "по", "против", "дуэль", "дуэли", "над", "у", "к", "не", "за", "спавн", "бездну",
            "void", "spawn", "arena", "duel", "round", "match"
    );

    private static final Pattern DEFEAT_SELF_LINE = Pattern.compile(
            "(?iu)^(?:вы\\s+(?:умерли|погибли|проиграли|пали|были\\s+убиты)|you\\s+(?:died|lost|were\\s+(?:killed|slain|defeated|eliminated))|поражение!?|defeat!?)$"
    );

    // 1. First-person kills (we are the killer)
    private static final Pattern FP_RU = Pattern.compile(
            "(?iu)(?:^|\\s)вы\\s+(?:убили|победили|одолели|уничтожили|ликвидировали|сразили|добили|выбили|повергли|зарезали|взорвали|сбросили|выиграли\\s+дуэль\\s+(?:против|у)|одержали\\s+победу\\s+над)\\s+(?:игрока\\s+)?(.+)"
    );
    private static final Pattern FP_RU_COMPACT = Pattern.compile(
            "(?iu)^(?:убит\\s+игрок|убийство)[:\\s]+(.+)"
    );
    private static final Pattern FP_EN = Pattern.compile(
            "(?iu)(?:^|\\s)you\\s+(?:killed|slain|slayed|defeated|eliminated|destroyed|beat|finished(?:\\s+off)?|slaughtered|won\\s+against)\\s+(?:player\\s+)?(.+)"
    );
    private static final Pattern FP_EN_COMPACT = Pattern.compile(
            "(?iu)^(?:killed|eliminated|defeated|slain)\\s+(?:player\\s+)?(.+)"
    );

    // 2. Passive kills (victim first, killer second)
    private static final Pattern PASSIVE_RU = Pattern.compile(
            "(?iu)^(.+?)\\s+(?:был[аи]?\\s+убит[аы]?|убит[аы]?|погиб(?:ла)?|пал(?:а)?|повержен[аы]?|уничтожен[аы]?|застрелен[аы]?|взорван[аы]?|сброшен[аы]?(?:\\s+в\\s+бездну)?|ликвидирован[аы]?)\\s+(?:игроком|от\\s+рук(?:\\s+игрока)?|от\\s+игрока|от)\\s+(.+)"
    );
    private static final Pattern PASSIVE_RU_DUEL = Pattern.compile(
            "(?iu)^(.+?)\\s+проиграл[аи]?(?:\\s+дуэль)?\\s+(?:игроку\\s+)?(.+)"
    );
    private static final Pattern PASSIVE_EN = Pattern.compile(
            "(?iu)^(.+?)\\s+(?:was\\s+(?:slain|killed|shot|blown\\s+up|pummeled|fireballed|doomed\\s+to\\s+fall|knocked\\s+into\\s+the\\s+void|eliminated|defeated|destroyed|finished(?:\\s+off)?|struck\\s+down|impaled|burnt\\s+to\\s+a\\s+crisp|squashed)|died|lost)\\s+(?:by|to)\\s+(?:player\\s+)?(.+)"
    );

    // 3. Active kills (killer first, victim second)
    private static final Pattern ACTIVE_RU = Pattern.compile(
            "(?iu)^(.+?)\\s+(?:убил[аи]?|победил[аи]?(?:\\s+в\\s+дуэли\\s+против)?|выиграл[аи]?\\s+дуэль\\s+(?:у|против)|одолел[аи]?|добил[аи]?|уничтожил[аи]?|ликвидировал[аи]?|сразил[аи]?|зарезал[аи]?|взорвал[аи]?|отправил[аи]?\\s+на\\s+спавн|выбил[аи]?|разн[её]с(?:ла)?)\\s+(?:игрока\\s+)?(.+)"
    );
    private static final Pattern ACTIVE_EN = Pattern.compile(
            "(?iu)^(.+?)\\s+(?:killed|slain|slayed|defeated|eliminated|destroyed|beat|finished(?:\\s+off)?|slaughtered|won\\s+against)\\s+(?:player\\s+)?(.+)"
    );

    // 4. Duel feeds ("A vs B ❤ 14.5/20", "A vs B 20 HP", etc.)
    private static final Pattern DUEL_FEED = Pattern.compile(
            "(?iu)^(.+?)\\s+(?:vs\\.?|против)\\s+(.+?)\\s+(?:[❤♥]|\\(?\\d+(?:\\.\\d+)?\\s*(?:/\\s*\\d+|hp|хп|[❤♥])|(?:win|побед))"
    );

    // 5. Winner banners
    private static final Pattern WINNER_NAMED = Pattern.compile(
            "(?iu)(?:^|\\s)(?:победитель(?:\\s+дуэли|\\s+матча|\\s+раунда)?|(?:duel\\s+|match\\s+|round\\s+)?winner)\\s*[:\\-]\\s*(.+)"
    );
    private static final Pattern WINNER_SELF_BANNER = Pattern.compile(
            "(?iu)^(?:победа!?|вы\\s+победили!?|вы\\s+выиграли!?|раунд\\s+выигран!?|победа\\s+в\\s+раунде!?|victory!?|you\\s+won!?|you\\s+win!?|round\\s+won!?)$"
    );

    // Strip weapon / suffix tails before extracting trailing player name in passive/active clauses
    private static final Pattern WEAPON_TAIL = Pattern.compile(
            "(?iu)\\s+(?:using|with|with\\s+a|с\\s+помощью|предметом|оружием)\\s+.+$"
    );
    private static final Pattern SYSTEM_LEADING_LABEL = Pattern.compile(
            "(?iu)^(?:победитель|winner|дуэль|duel|убийство|kill|смерть|death|pvp|пвп|арена|arena|бой|fight|матч|match|итог|result|сервер|server|system|система|раунд|round|инфо|info)\\s*[:\\-]\\s*"
    );

    private KillFeedParser() {
    }

    public static String stripFormatting(String raw) {
        if (raw == null || raw.isEmpty()) {
            return "";
        }
        String s = HEX_SECTION.matcher(raw).replaceAll("");
        s = HEX_AMPERSAND.matcher(s).replaceAll("");
        s = LEGACY_COLOR.matcher(s).replaceAll("");
        return s.replaceAll("\\s+", " ").trim();
    }

    public static boolean looksLikePlayerChat(String clean) {
        if (clean == null || clean.isEmpty()) {
            return true;
        }
        String trimmed = clean.trim();
        if (trimmed.startsWith("<")) {
            return true;
        }
        if (PLAYER_CHANNEL_PREFIX.matcher(trimmed).find()) {
            return true;
        }
        int colonIdx = trimmed.indexOf(':');
        if (colonIdx > 0 && colonIdx < 48) {
            String prefix = trimmed.substring(0, colonIdx).toLowerCase(Locale.ROOT);
            if (prefix.contains("->") || prefix.contains("➔") || prefix.contains("✉")
                    || prefix.contains("[лс]") || prefix.contains("[pm]") || prefix.contains("[msg]")) {
                return true;
            }
            for (String kw : SYSTEM_COLON_KEYWORDS) {
                if (prefix.contains(kw)) {
                    return false;
                }
            }
            return true;
        }
        return false;
    }

    public static KillEvent parse(String rawMessage, String selfName, boolean isPlayerChat) {
        if (isPlayerChat || rawMessage == null || rawMessage.isBlank()) {
            return null;
        }
        String clean = stripFormatting(rawMessage);
        if (clean.isEmpty() || looksLikePlayerChat(clean)) {
            return null;
        }
        String body = stripLeadingSymbolsAndPrefixes(clean);
        if (body.isEmpty() || DEFEAT_SELF_LINE.matcher(body).matches()) {
            return null;
        }

        String trimmedSelf = selfName == null ? "" : selfName.trim();
        KillEvent event = null;

        // 1. First-person RU / EN
        if (!trimmedSelf.isEmpty()) {
            Matcher m = FP_RU.matcher(body);
            if (m.find()) {
                String victim = extractPlayerToken(stripWeaponTail(m.group(1)), false);
                if (victim != null) {
                    event = buildEvent(trimmedSelf, victim, trimmedSelf);
                }
            }
            if (event == null) {
                m = FP_EN.matcher(body);
                if (m.find()) {
                    String victim = extractPlayerToken(stripWeaponTail(m.group(1)), false);
                    if (victim != null) {
                        event = buildEvent(trimmedSelf, victim, trimmedSelf);
                    }
                }
            }
            if (event == null) {
                m = FP_RU_COMPACT.matcher(body);
                if (m.find()) {
                    String victim = extractPlayerToken(stripWeaponTail(m.group(1)), false);
                    if (victim != null && !victim.equalsIgnoreCase(trimmedSelf)) {
                        event = buildEvent(trimmedSelf, victim, trimmedSelf);
                    }
                }
            }
            if (event == null) {
                m = FP_EN_COMPACT.matcher(body);
                if (m.find()) {
                    String victim = extractPlayerToken(stripWeaponTail(m.group(1)), false);
                    if (victim != null && !victim.equalsIgnoreCase(trimmedSelf)) {
                        event = buildEvent(trimmedSelf, victim, trimmedSelf);
                    }
                }
            }
        }

        // 2. Passive RU / EN (victim before killer)
        if (event == null) {
            event = matchTwoPlayerPattern(PASSIVE_RU, body, false, trimmedSelf);
        }
        if (event == null) {
            event = matchTwoPlayerPattern(PASSIVE_RU_DUEL, body, false, trimmedSelf);
        }
        if (event == null) {
            event = matchTwoPlayerPattern(PASSIVE_EN, body, false, trimmedSelf);
        }

        // 3. Active RU / EN (killer before victim)
        if (event == null) {
            event = matchTwoPlayerPattern(ACTIVE_RU, body, true, trimmedSelf);
        }
        if (event == null) {
            event = matchTwoPlayerPattern(ACTIVE_EN, body, true, trimmedSelf);
        }

        // 4. Duel Feed ("A vs B ❤ 14.5/20")
        if (event == null) {
            Matcher m = DUEL_FEED.matcher(body);
            if (m.find()) {
                String killer = extractPlayerToken(m.group(1), true);
                String victim = extractPlayerToken(m.group(2), false);
                if (killer != null && victim != null) {
                    event = buildEvent(killer, victim, trimmedSelf);
                }
            }
        }

        // 5. Winner banners (Title / Subtitle / Chat)
        if (event == null) {
            Matcher m = WINNER_NAMED.matcher(clean);
            if (m.find()) {
                String winner = extractPlayerToken(m.group(1), false);
                if (winner != null) {
                    event = buildEvent(winner, null, trimmedSelf);
                }
            }
        }
        if (event == null && !trimmedSelf.isEmpty() && WINNER_SELF_BANNER.matcher(body).matches()) {
            event = new KillEvent(trimmedSelf, null, true);
        }

        return event;
    }

    private static KillEvent matchTwoPlayerPattern(Pattern p, String body, boolean killerFirst, String selfName) {
        Matcher m = p.matcher(body);
        if (!m.find()) {
            return null;
        }
        String first = m.group(1);
        String second = stripWeaponTail(m.group(2));
        String killer = killerFirst ? extractPlayerToken(first, true) : extractPlayerToken(second, false);
        String victim = killerFirst ? extractPlayerToken(second, false) : extractPlayerToken(first, true);
        if (killer == null || victim == null) {
            return null;
        }
        return buildEvent(killer, victim, selfName);
    }

    private static KillEvent buildEvent(String killer, String victim, String selfName) {
        if (killer == null) {
            return null;
        }
        if (victim != null) {
            if (killer.equalsIgnoreCase(victim)) {
                return null;
            }
            if (selfName != null && !selfName.isEmpty() && victim.equalsIgnoreCase(selfName)) {
                return null;
            }
        }
        boolean selfIsKiller = selfName != null && !selfName.isEmpty() && killer.equalsIgnoreCase(selfName);
        return new KillEvent(killer, victim, selfIsKiller);
    }

    private static String stripWeaponTail(String raw) {
        if (raw == null || raw.isEmpty()) {
            return "";
        }
        return WEAPON_TAIL.matcher(raw).replaceFirst("").trim();
    }

    private static String stripLeadingSymbolsAndPrefixes(String clean) {
        String s = clean.trim();
        for (int pass = 0; pass < 4; pass++) {
            String prev = s;
            s = s.replaceFirst("^[⚔☠★☆✦✧»›|•▪!\\-—\\s]+", "");
            s = s.replaceFirst("^(?:\\[(?:[^\\]]{1,24})]|<[^>]{1,20}>)\\s*", "");
            s = SYSTEM_LEADING_LABEL.matcher(s).replaceFirst("");
            s = s.trim();
            if (s.equals(prev)) {
                break;
            }
        }
        return s;
    }

    static String extractPlayerToken(String segment, boolean takeLast) {
        if (segment == null || segment.isBlank()) {
            return null;
        }
        String stripped = BRACKET_TAG.matcher(segment).replaceAll(" ");
        Matcher m = MC_NAME.matcher(stripped);
        String candidate = null;
        while (m.find()) {
            String tok = m.group();
            if (isStopWordOrPureNumber(tok)) {
                continue;
            }
            candidate = tok;
            if (!takeLast) {
                return candidate;
            }
        }
        return candidate;
    }

    private static boolean isStopWordOrPureNumber(String tok) {
        if (tok.isEmpty()) {
            return true;
        }
        boolean allDigits = true;
        for (int i = 0; i < tok.length(); i++) {
            if (!Character.isDigit(tok.charAt(i))) {
                allDigits = false;
                break;
            }
        }
        if (allDigits) {
            return true;
        }
        return NAME_STOP_WORDS.contains(tok.toLowerCase(Locale.ROOT));
    }
}
