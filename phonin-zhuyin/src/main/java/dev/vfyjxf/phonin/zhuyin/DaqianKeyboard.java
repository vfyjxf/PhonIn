package dev.vfyjxf.phonin.zhuyin;

import dev.vfyjxf.phonin.Keyboard;
import dev.vfyjxf.phonin.PhonInConfig;
import dev.vfyjxf.phonin.PhoneticSpec;

/**
 * Standard Taiwan Daqian (大千) Bopomofo keyboard layout, mapping Zhuyin syllables (e.g. {@code
 * ㄓㄨㄥ}) to QWERTY key sequences (e.g. {@code "5j/"}). Matches JustEnoughCharacters' {@code
 * DAQIAN} layout.
 */
public final class DaqianKeyboard implements Keyboard {

    private static final DaqianKeyboard INSTANCE = new DaqianKeyboard();

    // Standard Daqian layout for U+3105 (ㄅ) .. U+3129 (ㄩ)
    private static final char[] BOPOMOFO_TO_KEY = {
        '1', // U+3105 ㄅ
        'q', // U+3106 ㄆ
        'a', // U+3107 ㄇ
        'z', // U+3108 ㄈ
        '2', // U+3109 ㄉ
        'w', // U+310A ㄊ
        's', // U+310B ㄋ
        'x', // U+310C ㄌ
        'e', // U+310D ㄍ
        'd', // U+310E ㄎ
        'c', // U+310F ㄏ
        'r', // U+3110 ㄐ
        'f', // U+3111 ㄑ
        'v', // U+3112 ㄒ
        '5', // U+3113 ㄓ
        't', // U+3114 ㄔ
        'g', // U+3115 ㄕ
        'b', // U+3116 ㄖ
        'y', // U+3117 ㄗ
        'h', // U+3118 ㄘ
        'n', // U+3119 ㄙ
        '8', // U+311A ㄚ
        'i', // U+311B ㄛ
        'k', // U+311C ㄜ
        ',', // U+311D ㄝ
        '9', // U+311E ㄞ
        'o', // U+311F ㄟ
        'l', // U+3120 ㄠ
        '.', // U+3121 ㄡ
        '0', // U+3122 ㄢ
        'p', // U+3123 ㄣ
        ';', // U+3124 ㄤ
        '/', // U+3125 ㄥ
        '-', // U+3126 ㄦ
        'u', // U+3127 ㄧ
        'j', // U+3128 ㄨ
        'm' // U+3129 ㄩ
    };

    private DaqianKeyboard() {}

    public static DaqianKeyboard instance() {
        return INSTANCE;
    }

    public static PhonInConfig config() {
        return PhonInConfig.builder(PhoneticSpec.ZHUYIN).keyboard(INSTANCE).build();
    }

    @Override
    public String id() {
        return "zhuyin:daqian";
    }

    @Override
    public boolean isIdentity() {
        return false;
    }

    @Override
    public String encode(String tonelessSyllable) {
        if (tonelessSyllable == null || tonelessSyllable.isEmpty()) {
            return null;
        }
        StringBuilder sb = new StringBuilder(tonelessSyllable.length());
        for (int i = 0; i < tonelessSyllable.length(); i++) {
            char c = tonelessSyllable.charAt(i);
            if (c >= 0x3105 && c <= 0x3129) {
                sb.append(BOPOMOFO_TO_KEY[c - 0x3105]);
            } else {
                sb.append(c);
            }
        }
        return sb.toString();
    }

    @Override
    public String normalizeQuery(String query) {
        return Keyboard.normalizeLatin(query);
    }

    @Override
    public String toString() {
        return id();
    }
}
