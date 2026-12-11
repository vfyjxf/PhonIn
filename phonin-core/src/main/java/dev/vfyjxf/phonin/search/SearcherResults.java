package dev.vfyjxf.phonin.search;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;

final class SearcherResults {

    private SearcherResults() {}

    static <T> List<T> collect(List<T> objects, BitSet hits) {
        int card = hits.cardinality();
        List<T> out = new ArrayList<>(card);
        for (int i = hits.nextSetBit(0); i >= 0; i = hits.nextSetBit(i + 1)) {
            out.add(objects.get(i));
        }
        return out;
    }
}
