package dev.vfyjxf.phonin.match;

/**
 * Shared backtracking kernel for boolean matching and exact end-position span extraction.
 */
public final class Backtrack {

    /**
     * Per-position bitmask supplier.
     */
    public interface Source {
        boolean end(int pos);

        int matchBitsAt(int pos, int queryOff);
    }

    private Backtrack() {}

    /**
     * Fast boolean backtracking (zero allocations, TZCNT bit-scan).
     */
    public static boolean run(Source src, int pos, String query, int queryOff, boolean partial) {
        int qLen = query.length();
        if (queryOff == qLen) {
            return partial || src.end(pos);
        }
        if (src.end(pos)) {
            return false;
        }
        int bits = src.matchBitsAt(pos, queryOff);
        if (bits == 0) {
            return false;
        }
        if (src.end(pos + 1)) {
            int rem = qLen - queryOff;
            return rem < 32 && (bits & (1 << rem)) != 0;
        }
        int v = bits;
        while (v != 0) {
            int i = Integer.numberOfTrailingZeros(v);
            v &= (v - 1);
            if (run(src, pos + 1, query, queryOff + i, partial)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Backtracking that returns the exclusive end position in {@code src} when the query matches
     * starting at {@code pos}, or {@code -1} if no match exists. Used to produce exact {@link
     * dev.vfyjxf.phonin.MatchSpan}s for search highlighting and scoring.
     */
    public static int findEnd(Source src, int pos, String query, int queryOff, boolean partial) {
        int qLen = query.length();
        if (queryOff == qLen) {
            return (partial || src.end(pos)) ? pos : -1;
        }
        if (src.end(pos)) {
            return -1;
        }
        int bits = src.matchBitsAt(pos, queryOff);
        if (bits == 0) {
            return -1;
        }
        if (src.end(pos + 1)) {
            int rem = qLen - queryOff;
            return (rem < 32 && (bits & (1 << rem)) != 0) ? pos + 1 : -1;
        }
        int v = bits;
        while (v != 0) {
            int i = Integer.numberOfTrailingZeros(v);
            v &= (v - 1);
            int end = findEnd(src, pos + 1, query, queryOff + i, partial);
            if (end >= 0) {
                return end;
            }
        }
        return -1;
    }
}
