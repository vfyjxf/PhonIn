package dev.vfyjxf.phonin;

import dev.vfyjxf.phonin.dict.DictionaryOverlay;
import dev.vfyjxf.phonin.dict.DictionaryStack;
import dev.vfyjxf.phonin.dict.PolyphoneTable;
import dev.vfyjxf.phonin.index.PhoneticToken;
import dev.vfyjxf.phonin.index.PhoneticTokenOptions;
import dev.vfyjxf.phonin.search.PreciseSearcher;
import dev.vfyjxf.phonin.search.Searcher;
import dev.vfyjxf.phonin.search.SimpleSearcher;
import dev.vfyjxf.phonin.search.TreeSearcher;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;

/**
 * Hot-reloadable, thread-safe phonetic search engine entry point.
 *
 * <p>Holds a {@code volatile} reference to an immutable {@link PhonInSnapshot}. All matching,
 * indexing, and {@link Searcher} operations read a consistent snapshot without locks or stale
 * {@code ThreadLocal} caches. Calling {@link #reloadConfig}, {@link #reloadDictionaries}, or {@link
 * #reload} atomically publishes a new snapshot and notifies registered listeners.
 */
public final class PhonInEngine {

    /**
     * Listener invoked after a new {@link PhonInSnapshot} is atomically published.
     */
    @FunctionalInterface
    public interface ReloadListener {
        void onReload(PhonInSnapshot newSnapshot);
    }

    private final AtomicLong generation = new AtomicLong(1L);
    private volatile PhonInSnapshot current;
    private final CopyOnWriteArrayList<ReloadListener> strongListeners =
            new CopyOnWriteArrayList<>();
    private final CopyOnWriteArrayList<WeakReference<ReloadListener>> weakListeners =
            new CopyOnWriteArrayList<>();

    private PhonInEngine(PhonInConfig config, DictionaryStack dictionaries) {
        this.current = new PhonInSnapshot(1L, config, dictionaries);
    }

    /**
     * Create an engine pre-loaded with classpath dictionaries for the given {@link PhonInConfig}.
     */
    public static PhonInEngine create(PhonInConfig config) {
        return builder(config).loadClasspathDefaults().build();
    }

    /**
     * Create a Mandarin quanpin engine loaded from the classpath.
     */
    public static PhonInEngine createMandarin() {
        return create(PhonInConfig.mandarinQuanpin());
    }

    public static Builder builder(PhonInConfig config) {
        return new Builder(config);
    }

    public static Builder builder(PhoneticSpec spec) {
        return new Builder(PhonInConfig.builder(spec).build());
    }

    /**
     * Current immutable runtime snapshot (lock-free volatile read).
     */
    public PhonInSnapshot snapshot() {
        return current;
    }

    public PhonInConfig config() {
        return current.config();
    }

    public DictionaryStack dictionaries() {
        return current.dictionaries();
    }

    public long generation() {
        return current.generation();
    }

    //region atomic hot-reload

    /**
     * Atomically publish a new {@link PhonInConfig}, keeping existing dictionaries (and
     * auto-loading classpath char tables for any newly referenced {@link PhoneticSpec}).
     */
    public PhonInSnapshot reloadConfig(PhonInConfig newConfig) {
        Objects.requireNonNull(newConfig, "newConfig");
        PhonInSnapshot prev = current;
        DictionaryStack dicts = ensureClasspathLoaded(prev.dictionaries(), newConfig);
        return publish(newConfig, dicts);
    }

    /**
     * Atomically update the active {@link PhonInConfig} via its builder.
     */
    public PhonInSnapshot reloadConfig(UnaryOperator<PhonInConfig.Builder> mutator) {
        Objects.requireNonNull(mutator, "mutator");
        PhonInSnapshot prev = current;
        PhonInConfig next = mutator.apply(prev.config().toBuilder()).build();
        return reloadConfig(next);
    }

    /**
     * Atomically publish a new {@link DictionaryStack}, keeping the active {@link PhonInConfig}.
     */
    public PhonInSnapshot reloadDictionaries(DictionaryStack newDictionaries) {
        Objects.requireNonNull(newDictionaries, "newDictionaries");
        PhonInSnapshot prev = current;
        return publish(prev.config(), newDictionaries);
    }

    /**
     * Atomically update dictionaries via {@link DictionaryStack.Builder}.
     */
    public PhonInSnapshot reloadDictionaries(Consumer<DictionaryStack.Builder> mutator) {
        Objects.requireNonNull(mutator, "mutator");
        PhonInSnapshot prev = current;
        DictionaryStack.Builder b = prev.dictionaries().toBuilder();
        mutator.accept(b);
        return publish(prev.config(), b.build());
    }

    /**
     * Atomically swap both configuration and dictionaries in one generation bump.
     */
    public PhonInSnapshot reload(PhonInConfig newConfig, DictionaryStack newDictionaries) {
        Objects.requireNonNull(newConfig, "newConfig");
        Objects.requireNonNull(newDictionaries, "newDictionaries");
        return publish(newConfig, newDictionaries);
    }

