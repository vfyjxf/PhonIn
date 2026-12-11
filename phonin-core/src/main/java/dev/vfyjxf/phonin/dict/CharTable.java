package dev.vfyjxf.phonin.dict;

import dev.vfyjxf.phonin.util.Hashes;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Immutable character-to-readings table backed by an unboxed {@link Int2ObjectOpenHashMap}.
 * Supports cheap overlay merging and carries a deterministic content hash for snapshot
 * fingerprinting.
 */
public final class CharTable {

    private static final CharTable EMPTY =
            new CharTable(new Int2ObjectOpenHashMap<CharEntry>(0), Hashes.FNV_OFFSET_BASIS);

    private final Int2ObjectMap<CharEntry> entries;
    private final long contentHash;

    private CharTable(Int2ObjectMap<CharEntry> entries, long contentHash) {
        this.entries = entries;
        this.contentHash = contentHash;
    }

    public static CharTable empty() {
        return EMPTY;
    }

    public CharEntry get(int codepoint) {
        return entries.get(codepoint);
    }

    public int size() {
        return entries.size();
    }

    public boolean isEmpty() {
        return entries.isEmpty();
    }

    public long contentHash() {
        return contentHash;
    }

    public List<CharEntry> entries() {
        return Collections.unmodifiableList(new ArrayList<>(entries.values()));
    }

    /**
     * Produce a new {@link CharTable} by layering {@code overlay} on top of this table. Overlay
     * entries replace matching codepoints from the base table.
     */
    public CharTable merge(CharTable overlay) {
        if (overlay == null || overlay.isEmpty()) {
            return this;
        }
        if (this.isEmpty()) {
            return overlay;
        }
        Builder b = new Builder(this.entries.size() + overlay.entries.size());
        for (CharEntry e : this.entries.values()) {
            b.put(e);
        }
        for (CharEntry e : overlay.entries.values()) {
            b.put(e);
        }
        return b.build();
    }

    public static Builder builder() {
        return new Builder(16);
    }

    public static Builder builder(int expectedSize) {
        return new Builder(expectedSize);
    }

    public static final class Builder {
        private final Int2ObjectOpenHashMap<CharEntry> entries;

        private Builder(int expectedSize) {
            this.entries = new Int2ObjectOpenHashMap<>(Math.max(16, expectedSize));
        }

        public Builder put(CharEntry entry) {
            if (entry != null && !entry.isEmpty()) {
                entries.put(entry.codepoint, entry);
            }
            return this;
        }

        public Builder remove(int codepoint) {
            entries.remove(codepoint);
            return this;
        }

        public CharTable build() {
            if (entries.isEmpty()) {
                return EMPTY;
            }
            entries.trim();
            long h = Hashes.FNV_OFFSET_BASIS;
            // Order-independent XOR/sum accumulator across entries so map iteration order never
            // affects the content hash.
            long acc = 0L;
            for (CharEntry e : entries.values()) {
                long eh = Hashes.mixInt(Hashes.FNV_OFFSET_BASIS, e.codepoint);
                Reading[] rs = e.readingsArray();
                for (int i = 0; i < rs.length; i++) {
                    eh = Hashes.mixString(eh, rs[i].normalized);
                }
                acc ^= eh;
            }
            h = Hashes.mixInt(h, entries.size());
            h = Hashes.mixLong(h, acc);
            return new CharTable(entries, h);
        }
    }
}
