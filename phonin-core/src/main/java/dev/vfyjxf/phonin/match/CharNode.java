package dev.vfyjxf.phonin.match;

import dev.vfyjxf.phonin.CasePolicy;
import dev.vfyjxf.phonin.util.Codepoints;
import dev.vfyjxf.phonin.util.IndexSet;
import java.util.Arrays;

/**
 * Immutable, cache-friendly phonetic matching lattice for a single Unicode codepoint.
 *
 * <p>Pre-flattens all phonetic {@link Phoneme} readings into contiguous surface arrays and builds a
 * 128-bit ASCII first-character bitmap so non-matching characters reject in 1-2 CPU cycles without
 * scanning surfaces or allocating objects.
 */
public final class CharNode {

    private static final Phoneme[] EMPTY_PHONEMES = new Phoneme[0];
    private static final String[] EMPTY_STRINGS = new String[0];
    private static final int[] EMPTY_INTS = new int[0];

    private final int foldedCodepoint;
    private final int charCount;
    private final CasePolicy casePolicy;
    private final Phoneme[] readings;

    // Flattened surface table (eliminates Phoneme[] indirection in hot loops)
    private final String[] flatSurfaces;
    private final int[] flatInitLens;
    private final boolean hasAbbrev;

    // 128-bit ASCII first-char acceptance bitmap (covers literal + all surfaces)
    private final long firstAsciiLo;
    private final long firstAsciiHi;
    // Non-ASCII surface first codepoints (e.g. Zhuyin Bopomofo, Korean Jamo); empty for Mandarin
    private final int[] nonAsciiSurfaceFirsts;

    public CharNode(int codepoint, CasePolicy casePolicy, Phoneme[] readings) {
        this.casePolicy = casePolicy;
        this.foldedCodepoint = Codepoints.foldCase(codepoint, casePolicy);
        this.charCount = Character.charCount(codepoint);
        this.readings = readings == null ? EMPTY_PHONEMES : readings;

        long lo = 0L;
        long hi = 0L;
        if (this.foldedCodepoint < 128) {
            if (this.foldedCodepoint < 64) {
                lo |= (1L << this.foldedCodepoint);
            } else {
                hi |= (1L << (this.foldedCodepoint - 64));
            }
            // If case-insensitive, also accept the uppercase ASCII letter in query
            if (casePolicy != CasePolicy.SENSITIVE
                    && this.foldedCodepoint >= 'a'
                    && this.foldedCodepoint <= 'z') {
                int upper = this.foldedCodepoint - ('a' - 'A');
                hi |= (1L << (upper - 64));
            }
        }

        int total = 0;
        for (int i = 0; i < this.readings.length; i++) {
            total += this.readings[i].surfaces().length;
        }
        if (total == 0) {
            this.flatSurfaces = EMPTY_STRINGS;
            this.flatInitLens = EMPTY_INTS;
            this.hasAbbrev = false;
            this.firstAsciiLo = lo;
            this.firstAsciiHi = hi;
            this.nonAsciiSurfaceFirsts = EMPTY_INTS;
            return;
        }

        String[] surfs = new String[total];
        int[] inits = new int[total];
        int[] nonAscii = null;
        int nonAsciiCount = 0;
        int count = 0;
        boolean anyAbbrev = false;

        for (int r = 0; r < this.readings.length; r++) {
            Phoneme p = this.readings[r];
            String[] ps = p.surfaces();
            int[] pi = p.initLens();
            boolean pAbbrev = pi.length > 0;
            for (int j = 0; j < ps.length; j++) {
                String s = ps[j];
                if (s == null || s.isEmpty()) {
                    continue;
                }
                int initLen = pAbbrev ? pi[j] : 0;
                // Deduplicate identical surfaces (keep larger initLen if both exist)
                int dup = -1;
                for (int k = 0; k < count; k++) {
                    if (surfs[k].equals(s)) {
                        dup = k;
                        break;
                    }
                }
                if (dup >= 0) {
                    if (initLen > inits[dup]) {
                        inits[dup] = initLen;
                    }
                    if (initLen > 0) {
                        anyAbbrev = true;
                    }
                    continue;
                }
                surfs[count] = s;
                inits[count] = initLen;
                if (initLen > 0) {
                    anyAbbrev = true;
                }
                count++;

                char c0 = s.charAt(0);
                if (c0 < 128) {
                    if (c0 < 64) {
                        lo |= (1L << c0);
                    } else {
                        hi |= (1L << (c0 - 64));
                    }
                } else {
                    int cp0 = s.codePointAt(0);
                    if (nonAscii == null) {
                        nonAscii = new int[4];
                    }
                    boolean seen = false;
                    for (int k = 0; k < nonAsciiCount; k++) {
                        if (nonAscii[k] == cp0) {
                            seen = true;
                            break;
                        }
                    }
                    if (!seen) {
                        if (nonAsciiCount == nonAscii.length) {
                            nonAscii = Arrays.copyOf(nonAscii, nonAsciiCount * 2);
                        }
                        nonAscii[nonAsciiCount++] = cp0;
                    }
                }
            }
        }

        this.flatSurfaces = count == total ? surfs : Arrays.copyOf(surfs, count);
        this.flatInitLens = count == total ? inits : Arrays.copyOf(inits, count);
        this.hasAbbrev = anyAbbrev;
        this.firstAsciiLo = lo;
        this.firstAsciiHi = hi;
        this.nonAsciiSurfaceFirsts =
                nonAsciiCount == 0 ? EMPTY_INTS : Arrays.copyOf(nonAscii, nonAsciiCount);
    }

