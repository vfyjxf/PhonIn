package dev.vfyjxf.phonin.fuzzy;

import java.util.Set;

/**
 * A fuzzy phonetic rewrite rule operating on a toneless syllable surface.
 *
 * <p>Rules participate in two complementary operations orchestrated by {@link FuzzyRuleSet}:
 *
 * <ul>
 *   <li><b>Expansion ({@link #variants})</b>: produces alternate spellings accepted during direct /
 *       trie matching and shuangpin encoding. {@link FuzzyRuleSet#expandClosure} computes the full
 *       fixed-point closure across all active rules so combinations like {@code zh<->z} + {@code
 *       ang<->an} expand {@code zhuang} to {@code {zhuang, zuang, zhuan, zuan}}.
 *   <li><b>Canonicalization ({@link #canonical})</b>: maps fuzzy-equivalent syllables to one
 *       deterministic canonical representative (e.g. {@code zhuang/zuang/zhuan/zuan -> zuan}) for
 *       zero-bloat inverted indexing in Lucene and in-memory search engines.
 * </ul>
 */
public interface FuzzyRule {

    /**
     * Unique, stable identifier (e.g. {@code "FUZZY_ZH_Z"}).
     */
    String name();

    /**
     * Whether this rule is symmetric (e.g. {@code zh <-> z}) or a one-way simplification/merge
     * (e.g. {@code ng-omit}: {@code ngo -> o}).
     */
    boolean isSymmetric();

    /**
     * Direct single-step fuzzy variants of {@code surface} (excluding {@code surface} itself unless
     * empty).
     */
    Set<String> variants(String surface);

    /**
     * Deterministic canonical representative for {@code surface} under this rule. Default returns
     * {@code surface} unchanged.
     */
    default String canonical(String surface) {
        return surface;
    }
}
