/**
 * The public API surface of PhonIn: the {@link dev.vfyjxf.phonin.PhonIn} entry point lives in
 * {@code dev.vfyjxf.phonin.core}; this root package holds the configuration value types ({@link
 * dev.vfyjxf.phonin.Options}, {@link dev.vfyjxf.phonin.MatchMode}, policies) and the system /
 * routing model ({@link dev.vfyjxf.phonin.PhoneticSystem}, {@link
 * dev.vfyjxf.phonin.CodepointRouter}).
 *
 * <p>All types here are immutable (or, for {@code PhoneticSystem}, immutable in behaviour with an
 * atomically-swappable data table) and safe to share across threads.
 */
package dev.vfyjxf.phonin;
