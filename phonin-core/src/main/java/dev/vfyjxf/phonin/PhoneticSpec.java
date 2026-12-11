package dev.vfyjxf.phonin;

import dev.vfyjxf.phonin.fuzzy.FuzzyRule;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;

/**
 * Immutable metadata descriptor for a phonetic spelling system (e.g. Mandarin, Cantonese, Zhuyin,
 * Japanese, Korean). Unlike the legacy mutable {@code PhoneticSystem}, {@code PhoneticSpec} holds
 * zero mutable data — dictionaries live inside immutable {@link PhonInSnapshot} instances so
 * multiple engines and hot reloads never collide.
 */
public final class PhoneticSpec {

    public static final PhoneticSpec MANDARIN =
            new PhoneticSpec(
                    "mandarin", true, Collections.<FuzzyRule>emptySet(), ToneConvention.DIGIT);
    public static final PhoneticSpec CANTONESE =
            new PhoneticSpec(
                    "cantonese", false, Collections.<FuzzyRule>emptySet(), ToneConvention.DIGIT);
    public static final PhoneticSpec ZHUYIN =
            new PhoneticSpec(
                    "zhuyin", false, Collections.<FuzzyRule>emptySet(), ToneConvention.ZHUYIN);
    public static final PhoneticSpec JAPANESE =
            new PhoneticSpec(
                    "japanese", false, Collections.<FuzzyRule>emptySet(), ToneConvention.NONE);
    public static final PhoneticSpec KOREAN =
            new PhoneticSpec(
                    "korean", false, Collections.<FuzzyRule>emptySet(), ToneConvention.NONE);

    private final String id;
    private final boolean abbreviable;
    private final Set<FuzzyRule> defaultFuzzies;
    private final ToneConvention toneConvention;
    private final String defaultCharResource;

    public PhoneticSpec(
            String id,
            boolean abbreviable,
            Set<FuzzyRule> defaultFuzzies,
            ToneConvention toneConvention) {
        this(
                id,
                abbreviable,
                defaultFuzzies,
                toneConvention,
                "phonin/raw/"
                        + Objects.requireNonNull(id, "id").toLowerCase(Locale.ROOT)
                        + "-char.tsv");
    }

    public PhoneticSpec(
            String id,
            boolean abbreviable,
            Set<FuzzyRule> defaultFuzzies,
            ToneConvention toneConvention,
            String defaultCharResource) {
        String trimmed = Objects.requireNonNull(id, "id").trim();
        if (trimmed.isEmpty()) {
            throw new IllegalArgumentException("PhoneticSpec id must not be blank");
        }
        this.id = trimmed.toLowerCase(Locale.ROOT);
        this.abbreviable = abbreviable;
        this.defaultFuzzies =
                (defaultFuzzies == null || defaultFuzzies.isEmpty())
                        ? Collections.<FuzzyRule>emptySet()
                        : Collections.unmodifiableSet(new LinkedHashSet<>(defaultFuzzies));
        this.toneConvention = toneConvention == null ? ToneConvention.NONE : toneConvention;
        this.defaultCharResource = defaultCharResource;
    }

    public String id() {
        return id;
    }

    public boolean abbreviable() {
        return abbreviable;
    }

    public Set<FuzzyRule> defaultFuzzies() {
        return defaultFuzzies;
    }

    public ToneConvention toneConvention() {
        return toneConvention;
    }

    /**
     * Default classpath TSV resource for this system's character table (e.g. {@code
     * phonin/raw/mandarin-char.tsv}).
     */
    public String defaultCharResource() {
        return defaultCharResource;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof PhoneticSpec)) return false;
        PhoneticSpec that = (PhoneticSpec) o;
        return id.equals(that.id);
    }

    @Override
    public int hashCode() {
        return id.hashCode();
    }

    @Override
    public String toString() {
        return id;
    }
}
