package dev.vfyjxf.phonin;

import dev.vfyjxf.phonin.dict.CharEntry;
import dev.vfyjxf.phonin.dict.DictionaryStack;
import dev.vfyjxf.phonin.dict.Reading;
import dev.vfyjxf.phonin.index.IndexedChar;
import dev.vfyjxf.phonin.index.PhoneticIndexer;
import dev.vfyjxf.phonin.index.PhoneticToken;
import dev.vfyjxf.phonin.index.PhoneticTokenOptions;
import dev.vfyjxf.phonin.match.Backtrack;
import dev.vfyjxf.phonin.match.CharNode;
import dev.vfyjxf.phonin.match.CharNodes;
import dev.vfyjxf.phonin.util.Codepoints;
import dev.vfyjxf.phonin.util.Hashes;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Immutable, thread-safe runtime snapshot combining a {@link PhonInConfig} and a {@link
 * DictionaryStack}. Published atomically by {@link PhonInEngine} on initialization and hot reload.
 *
 * <p>Uses flat, fence-free BMP lookup tables ({@code CharNode[65536]} and {@code Object[65536]},
 * safely published via {@code final} field semantics since {@link CharNode} and {@link IndexedChar}
 * have exclusively {@code final} fields) plus single-pass zero-allocation BMP direct matching.
 */
public final class PhonInSnapshot {

    private static final Object NO_INDEXED_CHAR = new Object();

    private final long generation;
    private final long fingerprint;
    private final PhonInConfig config;
    private final DictionaryStack dictionaries;
    private final boolean preciseMode;
    private final boolean sensitiveIdentity;
    private final boolean identityLatinKeyboard;

    // Flat BMP tables: 1 single array load, zero boxing, zero volatile barrier on steady-state hit
    private final CharNode[] bmpNodes = new CharNode[65536];
    private final long[] bmpFirstLo = new long[65536];
    private final long[] bmpFirstHi = new long[65536];
    private final ConcurrentHashMap<Integer, CharNode> extNodeCache = new ConcurrentHashMap<>(16);

    private final Object[] bmpIndexed = new Object[65536];
    private final ConcurrentHashMap<Integer, Object> extIndexCache = new ConcurrentHashMap<>(16);

    public PhonInSnapshot(long generation, PhonInConfig config, DictionaryStack dictionaries) {
        this.generation = generation;
        this.config = Objects.requireNonNull(config, "config");
        this.dictionaries = Objects.requireNonNull(dictionaries, "dictionaries");
        this.fingerprint = Hashes.mixLong(config.fingerprint(), dictionaries.contentHash());
        this.preciseMode =
                config.polyphoneMode() == PolyphoneMode.PRECISE && !config.isMultiScript();
        this.sensitiveIdentity =
                config.casePolicy() == CasePolicy.SENSITIVE && config.keyboard().isIdentity();
        this.identityLatinKeyboard = config.keyboard() == Keyboard.IDENTITY;
    }

    public long generation() {
        return generation;
    }

    /**
     * Content fingerprint combining config and dictionary hashes; changes whenever indexable
     * phonetic output could differ.
     */
    public long fingerprint() {
        return fingerprint;
    }

    public PhonInConfig config() {
        return config;
    }

    public DictionaryStack dictionaries() {
        return dictionaries;
    }

    /**
     * Normalize a raw user query according to the active keyboard and case policy.
     */
    public String normalizeQuery(String query) {
        if (query == null || query.isEmpty()) {
            return "";
        }
        if (sensitiveIdentity) {
            return query;
        }
        if (identityLatinKeyboard) {
            return Keyboard.normalizeLatin(query);
        }
        return config.keyboard().normalizeQuery(query);
    }

    /**
     * Canonicalize a toneless syllable under the active fuzzy rules (used for zero-bloat fuzzy
     * lookup in Lucene and inverted indexes).
     */
    public String canonicalizeSyllable(String syllable) {
        return config.effectiveFuzzyRules().canonicalize(syllable);
    }

