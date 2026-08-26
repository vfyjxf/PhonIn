/**
 * The batch-search abstraction: {@link dev.vfyjxf.phonin.search.Searcher} indexes names once and
 * answers queries against the index; implementations live in {@code
 * dev.vfyjxf.phonin.core.search}. Results are identical to one-off matching under the same {@link
 * dev.vfyjxf.phonin.Options}.
 *
 * <p>Searcher instances are not thread-safe — build and query them from a single thread.
 */
package dev.vfyjxf.phonin.search;
