package dev.vfyjxf.phonin;

/**
 * Anchoring mode for phonetic matching and {@link dev.vfyjxf.phonin.search.Searcher} indices.
 */
public enum MatchMode {
    /**
     * Query may match any substring of the text (allows partial final syllable).
     */
    CONTAINS,
    /**
     * Query must match from the start of the text (allows partial final syllable).
     */
    BEGINS,
    /**
     * Query must consume the entire text exactly (no trailing partial syllable).
     */
    EXACT
}
