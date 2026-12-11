package dev.vfyjxf.phonin.mandarin;

import dev.vfyjxf.phonin.AbbrevPolicy;
import dev.vfyjxf.phonin.PhonInConfig;
import dev.vfyjxf.phonin.PhoneticSpec;
import dev.vfyjxf.phonin.fuzzy.FuzzyRules;

/**
 * Mandarin-specific {@link PhonInConfig} presets covering quanpin, shuangpin, and JEC defaults.
 */
public final class MandarinConfigs {

    private MandarinConfigs() {}

    public static PhonInConfig quanpin() {
        return PhonInConfig.builder(PhoneticSpec.MANDARIN).build();
    }

    public static PhonInConfig shuangpin(String scheme) {
        return PhonInConfig.builder(PhoneticSpec.MANDARIN)
                .keyboard(ShuangpinKeyboard.of(scheme))
                .build();
    }

    /**
     * Standard JustEnoughCharacters configuration: Mandarin quanpin with initials abbreviation and
     * all 7 JEC fuzzy rules enabled.
     */
    public static PhonInConfig jecDefaults() {
        return PhonInConfig.builder(PhoneticSpec.MANDARIN)
                .abbrevPolicy(AbbrevPolicy.INITIALS)
                .addFuzzies(FuzzyRules.MANDARIN_JEC_DEFAULTS)
                .build();
    }
}
