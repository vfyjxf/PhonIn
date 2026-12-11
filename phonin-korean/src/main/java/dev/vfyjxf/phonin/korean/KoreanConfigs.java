package dev.vfyjxf.phonin.korean;

import dev.vfyjxf.phonin.PhonInConfig;
import dev.vfyjxf.phonin.PhoneticSpec;

/**
 * Korean-specific {@link PhonInConfig} presets backed by 2-bulsik and choseong keyboards.
 */
public final class KoreanConfigs {

    private KoreanConfigs() {}

    public static PhonInConfig bulsik2() {
        return PhonInConfig.builder(PhoneticSpec.KOREAN).keyboard(KoreanKeyboard.bulsik2()).build();
    }

    public static PhonInConfig choseong() {
        return PhonInConfig.builder(PhoneticSpec.KOREAN)
                .keyboard(KoreanKeyboard.choseong())
                .build();
    }
}
