/**
 * The indexed-search implementations of {@link dev.vfyjxf.phonin.search.Searcher}: linear scan
 * ({@link dev.vfyjxf.phonin.core.search.SimpleSearcher}), self-tuning trie ({@link
 * dev.vfyjxf.phonin.core.search.TreeSearcher}) and PRECISE-capable key-interning trie ({@link
 * dev.vfyjxf.phonin.core.search.PreciseSearcher}); pick via {@link
 * dev.vfyjxf.phonin.core.search.Searchers#best}. Implementations are not thread-safe.
 */
package dev.vfyjxf.phonin.core.search;