    /**
     * Return (and cache) the {@link CharNode} for {@code codepoint} under this snapshot's config
     * and dictionaries. Zero-boxing and fence-free on steady-state BMP hits.
     */
    public CharNode charNode(int codepoint) {
        if ((codepoint & ~0xFFFF) == 0) {
            return charNodeBmp((char) codepoint);
        }
        CharNode cached = extNodeCache.get(codepoint);
        if (cached != null) {
            return cached;
        }
        CharNode built = buildCharNode(codepoint, null);
        CharNode prior = extNodeCache.putIfAbsent(codepoint, built);
        return prior != null ? prior : built;
    }

    /**
     * Single-instruction BMP {@link CharNode} lookup.
     */
    public CharNode charNodeBmp(char ch) {
        CharNode node = bmpNodes[ch];
        if (node != null) {
            return node;
        }
        node = buildCharNode(ch, null);
        bmpNodes[ch] = node;
        bmpFirstLo[ch] = node.firstAsciiLo();
        bmpFirstHi[ch] = node.firstAsciiHi();
        return node;
    }

    /**
     * Return (and cache) the precomputed {@link IndexedChar} for {@code codepoint}, or {@code null}
     * if {@code codepoint} has no phonetic readings in this snapshot.
     */
    public IndexedChar indexedChar(int codepoint) {
        if ((codepoint & ~0xFFFF) == 0) {
            return indexedCharBmp((char) codepoint);
        }
        Object cached = extIndexCache.get(codepoint);
        if (cached != null) {
            return cached == NO_INDEXED_CHAR ? null : (IndexedChar) cached;
        }
        Object built = buildIndexedChar(codepoint);
        Object prior = extIndexCache.putIfAbsent(codepoint, built);
        Object res = prior != null ? prior : built;
        return res == NO_INDEXED_CHAR ? null : (IndexedChar) res;
    }

    /**
     * Fast-path BMP {@link IndexedChar} lookup.
     */
    public IndexedChar indexedCharBmp(char ch) {
        Object entry = bmpIndexed[ch];
        if (entry != null) {
            return entry == NO_INDEXED_CHAR ? null : (IndexedChar) entry;
        }
        Object built = buildIndexedChar(ch);
        bmpIndexed[ch] = built;
        return built == NO_INDEXED_CHAR ? null : (IndexedChar) built;
    }

    private Object buildIndexedChar(int codepoint) {
        PhoneticSpec spec =
                config.isMultiScript() ? config.router().route(codepoint) : config.spec();
        if (spec == null) {
            return NO_INDEXED_CHAR;
        }
        CharEntry entry = dictionaries.charEntry(spec, codepoint);
        if (entry == null || entry.isEmpty()) {
            return NO_INDEXED_CHAR;
        }
        return IndexedChar.compile(codepoint, entry, config);
    }

    /**
     * Build a {@link CharNode} for {@code codepoint}, optionally restricted to a forced normalized
     * reading (for {@link PolyphoneMode#PRECISE}).
     */
    public CharNode buildCharNode(int codepoint, String forcedNormalized) {
        PhoneticSpec spec =
                config.isMultiScript() ? config.router().route(codepoint) : config.spec();
        if (spec == null) {
            return CharNode.literal(codepoint, config.casePolicy());
        }
        CharEntry entry = dictionaries.charEntry(spec, codepoint);
        if (entry == null || entry.isEmpty()) {
            return CharNode.literal(codepoint, config.casePolicy());
        }
        if (forcedNormalized == null) {
            return CharNodes.fromEntry(codepoint, entry, config);
        }
        String forcedSyl = spec.toneConvention().strip(forcedNormalized);
        for (Reading r : entry.readingsArray()) {
            if (r.syllable.equals(forcedSyl)) {
                return CharNodes.fromReadings(codepoint, new Reading[] {r}, config);
            }
        }
        return CharNodes.fromEntry(codepoint, entry, config);
    }

    //region direct matching (single-pass zero-allocation BMP fast path)

    public boolean contains(String text, String query) {
        if (text == null || query == null) {
            return false;
        }
        return containsNormalized(text, normalizeQuery(query));
    }

