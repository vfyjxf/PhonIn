package dev.vfyjxf.phonin.search;

import dev.vfyjxf.phonin.MatchMode;
import dev.vfyjxf.phonin.PhonInEngine;
import java.util.List;

/**
 * Thread-safe, hot-reloadable phonetic index over a collection of named entries.
 *
 * <p>Bound to a {@link PhonInEngine}: concurrent {@link #search(String)} calls are lock-free on
 * engine snapshots and synchronize only via read locks against {@link #put(String, Object)}.
 */
public interface Searcher<T> {

    /**
     * Index a name with an arbitrary caller-supplied identifier.
     */
    void put(String name, T identifier);

    /**
     * Return all identifiers whose indexed name matches {@code query} under the engine's current
     * {@link dev.vfyjxf.phonin.PhonInSnapshot}.
     */
    List<T> search(String query);

    /**
     * Explicitly synchronize internal index caches with the bound {@link PhonInEngine}'s latest
     * snapshot (optional — searches also detect generation changes automatically).
     */
    void refresh();

    /**
     * Remove all indexed entries.
     */
    void clear();

    int size();

    MatchMode mode();

    PhonInEngine engine();
}
