package dev.vfyjxf.phonin.index;

import dev.vfyjxf.phonin.PhonInConfig;
import dev.vfyjxf.phonin.PhonInSnapshot;
import dev.vfyjxf.phonin.PhoneticSpec;
import dev.vfyjxf.phonin.PolyphoneMode;
import dev.vfyjxf.phonin.dict.CharEntry;
import dev.vfyjxf.phonin.dict.Reading;
import dev.vfyjxf.phonin.fuzzy.FuzzyRuleSet;
import dev.vfyjxf.phonin.util.Codepoints;
import it.unimi.dsi.fastutil.objects.ObjectOpenHashSet;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Pure-Java phonetic tokenizer and term extractor producing Lucene-compatible token graphs with
 * strictly monotonic UTF-16 offsets and accurate {@code positionIncrement}/{@code positionLength}.
 *
 * <p>Uses {@link PhonInSnapshot#indexedCharBmp(char)}, pre-deduplicated {@link IndexedChar} arrays,
 * open-addressed {@link ObjectOpenHashSet}, and zero-allocation DFS joined-term emission. Has zero
 * dependency on Apache Lucene.
 */
public final class PhoneticIndexer {

    private PhoneticIndexer() {}

    /**
     * Tokenize {@code text} into a list of {@link PhoneticToken}s under {@code snapshot}.
     */
    public static List<PhoneticToken> tokenize(
            String text, PhonInSnapshot snapshot, PhoneticTokenOptions options) {
        if (text == null || text.isEmpty()) {
            return Collections.emptyList();
        }
        List<PhoneticToken> out = new ArrayList<>(text.length() * 3);
        tokenize(text, 0, snapshot, options, out::add);
        return out;
    }

    /**
     * Extract deduplicated index terms (for in-memory inverted/trigram indices) without allocating
     * intermediate {@link PhoneticToken} objects or BFS combination lists.
     */
    public static Set<String> extractIndexTerms(
            String text, PhonInSnapshot snapshot, PhoneticTokenOptions options) {
        if (text == null || text.isEmpty()) {
            return Collections.emptySet();
        }
        ObjectOpenHashSet<String> terms = new ObjectOpenHashSet<>(Math.max(32, text.length() * 6));
        extractTermsInternal(text, snapshot, options, terms);
        return terms;
    }

    /**
     * Stream tokens for {@code text} starting at {@code baseOffset} (useful when wrapping an
     * upstream Lucene {@code TokenFilter} whose token begins at a non-zero document offset).
     */
    public static void tokenize(
            String text,
            int baseOffset,
            PhonInSnapshot snapshot,
            PhoneticTokenOptions options,
            Consumer<PhoneticToken> sink) {
        if (text == null || text.isEmpty()) {
            return;
        }
        int[] cps = Codepoints.toCodepoints(text);
        int[] offsets = Codepoints.utf16Offsets(text, cps.length);
        PhonInConfig cfg = snapshot.config();
        String[] forced =
                (cfg.polyphoneMode() == PolyphoneMode.PRECISE && !cfg.isMultiScript())
                        ? snapshot.dictionaries().polyphoneTable(cfg.spec()).segment(cps)
                        : null;

        IndexedChar[] resolved = new IndexedChar[cps.length];
        for (int i = 0; i < cps.length; i++) {
            resolved[i] = resolveIndexed(snapshot, cps[i], forced == null ? null : forced[i]);
        }

        int i = 0;
        while (i < cps.length) {
            if (resolved[i] != null) {
                int start = i;
                while (i < cps.length && resolved[i] != null) {
                    i++;
                }
                emitPhoneticRunTokens(
                        baseOffset, offsets, resolved, start, i, snapshot, options, sink);
                continue;
            }
            if (isWordChar(cps[i])) {
                int start = i;
                while (i < cps.length && resolved[i] == null && isWordChar(cps[i])) {
                    i++;
                }
                if (options.emitOriginal()) {
                    String raw = text.substring(offsets[start], offsets[i]);
                    String term = options.lowercaseOriginal() ? raw.toLowerCase(Locale.ROOT) : raw;
                    if (!term.isEmpty()) {
                        sink.accept(
                                new PhoneticToken(
                                        term,
                                        baseOffset + offsets[start],
                                        baseOffset + offsets[i],
                                        1,
                                        1,
                                        PhoneticTokenKind.ORIGINAL));
                    }
                }
                continue;
            }
            i++;
        }
    }

    private static void extractTermsInternal(
            String text, PhonInSnapshot snapshot, PhoneticTokenOptions options, Set<String> terms) {
        PhonInConfig cfg = snapshot.config();
        boolean precise = cfg.polyphoneMode() == PolyphoneMode.PRECISE && !cfg.isMultiScript();
        if (precise) {
            tokenize(text, 0, snapshot, options, t -> terms.add(t.term()));
            return;
        }

        int tLen = text.length();
        IndexedChar[] resolved = new IndexedChar[tLen];
        for (int i = 0; i < tLen; i++) {
            char c = text.charAt(i);
            if (c >= Character.MIN_HIGH_SURROGATE && c <= Character.MAX_LOW_SURROGATE) {
                tokenize(text, 0, snapshot, options, t -> terms.add(t.term()));
                return;
            }
            resolved[i] = snapshot.indexedCharBmp(c);
        }

        StringBuilder sb = null;
        int i = 0;
        while (i < tLen) {
            if (resolved[i] != null) {
                int start = i;
                while (i < tLen && resolved[i] != null) {
                    i++;
                }
                if (sb == null && i - start >= 2) {
                    sb = new StringBuilder(32);
                }
                emitPhoneticRunTermsBmp(resolved, start, i, snapshot, options, terms, sb);
                continue;
            }
            if (isWordChar(text.charAt(i))) {
                int start = i;
                while (i < tLen && resolved[i] == null && isWordChar(text.charAt(i))) {
                    i++;
                }
                if (options.emitOriginal()) {
                    String raw = text.substring(start, i);
                    String term = options.lowercaseOriginal() ? raw.toLowerCase(Locale.ROOT) : raw;
                    if (!term.isEmpty()) {
                        terms.add(term);
                    }
                }
                continue;
            }
            i++;
        }
    }

    private static void emitPhoneticRunTermsBmp(
            IndexedChar[] resolved,
            int runStart,
            int runEnd,
            PhonInSnapshot snapshot,
            PhoneticTokenOptions options,
            Set<String> terms,
            StringBuilder sb) {
        int runLen = runEnd - runStart;
        FuzzyRuleSet fuzzies = snapshot.config().effectiveFuzzyRules();
        boolean emitOrig = options.emitOriginal();
        boolean emitFull = options.emitFullPinyin();
        boolean emitPref = options.emitSyllablePrefixes();
        boolean emitCan = options.emitFuzzyCanonical();
        boolean emitExp = options.emitFuzzyExpanded() && !fuzzies.isEmpty();
        boolean emitSp = options.emitShuangpin();
        boolean emitInit = options.emitInitials();

        if (emitOrig && emitFull && !emitPref && emitCan && !emitExp && emitSp && emitInit) {
            for (int pos = runStart; pos < runEnd; pos++) {
                String[] std = resolved[pos].standardSingleTerms;
                for (int k = 0; k < std.length; k++) {
                    terms.add(std[k]);
                }
            }
        } else {
            for (int pos = runStart; pos < runEnd; pos++) {
                IndexedChar ic = resolved[pos];
                if (emitOrig) {
                    terms.add(ic.literal);
                }
                if (emitFull) {
                    String[] syls = ic.syllables;
                    for (int k = 0; k < syls.length; k++) {
                        String s = syls[k];
                        terms.add(s);
                        if (emitPref) {
                            for (int len = 1; len < s.length(); len++) {
                                terms.add(s.substring(0, len));
                            }
                        }
                    }
                }
                if (emitCan) {
                    addAll(terms, ic.canonicals);
                }
                if (emitExp) {
                    for (String s : ic.syllables) {
                        terms.addAll(fuzzies.expandClosure(s));
                    }
                }
                if (emitSp) {
                    addAll(terms, ic.shuangpin);
                }
                if (emitInit) {
                    addAll(terms, ic.firstLetters);
                    if (ic.canonicalFirstLetters != ic.firstLetters
                            && ic.canonicalFirstLetters.length > 0) {
                        addAll(terms, ic.canonicalFirstLetters);
                    }
                }
            }
        }

        if (runLen >= 2 && runLen <= options.maxJoinedRunLength()) {
            int maxCombo = options.maxPolyphoneExpansion();
            boolean emitJoined = options.emitJoinedPinyin();
            if (emitJoined) {
                emitJoined(resolved, runStart, runEnd, 0, maxCombo, terms, sb);
            }
            if (emitCan
                    && !fuzzies.isEmpty()
                    && (!emitJoined || !sameAcrossRun(resolved, runStart, runEnd, 0, 1))) {
                emitJoined(resolved, runStart, runEnd, 1, maxCombo, terms, sb);
            }
            if (emitInit) {
                emitJoined(resolved, runStart, runEnd, 3, maxCombo, terms, sb);
                if (!sameAcrossRun(resolved, runStart, runEnd, 3, 4)) {
                    emitJoined(resolved, runStart, runEnd, 4, maxCombo, terms, sb);
                }
                if (!fuzzies.isEmpty() && !sameAcrossRun(resolved, runStart, runEnd, 3, 5)) {
                    emitJoined(resolved, runStart, runEnd, 5, maxCombo, terms, sb);
                }
            }
            if (emitSp && !snapshot.config().keyboard().isIdentity()) {
                emitJoined(resolved, runStart, runEnd, 2, maxCombo, terms, sb);
                if (emitInit) {
                    emitJoined(resolved, runStart, runEnd, 6, maxCombo, terms, sb);
                }
            }
        }
    }

    private static void emitPhoneticRunTokens(
            int baseOffset,
            int[] offsets,
            IndexedChar[] resolved,
            int runStart,
            int runEnd,
            PhonInSnapshot snapshot,
            PhoneticTokenOptions options,
            Consumer<PhoneticToken> sink) {
        PhonInConfig cfg = snapshot.config();
        FuzzyRuleSet fuzzies = cfg.effectiveFuzzyRules();
        boolean hasKb = !cfg.keyboard().isIdentity();
        boolean hasFuzzy = !fuzzies.isEmpty();
        int runLen = runEnd - runStart;

        ObjectOpenHashSet<String> seenAtPos = new ObjectOpenHashSet<>(16);
        StringBuilder sb = new StringBuilder(32);

        for (int idx = 0; idx < runLen; idx++) {
            int pos = runStart + idx;
            int charStart = baseOffset + offsets[pos];
            int charEnd = baseOffset + offsets[pos + 1];
            boolean emittedAtPos = false;
            seenAtPos.clear();
            IndexedChar ic = resolved[pos];

            if (options.emitOriginal()) {
                if (seenAtPos.add(ic.literal)) {
                    sink.accept(
                            new PhoneticToken(
                                    ic.literal,
                                    charStart,
                                    charEnd,
                                    1,
                                    1,
                                    PhoneticTokenKind.ORIGINAL));
                    emittedAtPos = true;
                }
            }

            if (options.emitFullPinyin()) {
                for (String s : ic.syllables) {
                    if (seenAtPos.add(s)) {
                        sink.accept(
                                new PhoneticToken(
                                        s,
                                        charStart,
                                        charEnd,
                                        emittedAtPos ? 0 : 1,
                                        1,
                                        PhoneticTokenKind.FULL_PINYIN));
                        emittedAtPos = true;
                    }
                    if (options.emitSyllablePrefixes()) {
                        for (int len = 1; len < s.length(); len++) {
                            String pref = s.substring(0, len);
                            if (seenAtPos.add(pref)) {
                                sink.accept(
                                        new PhoneticToken(
                                                pref,
                                                charStart,
                                                charEnd,
                                                emittedAtPos ? 0 : 1,
                                                1,
                                                PhoneticTokenKind.SYLLABLE_PREFIX));
                                emittedAtPos = true;
                            }
                        }
                    }
                }
            }

            if (options.emitFuzzyCanonical() && hasFuzzy) {
                for (String c : ic.canonicals) {
                    if (seenAtPos.add(c)) {
                        sink.accept(
                                new PhoneticToken(
                                        c,
                                        charStart,
                                        charEnd,
                                        emittedAtPos ? 0 : 1,
                                        1,
                                        PhoneticTokenKind.FUZZY_CANONICAL));
                        emittedAtPos = true;
                    }
                }
            }

            if (options.emitFuzzyExpanded() && hasFuzzy) {
                for (String s : ic.syllables) {
                    for (String v : fuzzies.expandClosure(s)) {
                        if (seenAtPos.add(v)) {
                            sink.accept(
                                    new PhoneticToken(
                                            v,
                                            charStart,
                                            charEnd,
                                            emittedAtPos ? 0 : 1,
                                            1,
                                            PhoneticTokenKind.FULL_PINYIN));
                            emittedAtPos = true;
                        }
                    }
                }
            }

            if (options.emitShuangpin() && hasKb) {
                for (String code : ic.shuangpin) {
                    if (seenAtPos.add(code)) {
                        sink.accept(
                                new PhoneticToken(
                                        code,
                                        charStart,
                                        charEnd,
                                        emittedAtPos ? 0 : 1,
                                        1,
                                        PhoneticTokenKind.SHUANGPIN));
                        emittedAtPos = true;
                    }
                }
            }

            if (options.emitInitials()) {
                for (String first : ic.firstLetters) {
                    if (seenAtPos.add(first)) {
                        sink.accept(
                                new PhoneticToken(
                                        first,
                                        charStart,
                                        charEnd,
                                        emittedAtPos ? 0 : 1,
                                        1,
                                        PhoneticTokenKind.INITIALS));
                        emittedAtPos = true;
                    }
                }
                if (hasFuzzy) {
                    for (String first : ic.canonicalFirstLetters) {
                        if (seenAtPos.add(first)) {
                            sink.accept(
                                    new PhoneticToken(
                                            first,
                                            charStart,
                                            charEnd,
                                            emittedAtPos ? 0 : 1,
                                            1,
                                            PhoneticTokenKind.INITIALS));
                            emittedAtPos = true;
                        }
                    }
                }
            }

            if (idx == 0 && runLen >= 2 && runLen <= options.maxJoinedRunLength()) {
                int runEndOffset = baseOffset + offsets[runEnd];
                int maxCombo = options.maxPolyphoneExpansion();

                if (options.emitJoinedPinyin()) {
                    emittedAtPos =
                            emitJoinedTokens(
                                    resolved,
                                    runStart,
                                    runEnd,
                                    0,
                                    maxCombo,
                                    charStart,
                                    runEndOffset,
                                    runLen,
                                    PhoneticTokenKind.JOINED_PINYIN,
                                    seenAtPos,
                                    emittedAtPos,
                                    sb,
                                    sink);
                }

                if (options.emitFuzzyCanonical() && hasFuzzy) {
                    emittedAtPos =
                            emitJoinedTokens(
                                    resolved,
                                    runStart,
                                    runEnd,
                                    1,
                                    maxCombo,
                                    charStart,
                                    runEndOffset,
                                    runLen,
                                    PhoneticTokenKind.FUZZY_CANONICAL,
                                    seenAtPos,
                                    emittedAtPos,
                                    sb,
                                    sink);
                }

                if (options.emitInitials()) {
                    emittedAtPos =
                            emitJoinedTokens(
                                    resolved,
                                    runStart,
                                    runEnd,
                                    3,
                                    maxCombo,
                                    charStart,
                                    runEndOffset,
                                    runLen,
                                    PhoneticTokenKind.INITIALS,
                                    seenAtPos,
                                    emittedAtPos,
                                    sb,
                                    sink);
                    emittedAtPos =
                            emitJoinedTokens(
                                    resolved,
                                    runStart,
                                    runEnd,
                                    4,
                                    maxCombo,
                                    charStart,
                                    runEndOffset,
                                    runLen,
                                    PhoneticTokenKind.INITIALS,
                                    seenAtPos,
                                    emittedAtPos,
                                    sb,
                                    sink);
                    if (hasFuzzy) {
                        emittedAtPos =
                                emitJoinedTokens(
                                        resolved,
                                        runStart,
                                        runEnd,
                                        5,
                                        maxCombo,
                                        charStart,
                                        runEndOffset,
                                        runLen,
                                        PhoneticTokenKind.INITIALS,
                                        seenAtPos,
                                        emittedAtPos,
                                        sb,
                                        sink);
                    }
                }

                if (options.emitShuangpin() && hasKb) {
                    emittedAtPos =
                            emitJoinedTokens(
                                    resolved,
                                    runStart,
                                    runEnd,
                                    2,
                                    maxCombo,
                                    charStart,
                                    runEndOffset,
                                    runLen,
                                    PhoneticTokenKind.SHUANGPIN,
                                    seenAtPos,
                                    emittedAtPos,
                                    sb,
                                    sink);
                    if (options.emitInitials()) {
                        emittedAtPos =
                                emitJoinedTokens(
                                        resolved,
                                        runStart,
                                        runEnd,
                                        6,
                                        maxCombo,
                                        charStart,
                                        runEndOffset,
                                        runLen,
                                        PhoneticTokenKind.INITIALS,
                                        seenAtPos,
                                        emittedAtPos,
                                        sb,
                                        sink);
                    }
                }
            }
        }
    }

    private static boolean sameAcrossRun(
            IndexedChar[] resolved, int runStart, int runEnd, int fieldA, int fieldB) {
        for (int p = runStart; p < runEnd; p++) {
            if (fieldOf(resolved[p], fieldA) != fieldOf(resolved[p], fieldB)) {
                return false;
            }
        }
        return true;
    }

    private static String[] fieldOf(IndexedChar ic, int fieldId) {
        switch (fieldId) {
            case 0:
                return ic.syllables;
            case 1:
                return ic.canonicals;
            case 2:
                return ic.shuangpin;
            case 3:
                return ic.firstLetters;
            case 4:
                return ic.digraphInitials;
            case 5:
                return ic.canonicalFirstLetters;
            default:
                return ic.shuangpinFirstLetters;
        }
    }

    private static void emitJoined(
            IndexedChar[] resolved,
            int runStart,
            int runEnd,
            int fieldId,
            int maxCombinations,
            Set<String> out,
            StringBuilder sb) {
        boolean allSingle = true;
        for (int p = runStart; p < runEnd; p++) {
            String[] arr = fieldOf(resolved[p], fieldId);
            if (arr.length == 0) {
                return;
            }
            if (arr.length != 1) {
                allSingle = false;
            }
        }
        sb.setLength(0);
        if (allSingle) {
            for (int p = runStart; p < runEnd; p++) {
                sb.append(fieldOf(resolved[p], fieldId)[0]);
            }
            out.add(sb.toString());
            return;
        }
        dfsJoinedTerms(resolved, runStart, runEnd, fieldId, maxCombinations, out, sb);
    }

    private static int dfsJoinedTerms(
            IndexedChar[] resolved,
            int pos,
            int runEnd,
            int fieldId,
            int remaining,
            Set<String> out,
            StringBuilder sb) {
        if (pos == runEnd) {
            out.add(sb.toString());
            return remaining - 1;
        }
        String[] opts = fieldOf(resolved[pos], fieldId);
        int mark = sb.length();
        for (int i = 0; i < opts.length && remaining > 0; i++) {
            sb.append(opts[i]);
            remaining = dfsJoinedTerms(resolved, pos + 1, runEnd, fieldId, remaining, out, sb);
            sb.setLength(mark);
        }
        return remaining;
    }

    private static boolean emitJoinedTokens(
            IndexedChar[] resolved,
            int runStart,
            int runEnd,
            int fieldId,
            int maxCombinations,
            int charStart,
            int runEndOffset,
            int runLen,
            PhoneticTokenKind kind,
            Set<String> seenAtPos,
            boolean emittedAtPos,
            StringBuilder sb,
            Consumer<PhoneticToken> sink) {
        boolean allSingle = true;
        for (int p = runStart; p < runEnd; p++) {
            String[] arr = fieldOf(resolved[p], fieldId);
            if (arr.length == 0) {
                return emittedAtPos;
            }
            if (arr.length != 1) {
                allSingle = false;
            }
        }
        sb.setLength(0);
        if (allSingle) {
            for (int p = runStart; p < runEnd; p++) {
                sb.append(fieldOf(resolved[p], fieldId)[0]);
            }
            String joined = sb.toString();
            if (seenAtPos.add(joined)) {
                sink.accept(
                        new PhoneticToken(
                                joined,
                                charStart,
                                runEndOffset,
                                emittedAtPos ? 0 : 1,
                                runLen,
                                kind));
                return true;
            }
            return emittedAtPos;
        }
        int res =
                dfsJoinedTokens(
                        resolved,
                        runStart,
                        runEnd,
                        fieldId,
                        maxCombinations,
                        charStart,
                        runEndOffset,
                        runLen,
                        kind,
                        seenAtPos,
                        emittedAtPos ? 1 : 0,
                        sb,
                        sink);
        return (res & 1) != 0;
    }

    /**
     * Packs {@code (remaining << 1) | emittedBit} to avoid allocating a mutable holder object.
     */
    private static int dfsJoinedTokens(
            IndexedChar[] resolved,
            int pos,
            int runEnd,
            int fieldId,
            int remaining,
            int charStart,
            int runEndOffset,
            int runLen,
            PhoneticTokenKind kind,
            Set<String> seenAtPos,
            int emittedBit,
            StringBuilder sb,
            Consumer<PhoneticToken> sink) {
        if (pos == runEnd) {
            String joined = sb.toString();
            if (seenAtPos.add(joined)) {
                sink.accept(
                        new PhoneticToken(
                                joined,
                                charStart,
                                runEndOffset,
                                emittedBit != 0 ? 0 : 1,
                                runLen,
                                kind));
                emittedBit = 1;
            }
            return ((remaining - 1) << 1) | emittedBit;
        }
        String[] opts = fieldOf(resolved[pos], fieldId);
        int mark = sb.length();
        for (int i = 0; i < opts.length && remaining > 0; i++) {
            sb.append(opts[i]);
            int packed =
                    dfsJoinedTokens(
                            resolved,
                            pos + 1,
                            runEnd,
                            fieldId,
                            remaining,
                            charStart,
                            runEndOffset,
                            runLen,
                            kind,
                            seenAtPos,
                            emittedBit,
                            sb,
                            sink);
            remaining = packed >>> 1;
            emittedBit = packed & 1;
            sb.setLength(mark);
        }
        return (remaining << 1) | emittedBit;
    }

    private static IndexedChar resolveIndexed(
            PhonInSnapshot snapshot, int codepoint, String forcedNormalized) {
        if (forcedNormalized == null) {
            return snapshot.indexedChar(codepoint);
        }
        PhonInConfig cfg = snapshot.config();
        PhoneticSpec spec = cfg.isMultiScript() ? cfg.router().route(codepoint) : cfg.spec();
        if (spec == null) {
            return null;
        }
        CharEntry entry = snapshot.dictionaries().charEntry(spec, codepoint);
        if (entry == null || entry.isEmpty()) {
            return null;
        }
        String forcedSyl = spec.toneConvention().strip(forcedNormalized);
        for (Reading r : entry.readingsArray()) {
            if (r.syllable.equals(forcedSyl)) {
                String lit =
                        (codepoint & ~0xFFFF) == 0
                                ? String.valueOf((char) codepoint)
                                : new String(Character.toChars(codepoint));
                return IndexedChar.fromSyllables(lit, new String[] {r.syllable}, cfg);
            }
        }
        return snapshot.indexedChar(codepoint);
    }

    private static void addAll(Set<String> target, String[] items) {
        for (int i = 0; i < items.length; i++) {
            target.add(items[i]);
        }
    }

    private static boolean isWordChar(int cp) {
        return Character.isLetterOrDigit(cp) || cp == '_';
    }
}
