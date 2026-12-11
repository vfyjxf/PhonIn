package dev.vfyjxf.phonin.search;

import dev.vfyjxf.phonin.CasePolicy;
import dev.vfyjxf.phonin.match.CharNode;
import dev.vfyjxf.phonin.util.Codepoints;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectMaps;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.objects.ObjectIterator;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;

/**
 * Self-tuning trie over pool-resident integer key sequences, shared by {@link TreeSearcher} and
 * {@link PreciseSearcher}.
 *
 * <p>Stateless during traversal (all per-query state lives in {@link Guide}). {@link NMap} nodes
 * lazily build an immutable, snapshot-fingerprinted {@link BucketIndex} storing direct {@link
 * CharNode} references alongside child {@link Node}s, pruning ~95-99% of children with zero
 * secondary hash/table lookups while preserving O(1) lock-free hot reload.
 */
final class CodepointTrie {

    static final int THRESHOLD = 32;
    private static final int BUCKET_THRESHOLD = 4;

    interface Guide {
        boolean exact();

        String query();

        int queryLength();

        long snapshotFingerprint();

        CasePolicy casePolicy();

        char queryCharAt(int offset);

        int queryCodepointAt(int offset);

        CharNode charNodeForKey(int key);

        int keyAt(int pos);

        boolean poolEnd(int pos);

        int matchBits(int key, int queryOff);

        boolean check(int queryOff, int pos);
    }

    private Node root = new NDense();

    void clear() {
        root = new NDense();
    }

    void insert(Guide g, int poolStart, int anchors, int id) {
        for (int i = 0; i < anchors; i++) {
            root = root.put(g, poolStart + i, id);
        }
    }

    void collect(Guide g, BitSet out) {
        root.get(g, out, 0);
    }

    private static int common(Guide g, int s1, int s2, int max) {
        for (int i = 0; i < max; i++) {
            int a = g.keyAt(s1 + i);
            int b = g.keyAt(s2 + i);
            if (a != b || a == 0) {
                return i;
            }
        }
        return max;
    }

    private interface Node {
        void get(Guide g, BitSet ret, int offset);

        void getAll(Guide g, BitSet ret);

        Node put(Guide g, int name, int id);
    }

    private static final class NDense implements Node {
        final IntArrayList data = new IntArrayList(8);

        @Override
        public void get(Guide g, BitSet ret, int offset) {
            if (!g.exact() && offset == g.queryLength()) {
                getAll(g, ret);
                return;
            }
            int[] a = data.elements();
            int n = data.size();
            for (int i = 0; i < n; i += 2) {
                int id = a[i + 1];
                if (!ret.get(id) && g.check(offset, a[i])) {
                    ret.set(id);
                }
            }
        }

        @Override
        public void getAll(Guide g, BitSet ret) {
            int[] a = data.elements();
            int n = data.size();
            for (int i = 1; i < n; i += 2) {
                ret.set(a[i]);
            }
        }

        @Override
        public Node put(Guide g, int name, int id) {
            if (data.size() >= THRESHOLD) {
                int[] a = data.elements();
                int pattern = a[0];
                Node split = new NSlice(pattern, pattern + commonPrefix(g));
                int n = data.size();
                for (int j = 0; j < n; j += 2) {
                    split.put(g, a[j], a[j + 1]);
                }
                split.put(g, name, id);
                return split;
            }
            data.add(name);
            data.add(id);
            return this;
        }

        private int commonPrefix(Guide g) {
            int[] a = data.elements();
            int n = data.size();
            int base = a[0];
            for (int i = 0; ; i++) {
                int c0 = g.keyAt(base + i);
                for (int j = 2; j < n; j += 2) {
                    int b = g.keyAt(a[j] + i);
                    if (c0 != b || c0 == 0) {
                        return i;
                    }
                }
            }
        }
    }

    private static final class NSlice implements Node {
        Node exit = new NMap();
        int start;
        int end;

        NSlice(int start, int end) {
            this.start = start;
            this.end = end;
        }

        @Override
        public void get(Guide g, BitSet ret, int offset) {
            get(g, ret, offset, 0);
        }

        @Override
        public void getAll(Guide g, BitSet ret) {
            exit.getAll(g, ret);
        }

