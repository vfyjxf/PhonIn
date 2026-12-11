package dev.vfyjxf.phonin.index;

import java.util.Objects;

/**
 * Immutable options controlling which phonetic token forms {@link PhoneticIndexer} emits for
 * Lucene or in-memory inverted indexing.
 */
public final class PhoneticTokenOptions {

    private final boolean emitOriginal;
    private final boolean emitFullPinyin;
    private final boolean emitJoinedPinyin;
    private final boolean emitInitials;
    private final boolean emitShuangpin;
    private final boolean emitFuzzyCanonical;
    private final boolean emitFuzzyExpanded;
    private final boolean emitSyllablePrefixes;
    private final boolean lowercaseOriginal;
    private final int maxPolyphoneExpansion;
    private final int maxJoinedRunLength;

    private PhoneticTokenOptions(Builder b) {
        this.emitOriginal = b.emitOriginal;
        this.emitFullPinyin = b.emitFullPinyin;
        this.emitJoinedPinyin = b.emitJoinedPinyin;
        this.emitInitials = b.emitInitials;
        this.emitShuangpin = b.emitShuangpin;
        this.emitFuzzyCanonical = b.emitFuzzyCanonical;
        this.emitFuzzyExpanded = b.emitFuzzyExpanded;
        this.emitSyllablePrefixes = b.emitSyllablePrefixes;
        this.lowercaseOriginal = b.lowercaseOriginal;
        this.maxPolyphoneExpansion = b.maxPolyphoneExpansion;
        this.maxJoinedRunLength = b.maxJoinedRunLength;
    }

    /**
     * Balanced defaults for Lucene indexing: emits original text, per-char full pinyin, joined
     * pinyin, initials, active non-identity keyboard codes, and fuzzy canonical keys.
     */
    public static PhoneticTokenOptions forLuceneIndex() {
        return builder()
                .emitOriginal(true)
                .emitFullPinyin(true)
                .emitJoinedPinyin(true)
                .emitInitials(true)
                .emitShuangpin(true)
                .emitFuzzyCanonical(true)
                .emitFuzzyExpanded(false)
                .emitSyllablePrefixes(false)
                .build();
    }

    /**
     * Balanced defaults for in-memory inverted/trigram engines (e.g. CalculatorCirrus): keeps term
     * count compact while enabling full pinyin, initials, shuangpin, and fuzzy canonical recall.
     */
    public static PhoneticTokenOptions forInMemoryIndex() {
        return builder()
                .emitOriginal(true)
                .emitFullPinyin(true)
                .emitJoinedPinyin(true)
                .emitInitials(true)
                .emitShuangpin(true)
                .emitFuzzyCanonical(true)
                .emitFuzzyExpanded(false)
                .emitSyllablePrefixes(false)
                .maxPolyphoneExpansion(4)
                .build();
    }

    public static Builder builder() {
        return new Builder();
    }

    public boolean emitOriginal() {
        return emitOriginal;
    }

    public boolean emitFullPinyin() {
        return emitFullPinyin;
    }

    public boolean emitJoinedPinyin() {
        return emitJoinedPinyin;
    }

    public boolean emitInitials() {
        return emitInitials;
    }

    public boolean emitShuangpin() {
        return emitShuangpin;
    }

    public boolean emitFuzzyCanonical() {
        return emitFuzzyCanonical;
    }

    public boolean emitFuzzyExpanded() {
        return emitFuzzyExpanded;
    }

    public boolean emitSyllablePrefixes() {
        return emitSyllablePrefixes;
    }

    public boolean lowercaseOriginal() {
        return lowercaseOriginal;
    }

    public int maxPolyphoneExpansion() {
        return maxPolyphoneExpansion;
    }

    public int maxJoinedRunLength() {
        return maxJoinedRunLength;
    }

    public static final class Builder {
        private boolean emitOriginal = true;
        private boolean emitFullPinyin = true;
        private boolean emitJoinedPinyin = true;
        private boolean emitInitials = true;
        private boolean emitShuangpin = true;
        private boolean emitFuzzyCanonical = true;
        private boolean emitFuzzyExpanded = false;
        private boolean emitSyllablePrefixes = false;
        private boolean lowercaseOriginal = true;
        private int maxPolyphoneExpansion = 8;
        private int maxJoinedRunLength = 16;

        public Builder emitOriginal(boolean v) {
            this.emitOriginal = v;
            return this;
        }

        public Builder emitFullPinyin(boolean v) {
            this.emitFullPinyin = v;
            return this;
        }

        public Builder emitJoinedPinyin(boolean v) {
            this.emitJoinedPinyin = v;
            return this;
        }

        public Builder emitInitials(boolean v) {
            this.emitInitials = v;
            return this;
        }

        public Builder emitShuangpin(boolean v) {
            this.emitShuangpin = v;
            return this;
        }

        public Builder emitFuzzyCanonical(boolean v) {
            this.emitFuzzyCanonical = v;
            return this;
        }

        public Builder emitFuzzyExpanded(boolean v) {
            this.emitFuzzyExpanded = v;
            return this;
        }

        public Builder emitSyllablePrefixes(boolean v) {
            this.emitSyllablePrefixes = v;
            return this;
        }

        public Builder lowercaseOriginal(boolean v) {
            this.lowercaseOriginal = v;
            return this;
        }

        public Builder maxPolyphoneExpansion(int max) {
            if (max < 1) {
                throw new IllegalArgumentException("maxPolyphoneExpansion must be >= 1");
            }
            this.maxPolyphoneExpansion = max;
            return this;
        }

        public Builder maxJoinedRunLength(int max) {
            if (max < 1) {
                throw new IllegalArgumentException("maxJoinedRunLength must be >= 1");
            }
            this.maxJoinedRunLength = max;
            return this;
        }

        public PhoneticTokenOptions build() {
            return new PhoneticTokenOptions(this);
        }
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof PhoneticTokenOptions)) return false;
        PhoneticTokenOptions that = (PhoneticTokenOptions) o;
        return emitOriginal == that.emitOriginal
                && emitFullPinyin == that.emitFullPinyin
                && emitJoinedPinyin == that.emitJoinedPinyin
                && emitInitials == that.emitInitials
                && emitShuangpin == that.emitShuangpin
                && emitFuzzyCanonical == that.emitFuzzyCanonical
                && emitFuzzyExpanded == that.emitFuzzyExpanded
                && emitSyllablePrefixes == that.emitSyllablePrefixes
                && lowercaseOriginal == that.lowercaseOriginal
                && maxPolyphoneExpansion == that.maxPolyphoneExpansion
                && maxJoinedRunLength == that.maxJoinedRunLength;
    }

    @Override
    public int hashCode() {
        return Objects.hash(
                emitOriginal,
                emitFullPinyin,
                emitJoinedPinyin,
                emitInitials,
                emitShuangpin,
                emitFuzzyCanonical,
                emitFuzzyExpanded,
                emitSyllablePrefixes,
                lowercaseOriginal,
                maxPolyphoneExpansion,
                maxJoinedRunLength);
    }
}
