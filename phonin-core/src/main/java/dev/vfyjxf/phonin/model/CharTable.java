package dev.vfyjxf.phonin.model;

import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * An immutable snapshot of a {@link PhoneticSystem}'s character table: codepoint → {@link CharEntry}
 * (the character's readings). Built once by the data pipeline ({@code PhonInData}) or
 * programmatically via {@link #builder()}, then swapped into a {@code PhoneticSystem} atomically, so
 * concurrent matchers always see a complete table.
 *
 * <p>Keys are stored unboxed (a primitive int-keyed hash map) — a boxed {@code HashMap<Integer,
 * ...>} pays a 16-byte Integer + 32-byte Node per char, roughly 5–6 MB extra across the ~146k-char
 * shipped datasets.
 */
public final class CharTable {

    private static final CharTable EMPTY = new CharTable(new Int2ObjectOpenHashMap<>(0));

    private final Int2ObjectMap<CharEntry> entries;

    private CharTable(Int2ObjectMap<CharEntry> entries) {
        this.entries = entries;
    }

    /**
     * A shared empty table.
     */
    public static CharTable empty() {
        return EMPTY;
    }

    /**
     * The readings registered for {@code codepoint}, or {@code null}.
     */
    public CharEntry get(int codepoint) {
        return entries.get(codepoint);
    }

    /**
     * Number of registered characters.
     */
    public int size() {
        return entries.size();
    }

    /**
     * True when no characters are registered.
     */
    public boolean isEmpty() {
        return entries.isEmpty();
    }

    /**
     * Every entry, in unspecified order. The snapshot is taken eagerly; mutating the underlying
     * system afterwards is not reflected.
     */
    public List<CharEntry> entries() {
        return Collections.unmodifiableList(new ArrayList<>(entries.values()));
    }

    /**
     * Builds a {@link CharTable}. Not thread-safe; the ordinary pattern is single-threaded loading,
     * followed by one {@link #build()} whose result is published to a {@code PhoneticSystem}.
     */
    public static final class Builder {

        private final Int2ObjectOpenHashMap<CharEntry> entries = new Int2ObjectOpenHashMap<>();

        /**
         * Register one character's readings; a later {@code put} for the same codepoint replaces the
         * previous one.
         */
        public Builder put(CharEntry entry) {
            entries.put(entry.codepoint, entry);
            return this;
        }

        public CharTable build() {
            entries.trim();
            return new CharTable(entries);
        }
    }

    /**
     * Start a fresh builder for a new table.
     */
    public static Builder builder() {
        return new Builder();
    }
}
