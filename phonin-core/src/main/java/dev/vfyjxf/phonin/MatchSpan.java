package dev.vfyjxf.phonin;

import java.util.Objects;

/**
 * Immutable UTF-16 and codepoint span of a match within the target text.
 */
public final class MatchSpan {

    private final int textStart;
    private final int textEnd;
    private final int codepointStart;
    private final int codepointEnd;

    public MatchSpan(int textStart, int textEnd, int codepointStart, int codepointEnd) {
        if (textStart < 0 || textEnd < textStart) {
            throw new IllegalArgumentException(
                    "Invalid UTF-16 span: [" + textStart + ", " + textEnd + ")");
        }
        if (codepointStart < 0 || codepointEnd < codepointStart) {
            throw new IllegalArgumentException(
                    "Invalid codepoint span: [" + codepointStart + ", " + codepointEnd + ")");
        }
        this.textStart = textStart;
        this.textEnd = textEnd;
        this.codepointStart = codepointStart;
        this.codepointEnd = codepointEnd;
    }

    /**
     * Inclusive UTF-16 char offset in the original {@link String}.
     */
    public int textStart() {
        return textStart;
    }

    /**
     * Exclusive UTF-16 char offset in the original {@link String}.
     */
    public int textEnd() {
        return textEnd;
    }

    /**
     * Inclusive codepoint index in the original text.
     */
    public int codepointStart() {
        return codepointStart;
    }

    /**
     * Exclusive codepoint index in the original text.
     */
    public int codepointEnd() {
        return codepointEnd;
    }

    public int textLength() {
        return textEnd - textStart;
    }

    public int codepointLength() {
        return codepointEnd - codepointStart;
    }

    public String slice(String text) {
        return text.substring(textStart, textEnd);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof MatchSpan)) return false;
        MatchSpan that = (MatchSpan) o;
        return textStart == that.textStart
                && textEnd == that.textEnd
                && codepointStart == that.codepointStart
                && codepointEnd == that.codepointEnd;
    }

    @Override
    public int hashCode() {
        return Objects.hash(textStart, textEnd, codepointStart, codepointEnd);
    }

    @Override
    public String toString() {
        return "MatchSpan[" + textStart + ".." + textEnd + ")";
    }
}
