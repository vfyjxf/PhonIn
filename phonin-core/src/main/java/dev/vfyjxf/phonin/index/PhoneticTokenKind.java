package dev.vfyjxf.phonin.index;

/**
 * Semantic category of a token emitted by {@link PhoneticIndexer}.
 */
public enum PhoneticTokenKind {
    /**
     * Original surface character or word (optionally case-folded).
     */
    ORIGINAL,
    /**
     * Per-character full phonetic syllable (e.g. {@code "zhong"}).
     */
    FULL_PINYIN,
    /**
     * Concatenated phonetic syllables across a contiguous phonetic run (e.g. {@code "zhongguo"}).
     */
    JOINED_PINYIN,
    /**
     * Concatenated initial consonants / first keys across a phonetic run (e.g. {@code "zg"}, {@code
     * "zhg"}).
     */
    INITIALS,
    /**
     * Non-identity keyboard encoding (e.g. shuangpin {@code "vs"}, {@code "vsgo"} or Daqian keys).
     */
    SHUANGPIN,
    /**
     * Deterministic fuzzy-equivalent canonical key (e.g. {@code "zuan"} for {@code "zhuang"}) for
     * zero-bloat fuzzy inverted indexing.
     */
    FUZZY_CANONICAL,
    /**
     * Syllable edge prefix (e.g. {@code "zh"}, {@code "zho"}) for prefix recall without wildcards.
     */
    SYLLABLE_PREFIX
}
