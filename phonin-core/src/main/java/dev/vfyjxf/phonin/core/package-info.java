/**
 * The engine home: {@link dev.vfyjxf.phonin.core.PhonIn} (entry point), {@link
 * dev.vfyjxf.phonin.core.AcceleratedQuery} (compiled-query fast path) and {@link
 * dev.vfyjxf.phonin.core.ByBlockRouter} (script router). {@code PhonIn} is thread-safe (data loads
 * are internally synchronized); {@code AcceleratedQuery} is single-threaded.
 */
package dev.vfyjxf.phonin.core;