    boolean containsNormalized(String text, String norm) {
        if (norm.isEmpty()) {
            return true;
        }
        int tLen = text.length();
        if (tLen == 0) {
            return false;
        }
        if (!preciseMode) {
            char q0 = norm.charAt(0);
            int qLen = norm.length();
            CharNode[] nodes = bmpNodes;
            if (q0 < 128) {
                long[] maskTable;
                long bit;
                if (q0 < 64) {
                    maskTable = bmpFirstLo;
                    bit = 1L << q0;
                } else {
                    maskTable = bmpFirstHi;
                    bit = 1L << (q0 - 64);
                }
                for (int i = 0; i < tLen; i++) {
                    char ch = text.charAt(i);
                    long mask = maskTable[ch];
                    if ((mask & bit) == 0L) {
                        if (mask != 0L) {
                            continue;
                        }
                        if (ch >= Character.MIN_HIGH_SURROGATE
                                && ch <= Character.MAX_LOW_SURROGATE) {
                            return containsCodepoints(text, norm);
                        }
                        CharNode node = nodes[ch];
                        if (node == null) {
                            node = charNodeBmp(ch);
                        }
                        if ((maskTable[ch] & bit) == 0L) {
                            continue;
                        }
                        int r = runBmpAt(node, text, i, tLen, norm, 0, qLen, true);
                        if (r == 1) {
                            return true;
                        }
                        if (r < 0) {
                            return containsCodepoints(text, norm);
                        }
                        continue;
                    }
                    CharNode node = nodes[ch];
                    if (node == null) {
                        node = charNodeBmp(ch);
                    }
                    int r = runBmpAt(node, text, i, tLen, norm, 0, qLen, true);
                    if (r == 1) {
                        return true;
                    }
                    if (r < 0) {
                        return containsCodepoints(text, norm);
                    }
                }
                return false;
            }
            for (int i = 0; i < tLen; i++) {
                char ch = text.charAt(i);
                if (ch >= Character.MIN_HIGH_SURROGATE && ch <= Character.MAX_LOW_SURROGATE) {
                    return containsCodepoints(text, norm);
                }
                CharNode node = nodes[ch];
                if (node == null) {
                    node = charNodeBmp(ch);
                }
                int r = runBmpAt(node, text, i, tLen, norm, 0, qLen, true);
                if (r == 1) {
                    return true;
                }
                if (r < 0) {
                    return containsCodepoints(text, norm);
                }
            }
            return false;
        }
        return containsCodepoints(text, norm);
    }

    private boolean containsCodepoints(String text, String norm) {
        int[] cps = Codepoints.toCodepoints(text);
        if (cps.length == 0) {
            return false;
        }
        SnapshotSource src = sourceFor(cps, norm, true);
        for (int i = 0; i < cps.length; i++) {
            if (Backtrack.run(src, i, norm, 0, true)) {
                return true;
            }
        }
        return false;
    }

    public boolean begins(String text, String query) {
        if (text == null || query == null) {
            return false;
        }
        return beginsNormalized(text, normalizeQuery(query));
    }

    boolean beginsNormalized(String text, String norm) {
        if (norm.isEmpty()) {
            return true;
        }
        int tLen = text.length();
        if (tLen == 0) {
            return false;
        }
        if (!preciseMode) {
            int r = runBmp(text, 0, tLen, norm, 0, norm.length(), true);
            if (r >= 0) {
                return r == 1;
            }
        }
        int[] cps = Codepoints.toCodepoints(text);
        if (cps.length == 0) {
            return false;
        }
        return Backtrack.run(sourceFor(cps, norm, true), 0, norm, 0, true);
    }

    public boolean matches(String text, String query) {
        if (text == null || query == null) {
            return false;
        }
        return matchesNormalized(text, normalizeQuery(query));
    }

    boolean matchesNormalized(String text, String norm) {
        int tLen = text.length();
        if (tLen == 0) {
            return norm.isEmpty();
        }
        if (norm.isEmpty()) {
            return false;
        }
        if (!preciseMode) {
            int r = runBmp(text, 0, tLen, norm, 0, norm.length(), false);
            if (r >= 0) {
                return r == 1;
            }
        }
        int[] cps = Codepoints.toCodepoints(text);
        if (cps.length == 0) {
            return norm.isEmpty();
        }
        return Backtrack.run(sourceFor(cps, norm, false), 0, norm, 0, false);
    }