        private void get(Guide g, BitSet ret, int offset, int step) {
            if (start + step == end) {
                exit.get(g, ret, offset);
            } else if (offset == g.queryLength()) {
                if (!g.exact()) {
                    exit.getAll(g, ret);
                }
            } else {
                int v = g.matchBits(g.keyAt(start + step), offset);
                while (v != 0) {
                    int i = Integer.numberOfTrailingZeros(v);
                    v &= (v - 1);
                    get(g, ret, offset + i, step + 1);
                }
            }
        }

        @Override
        public Node put(Guide g, int name, int id) {
            int length = end - start;
            int m = common(g, start, name, length);
            if (m >= length) {
                exit = exit.put(g, name + length, id);
            } else {
                cut(g, start + m);
                exit = exit.put(g, name + m, id);
            }
            return start == end ? exit : this;
        }

        private void cut(Guide g, int offset) {
            NMap insert = new NMap();
            int key = g.keyAt(offset);
            if (offset + 1 == end) {
                insert.putChild(key, exit);
            } else {
                NSlice half = new NSlice(offset + 1, end);
                half.exit = exit;
                insert.putChild(key, half);
            }
            exit = insert;
            end = offset;
        }
    }

    private static final class NMap implements Node {
        Int2ObjectMap<Node> children;
        IntArrayList leaves;
        private volatile BucketIndex bucketIndex;

        @Override
        public void get(Guide g, BitSet ret, int offset) {
            if (offset == g.queryLength()) {
                if (g.exact()) {
                    addLeaves(ret);
                } else {
                    getAll(g, ret);
                }
                return;
            }
            if (children == null) {
                return;
            }
            if (children.size() >= BUCKET_THRESHOLD) {
                BucketIndex idx = bucketIndex;
                long fp = g.snapshotFingerprint();
                if (idx == null || idx.fingerprint != fp) {
                    idx = BucketIndex.build(fp, g.casePolicy(), children, g);
                    bucketIndex = idx;
                }
                String q = g.query();
                boolean partial = !g.exact();
                char c0 = q.charAt(offset);
                if (c0 < 128) {
                    CharNode[] cns = idx.asciiCharNodes[c0];
                    if (cns == null) {
                        return;
                    }
                    Node[] nodes = idx.asciiNodes[c0];
                    for (int j = 0; j < cns.length; j++) {
                        int v = cns[j].matchBits(q, offset, partial);
                        while (v != 0) {
                            int i = Integer.numberOfTrailingZeros(v);
                            v &= (v - 1);
                            nodes[j].get(g, ret, offset + i);
                        }
                    }
                    return;
                }
                int qCp = q.codePointAt(offset);
                int foldedQ = Codepoints.foldCase(qCp, idx.casePolicy);
                Bucket b = idx.nonAsciiBuckets == null ? null : idx.nonAsciiBuckets.get(foldedQ);
                if (b != null) {
                    CharNode[] cns = b.charNodes;
                    Node[] nodes = b.nodes;
                    for (int j = 0; j < cns.length; j++) {
                        int v = cns[j].matchBits(q, offset, partial);
                        while (v != 0) {
                            int i = Integer.numberOfTrailingZeros(v);
                            v &= (v - 1);
                            nodes[j].get(g, ret, offset + i);
                        }
                    }
                }
                return;
            }

            ObjectIterator<Int2ObjectMap.Entry<Node>> it = Int2ObjectMaps.fastIterator(children);
            while (it.hasNext()) {
                Int2ObjectMap.Entry<Node> e = it.next();
                Node child = e.getValue();
                int v = g.matchBits(e.getIntKey(), offset);
                while (v != 0) {
                    int i = Integer.numberOfTrailingZeros(v);
                    v &= (v - 1);
                    child.get(g, ret, offset + i);
                }
            }
        }

        @Override
        public void getAll(Guide g, BitSet ret) {
            if (leaves != null) {
                addLeaves(ret);
            }
            if (children == null) {
                return;
            }
            BucketIndex idx = bucketIndex;
            if (idx != null) {
                Node[] all = idx.allNodes;
                for (int i = 0; i < all.length; i++) {
                    all[i].getAll(g, ret);
                }
                return;
            }
            ObjectIterator<Int2ObjectMap.Entry<Node>> it = Int2ObjectMaps.fastIterator(children);
            while (it.hasNext()) {
                it.next().getValue().getAll(g, ret);
            }
        }

