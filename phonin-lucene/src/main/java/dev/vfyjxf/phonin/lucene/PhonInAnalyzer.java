package dev.vfyjxf.phonin.lucene;

import dev.vfyjxf.phonin.PhonInEngine;
import dev.vfyjxf.phonin.index.PhoneticTokenOptions;
import java.util.Objects;
import org.apache.lucene.analysis.Analyzer;

/**
 * Hot-reloadable Lucene {@link Analyzer} backed by {@link PhonInEngine}.
 *
 * <p>Because {@link PhonInTokenizer} captures {@link PhonInEngine#snapshot()} on every {@code
 * reset()}, updating the engine's configuration or dictionaries immediately affects subsequent
 * analysis calls without rebuilding or closing the analyzer.
 */
public final class PhonInAnalyzer extends Analyzer {

    private final PhonInEngine engine;
    private final PhoneticTokenOptions options;

    public PhonInAnalyzer(PhonInEngine engine) {
        this(engine, PhoneticTokenOptions.forLuceneIndex());
    }

    public PhonInAnalyzer(PhonInEngine engine, PhoneticTokenOptions options) {
        this.engine = Objects.requireNonNull(engine, "engine");
        this.options = Objects.requireNonNull(options, "options");
    }

    public PhonInEngine engine() {
        return engine;
    }

    public PhoneticTokenOptions options() {
        return options;
    }

    @Override
    protected TokenStreamComponents createComponents(String fieldName) {
        PhonInTokenizer tok = new PhonInTokenizer(engine, options);
        // Use the 2-arg (Tokenizer, TokenStream) constructor so ProGuard-minimized Lucene
        // distributions (such as AE2's GuideME) that strip the 1-arg convenience overload work.
        return new TokenStreamComponents(tok, tok);
    }
}
