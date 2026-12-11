package dev.vfyjxf.phonin;

import dev.vfyjxf.phonin.fuzzy.FuzzyRule;
import dev.vfyjxf.phonin.fuzzy.FuzzyRuleSet;
import dev.vfyjxf.phonin.util.Hashes;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Set;

/**
 * Immutable phonetic matching and indexing configuration. Bound to a {@link PhonInSnapshot} inside
 * {@link PhonInEngine}; can be atomically swapped at runtime via {@link
 * PhonInEngine#reloadConfig(PhonInConfig)}.
 */
public final class PhonInConfig {

    private final PhoneticSpec spec; // non-null in single-system mode
    private final CodepointRouter router; // non-null in multi-script mode
    private final Keyboard keyboard;
    private final TonePolicy tonePolicy;
    private final AbbrevPolicy abbrevPolicy;
    private final CasePolicy casePolicy;
    private final FuzzyRuleSet fuzzyRules;
    private final PolyphoneMode polyphoneMode;
    private final long fingerprint;

    private PhonInConfig(Builder b) {
        this.spec = b.spec;
        this.router = b.router;
        this.keyboard = b.keyboard;
        this.tonePolicy = b.tonePolicy;
        this.abbrevPolicy = b.abbrevPolicy;
        this.casePolicy = b.casePolicy;
        this.fuzzyRules = FuzzyRuleSet.of(b.fuzzies);
        this.polyphoneMode = b.polyphoneMode;
        this.fingerprint = computeFingerprint();
    }

    private long computeFingerprint() {
        long h = Hashes.FNV_OFFSET_BASIS;
        h = Hashes.mixString(h, spec != null ? "S:" + spec.id() : "R:" + router.id());
        h = Hashes.mixString(h, keyboard.id());
        h = Hashes.mixInt(h, tonePolicy.ordinal());
        h = Hashes.mixInt(h, abbrevPolicy.ordinal());
        h = Hashes.mixInt(h, casePolicy.ordinal());
        h = Hashes.mixInt(h, polyphoneMode.ordinal());
        for (FuzzyRule r : fuzzyRules.rules()) {
            h = Hashes.mixString(h, r.name());
        }
        return h;
    }

    public PhoneticSpec spec() {
        return spec;
    }

    public CodepointRouter router() {
        return router;
    }

    public boolean isMultiScript() {
        return router != null;
    }

    public Keyboard keyboard() {
        return keyboard;
    }

    public TonePolicy tonePolicy() {
        return tonePolicy;
    }

    public AbbrevPolicy abbrevPolicy() {
        return abbrevPolicy;
    }

    public CasePolicy casePolicy() {
        return casePolicy;
    }

    public FuzzyRuleSet fuzzyRules() {
        return fuzzyRules;
    }

    public PolyphoneMode polyphoneMode() {
        return polyphoneMode;
    }

    public long fingerprint() {
        return fingerprint;
    }

    /**
     * Whether abbreviation (简拼) is active under this configuration.
     */
    public boolean abbrevActive() {
        return router == null && abbrevPolicy == AbbrevPolicy.INITIALS && spec.abbreviable();
    }

    /**
     * Effective fuzzy rule set merging system defaults (in single-system mode) with explicit rules.
     */
    public FuzzyRuleSet effectiveFuzzyRules() {
        if (router != null || spec.defaultFuzzies().isEmpty()) {
            return fuzzyRules;
        }
        return fuzzyRules.union(spec.defaultFuzzies());
    }

    public Builder toBuilder() {
        Builder b = spec != null ? new Builder(spec) : new Builder(router);
        return b.keyboard(keyboard)
                .tonePolicy(tonePolicy)
                .abbrevPolicy(abbrevPolicy)
                .casePolicy(casePolicy)
                .addFuzzies(fuzzyRules.rules())
                .polyphoneMode(polyphoneMode);
    }

    //region presets

    public static PhonInConfig mandarinQuanpin() {
        return builder(PhoneticSpec.MANDARIN).build();
    }

    public static PhonInConfig cantonese() {
        return builder(PhoneticSpec.CANTONESE).build();
    }

    public static PhonInConfig zhuyin() {
        return builder(PhoneticSpec.ZHUYIN).build();
    }

    public static PhonInConfig japaneseRomaji() {
        return builder(PhoneticSpec.JAPANESE).build();
    }

