package dev.vfyjxf.phonin.match;

import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;

/**
 * Per-query primitive memoization cache mapping {@code (key, queryOffset) -> matchBits}.
 * Confined to a single query execution or thread-local scratch; never shared across concurrent
 * searches without synchronization.
 */
public final class IndexCache {

    @FunctionalInterface
    public interface Loader {
        int loadBits(int key, int queryOffset);
    }

    private static final int MISSING = Integer.MIN_VALUE;

    private final Long2IntOpenHashMap map;
    private final Loader loader;

    public IndexCache(Loader loader) {
        this.loader = loader;
        this.map = new Long2IntOpenHashMap(64);
        this.map.defaultReturnValue(MISSING);
    }

    public int getBits(int key, int offset) {
        long composite = (((long) key) << 32) | (offset & 0xFFFFFFFFL);
        int cached = map.get(composite);
        if (cached != MISSING) {
            return cached;
        }
        int computed = loader.loadBits(key, offset);
        // Never collide with MISSING sentinel (bit 31 is unused since match lengths < 31 in
        // practice, mask it off defensively).
        int safe = computed & 0x7FFFFFFF;
        map.put(composite, safe);
        return safe;
    }

    public void clear() {
        map.clear();
    }
}
