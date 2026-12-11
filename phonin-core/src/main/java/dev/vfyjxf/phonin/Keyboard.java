package dev.vfyjxf.phonin;

/**
 * Maps a toneless phonetic syllable to the key sequence typed by a user. {@link #IDENTITY} passes
 * syllables through unchanged (quanpin / jyutping / romaji / raw zhuyin). Shuangpin, Daqian, and
 * 2-bulsik layouts implement this interface.
 */
public interface Keyboard {

    /**
     * Stable identifier for this keyboard (used in config fingerprinting and diagnostics).
     */
    String id();

    /**
     * Whether this keyboard passes the system's own surface through unchanged.
     */
    boolean isIdentity();

    /**
     * Encode a toneless syllable to its typed key sequence, or {@code null} if unsupported.
     */
    String encode(String tonelessSyllable);

    /**
     * Encode a toneless syllable to all valid typed key sequences (for example, shuangpin
     * zero-initial variants). Defaults to wrapping {@link #encode(String)}.
     */
    default String[] encodeAll(String tonelessSyllable) {
        String single = encode(tonelessSyllable);
        return (single == null || single.isEmpty()) ? new String[0] : new String[] {single};
    }

    /**
     * Normalize a raw user query before matching. Latin-based keyboards override this with {@link
     * #normalizeLatin(String)}; case-sensitive keyboards (e.g. Korean 2-bulsik) keep pass-through.
     */
    default String normalizeQuery(String query) {
        return query;
    }

    /**
     * Lowercase ASCII letters and map {@code ü}/{@code Ü} to {@code v}. Zero-allocation when the
     * query is already normalized.
     */
    static String normalizeLatin(String query) {
        int n = query.length();
        for (int i = 0; i < n; i++) {
            char c = query.charAt(i);
            if ((c >= 'A' && c <= 'Z') || c == '\u00FC' || c == '\u00DC') { // ü / Ü
                StringBuilder b = new StringBuilder(n).append(query, 0, i);
                for (int j = i; j < n; j++) {
                    char d = query.charAt(j);
                    if (d >= 'A' && d <= 'Z') {
                        d += 'a' - 'A';
                    } else if (d == '\u00FC' || d == '\u00DC') { // ü / Ü
                        d = 'v';
                    }
                    b.append(d);
                }
                return b.toString();
            }
        }
        return query;
    }

    /**
     * Pass-through keyboard for Latin-romanized systems (Mandarin quanpin, Cantonese, Japanese).
     */
    Keyboard IDENTITY =
            new Keyboard() {
                @Override
                public String id() {
                    return "identity";
                }

                @Override
                public boolean isIdentity() {
                    return true;
                }

                @Override
                public String encode(String tonelessSyllable) {
                    return tonelessSyllable;
                }

                @Override
                public String normalizeQuery(String query) {
                    return normalizeLatin(query);
                }

                @Override
                public String toString() {
                    return "identity";
                }
            };
}
