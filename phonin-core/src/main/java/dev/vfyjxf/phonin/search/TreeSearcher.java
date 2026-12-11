package dev.vfyjxf.phonin.search;

import dev.vfyjxf.phonin.CasePolicy;
import dev.vfyjxf.phonin.MatchMode;
import dev.vfyjxf.phonin.PhonInEngine;
import dev.vfyjxf.phonin.PhonInSnapshot;
import dev.vfyjxf.phonin.match.Backtrack;
import dev.vfyjxf.phonin.match.CharNode;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.locks.ReentrantReadWriteLock;

/**
 * Thread-safe, hot-reloadable {@link Searcher} backed by a {@link CodepointTrie}.
 *
 * <p>Because the trie is keyed solely by raw Unicode codepoints, changing keyboard, fuzzy rules,
 * abbreviation policy, tone policy, or dictionaries on the bound {@link PhonInEngine} takes effect
 * immediately on the next {@link #search(String)} call in O(1) with zero trie rebuild.
 */
public final class TreeSearcher<T> implements Searcher<T> {

    private final PhonInEngine engine;
    private final MatchMode mode;
    private final boolean exact;
    private final boolean partial;

    private final ReentrantReadWriteLock lock = new ReentrantReadWriteLock();
    private final Compressor pool = new Compressor();
    private final List<T> objects = new ArrayList<>();
    private final CodepointTrie trie = new CodepointTrie();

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
                    return pool.codepoint(pos);
                }

                @Override
                public boolean poolEnd(int pos) {
                    return pool.end(pos);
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

    public TreeSearcher(PhonInEngine engine, MatchMode mode) {
        this.engine = Objects.requireNonNull(engine, "engine");
        this.mode = Objects.requireNonNull(mode, "mode");
        this.exact = mode == MatchMode.EXACT;
        this.partial = !exact;
    }

    @Override
    public void put(String name, T identifier) {
        Objects.requireNonNull(name, "name");
        lock.writeLock().lock();
        try {
            int pos = pool.put(name);
            int id = objects.size();
            int anchors = mode == MatchMode.CONTAINS ? Math.max(1, pool.size() - pos - 1) : 1;
            trie.insert(insertGuide, pos, anchors, id);
            objects.add(identifier);
        } finally {
            lock.writeLock().unlock();
        }
    }

    @Override
    public List<T> search(String query) {
        PhonInSnapshot snap = engine.snapshot();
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
        // TreeSearcher's trie is codepoint-only and reads engine.snapshot() per search; no rebuild
        // is ever required on hot reload.
    }

    @Override
    public void clear() {
        lock.writeLock().lock();
        try {
            pool.clear();
            objects.clear();
            trie.clear();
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
            this.poolArr = pool.rawElements();
            this.poolSize = pool.size();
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
            return snap.fingerprint();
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
            return snap.charNode(key);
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
            return snap.charNode(key).matchBits(query, queryOff, partial);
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
            return snap.charNode(poolArr[pos]).matchBits(query, queryOff, partial);
        }
    }
}
