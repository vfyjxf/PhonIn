package dev.vfyjxf.phonin.util;

import dev.vfyjxf.phonin.CasePolicy;
import java.util.Arrays;

/**
 * Codepoint conversion, parsing, and case-folding utilities shared across PhonIn modules.
 */
public final class Codepoints {

    private Codepoints() {}

    /**
     * Convert a Java {@link String} into its codepoint array, handling surrogate pairs.
     */
    public static int[] toCodepoints(String text) {
        int len = text.length();
        int[] out = new int[len];
        int c = 0;
        for (int i = 0; i < len; ) {
            char ch = text.charAt(i);
            if (Character.isHighSurrogate(ch) && i + 1 < len) {
                char low = text.charAt(i + 1);
                if (Character.isLowSurrogate(low)) {
                    out[c++] = Character.toCodePoint(ch, low);
                    i += 2;
                    continue;
                }
            }
            out[c++] = ch;
            i++;
        }
        return c == len ? out : Arrays.copyOf(out, c);
    }

    /**
     * Build a UTF-16 offset map of length {@code codepoints.length + 1}, where {@code offsets[i]}
     * is the UTF-16 char offset of codepoint {@code i}, and {@code offsets[codepoints.length]} is
     * {@code text.length()}.
     */
    public static int[] utf16Offsets(String text, int cpCount) {
        int[] offsets = new int[cpCount + 1];
        int len = text.length();
        int idx = 0;
        for (int i = 0; i < len; ) {
            offsets[idx++] = i;
            i += Character.charCount(text.codePointAt(i));
        }
        offsets[idx] = len;
        return offsets;
    }

    /**
     * Fold a single codepoint according to {@link CasePolicy}.
     */
    public static int foldCase(int cp, CasePolicy policy) {
        if (policy == CasePolicy.SENSITIVE) {
            return cp;
        }
        if (cp >= 'A' && cp <= 'Z') {
            return cp + ('a' - 'A');
        }
        if (policy == CasePolicy.IGNORE_UNICODE && cp >= 128) {
            return Character.toLowerCase(cp);
        }
        return cp;
    }

    /**
     * Parse an {@code U+XXXX} / {@code u+xxxx} codepoint token; return -1 for invalid input.
     */
    public static int parseCodepoint(String s) {
        if (s.length() < 3 || (s.charAt(0) != 'U' && s.charAt(0) != 'u') || s.charAt(1) != '+') {
            return -1;
        }
        try {
            return Integer.parseInt(s.substring(2), 16);
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    /**
     * Parse a comma-separated list of {@code U+XXXX} tokens; return null on any error.
     */
    public static int[] parseCodepoints(String s) {
        String[] parts = s.split(",");
        int[] cps = new int[parts.length];
        for (int i = 0; i < parts.length; i++) {
            int cp = parseCodepoint(parts[i].trim());
            if (cp < 0) {
                return null;
            }
            cps[i] = cp;
        }
        return cps;
    }
}
