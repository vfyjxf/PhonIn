package dev.vfyjxf.phonin.dict;

import dev.vfyjxf.phonin.PhoneticSpec;
import dev.vfyjxf.phonin.util.Codepoints;
import dev.vfyjxf.phonin.util.Hashes;
import dev.vfyjxf.phonin.util.Resources;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Immutable, layered dictionary registry scoped to a {@link dev.vfyjxf.phonin.PhonInSnapshot}.
 * Holds per-system {@link CharTable}s and {@link PolyphoneTable}s without any static global
 * mutation. Supports classpath auto-loading, external file loading, and programmatic overlays.
 */
public final class DictionaryStack {

    private static final DictionaryStack EMPTY =
            new DictionaryStack(
                    Collections.<PhoneticSpec, CharTable>emptyMap(),
                    Collections.<PhoneticSpec, PolyphoneTable>emptyMap(),
                    Hashes.FNV_OFFSET_BASIS);

    private final Map<PhoneticSpec, CharTable> charTables;
    private final Map<PhoneticSpec, PolyphoneTable> polyphoneTables;
    private final long contentHash;

    private DictionaryStack(
            Map<PhoneticSpec, CharTable> charTables,
            Map<PhoneticSpec, PolyphoneTable> polyphoneTables,
            long contentHash) {
        this.charTables = charTables;
        this.polyphoneTables = polyphoneTables;
        this.contentHash = contentHash;
    }

    public static DictionaryStack empty() {
        return EMPTY;
    }

    public static DictionaryStack loadClasspath(PhoneticSpec... specs) {
        Builder b = builder();
        if (specs != null) {
            for (PhoneticSpec spec : specs) {
                if (spec != null) {
                    b.loadClasspath(spec);
                }
            }
        }
        return b.build();
    }

    public CharTable charTable(PhoneticSpec spec) {
        CharTable t = charTables.get(spec);
        return t == null ? CharTable.empty() : t;
    }

    public CharEntry charEntry(PhoneticSpec spec, int codepoint) {
        CharTable t = charTables.get(spec);
        return t == null ? null : t.get(codepoint);
    }

    public PolyphoneTable polyphoneTable(PhoneticSpec spec) {
        PolyphoneTable t = polyphoneTables.get(spec);
        return t == null ? PolyphoneTable.empty(spec) : t;
    }

    public boolean hasCharTable(PhoneticSpec spec) {
        CharTable t = charTables.get(spec);
        return t != null && !t.isEmpty();
    }

    public long contentHash() {
        return contentHash;
    }

    public Builder toBuilder() {
        Builder b = new Builder();
        b.charTables.putAll(this.charTables);
        b.polyphoneTables.putAll(this.polyphoneTables);
        return b;
    }

    public static Builder builder() {
        return new Builder();
    }

    /**
     * Parse a PhonIn {@code *-char.tsv} stream into an immutable {@link CharTable}.
     */
    public static CharTable readCharTsv(PhoneticSpec spec, InputStream in) throws IOException {
        CharTable.Builder table = CharTable.builder(4096);
        try (BufferedReader r =
                new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            Map<String, String> stringPool = new HashMap<>(4096);
            String line;
            while ((line = r.readLine()) != null) {
                if (line.isEmpty() || line.charAt(0) == '#') {
                    continue;
                }
                String[] c = line.split("\t", -1);
                if (c.length < 4) {
                    continue;
                }
                int cp = Codepoints.parseCodepoint(c[0]);
                if (cp < 0) {
                    continue;
                }
                String[] norms = c[3].split(",");
                List<Reading> readings = new ArrayList<>(norms.length);
                for (int i = 0; i < norms.length; i++) {
                    String norm = norms[i].trim();
                    if (norm.isEmpty()) {
                        continue;
                    }
                    norm = canonical(stringPool, norm);
                    String syllable = canonical(stringPool, spec.toneConvention().strip(norm));
                    readings.add(new Reading(spec, norm, syllable));
                }
                if (!readings.isEmpty()) {
                    table.put(new CharEntry(cp, readings));
                }
            }
        }
        return table.build();
    }

    private static String canonical(Map<String, String> pool, String s) {
        String existing = pool.putIfAbsent(s, s);
        return existing == null ? s : existing;
    }

