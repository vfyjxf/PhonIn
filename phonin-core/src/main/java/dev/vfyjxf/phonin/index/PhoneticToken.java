package dev.vfyjxf.phonin.index;

import java.util.Objects;

/**
 * Immutable phonetic token with Lucene-compatible offset and token-graph position metadata, with
 * zero dependency on Apache Lucene. Consumed by both {@code phonin-lucene} and in-memory search
 * engines (such as CalculatorCirrus).
 */
public final class PhoneticToken {

    private final String term;
    private final int startOffset;
    private final int endOffset;
    private final int positionIncrement;
    private final int positionLength;
    private final PhoneticTokenKind kind;

    public PhoneticToken(
            String term,
            int startOffset,
            int endOffset,
            int positionIncrement,
            int positionLength,
            PhoneticTokenKind kind) {
        this.term = Objects.requireNonNull(term, "term");
        this.startOffset = startOffset;
        this.endOffset = endOffset;
        this.positionIncrement = positionIncrement;
        this.positionLength = Math.max(1, positionLength);
        this.kind = Objects.requireNonNull(kind, "kind");
    }

    public String term() {
        return term;
    }

    /**
     * Inclusive UTF-16 start offset in the source text.
     */
    public int startOffset() {
        return startOffset;
    }

    /**
     * Exclusive UTF-16 end offset in the source text.
     */
    public int endOffset() {
        return endOffset;
    }

    /**
     * Lucene-style position increment (1 for advancing to next token slot, 0 for overlapping
     * synonyms/phonetic expansions at the same slot).
     */
    public int positionIncrement() {
        return positionIncrement;
    }

    /**
     * Number of token positions spanned by this token (1 for single char/word, N for multi-char
     * joined pinyin or initials).
     */
    public int positionLength() {
        return positionLength;
    }

    public PhoneticTokenKind kind() {
        return kind;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof PhoneticToken)) return false;
        PhoneticToken that = (PhoneticToken) o;
        return startOffset == that.startOffset
                && endOffset == that.endOffset
                && positionIncrement == that.positionIncrement
                && positionLength == that.positionLength
                && term.equals(that.term)
                && kind == that.kind;
    }

    @Override
    public int hashCode() {
        return Objects.hash(term, startOffset, endOffset, positionIncrement, positionLength, kind);
    }

    @Override
    public String toString() {
        return term
                + "["
                + startOffset
                + ".."
                + endOffset
                + ",inc="
                + positionIncrement
                + ",len="
                + positionLength
                + ","
                + kind
                + "]";
    }
}