    public static CharNode literal(int codepoint, CasePolicy casePolicy) {
        return new CharNode(codepoint, casePolicy, EMPTY_PHONEMES);
    }

    public Phoneme[] readings() {
        return readings;
    }

    public int foldedCodepoint() {
        return foldedCodepoint;
    }

    public CasePolicy casePolicy() {
        return casePolicy;
    }

    public long firstAsciiLo() {
        return firstAsciiLo;
    }

    public long firstAsciiHi() {
        return firstAsciiHi;
    }

    public int[] nonAsciiSurfaceFirsts() {
        return nonAsciiSurfaceFirsts;
    }

    /**
     * 1-cycle ASCII first-char acceptance check.
     */
    public boolean canStartWithAscii(char c) {
        return c < 64
                ? ((firstAsciiLo >>> c) & 1L) != 0L
                : ((firstAsciiHi >>> (c - 64)) & 1L) != 0L;
    }

    /**
     * Match against {@code query} starting at UTF-16 offset {@code start}, returning a bitmask of
     * consumable UTF-16 lengths.
     */
    public int matchBits(String query, int start, boolean partial) {
        int qLen = query.length();
        if (start >= qLen) {
            return 0;
        }
        char c0 = query.charAt(start);
        if (c0 < 128) {
            if (!canStartWithAscii(c0)) {
                return 0;
            }
            int bits = 0;
            int foldedQ =
                    (casePolicy != CasePolicy.SENSITIVE && c0 >= 'A' && c0 <= 'Z')
                            ? (c0 + ('a' - 'A'))
                            : c0;
            if (foldedQ == foldedCodepoint) {
                bits = (1 << charCount);
            }
            return matchFlatSurfaces(query, start, qLen, c0, partial, bits);
        }

        // Non-ASCII query char
        int bits = 0;
        int qCp =
                (Character.isHighSurrogate(c0) && start + 1 < qLen) ? query.codePointAt(start) : c0;
        if (Codepoints.foldCase(qCp, casePolicy) == foldedCodepoint) {
            bits = (1 << charCount);
        }
        if (nonAsciiSurfaceFirsts.length == 0) {
            return bits;
        }
        return matchFlatSurfaces(query, start, qLen, c0, partial, bits);
    }

    private int matchFlatSurfaces(
            String query, int start, int qLen, char c0, boolean partial, int bits) {
        String[] surfs = flatSurfaces;
        int n = surfs.length;
        if (n == 0) {
            return bits;
        }
        int rem = qLen - start;
        int[] inits = flatInitLens;
        boolean abbrev = hasAbbrev;
        for (int i = 0; i < n; i++) {
            String str = surfs[i];
            if (str.charAt(0) != c0) {
                continue;
            }
            int sLen = str.length();
            int max = rem < sLen ? rem : sLen;
            int size = 1;
            while (size < max && query.charAt(start + size) == str.charAt(size)) {
                size++;
            }
            if ((partial && size == rem) || size == sLen) {
                if (size < 32) {
                    bits |= (1 << size);
                }
            }
            if (abbrev) {
                int initLen = inits[i];
                if (initLen > 0 && size >= initLen && initLen < 32) {
                    bits |= (1 << initLen);
                }
            }
        }
        return bits;
    }

    public IndexSet match(String query, int start, boolean partial) {
        return new IndexSet(matchBits(query, start, partial));
    }
}
