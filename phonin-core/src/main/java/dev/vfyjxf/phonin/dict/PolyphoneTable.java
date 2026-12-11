package dev.vfyjxf.phonin.dict;

import dev.vfyjxf.phonin.PhoneticSpec;
import dev.vfyjxf.phonin.util.Codepoints;
import dev.vfyjxf.phonin.util.Hashes;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Immutable, thread-safe word-level polyphone disambiguation table backed by a primitive codepoint
 * trie. Performs greedy longest-match segmentation via {@link #segment(int[])}.
 */
public final class PolyphoneTable {

    private final PhoneticSpec spec;
    private final Node root;
    private final int maxWordLen;
    private final int entryCount;
    private final long contentHash;

    private PolyphoneTable(
            PhoneticSpec spec, Node root, int maxWordLen, int entryCount, long contentHash) {
        this.spec = spec;
        this.root = root;
        this.maxWordLen = maxWordLen;
        this.entryCount = entryCount;
        this.contentHash = contentHash;
    }

    public static PolyphoneTable empty(PhoneticSpec spec) {
        return new PolyphoneTable(spec, new Node(), 0, 0, Hashes.FNV_OFFSET_BASIS);
    }

    public PhoneticSpec spec() {
        return spec;
    }

    public boolean isEmpty() {
        return entryCount == 0;
    }

    public int size() {
        return entryCount;
    }

    public long contentHash() {
        return contentHash;
    }

    /**
     * Greedy longest-match segmentation of {@code text}. Element {@code i} is the forced normalized
     * reading for position {@code i}, or {@code null} if uncovered.
     */
    public String[] segment(int[] text) {
        String[] out = new String[text.length];
        if (entryCount == 0 || text.length == 0) {
            return out;
        }
        int i = 0;
        while (i < text.length) {
            Node cur = root;
            Node best = null;
            int bestLen = 0;
            int limit = Math.min(text.length, i + maxWordLen);
            for (int j = i; j < limit; j++) {
                if (cur.children == null) {
                    break;
                }
                Node next = cur.children.get(text[j]);
                if (next == null) {
                    break;
                }
                cur = next;
                if (cur.readings != null) {
                    best = cur;
                    bestLen = j - i + 1;
                }
            }
            if (best == null) {
                i++;
                continue;
            }
            for (int k = 0; k < bestLen; k++) {
                out[i + k] = best.readings[k];
            }
            i += bestLen;
        }
        return out;
    }

    public List<Entry> entries() {
        List<Entry> out = new ArrayList<>(entryCount);
        List<Integer> prefix = new ArrayList<>();
        collect(root, prefix, out);
        return out;
    }

    /**
     * Layer {@code overlay} on top of this table (matching words in {@code overlay} override base).
     */
    public PolyphoneTable merge(PolyphoneTable overlay) {
        if (overlay == null || overlay.isEmpty()) {
            return this;
        }
        if (this.isEmpty()) {
            return overlay;
        }
        Builder b = builder(spec);
        for (Entry e : this.entries()) {
            b.add(e.codepoints, e.readings);
        }
        for (Entry e : overlay.entries()) {
            b.add(e.codepoints, e.readings);
        }
        return b.build();
    }

    /**
     * Load a TSV polyphone table ({@code U+XXXX,U+YYYY \t text \t yin2,hang2}).
     */
    public static PolyphoneTable readTsv(PhoneticSpec spec, InputStream in) throws IOException {
        Builder b = builder(spec);
        try (BufferedReader r =
                new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String line;
            while ((line = r.readLine()) != null) {
                if (line.isEmpty() || line.charAt(0) == '#') {
                    continue;
                }
                String[] cols = line.split("\t", -1);
                if (cols.length < 3) {
                    continue;
                }
                int[] cps = Codepoints.parseCodepoints(cols[0].trim());
                if (cps == null || cps.length == 0) {
                    continue;
                }
                String[] readings = cols[2].split(",");
                if (readings.length != cps.length) {
                    continue;
                }
                b.add(cps, readings);
            }
        }
        return b.build();
    }

    private static void collect(Node node, List<Integer> prefix, List<Entry> out) {
        if (node.readings != null) {
            int[] cps = new int[prefix.size()];
            for (int i = 0; i < prefix.size(); i++) {
                cps[i] = prefix.get(i);
            }
            out.add(new Entry(cps, node.readings));
        }
        if (node.children != null) {
            for (Int2ObjectMap.Entry<Node> e : node.children.int2ObjectEntrySet()) {
                prefix.add(e.getIntKey());
                collect(e.getValue(), prefix, out);
                prefix.remove(prefix.size() - 1);
            }
        }
    }

    public static final class Entry {
        public final int[] codepoints;
        public final String[] readings;

        Entry(int[] codepoints, String[] readings) {
            this.codepoints = codepoints;
            this.readings = readings.clone();
        }
    }

    public static Builder builder(PhoneticSpec spec) {
        return new Builder(spec);
    }

    public static final class Builder {
        private final PhoneticSpec spec;
        private final Node root = new Node();
        private int maxWordLen = 0;
        private int entryCount = 0;

        private Builder(PhoneticSpec spec) {
            this.spec = Objects.requireNonNull(spec, "spec");
        }

        public Builder add(int[] codepoints, String... readings) {
            if (codepoints == null || codepoints.length == 0) {
                throw new IllegalArgumentException("codepoints required");
            }
            if (readings == null || readings.length != codepoints.length) {
                throw new IllegalArgumentException("readings count must equal codepoint count");
            }
            Node cur = root;
            for (int cp : codepoints) {
                if (cur.children == null) {
                    cur.children = new Int2ObjectOpenHashMap<>(4);
                }
                Node next = cur.children.get(cp);
                if (next == null) {
                    next = new Node();
                    cur.children.put(cp, next);
                }
                cur = next;
            }
            String[] copy = new String[readings.length];
            for (int i = 0; i < readings.length; i++) {
                copy[i] = readings[i].trim();
            }
            if (cur.readings == null) {
                entryCount++;
            }
            cur.readings = copy;
            if (codepoints.length > maxWordLen) {
                maxWordLen = codepoints.length;
            }
            return this;
        }

        public Builder add(String word, String... readings) {
            return add(Codepoints.toCodepoints(word), readings);
        }

        public PolyphoneTable build() {
            if (entryCount == 0) {
                return empty(spec);
            }
            long acc = 0L;
            List<Entry> all = new ArrayList<>(entryCount);
            collect(root, new ArrayList<Integer>(), all);
            for (Entry e : all) {
                long eh = Hashes.FNV_OFFSET_BASIS;
                for (int cp : e.codepoints) {
                    eh = Hashes.mixInt(eh, cp);
                }
                for (String r : e.readings) {
                    eh = Hashes.mixString(eh, r);
                }
                acc ^= eh;
            }
            long hash = Hashes.mixInt(Hashes.FNV_OFFSET_BASIS, entryCount);
            hash = Hashes.mixLong(hash, acc);
            return new PolyphoneTable(spec, root, maxWordLen, entryCount, hash);
        }
    }

    private static final class Node {
        Int2ObjectOpenHashMap<Node> children;
        String[] readings;
    }
}