    /**
     * Find the first matching span of {@code query} inside {@code text}, or {@code null} if not
     * found.
     */
    public MatchSpan findFirst(String text, String query) {
        if (text == null || query == null) {
            return null;
        }
        return findFirstNormalized(text, normalizeQuery(query));
    }

    MatchSpan findFirstNormalized(String text, String norm) {
        if (norm.isEmpty()) {
            return new MatchSpan(0, 0, 0, 0);
        }
        int tLen = text.length();
        if (tLen == 0) {
            return null;
        }
        if (!preciseMode && !hasSurrogates(text, tLen)) {
            char q0 = norm.charAt(0);
            boolean q0Ascii = q0 < 128;
            int qLen = norm.length();
            for (int i = 0; i < tLen; i++) {
                CharNode node = charNodeBmp(text.charAt(i));
                if (q0Ascii && !node.canStartWithAscii(q0)) {
                    continue;
                }
                int end = findEndBmpAt(node, text, i, tLen, norm, 0, qLen, true);
                if (end > i) {
                    return new MatchSpan(i, end, i, end);
                }
            }
            return null;
        }
        int[] cps = Codepoints.toCodepoints(text);
        if (cps.length == 0) {
            return null;
        }
        SnapshotSource src = sourceFor(cps, norm, true);
        for (int i = 0; i < cps.length; i++) {
            int endCp = Backtrack.findEnd(src, i, norm, 0, true);
            if (endCp > i) {
                int[] offsets = Codepoints.utf16Offsets(text, cps.length);
                return new MatchSpan(offsets[i], offsets[endCp], i, endCp);
            }
        }
        return null;
    }

    /**
     * Find all non-overlapping matching spans of {@code query} inside {@code text} in ascending
     * order.
     */
    public List<MatchSpan> findAll(String text, String query) {
        if (text == null || query == null) {
            return Collections.emptyList();
        }
        return findAllNormalized(text, normalizeQuery(query));
    }

    List<MatchSpan> findAllNormalized(String text, String norm) {
        if (norm.isEmpty()) {
            return Collections.emptyList();
        }
        int tLen = text.length();
        if (tLen == 0) {
            return Collections.emptyList();
        }
        if (!preciseMode && !hasSurrogates(text, tLen)) {
            char q0 = norm.charAt(0);
            boolean q0Ascii = q0 < 128;
            int qLen = norm.length();
            List<MatchSpan> spans = new ArrayList<>();
            int i = 0;
            while (i < tLen) {
                CharNode node = charNodeBmp(text.charAt(i));
                if (q0Ascii && !node.canStartWithAscii(q0)) {
                    i++;
                    continue;
                }
                int end = findEndBmpAt(node, text, i, tLen, norm, 0, qLen, true);
                if (end > i) {
                    spans.add(new MatchSpan(i, end, i, end));
                    i = end;
                } else {
                    i++;
                }
            }
            return spans;
        }
        int[] cps = Codepoints.toCodepoints(text);
        if (cps.length == 0) {
            return Collections.emptyList();
        }
        SnapshotSource src = sourceFor(cps, norm, true);
        int[] offsets = null;
        List<MatchSpan> spans = new ArrayList<>();
        int i = 0;
        while (i < cps.length) {
            int endCp = Backtrack.findEnd(src, i, norm, 0, true);
            if (endCp > i) {
                if (offsets == null) {
                    offsets = Codepoints.utf16Offsets(text, cps.length);
                }
                spans.add(new MatchSpan(offsets[i], offsets[endCp], i, endCp));
                i = endCp;
            } else {
                i++;
            }
        }
        return spans;
    }

    /**
     * Returns {@code 1} for match, {@code 0} for no match, {@code -1} if a surrogate char was
     * encountered (caller falls back to codepoint path).
     */
    private int runBmp(
            String text, int pos, int tLen, String query, int queryOff, int qLen, boolean partial) {
        if (queryOff == qLen) {
            return (partial || pos >= tLen) ? 1 : 0;
        }
        if (pos >= tLen) {
            return 0;
        }
        char ch = text.charAt(pos);
        if (ch >= Character.MIN_HIGH_SURROGATE && ch <= Character.MAX_LOW_SURROGATE) {
            return -1;
        }
        CharNode node = bmpNodes[ch];
        if (node == null) {
            node = charNodeBmp(ch);
        }
        return runBmpAt(node, text, pos, tLen, query, queryOff, qLen, partial);
    }

