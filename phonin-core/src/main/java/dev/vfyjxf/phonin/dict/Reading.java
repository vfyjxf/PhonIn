package dev.vfyjxf.phonin.dict;

import dev.vfyjxf.phonin.PhoneticSpec;
import java.util.Objects;

/**
 * One phonetic reading of a character under a specific {@link PhoneticSpec}.
 */
public final class Reading {

    public final PhoneticSpec spec;
    public final String normalized;
    public final String syllable;

    public Reading(PhoneticSpec spec, String normalized, String syllable) {
        this.spec = Objects.requireNonNull(spec, "spec");
        this.normalized = Objects.requireNonNull(normalized, "normalized");
        this.syllable = Objects.requireNonNull(syllable, "syllable");
    }

    public static Reading of(PhoneticSpec spec, String normalized) {
        Objects.requireNonNull(spec, "spec");
        Objects.requireNonNull(normalized, "normalized");
        return new Reading(spec, normalized, spec.toneConvention().strip(normalized));
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof Reading)) return false;
        Reading that = (Reading) o;
        return spec.equals(that.spec)
                && normalized.equals(that.normalized)
                && syllable.equals(that.syllable);
    }

    @Override
    public int hashCode() {
        return Objects.hash(spec, normalized, syllable);
    }

    @Override
    public String toString() {
        return normalized;
    }
}