    public void addReloadListener(ReloadListener listener) {
        if (listener != null) {
            strongListeners.add(listener);
        }
    }

    public void removeReloadListener(ReloadListener listener) {
        strongListeners.remove(listener);
    }

    /**
     * Register a weak reload listener (ideal for dynamic {@link Searcher}s or UI caches that may be
     * garbage-collected without explicit unregistration).
     */
    public void addWeakReloadListener(ReloadListener listener) {
        if (listener != null) {
            weakListeners.add(new WeakReference<>(listener));
        }
    }

    private PhonInSnapshot publish(PhonInConfig config, DictionaryStack dicts) {
        long gen = generation.incrementAndGet();
        PhonInSnapshot next = new PhonInSnapshot(gen, config, dicts);
        current = next;
        for (ReloadListener l : strongListeners) {
            l.onReload(next);
        }
        for (WeakReference<ReloadListener> ref : weakListeners) {
            ReloadListener l = ref.get();
            if (l == null) {
                weakListeners.remove(ref);
            } else {
                l.onReload(next);
            }
        }
        return next;
    }

    private static DictionaryStack ensureClasspathLoaded(
            DictionaryStack existing, PhonInConfig config) {
        if (config.isMultiScript()) {
            boolean missing = false;
            for (PhoneticSpec s : config.router().knownSpecs()) {
                if (!existing.hasCharTable(s)) {
                    missing = true;
                    break;
                }
            }
            if (!missing) {
                return existing;
            }
            DictionaryStack.Builder b = existing.toBuilder();
            b.loadClasspathAll(config.router().knownSpecs());
            return b.build();
        }
        if (existing.hasCharTable(config.spec())) {
            return existing;
        }
        return existing.toBuilder().loadClasspath(config.spec()).build();
    }

    //endregion
    //region direct operations (delegate to atomic snapshot)

    public boolean contains(String text, String query) {
        return current.contains(text, query);
    }

    public boolean begins(String text, String query) {
        return current.begins(text, query);
    }

    public boolean matches(String text, String query) {
        return current.matches(text, query);
    }

    public MatchSpan findFirst(String text, String query) {
        return current.findFirst(text, query);
    }

    public List<MatchSpan> findAll(String text, String query) {
        return current.findAll(text, query);
    }

    public CompiledQuery compile(String query) {
        return current.compile(query);
    }

    public List<PhoneticToken> tokenize(String text, PhoneticTokenOptions options) {
        return current.tokenize(text, options);
    }

    public Set<String> extractIndexTerms(String text, PhoneticTokenOptions options) {
        return current.extractIndexTerms(text, options);
    }

    //endregion
    //region searcher factories (bound to this engine for live hot-reload)

    public <T> TreeSearcher<T> newTreeSearcher(MatchMode mode) {
        return new TreeSearcher<>(this, mode);
    }

    public <T> PreciseSearcher<T> newPreciseSearcher(MatchMode mode) {
        return new PreciseSearcher<>(this, mode);
    }

    public <T> SimpleSearcher<T> newSimpleSearcher(MatchMode mode) {
        return new SimpleSearcher<>(this, mode);
    }

    /**
     * Create the recommended searcher for the current configuration: {@link PreciseSearcher} when
     * {@link PolyphoneMode#PRECISE} is active, otherwise {@link TreeSearcher}.
     */
    public <T> Searcher<T> newBestSearcher(MatchMode mode) {
        if (current.config().polyphoneMode() == PolyphoneMode.PRECISE) {
            return new PreciseSearcher<>(this, mode);
        }
        return new TreeSearcher<>(this, mode);
    }

    //endregion

    public static final class Builder {
        private PhonInConfig config;
        private final List<Consumer<DictionaryStack.Builder>> dictMutators = new ArrayList<>();
        private boolean loadClasspathDefaults = false;

        private Builder(PhonInConfig config) {
            this.config = Objects.requireNonNull(config, "config");
        }

        public Builder config(PhonInConfig config) {
            this.config = Objects.requireNonNull(config, "config");
            return this;
        }

        public Builder loadClasspathDefaults() {
            this.loadClasspathDefaults = true;
            return this;
        }

        public Builder dictionaries(Consumer<DictionaryStack.Builder> consumer) {
            if (consumer != null) {
                dictMutators.add(consumer);
            }
            return this;
        }

        public Builder overlay(DictionaryOverlay overlay) {
            if (overlay != null) {
                dictMutators.add(b -> b.overlay(overlay));
            }
            return this;
        }

        public Builder polyphoneTable(PhoneticSpec spec, PolyphoneTable table) {
            dictMutators.add(b -> b.putPolyphoneTable(spec, table));
            return this;
        }

        public PhonInEngine build() {
            DictionaryStack.Builder base = DictionaryStack.builder();
            if (loadClasspathDefaults) {
                if (config.isMultiScript()) {
                    base.loadClasspathAll(config.router().knownSpecs());
                } else {
                    base.loadClasspath(config.spec());
                }
            }
            for (Consumer<DictionaryStack.Builder> m : dictMutators) {
                m.accept(base);
            }
            return new PhonInEngine(config, base.build());
        }
    }
}
