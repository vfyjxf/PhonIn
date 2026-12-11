package dev.vfyjxf.phonin.dict;

import dev.vfyjxf.phonin.PhoneticSpec;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Ergonomic programmatic dictionary overlay for patching character readings (e.g. JEC's chemical
 * elements and mod-specific PUA glyphs) without mutating any global state.
 */
public final class DictionaryOverlay {

    private final PhoneticSpec spec;
    private final CharTable charTable;

    private DictionaryOverlay(PhoneticSpec spec, CharTable charTable) {
        this.spec = spec;
        this.charTable = charTable;
    }

    public PhoneticSpec spec() {
        return spec;
    }

    public CharTable charTable() {
        return charTable;
    }

    public static Builder builder(PhoneticSpec spec) {
        return new Builder(spec);
    }

    public static final class Builder {
        private final PhoneticSpec spec;
        private final CharTable.Builder table = CharTable.builder();

        private Builder(PhoneticSpec spec) {
            this.spec = Objects.requireNonNull(spec, "spec");
        }

        /**
         * Override or add readings for {@code codepoint}. Each reading string is normalized using
         * {@link PhoneticSpec#toneConvention()}.
         */
        public Builder put(int codepoint, String... normalizedReadings) {
            if (normalizedReadings == null || normalizedReadings.length == 0) {
                return this;
            }
            List<Reading> list = new ArrayList<>(normalizedReadings.length);
            for (String raw : normalizedReadings) {
                if (raw != null) {
                    String trimmed = raw.trim();
                    if (!trimmed.isEmpty()) {
                        list.add(Reading.of(spec, trimmed));
                    }
                }
            }
            if (!list.isEmpty()) {
                table.put(new CharEntry(codepoint, list));
            }
            return this;
        }

        public Builder put(char ch, String... normalizedReadings) {
            return put((int) ch, normalizedReadings);
        }

        public DictionaryOverlay build() {
            return new DictionaryOverlay(spec, table.build());
        }
    }
}
