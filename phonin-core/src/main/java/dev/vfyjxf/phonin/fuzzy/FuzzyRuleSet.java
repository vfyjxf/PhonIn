package dev.vfyjxf.phonin.fuzzy;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Immutable, pre-compiled collection of {@link FuzzyRule}s supporting:
 *
 * <ul>
 *   <li><b>Full Fixed-Point Closure ({@link #expandClosure(String)})</b>: iteratively applies all
 *       active rules via BFS until convergence (capped at {@value #MAX_CLOSURE_VARIANTS} variants),
 *       so compound confusions like {@code zh<->z} + {@code ang<->an} on {@code zhuang} produce
 *       {@code {zhuang, zuang, zhuan, zuan}}.
 *   <li><b>Deterministic Canonicalization ({@link #canonicalize(String)})</b>: reduces any syllable
 *       in an equivalence class to one canonical form for zero-bloat inverted/Lucene indexing.
 * </ul>
 */
public final class FuzzyRuleSet {

    public static final int MAX_CLOSURE_VARIANTS = 32;

    private static final FuzzyRuleSet EMPTY = new FuzzyRuleSet(Collections.<FuzzyRule>emptyList());

    private final List<FuzzyRule> rules;

    private FuzzyRuleSet(List<FuzzyRule> rules) {
        this.rules = rules;
    }

    public static FuzzyRuleSet empty() {
        return EMPTY;
    }

    public static FuzzyRuleSet of(Collection<FuzzyRule> rules) {
        if (rules == null || rules.isEmpty()) {
            return EMPTY;
        }
        LinkedHashSet<FuzzyRule> dedup = new LinkedHashSet<>();
        for (FuzzyRule r : rules) {
            if (r != null) {
                dedup.add(r);
            }
        }
        if (dedup.isEmpty()) {
            return EMPTY;
        }
        return new FuzzyRuleSet(Collections.unmodifiableList(new ArrayList<>(dedup)));
    }

    public static FuzzyRuleSet of(FuzzyRule... rules) {
        if (rules == null || rules.length == 0) {
            return EMPTY;
        }
        LinkedHashSet<FuzzyRule> dedup = new LinkedHashSet<>();
        for (FuzzyRule r : rules) {
            if (r != null) {
                dedup.add(r);
            }
        }
        if (dedup.isEmpty()) {
            return EMPTY;
        }
        return new FuzzyRuleSet(Collections.unmodifiableList(new ArrayList<>(dedup)));
    }

    public boolean isEmpty() {
        return rules.isEmpty();
    }

    public List<FuzzyRule> rules() {
        return rules;
    }

    public FuzzyRuleSet union(Collection<FuzzyRule> extra) {
        if (extra == null || extra.isEmpty()) {
            return this;
        }
        if (rules.isEmpty()) {
            return of(extra);
        }
        LinkedHashSet<FuzzyRule> merged = new LinkedHashSet<>(rules);
        merged.addAll(extra);
        return new FuzzyRuleSet(Collections.unmodifiableList(new ArrayList<>(merged)));
    }

    /**
     * Compute the full fixed-point variant closure of {@code syllable} under all active rules.
     * Always contains {@code syllable} first (if non-empty).
     */
    public Set<String> expandClosure(String syllable) {
        if (syllable == null || syllable.isEmpty()) {
            return Collections.emptySet();
        }
        if (rules.isEmpty()) {
            return Collections.singleton(syllable);
        }
        LinkedHashSet<String> visited = new LinkedHashSet<>();
        ArrayDeque<String> queue = new ArrayDeque<>();
        visited.add(syllable);
        queue.add(syllable);

        while (!queue.isEmpty() && visited.size() < MAX_CLOSURE_VARIANTS) {
            String cur = queue.poll();
            for (int i = 0; i < rules.size(); i++) {
                Set<String> nexts = rules.get(i).variants(cur);
                if (nexts == null || nexts.isEmpty()) {
                    continue;
                }
                for (String next : nexts) {
                    if (next != null && !next.isEmpty() && visited.add(next)) {
                        if (visited.size() >= MAX_CLOSURE_VARIANTS) {
                            break;
                        }
                        queue.add(next);
                    }
                }
                if (visited.size() >= MAX_CLOSURE_VARIANTS) {
                    break;
                }
            }
        }
        return Collections.unmodifiableSet(visited);
    }

    /**
     * Reduce {@code syllable} to a deterministic canonical representative across all active rules
     * (iterated to fixed point, max 8 passes).
     */
    public String canonicalize(String syllable) {
        if (syllable == null || syllable.isEmpty() || rules.isEmpty()) {
            return syllable;
        }
        String cur = syllable;
        for (int pass = 0; pass < 8; pass++) {
            String next = cur;
            for (int i = 0; i < rules.size(); i++) {
                String reduced = rules.get(i).canonical(next);
                if (reduced != null && !reduced.isEmpty()) {
                    next = reduced;
                }
            }
            if (next.equals(cur)) {
                break;
            }
            cur = next;
        }
        return cur;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof FuzzyRuleSet)) return false;
        FuzzyRuleSet that = (FuzzyRuleSet) o;
        return rules.equals(that.rules);
    }

    @Override
    public int hashCode() {
        return Objects.hash(rules);
    }

    @Override
    public String toString() {
        return rules.toString();
    }
}
