package dev.vfyjxf.phonin.match;

import dev.vfyjxf.phonin.Keyboard;
import dev.vfyjxf.phonin.PhonInConfig;
import dev.vfyjxf.phonin.TonePolicy;
import dev.vfyjxf.phonin.dict.CharEntry;
import dev.vfyjxf.phonin.dict.Reading;
import dev.vfyjxf.phonin.fuzzy.FuzzyRuleSet;
import dev.vfyjxf.phonin.util.PinyinInitials;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Compiles {@link CharEntry} / {@link Reading}s into immutable {@link CharNode}s using full
 * fixed-point fuzzy closure ({@link FuzzyRuleSet#expandClosure(String)}) before keyboard encoding.
 */
public final class CharNodes {

    private static final int[] NO_INIT_LENS = new int[0];

    private CharNodes() {}

    public static CharNode fromEntry(int codepoint, CharEntry entry, PhonInConfig config) {
        if (entry == null || entry.isEmpty()) {
            return CharNode.literal(codepoint, config.casePolicy());
        }
        return fromReadings(codepoint, entry.readingsArray(), config);
    }

    public static CharNode fromReadings(int codepoint, Reading[] readings, PhonInConfig config) {
        Keyboard kb = config.keyboard();
        boolean abbrev = config.abbrevActive();
        boolean identity = kb.isIdentity();
        FuzzyRuleSet fuzzies = config.effectiveFuzzyRules();
        List<Phoneme> phonemes = new ArrayList<>(readings.length);
        for (int i = 0; i < readings.length; i++) {
            String[] surfaces = surfacesFor(readings[i], kb, config.tonePolicy(), fuzzies);
            if (surfaces.length > 0) {
                phonemes.add(new Phoneme(surfaces, initLens(surfaces, abbrev, identity)));
            }
        }
        return new CharNode(codepoint, config.casePolicy(), phonemes.toArray(new Phoneme[0]));
    }

    /**
     * Expand one reading into all matchable surfaces under the active keyboard, tone policy, and
     * fuzzy closure.
     */
    public static String[] surfacesFor(
            Reading reading, Keyboard kb, TonePolicy tonePolicy, FuzzyRuleSet fuzzies) {
        if (kb.isIdentity() && tonePolicy == TonePolicy.STRICT) {
            return reading.normalized.isEmpty() ? new String[0] : new String[] {reading.normalized};
        }
        String syllable = reading.syllable;
        if (syllable.isEmpty()) {
            return new String[0];
        }
        if (fuzzies.isEmpty()) {
            if (kb.isIdentity()) {
                return new String[] {syllable};
            }
            String encoded = kb.encode(syllable);
            return (encoded == null || encoded.isEmpty()) ? new String[0] : new String[] {encoded};
        }

        // Full fixed-point closure across all active fuzzy rules first (e.g. zh<->z + ang<->an on
        // "zhuang" yields {zhuang, zuang, zhuan, zuan}), then map through the keyboard.
        Set<String> closure = fuzzies.expandClosure(syllable);
        if (kb.isIdentity()) {
            return closure.toArray(new String[0]);
        }
        LinkedHashSet<String> encoded = new LinkedHashSet<>(closure.size());
        for (String variant : closure) {
            String code = kb.encode(variant);
            if (code != null && !code.isEmpty()) {
                encoded.add(code);
            }
        }
        return encoded.toArray(new String[0]);
    }

    private static int[] initLens(String[] surfaces, boolean abbrev, boolean identity) {
        if (!abbrev) {
            return NO_INIT_LENS;
        }
        int[] lens = new int[surfaces.length];
        for (int i = 0; i < surfaces.length; i++) {
            lens[i] = identity ? PinyinInitials.length(surfaces[i]) : 1;
        }
        return lens;
    }
}
