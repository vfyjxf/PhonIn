package dev.vfyjxf.phonin.dict;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Immutable set of phonetic {@link Reading}s for a single Unicode codepoint.
 */
public final class CharEntry {

    public final int codepoint;
    private final Reading[] readings;

    public CharEntry(int codepoint, List<Reading> readings) {
        this.codepoint = codepoint;
        this.readings = readings.toArray(new Reading[0]);
    }

    public CharEntry(int codepoint, Reading[] readings) {
        this.codepoint = codepoint;
        this.readings = readings.clone();
    }

    /**
     * Direct internal array view (do not mutate).
     */
    public Reading[] readingsArray() {
        return readings;
    }

    public List<Reading> readings() {
        return Collections.unmodifiableList(Arrays.asList(readings));
    }

    public boolean isEmpty() {
        return readings.length == 0;
    }
}
