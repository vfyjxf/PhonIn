package dev.vfyjxf.phonin.core.match;

import dev.vfyjxf.phonin.core.util.IndexSet;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.List;

/**
 * Per-query-offset memoization of {@link IndexSet}s keyed by codepoint / phonetic key — the
 * two-level cache shared by {@link Accelerator} and the trie-based searchers so one phoneme-match
 * computation serves every name (or trie node) hitting the same key+offset.
 *
 * <p>The hot path never boxes: keys live unboxed in fastutil primitive maps, and the loader is
 * called only on a miss. Engine-internal; not thread-safe.
 */
public final class IndexCache {

    /**
     * Computes the set for a key+offset on a cache miss.
     */
    public interface Loader {

        IndexSet load(int key, int offset);
    }

    // One map per query offset: key -> cached IndexSet at that offset.
    private final List<Int2ObjectOpenHashMap<IndexSet>> layers = new ArrayList<>();
    private final Loader loader;

    public IndexCache(Loader loader) {
        this.loader = loader;
    }

    /**
     * The cached set of query-lengths {@code key} can consume starting at {@code offset}.
     */
    public IndexSet get(int key, int offset) {
        while (layers.size() <= offset) layers.add(null);
        Int2ObjectOpenHashMap<IndexSet> layer = layers.get(offset);
        if (layer == null) {
            layer = new Int2ObjectOpenHashMap<>();
            layers.set(offset, layer);
        }
        IndexSet cached = layer.get(key);
        if (cached != null) return cached;
        IndexSet computed = loader.load(key, offset);
        layer.put(key, computed);
        return computed;
    }

    /**
     * Drop every cached set (call when the query or the partial flag changes).
     */
    public void clear() {
        layers.clear();
    }
}