        @Override
        public NMap put(Guide g, int name, int id) {
            if (g.poolEnd(name)) {
                if (leaves == null) {
                    leaves = new IntArrayList(2);
                }
                leaves.add(id);
            } else {
                init();
                bucketIndex = null;
                int key = g.keyAt(name);
                Node sub = children.get(key);
                if (sub == null) {
                    sub = new NDense();
                    children.put(key, sub);
                }
                sub = sub.put(g, name + 1, id);
                children.put(key, sub);
            }
            return this;
        }

        void putChild(int key, Node child) {
            init();
            bucketIndex = null;
            children.put(key, child);
        }

        private void addLeaves(BitSet ret) {
            if (leaves == null) {
                return;
            }
            int[] a = leaves.elements();
            int n = leaves.size();
            for (int i = 0; i < n; i++) {
                ret.set(a[i]);
            }
        }

        private void init() {
            if (children == null) {
                children = new Int2ObjectOpenHashMap<>();
            }
        }
    }

    private static final class Bucket {
        final CharNode[] charNodes;
        final Node[] nodes;

        Bucket(CharNode[] charNodes, Node[] nodes) {
            this.charNodes = charNodes;
            this.nodes = nodes;
        }
    }

    /**
     * Immutable first-character inverted bucket table for an {@link NMap}, storing direct {@link
     * CharNode} references to eliminate secondary map lookups during traversal.
     */
    private static final class BucketIndex {
        final long fingerprint;
        final CasePolicy casePolicy;
        final Node[] allNodes;
        final CharNode[][] asciiCharNodes;
        final Node[][] asciiNodes;
        final Int2ObjectOpenHashMap<Bucket> nonAsciiBuckets;

        private BucketIndex(
                long fingerprint,
                CasePolicy casePolicy,
                Node[] allNodes,
                CharNode[][] asciiCharNodes,
                Node[][] asciiNodes,
                Int2ObjectOpenHashMap<Bucket> nonAsciiBuckets) {
            this.fingerprint = fingerprint;
            this.casePolicy = casePolicy;
            this.allNodes = allNodes;
            this.asciiCharNodes = asciiCharNodes;
            this.asciiNodes = asciiNodes;
            this.nonAsciiBuckets = nonAsciiBuckets;
        }

