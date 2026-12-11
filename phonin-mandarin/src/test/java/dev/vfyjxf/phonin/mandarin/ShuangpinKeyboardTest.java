package dev.vfyjxf.phonin.mandarin;

import static org.assertj.core.api.Assertions.assertThat;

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
}