    public static final class Builder {
        private final Map<PhoneticSpec, CharTable> charTables = new LinkedHashMap<>();
        private final Map<PhoneticSpec, PolyphoneTable> polyphoneTables = new LinkedHashMap<>();

        /**
         * Load the default classpath char table for {@code spec} if present on the classpath.
         */
        public Builder loadClasspath(PhoneticSpec spec) {
            Objects.requireNonNull(spec, "spec");
            String path = spec.defaultCharResource();
            try (InputStream in = Resources.open(DictionaryStack.class, path)) {
                if (in != null) {
                    putCharTable(spec, readCharTsv(spec, in));
                }
            } catch (IOException e) {
                throw new IllegalStateException("Failed to load char table: " + path, e);
            }
            return this;
        }

        public Builder loadClasspathAll(Collection<PhoneticSpec> specs) {
            if (specs != null) {
                for (PhoneticSpec spec : specs) {
                    if (spec != null && !charTables.containsKey(spec)) {
                        loadClasspath(spec);
                    }
                }
            }
            return this;
        }

        /**
         * Load and layer an external char TSV file on top of any existing table for {@code spec}.
         */
        public Builder loadCharFile(PhoneticSpec spec, Path file) throws IOException {
            Objects.requireNonNull(spec, "spec");
            Objects.requireNonNull(file, "file");
            try (InputStream in = Files.newInputStream(file)) {
                overlayCharTable(spec, readCharTsv(spec, in));
            }
            return this;
        }

        /**
         * Load and layer an external polyphone TSV file on top of any existing table for {@code
         * spec}.
         */
        public Builder loadPolyphoneFile(PhoneticSpec spec, Path file) throws IOException {
            Objects.requireNonNull(spec, "spec");
            Objects.requireNonNull(file, "file");
            try (InputStream in = Files.newInputStream(file)) {
                overlayPolyphoneTable(spec, PolyphoneTable.readTsv(spec, in));
            }
            return this;
        }

        public Builder putCharTable(PhoneticSpec spec, CharTable table) {
            Objects.requireNonNull(spec, "spec");
            charTables.put(spec, table == null ? CharTable.empty() : table);
            return this;
        }

        public Builder overlayCharTable(PhoneticSpec spec, CharTable overlay) {
            Objects.requireNonNull(spec, "spec");
            if (overlay == null || overlay.isEmpty()) {
                return this;
            }
            CharTable base = charTables.get(spec);
            charTables.put(spec, base == null ? overlay : base.merge(overlay));
            return this;
        }

        public Builder overlay(DictionaryOverlay overlay) {
            if (overlay != null) {
                overlayCharTable(overlay.spec(), overlay.charTable());
            }
            return this;
        }

        public Builder putPolyphoneTable(PhoneticSpec spec, PolyphoneTable table) {
            Objects.requireNonNull(spec, "spec");
            polyphoneTables.put(spec, table == null ? PolyphoneTable.empty(spec) : table);
            return this;
        }

        public Builder overlayPolyphoneTable(PhoneticSpec spec, PolyphoneTable overlay) {
            Objects.requireNonNull(spec, "spec");
            if (overlay == null || overlay.isEmpty()) {
                return this;
            }
            PolyphoneTable base = polyphoneTables.get(spec);
            polyphoneTables.put(spec, base == null ? overlay : base.merge(overlay));
            return this;
        }

        public DictionaryStack build() {
            if (charTables.isEmpty() && polyphoneTables.isEmpty()) {
                return EMPTY;
            }
            long h = Hashes.FNV_OFFSET_BASIS;
            for (Map.Entry<PhoneticSpec, CharTable> e : charTables.entrySet()) {
                h = Hashes.mixString(h, e.getKey().id());
                h = Hashes.mixLong(h, e.getValue().contentHash());
            }
            for (Map.Entry<PhoneticSpec, PolyphoneTable> e : polyphoneTables.entrySet()) {
                h = Hashes.mixString(h, "poly:" + e.getKey().id());
                h = Hashes.mixLong(h, e.getValue().contentHash());
            }
            return new DictionaryStack(
                    Collections.unmodifiableMap(new LinkedHashMap<>(charTables)),
                    Collections.unmodifiableMap(new LinkedHashMap<>(polyphoneTables)),
                    h);
        }
    }
}
