package dev.vfyjxf.phonin;

import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Set;

/**
 * Routes codepoints by Unicode script block: Hangul to Korean, Kana to Japanese, Bopomofo to
 * Zhuyin, and CJK Unified Ideographs to a configurable Hanzi default (Mandarin by default).
 */
public final class ByBlockRouter implements CodepointRouter {

    private static final ByBlockRouter DEFAULT =
            new ByBlockRouter(
                    PhoneticSpec.MANDARIN,
                    PhoneticSpec.JAPANESE,
                    PhoneticSpec.KOREAN,
                    PhoneticSpec.ZHUYIN);

    private final PhoneticSpec hanzi;
    private final PhoneticSpec kana;
    private final PhoneticSpec hangul;
    private final PhoneticSpec bopomofo;
    private final Set<PhoneticSpec> known;

    public ByBlockRouter(
            PhoneticSpec hanzi, PhoneticSpec kana, PhoneticSpec hangul, PhoneticSpec bopomofo) {
        this.hanzi = Objects.requireNonNull(hanzi, "hanzi");
        this.kana = Objects.requireNonNull(kana, "kana");
        this.hangul = Objects.requireNonNull(hangul, "hangul");
        this.bopomofo = Objects.requireNonNull(bopomofo, "bopomofo");
        Set<PhoneticSpec> s = new LinkedHashSet<>(Arrays.asList(hanzi, kana, hangul, bopomofo));
        this.known = Collections.unmodifiableSet(s);
    }

    public static ByBlockRouter defaults() {
        return DEFAULT;
    }

    public static ByBlockRouter withHanzi(PhoneticSpec hanziSpec) {
        return new ByBlockRouter(
                hanziSpec, PhoneticSpec.JAPANESE, PhoneticSpec.KOREAN, PhoneticSpec.ZHUYIN);
    }

    @Override
    public String id() {
        return "by-block:" + hanzi.id() + ":" + kana.id() + ":" + hangul.id() + ":" + bopomofo.id();
    }

    @Override
    public PhoneticSpec route(int cp) {
        if ((cp >= 0xAC00 && cp <= 0xD7AF)
                || (cp >= 0x1100 && cp <= 0x11FF)
                || (cp >= 0x3130 && cp <= 0x318F)) {
            return hangul;
        }
        if ((cp >= 0x3040 && cp <= 0x30FF) || (cp >= 0x31F0 && cp <= 0x31FF)) {
            return kana;
        }
        if ((cp >= 0x3100 && cp <= 0x312F) || (cp >= 0x31A0 && cp <= 0x31BF)) {
            return bopomofo;
        }
        if ((cp >= 0x4E00 && cp <= 0x9FFF)
                || (cp >= 0x3400 && cp <= 0x4DBF)
                || (cp >= 0xF900 && cp <= 0xFAFF)
                || (cp >= 0x20000 && cp <= 0x323AF)) {
            return hanzi;
        }
        return null;
    }

    @Override
    public Collection<PhoneticSpec> knownSpecs() {
        return known;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof ByBlockRouter)) return false;
        ByBlockRouter that = (ByBlockRouter) o;
        return hanzi.equals(that.hanzi)
                && kana.equals(that.kana)
                && hangul.equals(that.hangul)
                && bopomofo.equals(that.bopomofo);
    }

    @Override
    public int hashCode() {
        return Objects.hash(hanzi, kana, hangul, bopomofo);
    }
}
