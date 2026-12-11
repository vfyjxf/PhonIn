package dev.vfyjxf.phonin.util;

/**
 * Mandarin pinyin initial (consonant onset) length helper used by 简拼 (abbreviation) matching and
 * phonetic indexing.
 */
public final class PinyinInitials {

    private static final String ONE_CHAR_INITIALS = "bpmfdtnlgkhjqxrzcsyw";

    private PinyinInitials() {}

    /**
     * Returns 2 for {@code zh}/{@code ch}/{@code sh}, 1 for other single-letter initials, or 0 for
     * zero-initial (vowel-led) syllables.
     */
    public static int length(String surface) {
        if (surface == null || surface.isEmpty()) {
            return 0;
        }
        if (surface.length() >= 2) {
            char c0 = surface.charAt(0);
            char c1 = surface.charAt(1);
            if ((c0 == 'z' || c0 == 'c' || c0 == 's') && c1 == 'h') {
                return 2;
            }
        }
        return ONE_CHAR_INITIALS.indexOf(surface.charAt(0)) >= 0 ? 1 : 0;
    }

    /**
     * Extract the abbreviation prefix of {@code surface}: the initial consonant if present, or the
     * first character for zero-initial syllables (e.g. {@code "ai" -> "a"}).
     */
    public static String initialOrFirst(String surface) {
        if (surface == null || surface.isEmpty()) {
            return "";
        }
        int len = length(surface);
        return len > 0 ? surface.substring(0, len) : surface.substring(0, 1);
    }
}
