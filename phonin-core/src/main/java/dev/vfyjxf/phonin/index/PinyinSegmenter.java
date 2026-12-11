package dev.vfyjxf.phonin.index;

import dev.vfyjxf.phonin.PhonInConfig;
import dev.vfyjxf.phonin.PhonInSnapshot;
import dev.vfyjxf.phonin.dict.CharEntry;
import dev.vfyjxf.phonin.dict.CharTable;
import dev.vfyjxf.phonin.dict.Reading;
import dev.vfyjxf.phonin.fuzzy.FuzzyRuleSet;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Segments concatenated Latin phonetic queries (such as {@code "zuanxie"} or {@code "chongneng"})
 * into valid syllables for {@link PhonInSnapshot}, enabling zero-bloat Lucene {@code PhraseQuery}
 * substring matching anywhere inside long CJK text.
 */
public final class PinyinSegmenter {

    private PinyinSegmenter() {}

    /**
     * Segment a normalized Latin query into a sequence of valid syllables (or canonicalized fuzzy
     * syllables) using dynamic programming (preferring the fewest syllables, i.e. longest valid
     * matches). Returns an empty list if {@code query} cannot be cleanly segmented into 2+
     * syllables.
     */
    public static List<String> segment(String query, PhonInSnapshot snapshot) {
        if (query == null || query.length() < 2) {
            return Collections.emptyList();
        }
        Set<String> vocab = buildSyllableVocab(snapshot);
        if (vocab.isEmpty()) {
            return Collections.emptyList();
        }
        int n = query.length();
        // dp[i] = minimum number of syllables to cover query[0..i), or INF if unreachable.
        int inf = n + 1;
        int[] dp = new int[n + 1];
        int[] prev = new int[n + 1];
        for (int i = 1; i <= n; i++) {
            dp[i] = inf;
            prev[i] = -1;
        }
        dp[0] = 0;

        for (int i = 0; i < n; i++) {
            if (dp[i] >= inf) {
                continue;
            }
            int maxEnd = Math.min(n, i + 7);
            for (int end = maxEnd; end > i; end--) {
                String sub = query.substring(i, end);
                if (vocab.contains(sub)) {
                    if (dp[i] + 1 < dp[end]) {
                        dp[end] = dp[i] + 1;
                        prev[end] = i;
                    }
                }
            }
        }
        if (dp[n] >= inf || dp[n] < 2) {
            return Collections.emptyList();
        }
        List<String> result = new ArrayList<>(dp[n]);
        int cur = n;
        while (cur > 0) {
            int p = prev[cur];
            result.add(query.substring(p, cur));
            cur = p;
        }
        Collections.reverse(result);
        return result;
    }

    private static Set<String> buildSyllableVocab(PhonInSnapshot snapshot) {
        PhonInConfig cfg = snapshot.config();
        if (cfg.isMultiScript()) {
            return Collections.emptySet();
        }
        CharTable table = snapshot.dictionaries().charTable(cfg.spec());
        if (table.isEmpty()) {
            return Collections.emptySet();
        }
        FuzzyRuleSet fuzzies = cfg.effectiveFuzzyRules();
        boolean identity = cfg.keyboard().isIdentity();
        Set<String> vocab = new HashSet<>(1024);
        for (CharEntry e : table.entries()) {
            for (Reading r : e.readingsArray()) {
                String syl = r.syllable;
                if (syl.isEmpty()) {
                    continue;
                }
                if (identity) {
                    vocab.add(syl);
                    if (!fuzzies.isEmpty()) {
                        vocab.add(fuzzies.canonicalize(syl));
                        vocab.addAll(fuzzies.expandClosure(syl));
                    }
                } else {
                    for (String code : cfg.keyboard().encodeAll(syl)) {
                        if (code != null && !code.isEmpty()) {
                            vocab.add(code);
                        }
                    }
                }
            }
        }
        return vocab;
    }
}
