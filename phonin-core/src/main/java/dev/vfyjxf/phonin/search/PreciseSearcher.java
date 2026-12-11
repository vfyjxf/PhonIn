package dev.vfyjxf.phonin.search;

import dev.vfyjxf.phonin.CasePolicy;
import dev.vfyjxf.phonin.MatchMode;
import dev.vfyjxf.phonin.PhonInConfig;
import dev.vfyjxf.phonin.PhonInEngine;
import dev.vfyjxf.phonin.PhonInSnapshot;
import dev.vfyjxf.phonin.PolyphoneMode;
import dev.vfyjxf.phonin.match.Backtrack;
import dev.vfyjxf.phonin.match.CharNode;
import dev.vfyjxf.phonin.util.Codepoints;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.locks.ReentrantReadWriteLock;

/**
 * Thread-safe, hot-reloadable {@link Searcher} supporting {@link PolyphoneMode#PRECISE} with
 * trie-based pruning over interned {@code (codepoint, forcedReading)} phonetic keys.
 *
 * <p>On hot reload:
 *
 * <ul>
 *   <li>If only keyboard / fuzzy / abbrev / tone / char-table changed (same polyphone table and
 *       mode), only {@link #keyToCharNode} is rebuilt in O(unique keys) without rebuilding the
 *       trie.
 *   <li>If the polyphone table or {@link PolyphoneMode} changed, the interned trie is cleanly
 *       rebuilt from stored raw names.
 * </ul>
 */
public final class PreciseSearcher<T> implements Searcher<T> {

    private static final int KEY_BASE = 0x110000;

    private final PhonInEngine engine;
    private final MatchMode mode;
    private final boolean exact;
    private final boolean partial;

    private final ReentrantReadWriteLock lock = new ReentrantReadWriteLock();
    private final List<String> rawNames = new ArrayList<>();
    private final List<T> objects = new ArrayList<>();

    private final Int2ObjectOpenHashMap<Object2IntOpenHashMap<String>> internMap =
            new Int2ObjectOpenHashMap<>();
    private final Int2ObjectOpenHashMap<KeySpec> keySpecs = new Int2ObjectOpenHashMap<>();
    private final Int2ObjectMap<CharNode> keyToCharNode = new Int2ObjectOpenHashMap<>();
    private final IntArrayList keyPool = new IntArrayList();
    private final CodepointTrie trie = new CodepointTrie();
    private int nextKey = KEY_BASE;

    private long syncedGeneration = -1L;
    private long syncedPolyphoneSignature = Long.MIN_VALUE;

    private final CodepointTrie.Guide insertGuide =
            new CodepointTrie.Guide() {
                @Override
                public boolean exact() {
                    return exact;
                }

                @Override
                public String query() {
                    return "";
                }

                @Override
                public int queryLength() {
                    return 0;
                }

                @Override
                public long snapshotFingerprint() {
                    return 0L;
                }

                @Override
                public CasePolicy casePolicy() {
                    return CasePolicy.IGNORE_ASCII;
                }

                @Override
                public char queryCharAt(int offset) {
                    return 0;
                }

                @Override
                public int queryCodepointAt(int offset) {
                    return 0;
                }

                @Override
                public CharNode charNodeForKey(int key) {
                    return null;
                }

                @Override
                public int keyAt(int pos) {
                    return keyPool.getInt(pos);
                }

                @Override
                public boolean poolEnd(int pos) {
                    return poolEndInternal(pos);
                }

                @Override
                public int matchBits(int key, int queryOff) {
                    return 0;
                }

                @Override
                public boolean check(int queryOff, int pos) {
                    return false;
                }
            };

    public PreciseSearcher(PhonInEngine engine, MatchMode mode) {
        this.engine = Objects.requireNonNull(engine, "engine");
        this.mode = Objects.requireNonNull(mode, "mode");
        this.exact = mode == MatchMode.EXACT;
        this.partial = !exact;
        syncWith(engine.snapshot());
    }

    @Override
    public void put(String name, T identifier) {
        Objects.requireNonNull(name, "name");
        PhonInSnapshot snap = engine.snapshot();
        lock.writeLock().lock();
        try {
            syncUnderWriteLock(snap);
            int id = objects.size();
            rawNames.add(name);
            objects.add(identifier);
            indexOne(snap, name, id);
        } finally {
            lock.writeLock().unlock();
        }
    }

    @Override
    public List<T> search(String query) {
        PhonInSnapshot snap = engine.snapshot();
        if (snap.generation() != syncedGeneration) {
            syncWith(snap);
        }
        String norm = snap.normalizeQuery(query);
        lock.readLock().lock();
        try {
            int count = objects.size();
            if (count == 0) {
                return new ArrayList<>(0);
            }
            SearchGuide guide = new SearchGuide(snap, norm);
            BitSet hits = new BitSet(count);
            trie.collect(guide, hits);
            return SearcherResults.collect(objects, hits);
        } finally {
            lock.readLock().unlock();
        }
    }

    @Override
    public void refresh() {
        syncWith(engine.snapshot());
    }

    @Override
    public void clear() {
        lock.writeLock().lock();
        try {
            rawNames.clear();
            objects.clear();
            clearIndexStructures();
        } finally {
            lock.writeLock().unlock();
        }
    }

    @Override
    public int size() {
        lock.readLock().lock();
        try {
            return objects.size();
        } finally {
            lock.readLock().unlock();
        }
    }

    @Override
    public MatchMode mode() {
        return mode;
    }

    @Override
    public PhonInEngine engine() {
        return engine;
    }

    private void syncWith(PhonInSnapshot snap) {
        lock.writeLock().lock();
        try {
            syncUnderWriteLock(snap);
        } finally {
            lock.writeLock().unlock();
        }
    }