    private int runBmpAt(
            CharNode node,
            String text,
            int pos,
            int tLen,
            String query,
            int queryOff,
            int qLen,
            boolean partial) {
        int bits = node.matchBits(query, queryOff, partial);
        if (bits == 0) {
            return 0;
        }
        if (pos + 1 >= tLen) {
            int rem = qLen - queryOff;
            return (rem < 32 && (bits & (1 << rem)) != 0) ? 1 : 0;
        }
        int v = bits;
        while (v != 0) {
            int step = Integer.numberOfTrailingZeros(v);
            v &= (v - 1);
            int nextOff = queryOff + step;
            if (nextOff == qLen) {
                if (partial) {
                    return 1;
                }
            } else {
                int r = runBmp(text, pos + 1, tLen, query, nextOff, qLen, partial);
                if (r != 0) {
                    return r;
                }
            }
        }
        return 0;
    }

    private int findEndBmp(
            String text, int pos, int tLen, String query, int queryOff, int qLen, boolean partial) {
        if (queryOff == qLen) {
            return (partial || pos >= tLen) ? pos : -1;
        }
        if (pos >= tLen) {
            return -1;
        }
        return findEndBmpAt(
                charNodeBmp(text.charAt(pos)), text, pos, tLen, query, queryOff, qLen, partial);
    }

    private int findEndBmpAt(
            CharNode node,
            String text,
            int pos,
            int tLen,
            String query,
            int queryOff,
            int qLen,
            boolean partial) {
        int bits = node.matchBits(query, queryOff, partial);
        if (bits == 0) {
            return -1;
        }
        if (pos + 1 >= tLen) {
            int rem = qLen - queryOff;
            return (rem < 32 && (bits & (1 << rem)) != 0) ? pos + 1 : -1;
        }
        int v = bits;
        while (v != 0) {
            int step = Integer.numberOfTrailingZeros(v);
            v &= (v - 1);
            int nextOff = queryOff + step;
            if (nextOff == qLen) {
                if (partial) {
                    return pos + 1;
                }
            } else {
                int end = findEndBmp(text, pos + 1, tLen, query, nextOff, qLen, partial);
                if (end >= 0) {
                    return end;
                }
            }
        }
        return -1;
    }

    private static boolean hasSurrogates(String text, int len) {
        for (int i = 0; i < len; i++) {
            char c = text.charAt(i);
            if (c >= Character.MIN_HIGH_SURROGATE && c <= Character.MAX_LOW_SURROGATE) {
                return true;
            }
        }
        return false;
    }

    /**
     * Pre-compile a thread-safe {@link CompiledQuery} pinned to this snapshot.
     */
    public CompiledQuery compile(String query) {
        return new CompiledQuery(this, normalizeQuery(query));
    }

    //endregion
    //region indexing / tokenization

    public List<PhoneticToken> tokenize(String text, PhoneticTokenOptions options) {
        return PhoneticIndexer.tokenize(text, this, options);
    }

    public Set<String> extractIndexTerms(String text, PhoneticTokenOptions options) {
        return PhoneticIndexer.extractIndexTerms(text, this, options);
    }

    //endregion

    private SnapshotSource sourceFor(int[] cps, String query, boolean partial) {
        String[] forced =
                preciseMode ? dictionaries.polyphoneTable(config.spec()).segment(cps) : null;
        return new SnapshotSource(cps, forced, query, partial);
    }

    private final class SnapshotSource implements Backtrack.Source {
        private final int[] cps;
        private final String[] forced;
        private final String query;
        private final boolean partial;

        SnapshotSource(int[] cps, String[] forced, String query, boolean partial) {
            this.cps = cps;
            this.forced = forced;
            this.query = query;
            this.partial = partial;
        }

        @Override
        public boolean end(int pos) {
            return pos >= cps.length;
        }

        @Override
        public int matchBitsAt(int pos, int queryOff) {
            CharNode node =
                    (forced != null && forced[pos] != null)
                            ? buildCharNode(cps[pos], forced[pos])
                            : charNode(cps[pos]);
            return node.matchBits(query, queryOff, partial);
        }
    }
}