        static BucketIndex build(
                long fingerprint, CasePolicy casePolicy, Int2ObjectMap<Node> children, Guide g) {
            int[] asciiCounts = new int[128];
            int n = children.size();
            int[] allKeys = new int[n];
            Node[] allNodes = new Node[n];
            CharNode[] allCharNodes = new CharNode[n];

            int idx = 0;
            ObjectIterator<Int2ObjectMap.Entry<Node>> it = Int2ObjectMaps.fastIterator(children);
            while (it.hasNext()) {
                Int2ObjectMap.Entry<Node> e = it.next();
                int k = e.getIntKey();
                CharNode cn = g.charNodeForKey(k);
                allKeys[idx] = k;
                allNodes[idx] = e.getValue();
                allCharNodes[idx] = cn;
                idx++;

                long lo = cn.firstAsciiLo();
                while (lo != 0L) {
                    int b = Long.numberOfTrailingZeros(lo);
                    lo &= (lo - 1L);
                    asciiCounts[b]++;
                }
                long hi = cn.firstAsciiHi();
                while (hi != 0L) {
                    int b = Long.numberOfTrailingZeros(hi);
                    hi &= (hi - 1L);
                    asciiCounts[64 + b]++;
                }
            }

            CharNode[][] asciiCharNodes = new CharNode[128][];
            Node[][] asciiNodes = new Node[128][];
            int[] asciiCursor = new int[128];
            for (int c = 0; c < 128; c++) {
                if (asciiCounts[c] > 0) {
                    asciiCharNodes[c] = new CharNode[asciiCounts[c]];
                    asciiNodes[c] = new Node[asciiCounts[c]];
                }
            }

            Int2ObjectOpenHashMap<IntArrayList> nonAsciiKeyLists = null;
            Int2ObjectOpenHashMap<List<CharNode>> nonAsciiCnLists = null;
            Int2ObjectOpenHashMap<List<Node>> nonAsciiNodeLists = null;

            for (int i = 0; i < n; i++) {
                int k = allKeys[i];
                Node child = allNodes[i];
                CharNode cn = allCharNodes[i];

                long lo = cn.firstAsciiLo();
                while (lo != 0L) {
                    int b = Long.numberOfTrailingZeros(lo);
                    lo &= (lo - 1L);
                    int pos = asciiCursor[b]++;
                    asciiCharNodes[b][pos] = cn;
                    asciiNodes[b][pos] = child;
                }
                long hi = cn.firstAsciiHi();
                while (hi != 0L) {
                    int b = Long.numberOfTrailingZeros(hi);
                    hi &= (hi - 1L);
                    int c = 64 + b;
                    int pos = asciiCursor[c]++;
                    asciiCharNodes[c][pos] = cn;
                    asciiNodes[c][pos] = child;
                }

                int lit = cn.foldedCodepoint();
                if (lit >= 128) {
                    if (nonAsciiKeyLists == null) {
                        nonAsciiKeyLists = new Int2ObjectOpenHashMap<>(n);
                        nonAsciiCnLists = new Int2ObjectOpenHashMap<>(n);
                        nonAsciiNodeLists = new Int2ObjectOpenHashMap<>(n);
                    }
                    addNonAscii(
                            nonAsciiKeyLists,
                            nonAsciiCnLists,
                            nonAsciiNodeLists,
                            lit,
                            k,
                            cn,
                            child);
                }

                int[] surfFirsts = cn.nonAsciiSurfaceFirsts();
                for (int s = 0; s < surfFirsts.length; s++) {
                    int cp0 = Codepoints.foldCase(surfFirsts[s], casePolicy);
                    if (cp0 == lit) {
                        continue;
                    }
                    if (nonAsciiKeyLists == null) {
                        nonAsciiKeyLists = new Int2ObjectOpenHashMap<>(16);
                        nonAsciiCnLists = new Int2ObjectOpenHashMap<>(16);
                        nonAsciiNodeLists = new Int2ObjectOpenHashMap<>(16);
                    }
                    addNonAscii(
                            nonAsciiKeyLists,
                            nonAsciiCnLists,
                            nonAsciiNodeLists,
                            cp0,
                            k,
                            cn,
                            child);
                }
            }

            Int2ObjectOpenHashMap<Bucket> nonAsciiBuckets = null;
            if (nonAsciiKeyLists != null) {
                nonAsciiBuckets = new Int2ObjectOpenHashMap<>(nonAsciiKeyLists.size());
                ObjectIterator<Int2ObjectMap.Entry<IntArrayList>> nit =
                        Int2ObjectMaps.fastIterator(nonAsciiKeyLists);
                while (nit.hasNext()) {
                    Int2ObjectMap.Entry<IntArrayList> e = nit.next();
                    int cp = e.getIntKey();
                    CharNode[] cns = nonAsciiCnLists.get(cp).toArray(new CharNode[0]);
                    Node[] ns = nonAsciiNodeLists.get(cp).toArray(new Node[0]);
                    nonAsciiBuckets.put(cp, new Bucket(cns, ns));
                }
            }

            return new BucketIndex(
                    fingerprint, casePolicy, allNodes, asciiCharNodes, asciiNodes, nonAsciiBuckets);
        }

        private static void addNonAscii(
                Int2ObjectOpenHashMap<IntArrayList> keyLists,
                Int2ObjectOpenHashMap<List<CharNode>> cnLists,
                Int2ObjectOpenHashMap<List<Node>> nodeLists,
                int cp,
                int key,
                CharNode cn,
                Node child) {
            IntArrayList kl = keyLists.get(cp);
            if (kl == null) {
                kl = new IntArrayList(2);
                List<CharNode> cl = new ArrayList<>(2);
                List<Node> nl = new ArrayList<>(2);
                kl.add(key);
                cl.add(cn);
                nl.add(child);
                keyLists.put(cp, kl);
                cnLists.put(cp, cl);
                nodeLists.put(cp, nl);
            } else {
                for (int i = 0; i < kl.size(); i++) {
                    if (kl.getInt(i) == key) {
                        return;
                    }
                }
                kl.add(key);
                cnLists.get(cp).add(cn);
                nodeLists.get(cp).add(child);
            }
        }
    }
}
