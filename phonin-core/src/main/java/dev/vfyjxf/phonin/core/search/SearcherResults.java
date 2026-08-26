package dev.vfyjxf.phonin.core.search;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;

/**
 * Shared result materialization for the trie-based searchers: object ids are dense (0..N-1), so
 * their {@link BitSet} unfolds into an insertion-ordered list by ascending id.
 */
final class SearcherResults {

    private SearcherResults() {}

    /**
     * Collect {@code ids.get(i)} for every bit set in {@code ret}, ascending.
     */
    static <T> List<T> collect(List<T> objects, BitSet ret) {
        List<T> out = new ArrayList<>(ret.cardinality());
        for (int i = ret.nextSetBit(0); i >= 0; i = ret.nextSetBit(i + 1)) {
            out.add(objects.get(i));
        }
        return out;
    }
}
