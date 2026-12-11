package dev.vfyjxf.phonin;

import java.util.Collections;
import java.util.List;

/**
 * Thread-safe, pre-compiled query pinned to a single {@link PhonInSnapshot}. Pre-normalizes the
 * query once and delegates directly to {@link PhonInSnapshot}'s zero-allocation BMP fast path
 * (zero per-call boxing or map overhead).
 */
public final class CompiledQuery {

    private final PhonInSnapshot snapshot;
    private final String normalizedQuery;

    CompiledQuery(PhonInSnapshot snapshot, String normalizedQuery) {
        this.snapshot = snapshot;
        this.normalizedQuery = normalizedQuery == null ? "" : normalizedQuery;
    }

    public PhonInSnapshot snapshot() {
        return snapshot;
    }

    public String normalizedQuery() {
        return normalizedQuery;
    }

    public boolean contains(String text) {
        if (text == null) {
            return false;
        }
        return snapshot.containsNormalized(text, normalizedQuery);
    }

    public boolean begins(String text) {
        if (text == null) {
            return false;
        }
        return snapshot.beginsNormalized(text, normalizedQuery);
    }

    public boolean matches(String text) {
        if (text == null) {
            return false;
        }
        return snapshot.matchesNormalized(text, normalizedQuery);
    }

    public MatchSpan findFirst(String text) {
        if (text == null) {
            return null;
        }
        return snapshot.findFirstNormalized(text, normalizedQuery);
    }

    public List<MatchSpan> findAll(String text) {
        if (text == null) {
            return Collections.emptyList();
        }
        return snapshot.findAllNormalized(text, normalizedQuery);
    }
}
