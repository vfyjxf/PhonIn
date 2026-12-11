package dev.vfyjxf.phonin;

/**
 * Case sensitivity policy for literal (non-phonetic) text matching.
 */
public enum CasePolicy {
    /**
     * Fold ASCII A-Z to a-z during literal matching (fast, zero-allocation, default).
     */
    IGNORE_ASCII,
    /**
     * Fold all Unicode uppercase codepoints via {@link Character#toLowerCase(int)}.
     */
    IGNORE_UNICODE,
    /**
     * Exact codepoint equality for literal characters.
     */
    SENSITIVE
}