    private void syncUnderWriteLock(PhonInSnapshot snap) {
        if (snap.generation() == syncedGeneration) {
            return;
        }
        long polySig = polyphoneSignature(snap);
        if (syncedGeneration < 0 || polySig != syncedPolyphoneSignature) {
            clearIndexStructures();
            for (int i = 0; i < rawNames.size(); i++) {
                indexOne(snap, rawNames.get(i), i);
            }
            syncedPolyphoneSignature = polySig;
        } else {
            // Fast hot-reload: polyphone segmentation is unchanged, only rebuild CharNodes!
            keyToCharNode.clear();
            for (Int2ObjectMap.Entry<KeySpec> e : keySpecs.int2ObjectEntrySet()) {
                KeySpec ks = e.getValue();
                keyToCharNode.put(e.getIntKey(), snap.buildCharNode(ks.codepoint, ks.forced));
            }
        }
        syncedGeneration = snap.generation();
    }

    private void clearIndexStructures() {
        internMap.clear();
        keySpecs.clear();
        keyToCharNode.clear();
        keyPool.clear();
        trie.clear();
        nextKey = KEY_BASE;
    }

    private void indexOne(PhonInSnapshot snap, String name, int id) {
        int[] cps = Codepoints.toCodepoints(name);
        PhonInConfig cfg = snap.config();
        String[] forced =
                (cfg.polyphoneMode() == PolyphoneMode.PRECISE && !cfg.isMultiScript())
                        ? snap.dictionaries().polyphoneTable(cfg.spec()).segment(cps)
                        : null;
        int poolStart = keyPool.size();
        for (int i = 0; i < cps.length; i++) {
            keyPool.add(internKey(snap, cps[i], forced == null ? null : forced[i]));
        }
        keyPool.add(0);
        int anchors = mode == MatchMode.CONTAINS ? Math.max(1, cps.length) : 1;
        trie.insert(insertGuide, poolStart, anchors, id);
    }

    private int internKey(PhonInSnapshot snap, int codepoint, String forcedNormalized) {
        if (forcedNormalized == null) {
            if (!keyToCharNode.containsKey(codepoint)) {
                keySpecs.put(codepoint, new KeySpec(codepoint, null));
                keyToCharNode.put(codepoint, snap.buildCharNode(codepoint, null));
            }
            return codepoint;
        }
        Object2IntOpenHashMap<String> bySyllable = internMap.get(codepoint);
        if (bySyllable == null) {
            bySyllable = new Object2IntOpenHashMap<>();
            bySyllable.defaultReturnValue(-1);
            internMap.put(codepoint, bySyllable);
        } else {
            int existing = bySyllable.getInt(forcedNormalized);
            if (existing >= 0) {
                return existing;
            }
        }
        int key = nextKey++;
        bySyllable.put(forcedNormalized, key);
        keySpecs.put(key, new KeySpec(codepoint, forcedNormalized));
        keyToCharNode.put(key, snap.buildCharNode(codepoint, forcedNormalized));
        return key;
    }

    private static long polyphoneSignature(PhonInSnapshot snap) {
        PhonInConfig cfg = snap.config();
        if (cfg.polyphoneMode() != PolyphoneMode.PRECISE || cfg.isMultiScript()) {
            return 0L;
        }
        return snap.dictionaries().polyphoneTable(cfg.spec()).contentHash()
                ^ ((long) cfg.spec().id().hashCode() << 32);
    }

    private boolean poolEndInternal(int pos) {
        return pos >= keyPool.size() || keyPool.getInt(pos) == 0;
    }

    private static final class KeySpec {
        final int codepoint;
        final String forced;

        KeySpec(int codepoint, String forced) {
            this.codepoint = codepoint;
            this.forced = forced;
        }
    }

    private final class SearchGuide implements CodepointTrie.Guide, Backtrack.Source {
        private final PhonInSnapshot snap;
        private final String query;
        private final int queryLen;
        private final int[] poolArr;
        private final int poolSize;

        SearchGuide(PhonInSnapshot snap, String query) {
            this.snap = snap;
            this.query = query;
            this.queryLen = query.length();
            this.poolArr = keyPool.elements();
            this.poolSize = keyPool.size();
        }

        @Override
        public boolean exact() {
            return exact;
        }

        @Override
        public String query() {
            return query;
        }

        @Override
        public int queryLength() {
            return queryLen;
        }

        @Override
        public long snapshotFingerprint() {
            return snap.fingerprint() ^ syncedGeneration;
        }

        @Override
        public CasePolicy casePolicy() {
            return snap.config().casePolicy();
        }

        @Override
        public char queryCharAt(int offset) {
            return query.charAt(offset);
        }

        @Override
        public int queryCodepointAt(int offset) {
            return query.codePointAt(offset);
        }

        @Override
        public CharNode charNodeForKey(int key) {
            return keyToCharNode.get(key);
        }

        @Override
        public int keyAt(int pos) {
            return poolArr[pos];
        }

        @Override
        public boolean poolEnd(int pos) {
            return pos >= poolSize || poolArr[pos] == 0;
        }

        @Override
        public int matchBits(int key, int queryOff) {
            return keyToCharNode.get(key).matchBits(query, queryOff, partial);
        }

        @Override
        public boolean check(int queryOff, int pos) {
            return Backtrack.run(this, pos, query, queryOff, partial);
        }

        @Override
        public boolean end(int pos) {
            return pos >= poolSize || poolArr[pos] == 0;
        }

        @Override
        public int matchBitsAt(int pos, int queryOff) {
            return keyToCharNode.get(poolArr[pos]).matchBits(query, queryOff, partial);
        }
    }
}
