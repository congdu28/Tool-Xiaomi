package app.cd.mitool.ui;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;

public final class FeatureSearch {
    private static final Pattern DIACRITICS = Pattern.compile("\\p{M}+");
    private static final Pattern WORD_BREAK = Pattern.compile("[^\\p{L}\\p{N}]+");

    private FeatureSearch() {}

    public static String normalize(String text) {
        if (text == null) return "";
        return DIACRITICS.matcher(Normalizer.normalize(text, Normalizer.Form.NFD))
                .replaceAll("").toLowerCase(Locale.ROOT).replace('đ', 'd').trim();
    }

    static String[] terms(String query) {
        return WORD_BREAK.split(normalize(query));
    }

    static boolean matchesTerms(String[] terms, String searchIndex) {
        for (String term : terms) {
            if (!searchIndex.contains(term)) return false;
        }
        return true;
    }

    public static boolean matches(String query, String text) {
        return matchesTerms(terms(query), normalize(text));
    }
}