    public static PhonInConfig multiScript(CodepointRouter router) {
        return builder(router).build();
    }

    public static Builder builder(PhoneticSpec spec) {
        return new Builder(Objects.requireNonNull(spec, "spec"));
    }

    public static Builder builder(CodepointRouter router) {
        return new Builder(Objects.requireNonNull(router, "router"));
    }

    //endregion

    public static final class Builder {
        private PhoneticSpec spec;
        private CodepointRouter router;
        private Keyboard keyboard = Keyboard.IDENTITY;
        private TonePolicy tonePolicy = TonePolicy.IGNORE;
        private AbbrevPolicy abbrevPolicy = AbbrevPolicy.OFF;
        private CasePolicy casePolicy = CasePolicy.IGNORE_ASCII;
        private final Set<FuzzyRule> fuzzies = new LinkedHashSet<>();
        private PolyphoneMode polyphoneMode = PolyphoneMode.ANY;

        private Builder(PhoneticSpec spec) {
            this.spec = spec;
        }

        private Builder(CodepointRouter router) {
            this.router = router;
        }

        public Builder spec(PhoneticSpec spec) {
            this.spec = Objects.requireNonNull(spec, "spec");
            this.router = null;
            return this;
        }

        public Builder router(CodepointRouter router) {
            this.router = Objects.requireNonNull(router, "router");
            this.spec = null;
            return this;
        }

        public Builder keyboard(Keyboard keyboard) {
            this.keyboard = keyboard == null ? Keyboard.IDENTITY : keyboard;
            return this;
        }

        public Builder tonePolicy(TonePolicy tonePolicy) {
            this.tonePolicy = tonePolicy == null ? TonePolicy.IGNORE : tonePolicy;
            return this;
        }

        public Builder abbrevPolicy(AbbrevPolicy abbrevPolicy) {
            this.abbrevPolicy = abbrevPolicy == null ? AbbrevPolicy.OFF : abbrevPolicy;
            return this;
        }

        public Builder casePolicy(CasePolicy casePolicy) {
            this.casePolicy = casePolicy == null ? CasePolicy.IGNORE_ASCII : casePolicy;
            return this;
        }

        public Builder addFuzzy(FuzzyRule rule) {
            if (rule != null) {
                this.fuzzies.add(rule);
            }
            return this;
        }

        public Builder removeFuzzy(FuzzyRule rule) {
            this.fuzzies.remove(rule);
            return this;
        }

        public Builder clearFuzzies() {
            this.fuzzies.clear();
            return this;
        }

        public Builder addFuzzies(Collection<FuzzyRule> rules) {
            if (rules != null) {
                for (FuzzyRule r : rules) {
                    if (r != null) {
                        this.fuzzies.add(r);
                    }
                }
            }
            return this;
        }

        public Builder fuzzy(FuzzyRule rule, boolean enabled) {
            if (rule == null) {
                return this;
            }
            if (enabled) {
                this.fuzzies.add(rule);
            } else {
                this.fuzzies.remove(rule);
            }
            return this;
        }

        public Builder polyphoneMode(PolyphoneMode mode) {
            this.polyphoneMode = mode == null ? PolyphoneMode.ANY : mode;
            return this;
        }

        public PhonInConfig build() {
            if ((spec == null) == (router == null)) {
                throw new IllegalStateException(
                        "PhonInConfig requires exactly one of spec or router");
            }
            if (polyphoneMode == PolyphoneMode.PRECISE && router != null) {
                throw new IllegalStateException(
                        "PRECISE polyphone mode requires single-system mode (no router)");
            }
            return new PhonInConfig(this);
        }
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof PhonInConfig)) return false;
        PhonInConfig that = (PhonInConfig) o;
        return fingerprint == that.fingerprint
                && Objects.equals(spec, that.spec)
                && Objects.equals(router, that.router)
                && Objects.equals(keyboard, that.keyboard)
                && tonePolicy == that.tonePolicy
                && abbrevPolicy == that.abbrevPolicy
                && casePolicy == that.casePolicy
                && fuzzyRules.equals(that.fuzzyRules)
                && polyphoneMode == that.polyphoneMode;
    }

    @Override
    public int hashCode() {
        return Objects.hash(
                spec,
                router,
                keyboard,
                tonePolicy,
                abbrevPolicy,
                casePolicy,
                fuzzyRules,
                polyphoneMode);
    }
}
