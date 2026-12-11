package dev.vfyjxf.phonin;

/**
 * How polyphonic characters (多音字) are resolved during matching and indexing.
 */
public enum PolyphoneMode {
    /**
     * Every reading of a character in the char table is accepted.
     */
    ANY,
    /**
     * Word-level longest-match disambiguation via {@link dev.vfyjxf.phonin.dict.PolyphoneTable};
     * uncovered positions fall back to {@link #ANY}.
     */
    PRECISE
}
