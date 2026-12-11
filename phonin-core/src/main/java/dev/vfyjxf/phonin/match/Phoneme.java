package dev.vfyjxf.phonin.match;

import dev.vfyjxf.phonin.util.IndexSet;

/**
 * Immutable matchable surface group for one reading of a character (canonical surface plus fuzzy /
 * keyboard-mapped variants and optional abbreviation lengths).
 */
public final class Phoneme {

    private final String[] surfaces;
    private final int[] initLens;

    public Phoneme(String[] surfaces, int[] initLens) {
        this.surfaces = surfaces;
        this.initLens = initLens;
    }

    public String[] surfaces() {
        return surfaces;
    }

    int[] initLens() {
        return initLens;
    }

    public int matchBits(String query, int start, boolean partial) {
        int bits = 0;
        boolean abbrev = initLens.length > 0;
        int qLen = query.length();
        for (int i = 0; i < surfaces.length; i++) {
            String str = surfaces[i];
            int size = commonPrefix(query, str, start, qLen);
            if (partial && start + size == qLen) {
                if (size < 32) {
                    bits |= (1 << size);
                }
            } else if (size == str.length()) {
                if (size < 32) {
                    bits |= (1 << size);
                }
            }
            if (abbrev && initLens[i] > 0 && size >= initLens[i] && initLens[i] < 32) {
                bits |= (1 << initLens[i]);
            }
        }
        return bits;
    }

    public IndexSet match(String query, int start, boolean partial) {
        return new IndexSet(matchBits(query, start, partial));
    }

    private static int commonPrefix(String query, String surface, int start, int qLen) {
        int len = Math.min(qLen - start, surface.length());
        for (int i = 0; i < len; i++) {
            if (query.charAt(start + i) != surface.charAt(i)) {
                return i;
            }
        }
        return len;
    }

    @Override
    public String toString() {
        return surfaces.length > 0 ? surfaces[0] : "";
    }
}
