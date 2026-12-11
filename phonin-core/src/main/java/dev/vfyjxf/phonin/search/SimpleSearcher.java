package dev.vfyjxf.phonin.search;

import dev.vfyjxf.phonin.CompiledQuery;
import dev.vfyjxf.phonin.MatchMode;
import dev.vfyjxf.phonin.PhonInEngine;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.locks.ReentrantReadWriteLock;

/**
 * Thread-safe, hot-reloadable linear-scan {@link Searcher} powered by {@link CompiledQuery}.
 * Supports both {@code ANY} and {@code PRECISE} polyphone modes seamlessly.
 */
public final class SimpleSearcher<T> implements Searcher<T> {

    private final PhonInEngine engine;
    private final MatchMode mode;

    private final ReentrantReadWriteLock lock = new ReentrantReadWriteLock();
    private final List<String> names = new ArrayList<>();
    private final List<T> objects = new ArrayList<>();

    public SimpleSearcher(PhonInEngine engine, MatchMode mode) {
        this.engine = Objects.requireNonNull(engine, "engine");
        this.mode = Objects.requireNonNull(mode, "mode");
    }

    @Override
    public void put(String name, T identifier) {
        Objects.requireNonNull(name, "name");
        lock.writeLock().lock();
        try {
            names.add(name);
            objects.add(identifier);
        } finally {
            lock.writeLock().unlock();
        }
    }

    @Override
    public List<T> search(String query) {
        CompiledQuery compiled = engine.snapshot().compile(query);
        lock.readLock().lock();
        try {
            List<T> out = new ArrayList<>();
            int n = objects.size();
            for (int i = 0; i < n; i++) {
                String name = names.get(i);
                boolean hit;
                switch (mode) {
                    case BEGINS:
                        hit = compiled.begins(name);
                        break;
                    case EXACT:
                        hit = compiled.matches(name);
                        break;
                    case CONTAINS:
                    default:
                        hit = compiled.contains(name);
                        break;
                }
                if (hit) {
                    out.add(objects.get(i));
                }
            }
            return out;
        } finally {
            lock.readLock().unlock();
        }
    }

    @Override
    public void refresh() {
        // Reads latest engine snapshot on every search call.
    }

    @Override
    public void clear() {
        lock.writeLock().lock();
        try {
            names.clear();
            objects.clear();
        } finally {
            lock.writeLock().unlock();
        }
    }

    @Override
    public int size() {
        lock.readLock().lock();
        try {
            return objects.size();
        } finally {
            lock.readLock().unlock();
        }
    }

    @Override
    public MatchMode mode() {
        return mode;
    }

    @Override
    public PhonInEngine engine() {
        return engine;
    }
}
