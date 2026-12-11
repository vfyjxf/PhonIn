package dev.vfyjxf.phonin.mandarin;

import static org.assertj.core.api.Assertions.assertThat;

import dev.vfyjxf.phonin.PhonInConfig;
import dev.vfyjxf.phonin.PhonInEngine;
import dev.vfyjxf.phonin.PhoneticSpec;
import org.junit.jupiter.api.Test;

class ShuangpinKeyboardTest {

    @Test
    void supportsAllEightShuangpinSchemes() {
        assertThat(ShuangpinKeyboard.flypy().encode("zhong")).isEqualTo("vs");
        assertThat(ShuangpinKeyboard.flypy().encode("guo")).isEqualTo("go");
        assertThat(ShuangpinKeyboard.mspy().encode("a")).isEqualTo("oa");
        assertThat(ShuangpinKeyboard.zrm().encode("an")).isEqualTo("aj");
        assertThat(ShuangpinKeyboard.pyjj().encode("an")).isEqualTo("of");
        assertThat(ShuangpinKeyboard.abc().encode("a")).isEqualTo("oa");
        assertThat(ShuangpinKeyboard.sogou().encode("zhong")).isEqualTo("vs");
        assertThat(ShuangpinKeyboard.guobiao().encode("zhong")).isEqualTo("vs");
        assertThat(ShuangpinKeyboard.ziguang().encode("zhong")).isEqualTo("uh");
    }

    @Test
    void supportsZeroInitialsForMicrosoftZiranmaAndXiaohe() {
        // Microsoft Shuangpin (mspy): o-prefix zero-initials (JECh #188)
        assertThat(ShuangpinKeyboard.mspy().encodeAll("a")).contains("oa");
        assertThat(ShuangpinKeyboard.mspy().encodeAll("ai")).contains("ol");
        assertThat(ShuangpinKeyboard.mspy().encodeAll("an")).contains("oj");
        assertThat(ShuangpinKeyboard.mspy().encodeAll("ang")).contains("oh");
        assertThat(ShuangpinKeyboard.mspy().encodeAll("ao")).contains("ok");
        assertThat(ShuangpinKeyboard.mspy().encodeAll("e")).contains("oe");
        assertThat(ShuangpinKeyboard.mspy().encodeAll("ei")).contains("oz");
        assertThat(ShuangpinKeyboard.mspy().encodeAll("en")).contains("of");
        assertThat(ShuangpinKeyboard.mspy().encodeAll("eng")).contains("og");
        assertThat(ShuangpinKeyboard.mspy().encodeAll("er")).contains("or");
        assertThat(ShuangpinKeyboard.mspy().encodeAll("o")).contains("oo");
        assertThat(ShuangpinKeyboard.mspy().encodeAll("ou")).contains("ob");

        // Ziranma (zrm): supports both standard (aj/ef) and o-prefix (oj/of) zero-initials (JECh
        // #188)
        assertThat(ShuangpinKeyboard.zrm().encodeAll("a")).contains("aa", "oa");
        assertThat(ShuangpinKeyboard.zrm().encodeAll("an")).contains("aj", "oj", "an");
        assertThat(ShuangpinKeyboard.zrm().encodeAll("en")).contains("ef", "of", "en");
        assertThat(ShuangpinKeyboard.zrm().encodeAll("ou")).contains("ob", "ou");
        assertThat(ShuangpinKeyboard.zrm().encodeAll("er")).contains("er", "or");

        // Xiaohe (flypy): supports both standard 2-letter (an/en/ai/ao/ei/ou) and RIME-derived
        // codes
        assertThat(ShuangpinKeyboard.flypy().encodeAll("an")).contains("aj", "an");
        assertThat(ShuangpinKeyboard.flypy().encodeAll("en")).contains("ef", "en");
        assertThat(ShuangpinKeyboard.flypy().encodeAll("ou")).contains("oz", "ou");

        PhonInEngine mspyEngine =
                PhonInEngine.builder(
                                PhonInConfig.builder(PhoneticSpec.MANDARIN)
                                        .keyboard(ShuangpinKeyboard.mspy())
                                        .build())
                        .dictionaries(b -> b.loadClasspath(PhoneticSpec.MANDARIN))
                        .build();
        assertThat(mspyEngine.contains("安山岩", "ojujyj")).isTrue();
        assertThat(mspyEngine.contains("安山岩", "ojuj")).isTrue();
        assertThat(mspyEngine.contains("安山岩", "oj")).isTrue();
        assertThat(mspyEngine.contains("恩", "of")).isTrue();

        PhonInEngine zrmEngine =
                PhonInEngine.builder(
                                PhonInConfig.builder(PhoneticSpec.MANDARIN)
                                        .keyboard(ShuangpinKeyboard.zrm())
                                        .build())
                        .dictionaries(b -> b.loadClasspath(PhoneticSpec.MANDARIN))
                        .build();
        assertThat(zrmEngine.contains("安山岩", "ojujyj")).isTrue();
        assertThat(zrmEngine.contains("安山岩", "ajujyj")).isTrue();
        assertThat(zrmEngine.contains("安山岩", "ojuj")).isTrue();
        assertThat(zrmEngine.contains("恩", "of")).isTrue();
        assertThat(zrmEngine.contains("恩", "ef")).isTrue();
    }
}
