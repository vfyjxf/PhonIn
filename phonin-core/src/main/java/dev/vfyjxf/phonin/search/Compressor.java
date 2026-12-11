package dev.vfyjxf.phonin.search;

import dev.vfyjxf.phonin.util.Codepoints;
import it.unimi.dsi.fastutil.ints.IntArrayList;

/**
 * Flat codepoint pool backing {@link TreeSearcher}, storing indexed names concatenated with {@code
 * 0} sentinels.
 */
final class Compressor {

    private final IntArrayList data = new IntArrayList(256);

    int put(String name) {
        int start = data.size();
        int[] cps = Codepoints.toCodepoints(name);
        for (int i = 0; i < cps.length; i++) {
            data.add(cps[i]);
        }
        data.add(0);
        return start;
    }

    int codepoint(int pos) {
        return data.getInt(pos);
    }

    int[] rawElements() {
        return data.elements();
    }

    boolean end(int pos) {
        return pos >= data.size() || data.getInt(pos) == 0;
    }

    int size() {
        return data.size();
    }

    void clear() {
        data.clear();
    }
}
