package dev.workutadlc.gui;

import java.util.Locale;

/** Text matching shared by module search and the wardrobe. */
final class MenuSearch {
    private static final String LATIN = "qwertyuiop[]asdfghjkl;'zxcvbnm,.";
    private static final String CYRILLIC = "йцукенгшщзхъфывапролджэячсмитьбю";
    private final String[] words;
    private final String[] alternate;

    MenuSearch(String query) {
        String text = normalize(query);
        words = text.isBlank() ? new String[0] : text.split("\\s+");
        alternate = new String[words.length];
        for (int i=0; i<words.length; i++) alternate[i] = otherLayout(words[i]);
    }

    private static String normalize(String value) {
        return value.toLowerCase(Locale.ROOT).replace('ё','е').replace('_',' ').replace('-',' ').strip();
    }

    private static String otherLayout(String text) {
        if (text.length() < 2) return text;
        StringBuilder out = new StringBuilder(text.length());
        for (int i=0; i<text.length(); i++) {
            char c = text.charAt(i);
            int latin = LATIN.indexOf(c);
            int russian = CYRILLIC.indexOf(c);
            out.append(latin >= 0 ? CYRILLIC.charAt(latin) : russian >= 0 ? LATIN.charAt(russian) : c);
        }
        return out.toString();
    }

    boolean matches(String value) {
        if (words.length == 0) return true;
        String test = normalize(value);
        for (int i=0; i<words.length; i++) {
            if (!test.contains(words[i]) && !test.contains(alternate[i])) return false;
        }
        return true;
    }

    static String visibleSuffix(String value, float width, java.util.function.ToDoubleFunction<String> measure) {
        if (value.isEmpty() || width <= 0) return "";
        if (measure.applyAsDouble(value) <= width) return value;
        int lo = 1, hi = value.codePointCount(0,value.length());
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            String suffix = value.substring(value.offsetByCodePoints(0,mid));
            if (measure.applyAsDouble(suffix) <= width) hi = mid;
            else lo = mid+1;
        }
        return value.substring(value.offsetByCodePoints(0,lo));
    }

    static String backspace(String text, boolean all) {
        return all || text.isEmpty() ? "" : text.substring(0,text.offsetByCodePoints(text.length(),-1));
    }
}
