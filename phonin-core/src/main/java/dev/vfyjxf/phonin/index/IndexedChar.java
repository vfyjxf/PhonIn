package dev.vfyjxf.phonin.index;

import dev.vfyjxf.phonin.Keyboard;
import dev.vfyjxf.phonin.PhonInConfig;
import dev.vfyjxf.phonin.dict.CharEntry;
import dev.vfyjxf.phonin.dict.Reading;
import dev.vfyjxf.phonin.fuzzy.FuzzyRuleSet;
import dev.vfyjxf.phonin.util.PinyinInitials;
import java.util.Arrays;
import java.util.LinkedHashSet;

/**
 * Immutable, snapshot-cached precomputed phonetic indexing arrays for a single Unicode codepoint.
 * Shares identical {@code String[]} references across fields and pre-deduplicates standard per-char
 * index terms so {@link PhoneticIndexer} can emit terms with minimal hash probes and zero
 * redundant joined passes.
 */
public final class IndexedChar {

    private static final String[] EMPTY = new String[0];

    public final String literal;
    public final String[] syllables;
    public final String[] canonicals;
    public final String[] shuangpin;
    public final String[] firstLetters;
    public final String[] digraphInitials;
    public final String[] canonicalFirstLetters;
    public final String[] shuangpinFirstLetters;

    /**
     * Pre-deduplicated per-char terms for the standard options ({@code emitOriginal +
     * emitFullPinyin + emitFuzzyCanonical + emitShuangpin + emitInitials}, without prefixes or
     * expanded fuzzy closure).
     */
    public final String[] standardSingleTerms;

    private IndexedChar(
            String literal,
            String[] syllables,
            String[] canonicals,
            String[] shuangpin,
            String[] firstLetters,
            String[] digraphInitials,
            String[] canonicalFirstLetters,
            String[] shuangpinFirstLetters,
            String[] standardSingleTerms) {
        this.literal = literal;
        this.syllables = syllables;
        this.canonicals = canonicals;
        this.shuangpin = shuangpin;
        this.firstLetters = firstLetters;
        this.digraphInitials = digraphInitials;
        this.canonicalFirstLetters = canonicalFirstLetters;
        this.shuangpinFirstLetters = shuangpinFirstLetters;
        this.standardSingleTerms = standardSingleTerms;
    }

    public static IndexedChar compile(int codepoint, CharEntry entry, PhonInConfig cfg) {
        String lit =
                (codepoint & ~0xFFFF) == 0
                        ? String.valueOf((char) codepoint)
                        : new String(Character.toChars(codepoint));
        Reading[] readings = entry.readingsArray();
        String[] syls;
        if (readings.length == 1) {
            String s = readings[0].syllable;
            syls = s.isEmpty() ? EMPTY : new String[] {s};
        } else {
            LinkedHashSet<String> set = new LinkedHashSet<>(readings.length * 2);
            for (int i = 0; i < readings.length; i++) {
                String s = readings[i].syllable;
                if (!s.isEmpty()) {
                    set.add(s);
                }
            }
            syls = set.isEmpty() ? EMPTY : set.toArray(new String[0]);
        }
        return fromSyllables(lit, syls, cfg);
    }

    public static IndexedChar fromSyllables(String literal, String[] syls, PhonInConfig cfg) {
        if (syls.length == 0) {
            return new IndexedChar(
                    literal,
                    EMPTY,
                    EMPTY,
                    EMPTY,
                    EMPTY,
                    EMPTY,
                    EMPTY,
                    EMPTY,
                    new String[] {literal});
        }
        Keyboard kb = cfg.keyboard();
        FuzzyRuleSet fuzzies = cfg.effectiveFuzzyRules();

        String[] cans = EMPTY;
        if (!fuzzies.isEmpty()) {
            if (syls.length == 1) {
                String c = fuzzies.canonicalize(syls[0]);
                cans = (c != null && !c.isEmpty()) ? new String[] {c} : EMPTY;
            } else {
                LinkedHashSet<String> set = new LinkedHashSet<>(syls.length * 2);
                for (int i = 0; i < syls.length; i++) {
                    String c = fuzzies.canonicalize(syls[i]);
                    if (c != null && !c.isEmpty()) {
                        set.add(c);
                    }
                }
                cans = set.isEmpty() ? EMPTY : set.toArray(new String[0]);
            }
            if (Arrays.equals(cans, syls)) {
                cans = syls;
            }
        }

        String[] sp = EMPTY;
        if (!kb.isIdentity()) {
            if (syls.length == 1) {
                String[] codes = kb.encodeAll(syls[0]);
                sp = codes.length == 0 ? EMPTY : codes;
            } else {
                LinkedHashSet<String> set = new LinkedHashSet<>(syls.length * 2);
                for (int i = 0; i < syls.length; i++) {
                    for (String code : kb.encodeAll(syls[i])) {
                        if (code != null && !code.isEmpty()) {
                            set.add(code);
                        }
                    }
                }
                sp = set.isEmpty() ? EMPTY : set.toArray(new String[0]);
            }
        }

        String[] firsts = extractFirstLetters(syls);
        String[] digraphs = extractDigraphs(syls);
        if (Arrays.equals(digraphs, firsts)) {
            digraphs = firsts;
        }
        String[] canFirsts;
        if (cans.length == 0) {
            canFirsts = EMPTY;
        } else if (cans == syls) {
            canFirsts = firsts;
        } else {
            canFirsts = extractFirstLetters(cans);
            if (Arrays.equals(canFirsts, firsts)) {
                canFirsts = firsts;
            }
        }
        String[] spFirsts = sp.length == 0 ? EMPTY : extractFirstLetters(sp);

        LinkedHashSet<String> std = new LinkedHashSet<>(8);
        std.add(literal);
        addAll(std, syls);
        if (cans != syls) {
            addAll(std, cans);
        }
        addAll(std, sp);
        addAll(std, firsts);
        if (canFirsts != firsts) {
            addAll(std, canFirsts);
        }
        String[] stdArr = std.toArray(new String[0]);

        return new IndexedChar(
                literal, syls, cans, sp, firsts, digraphs, canFirsts, spFirsts, stdArr);
    }

    private static void addAll(LinkedHashSet<String> set, String[] items) {
        for (int i = 0; i < items.length; i++) {
            set.add(items[i]);
        }
    }

    private static String[] extractFirstLetters(String[] src) {
        if (src.length == 1) {
            String s = src[0];
            return s.isEmpty() ? EMPTY : new String[] {s.substring(0, 1)};
        }
        LinkedHashSet<String> set = new LinkedHashSet<>(src.length * 2);
        for (int i = 0; i < src.length; i++) {
            if (!src[i].isEmpty()) {
                set.add(src[i].substring(0, 1));
            }
        }
        return set.isEmpty() ? EMPTY : set.toArray(new String[0]);
    }

    private static String[] extractDigraphs(String[] src) {
        if (src.length == 1) {
            String d = PinyinInitials.initialOrFirst(src[0]);
            return d.isEmpty() ? EMPTY : new String[] {d};
        }
        LinkedHashSet<String> set = new LinkedHashSet<>(src.length * 2);
        for (int i = 0; i < src.length; i++) {
            String d = PinyinInitials.initialOrFirst(src[i]);
            if (!d.isEmpty()) {
                set.add(d);
            }
        }
        return set.isEmpty() ? EMPTY : set.toArray(new String[0]);
    }
}
