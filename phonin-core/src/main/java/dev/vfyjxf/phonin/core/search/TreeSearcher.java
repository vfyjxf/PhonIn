package dev.vfyjxf.phonin.core.search;

import dev.vfyjxf.phonin.MatchMode;
import dev.vfyjxf.phonin.Options;
import dev.vfyjxf.phonin.core.match.Accelerator;
import dev.vfyjxf.phonin.core.util.IndexSet;
import dev.vfyjxf.phonin.search.Searcher;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;

/**
 * A {@link Searcher} backed by a {@link CodepointTrie} over the indexed names. Ported from {@code
 * me.towdium.pinin.searchers.TreeSearcher}; changed from {@code char} to {@code int} codepoints so
 * supplementary-plane CJK is handled as single elements. ({@code NAcc}-style initial-index
 * descent-pruning was evaluated but measured ineffective — {@code NSlice} already compresses shared
 * prefixes, so few {@code NMap} branching nodes remain to prune — and is not used.)
 *
 * <p>Names live in a shared {@link Compressor} pool and are referenced by pool offset; the trie
 * keys are the codepoints themselves. For {@link MatchMode#CONTAINS}, each name is inserted at
 * every codepoint position (so the query may match anywhere); for {@link MatchMode#BEGINS}/
 * {@link MatchMode#EXACT}, only at position 0. Search descends the trie guided by {@link
 * Accelerator#get(int, int)} (the cached match-lengths for each codepoint at each query offset).
 * Results are deduplicated and returned in insertion order.
 */
public final class TreeSearcher<T> implements Searcher<T> {

    private final MatchMode mode;
    private final Options options;
    final Accelerator acc;
    final Compressor strs = new Compressor();
    private final List<T> objects = new ArrayList<>();
    private final CodepointTrie trie = new CodepointTrie();

    private final CodepointTrie.Guide guide =
            new CodepointTrie.Guide() {
                @Override
                public boolean exact() {
                    return mode == MatchMode.EXACT;
                }

                @Override
                public int queryLength() {
                    return acc.query().length();
                }

                @Override
                public int keyAt(int pos) {
                    return strs.codepoint(pos);
                }

                @Override
                public boolean poolEnd(int pos) {
                    return strs.end(pos);
                }

                @Override
                public IndexSet match(int key, int queryOff) {
                    return acc.get(key, queryOff);
                }

                @Override
                public boolean check(int queryOff, int pos) {
                    return acc.check(queryOff, strs, pos);
                }
            };

    public TreeSearcher(MatchMode mode, Options options) {
        this.mode = mode;
        this.options = options;
        this.acc = new Accelerator(options, mode != MatchMode.EXACT);
    }

    @Override
    public void put(String name, T identifier) {
        int pos = strs.put(name);
        int id = objects.size();
        // CONTAINS anchors the query at every codepoint position; an empty name still gets position
        // 0 so it is findable by an empty query (matching the direct matcher).
        int anchors = mode == MatchMode.CONTAINS ? Math.max(1, strs.size() - pos - 1) : 1;
        trie.insert(guide, pos, anchors, id);
        objects.add(identifier);
    }

    @Override
    public List<T> search(String query) {
        acc.bind(options.keyboard().normalizeQuery(query));
        // Object ids are dense (0..N-1), so a BitSet dedups in O(1) (no hashing/rehash) and
        // nextSetBit yields them ascending (no separate sort) — beating IntOpenHashSet, whose
        // rehash and empty-slot-skipping iterator dominated the search cost.
        BitSet ret = new BitSet(objects.size());
        trie.collect(guide, ret);
        return SearcherResults.collect(objects, ret);
    }

    @Override
    public Options options() {
        return options;
    }

    @Override
    public MatchMode mode() {
        return mode;
    }

    public int size() {
        return objects.size();
    }
}
