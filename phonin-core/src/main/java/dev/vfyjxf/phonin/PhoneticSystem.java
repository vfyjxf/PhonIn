package dev.vfyjxf.phonin;

import dev.vfyjxf.phonin.fuzzy.FuzzyRule;
import dev.vfyjxf.phonin.model.CharEntry;
import dev.vfyjxf.phonin.model.CharTable;
import java.util.Collections;
import java.util.Objects;
import java.util.Set;

/**
 * A phonetic spelling system <em>is</em> this object: its identity, its matching behaviour, its
 * tone convention, and the dataset (character readings) it matches against — all passed around
 * directly. There is no separate key type and no registry; behaviour is not looked up by name, it
 * lives on the instance. Construct one with {@code new PhoneticSystem(...)} to define your own
 * (Hakka, Vietnamese, ...); the predefined systems are available as constants.
 *
 * <p>Two instances are equal when their {@link #name} is equal, so a {@link
 * dev.vfyjxf.phonin.model.Reading}'s system can be compared against {@link Options#system()} by
 * value without a lookup table. Data loading ({@code PhonInData}, by contrast) tracks loaded
 * systems by <em>identity</em>: two same-named instances keep independent tables.
 *
 * <p>Every shipped system stores its matchable surface precomputed in the data pipeline (the
 * toneless core of romanizations and Bopomofo), so no per-system code is needed in the matcher.
 */
public class PhoneticSystem {

    public final String name;

    private final boolean abbreviable;
    private final Set<FuzzyRule> defaultFuzzies;
    private final ToneConvention toneConvention;

    // The dataset snapshot, swapped atomically on load so matchers never see a half-built table.
    private volatile CharTable chars = CharTable.empty();

    public PhoneticSystem(
            String name,
            boolean abbreviable,
            Set<FuzzyRule> defaultFuzzies,
            ToneConvention toneConvention) {
        this.name = Objects.requireNonNull(name, "system name");
        this.abbreviable = abbreviable;
        this.defaultFuzzies =
                defaultFuzzies == null
                        ? Collections.<FuzzyRule>emptySet()
                        : Collections.unmodifiableSet(defaultFuzzies);
        this.toneConvention = toneConvention == null ? ToneConvention.NONE : toneConvention;
    }

    /**
     * A non-abbreviable system with no default fuzzies and no tone marking.
     */
    public PhoneticSystem(String name) {
        this(name, false, Collections.<FuzzyRule>emptySet(), ToneConvention.NONE);
    }

    //region behaviour

    public boolean abbreviable() {
        return abbreviable;
    }

    public Set<FuzzyRule> defaultFuzzies() {
        return defaultFuzzies;
    }

    public ToneConvention toneConvention() {
        return toneConvention;
    }

    //endregion
    //region dataset (populated by the loader; readable by the matcher)

    /**
     * The current table snapshot; readable by the matcher on every codepoint.
     */
    public CharTable data() {
        return chars;
    }

    public CharEntry charEntry(int codepoint) {
        return chars.get(codepoint);
    }

    public int charCount() {
        return chars.size();
    }

    /**
     * Register a character's reading for this system (programmatic dataset building of small custom
     * sets). Copy-on-write: repeated calls rebuild and atomically swap the whole table, so bulk
     * building should go through {@link CharTable#builder()} + {@link #replaceData(CharTable)}
     * instead.
     */
    public synchronized void putChar(CharEntry entry) {
        CharTable.Builder b = CharTable.builder();
        for (CharEntry e : chars.entries()) {
            if (e.codepoint != entry.codepoint) b.put(e);
        }
        b.put(entry);
        chars = b.build();
    }

    /**
     * Drop all loaded data (atomic: matchers keep seeing the old table until this returns).
     */
    public synchronized void clearData() {
        chars = CharTable.empty();
    }

    /**
     * Loader entry point: atomically replace the char table, so a mid-load state is never visible
     * to concurrent matchers.
     */
    public void replaceData(CharTable newChars) {
        chars = Objects.requireNonNull(newChars, "newChars");
    }

    //endregion
    //region predefined systems

    public static final PhoneticSystem mandarin =
            new PhoneticSystem("MANDARIN", true, Collections.emptySet(), ToneConvention.DIGIT);
    public static final PhoneticSystem cantonese =
            new PhoneticSystem("CANTONESE", false, Collections.emptySet(), ToneConvention.DIGIT);
    public static final PhoneticSystem zhuyin =
            new PhoneticSystem("ZHUYIN", false, Collections.emptySet(), ToneConvention.ZHUYIN);
    public static final PhoneticSystem japanese =
            new PhoneticSystem("JAPANESE", false, Collections.emptySet(), ToneConvention.NONE);
    public static final PhoneticSystem korean =
            new PhoneticSystem("KOREAN", false, Collections.emptySet(), ToneConvention.NONE);

    @Override
    public boolean equals(Object o) {
        return (this == o)
                || (o instanceof PhoneticSystem && name.equals(((PhoneticSystem) o).name));
    }

    @Override
    public int hashCode() {
        return name.hashCode();
    }

    @Override
    public String toString() {
        return name;
    }
    //endregion
}
