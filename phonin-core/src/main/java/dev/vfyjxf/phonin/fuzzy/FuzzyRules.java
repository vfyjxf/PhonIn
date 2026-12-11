package dev.vfyjxf.phonin.fuzzy;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Built-in catalogue and custom factories for {@link FuzzyRule}s across Mandarin, Cantonese,
 * Zhuyin, and Japanese.
 *
 * <p>Every built-in rule implements both {@link FuzzyRule#variants(String)} (for full closure
 * expansion via {@link FuzzyRuleSet#expandClosure(String)}) and {@link FuzzyRule#canonical(String)}
 * (for deterministic canonical key generation in Lucene and inverted indexes).
 */
public final class FuzzyRules {

    private FuzzyRules() {}

    //region Mandarin (JEC defaults + common regional confusions)
    public static final FuzzyRule ZH_Z = initialSwap("FUZZY_ZH_Z", "zh", "z");
    public static final FuzzyRule CH_C = initialSwap("FUZZY_CH_C", "ch", "c");
    public static final FuzzyRule SH_S = initialSwap("FUZZY_SH_S", "sh", "s");
    public static final FuzzyRule ANG_AN = finalSwap("FUZZY_ANG_AN", "ang", "an");
    public static final FuzzyRule ENG_EN = finalSwap("FUZZY_ENG_EN", "eng", "en");
    public static final FuzzyRule ING_IN = finalSwap("FUZZY_ING_IN", "ing", "in");
    public static final FuzzyRule U_V = new UVRule();

    // Extended Mandarin regional fuzzy pairs
    public static final FuzzyRule L_N = mandarinNL();
    public static final FuzzyRule F_H = initialSwap("FUZZY_F_H", "f", "h");
    public static final FuzzyRule R_L = initialSwap("FUZZY_R_L", "r", "l");
    public static final FuzzyRule K_G = initialSwap("FUZZY_K_G", "k", "g");
    public static final FuzzyRule IANG_IAN = finalSwap("FUZZY_IANG_IAN", "iang", "ian");
    public static final FuzzyRule UANG_UAN = finalSwap("FUZZY_UANG_UAN", "uang", "uan");

    /**
     * The 7 standard JustEnoughCharacters fuzzy rules.
     */
    public static final Set<FuzzyRule> MANDARIN_JEC_DEFAULTS =
            Collections.unmodifiableSet(
                    new LinkedHashSet<>(
                            Arrays.asList(ZH_Z, CH_C, SH_S, ANG_AN, ENG_EN, ING_IN, U_V)));

    /**
     * JEC defaults plus common southern Mandarin confusions (l/n, f/h, r/l).
     */
    public static final Set<FuzzyRule> MANDARIN_EXTENDED =
            Collections.unmodifiableSet(
                    new LinkedHashSet<>(
                            Arrays.asList(
                                    ZH_Z, CH_C, SH_S, ANG_AN, ENG_EN, ING_IN, U_V, L_N, F_H, R_L)));

    //endregion
    //region Cantonese
    public static final FuzzyRule CANTONESE_N_L = cantoneseNL();
    public static final FuzzyRule CANTONESE_NG_OMIT = prefixMerge("FUZZY_NG_OMIT", "ng", "");
    public static final FuzzyRule CANTONESE_GW_G = new CantoneseGwGRule();

    //endregion
    //region Zhuyin (Bopomofo retroflex <-> dental)
    public static final FuzzyRule ZHUYIN_ZH_Z =
            initialSwap("FUZZY_ZY_ZH_Z", "\u3113", "\u3117"); // ㄓ <-> ㄗ
    public static final FuzzyRule ZHUYIN_CH_C =
            initialSwap("FUZZY_ZY_CH_C", "\u3114", "\u3118"); // ㄔ <-> ㄘ
    public static final FuzzyRule ZHUYIN_SH_S =
            initialSwap("FUZZY_ZY_SH_S", "\u3115", "\u3119"); // ㄕ <-> ㄙ

    //endregion
    //region Japanese
    public static final FuzzyRule JP_HEPBURN_KUNREI = new HepburnKunreiRule();
    public static final FuzzyRule JP_LONG_VOWEL = new LongVowelRule();

    //endregion
    //region registry

    private static final List<FuzzyRule> BUILTIN =
            Collections.unmodifiableList(
                    Arrays.asList(
                            ZH_Z,
                            CH_C,
                            SH_S,
                            ANG_AN,
                            ENG_EN,
                            ING_IN,
                            U_V,
                            L_N,
                            F_H,
                            R_L,
                            K_G,
                            IANG_IAN,
                            UANG_UAN,
                            CANTONESE_N_L,
                            CANTONESE_NG_OMIT,
                            CANTONESE_GW_G,
                            ZHUYIN_ZH_Z,
                            ZHUYIN_CH_C,
                            ZHUYIN_SH_S,
                            JP_HEPBURN_KUNREI,
                            JP_LONG_VOWEL));

    private static final Map<String, FuzzyRule> BY_NAME;

    static {
        Map<String, FuzzyRule> m = new HashMap<>();
        for (FuzzyRule r : BUILTIN) {
            m.put(r.name(), r);
        }
        BY_NAME = Collections.unmodifiableMap(m);
    }

    public static List<FuzzyRule> all() {
        return BUILTIN;
    }

    public static FuzzyRule byName(String name) {
        return name == null ? null : BY_NAME.get(name);
    }

    //endregion
    //region custom rule factories

    /**
     * Symmetric swap of leading initial {@code a <-> b}; canonical form prefers {@code b} (the
     * shorter/simpler representative when {@code a} is longer, e.g. {@code zh -> z}).
     */
    public static FuzzyRule initialSwap(String name, String a, String b) {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(a, "a");
        Objects.requireNonNull(b, "b");
        final String longer = a.length() >= b.length() ? a : b;
        final String shorter = a.length() >= b.length() ? b : a;
        return new AbstractRule(name, true) {
            @Override
            public Set<String> variants(String s) {
                if (s.startsWith(longer)) {
                    return Collections.singleton(shorter + s.substring(longer.length()));
                }
                if (s.startsWith(shorter)) {
                    return Collections.singleton(longer + s.substring(shorter.length()));
                }
                return Collections.emptySet();
            }

            @Override
            public String canonical(String s) {
                if (s.startsWith(longer)) {
                    return shorter + s.substring(longer.length());
                }
                return s;
            }
        };
    }

    /**
     * Symmetric swap of trailing final {@code a <-> b}; canonical form prefers {@code b} (shorter,
     * e.g. {@code ang -> an}).
     */
    public static FuzzyRule finalSwap(String name, String a, String b) {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(a, "a");
        Objects.requireNonNull(b, "b");
        final String longer = a.length() >= b.length() ? a : b;
        final String shorter = a.length() >= b.length() ? b : a;
        return new AbstractRule(name, true) {
            @Override
            public Set<String> variants(String s) {
                if (s.endsWith(longer)) {
                    return Collections.singleton(
                            s.substring(0, s.length() - longer.length()) + shorter);
                }
                if (s.endsWith(shorter)) {
                    return Collections.singleton(
                            s.substring(0, s.length() - shorter.length()) + longer);
                }
                return Collections.emptySet();
            }

            @Override
            public String canonical(String s) {
                if (s.endsWith(longer)) {
                    return s.substring(0, s.length() - longer.length()) + shorter;
                }
                return s;
            }
        };
    }

    /**
     * One-way prefix merge/simplification (e.g. {@code ng -> ""} for Cantonese {@code ngo -> o}).
     */
    public static FuzzyRule prefixMerge(String name, String prefix, String replacement) {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(prefix, "prefix");
        Objects.requireNonNull(replacement, "replacement");
        return new AbstractRule(name, false) {
            @Override
            public Set<String> variants(String s) {
                if (s.startsWith(prefix) && s.length() > prefix.length()) {
                    return Collections.singleton(replacement + s.substring(prefix.length()));
                }
                return Collections.emptySet();
            }

            @Override
            public String canonical(String s) {
                if (s.startsWith(prefix) && s.length() > prefix.length()) {
                    return replacement + s.substring(prefix.length());
                }
                return s;
            }
        };
    }

    /**
     * One-way or symmetric substring replacement rule for user-defined fuzzy rules.
     */
    public static FuzzyRule replace(String name, String from, String to, boolean symmetric) {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(from, "from");
        Objects.requireNonNull(to, "to");
        return new AbstractRule(name, symmetric) {
            @Override
            public Set<String> variants(String s) {
                LinkedHashSet<String> out = new LinkedHashSet<>();
                if (s.contains(from)) {
                    out.add(s.replace(from, to));
                }
                if (symmetric && s.contains(to)) {
                    out.add(s.replace(to, from));
                }
                out.remove(s);
                return out.isEmpty()
                        ? Collections.<String>emptySet()
                        : Collections.unmodifiableSet(out);
            }

            @Override
            public String canonical(String s) {
                return s.contains(from) ? s.replace(from, to) : s;
            }
        };
    }

    //endregion
    //region specialized built-in rule implementations

    private static FuzzyRule mandarinNL() {
        return new AbstractRule("FUZZY_L_N", true) {
            @Override
            public Set<String> variants(String s) {
                if (s.startsWith("ng")) return Collections.emptySet();
                if (s.startsWith("l") && s.length() > 1) {
                    return Collections.singleton("n" + s.substring(1));
                }
                if (s.startsWith("n") && s.length() > 1) {
                    return Collections.singleton("l" + s.substring(1));
                }
                return Collections.emptySet();
            }

            @Override
            public String canonical(String s) {
                if (!s.startsWith("ng") && s.startsWith("n") && s.length() > 1) {
                    return "l" + s.substring(1);
                }
                return s;
            }
        };
    }

    private static FuzzyRule cantoneseNL() {
        return new AbstractRule("FUZZY_N_L", true) {
            @Override
            public Set<String> variants(String s) {
                if (s.startsWith("ng")) return Collections.emptySet();
                if (s.startsWith("n") && s.length() > 1) {
                    return Collections.singleton("l" + s.substring(1));
                }
                if (s.startsWith("l") && s.length() > 1) {
                    return Collections.singleton("n" + s.substring(1));
                }
                return Collections.emptySet();
            }

            @Override
            public String canonical(String s) {
                if (!s.startsWith("ng") && s.startsWith("n") && s.length() > 1) {
                    return "l" + s.substring(1);
                }
                return s;
            }
        };
    }

    private static final class UVRule extends AbstractRule {
        private static final String UV_INITIALS = "nljqxy";

        UVRule() {
            super("FUZZY_U_V", true);
        }

        @Override
        public Set<String> variants(String s) {
            if (s.length() < 2 || UV_INITIALS.indexOf(s.charAt(0)) < 0) {
                return Collections.emptySet();
            }
            char initial = s.charAt(0);
            String rest = s.substring(1);
            if (rest.indexOf('u') >= 0) {
                return Collections.singleton(initial + rest.replace('u', 'v'));
            }
            if (rest.indexOf('v') >= 0) {
                return Collections.singleton(initial + rest.replace('v', 'u'));
            }
            return Collections.emptySet();
        }

        @Override
        public String canonical(String s) {
            if (s.length() < 2 || UV_INITIALS.indexOf(s.charAt(0)) < 0) {
                return s;
            }
            char initial = s.charAt(0);
            String rest = s.substring(1);
            return rest.indexOf('v') >= 0 ? initial + rest.replace('v', 'u') : s;
        }
    }

    private static final class CantoneseGwGRule extends AbstractRule {
        CantoneseGwGRule() {
            super("FUZZY_GW_G", false);
        }

        @Override
        public Set<String> variants(String s) {
            if (s.startsWith("gw") && s.length() > 2) {
                return Collections.singleton("g" + s.substring(2));
            }
            if (s.startsWith("kw") && s.length() > 2) {
                return Collections.singleton("k" + s.substring(2));
            }
            return Collections.emptySet();
        }

        @Override
        public String canonical(String s) {
            if (s.startsWith("gw") && s.length() > 2) {
                return "g" + s.substring(2);
            }
            if (s.startsWith("kw") && s.length() > 2) {
                return "k" + s.substring(2);
            }
            return s;
        }
    }

    private static final class HepburnKunreiRule extends AbstractRule {
        private static final String[][] PAIRS = {
            {"shi", "si"},
            {"tsu", "tu"},
            {"sha", "sya"},
            {"shu", "syu"},
            {"sho", "syo"},
            {"cha", "tya"},
            {"chu", "tyu"},
            {"cho", "tyo"},
            {"ja", "zya"},
            {"ju", "zyu"},
            {"jo", "zyo"},
            {"chi", "ti"},
            {"ji", "zi"},
            {"fu", "hu"},
        };
        private static final String CLUSTER_START = "(?<![bcdfghjklmpqrstvwxyz])";
        private static final JpPair[] COMPILED;

        static {
            COMPILED = new JpPair[PAIRS.length];
            for (int i = 0; i < PAIRS.length; i++) {
                COMPILED[i] = new JpPair(PAIRS[i][0], PAIRS[i][1]);
            }
        }

        HepburnKunreiRule() {
            super("FUZZY_HEPBURN_KUNREI", true);
        }

        @Override
        public Set<String> variants(String s) {
            LinkedHashSet<String> out = new LinkedHashSet<>();
            for (JpPair p : COMPILED) {
                if (p.hepburn.matcher(s).find()) {
                    out.add(p.hepburn.matcher(s).replaceAll(Matcher.quoteReplacement(p.kunrei)));
                }
                if (p.kunreiP.matcher(s).find()) {
                    out.add(p.kunreiP.matcher(s).replaceAll(Matcher.quoteReplacement(p.hepburnR)));
                }
            }
            out.remove(s);
            return out.isEmpty()
                    ? Collections.<String>emptySet()
                    : Collections.unmodifiableSet(out);
        }

        @Override
        public String canonical(String s) {
            String cur = s;
            for (JpPair p : COMPILED) {
                if (p.kunreiP.matcher(cur).find()) {
                    cur = p.kunreiP.matcher(cur).replaceAll(Matcher.quoteReplacement(p.hepburnR));
                }
            }
            return cur;
        }

        private static final class JpPair {
            final Pattern hepburn;
            final String kunrei;
            final Pattern kunreiP;
            final String hepburnR;

            JpPair(String h, String k) {
                this.hepburn = Pattern.compile(CLUSTER_START + Pattern.quote(h));
                this.kunrei = k;
                this.kunreiP = Pattern.compile(CLUSTER_START + Pattern.quote(k));
                this.hepburnR = h;
            }
        }
    }

    private static final class LongVowelRule extends AbstractRule {
        LongVowelRule() {
            super("FUZZY_LONG_VOWEL", false);
        }

        @Override
        public Set<String> variants(String s) {
            LinkedHashSet<String> out = new LinkedHashSet<>();
            if (s.contains("uu")) out.add(s.replace("uu", "u"));
            if (s.contains("oo")) out.add(s.replace("oo", "o"));
            if (s.contains("ou")) out.add(s.replace("ou", "o"));
            return out.isEmpty()
                    ? Collections.<String>emptySet()
                    : Collections.unmodifiableSet(out);
        }

        @Override
        public String canonical(String s) {
            String cur = s;
            if (cur.contains("uu")) cur = cur.replace("uu", "u");
            if (cur.contains("oo")) cur = cur.replace("oo", "o");
            if (cur.contains("ou")) cur = cur.replace("ou", "o");
            return cur;
        }
    }

    private abstract static class AbstractRule implements FuzzyRule {
        private final String name;
        private final boolean symmetric;

        AbstractRule(String name, boolean symmetric) {
            this.name = name;
            this.symmetric = symmetric;
        }

        @Override
        public final String name() {
            return name;
        }

        @Override
        public final boolean isSymmetric() {
            return symmetric;
        }

        @Override
        public boolean equals(Object o) {
            return (this == o) || (o instanceof FuzzyRule && name.equals(((FuzzyRule) o).name()));
        }

        @Override
        public int hashCode() {
            return name.hashCode();
        }

        @Override
        public String toString() {
            return name;
        }
    }
    //endregion
}
