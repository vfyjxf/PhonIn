package dev.vfyjxf.phonin.zhuyin;

import static org.assertj.core.api.Assertions.assertThat;

import dev.vfyjxf.phonin.PhonInConfig;
import dev.vfyjxf.phonin.PhonInEngine;
import dev.vfyjxf.phonin.PhoneticSpec;
import org.junit.jupiter.api.Test;

class ZhuyinPackTest {

    @Test
    void daqianKeyboardEncodesBopomofoSyllables() {
        DaqianKeyboard keyboard = DaqianKeyboard.instance();
        assertThat(keyboard.id()).isEqualTo("zhuyin:daqian");
        assertThat(keyboard.isIdentity()).isFalse();
        assertThat(keyboard.encode("ㄓㄨㄥ")).isEqualTo("5j/");
        assertThat(keyboard.encode("ㄍㄨㄛ")).isEqualTo("eji");
        assertThat(keyboard.encode("")).isNull();
        assertThat(keyboard.encode(null)).isNull();
        assertThat(keyboard.encode("abc")).isEqualTo("abc");
    }

    @Test
    void zhuyinDictionarySupportsDaqianAndRawBopomofoMatching() {
        PhonInEngine daqian = PhonInEngine.create(DaqianKeyboard.config());
        assertThat(daqian.contains("中国", "5j/")).isTrue();
        assertThat(daqian.contains("中国", "5j/eji")).isTrue();
        assertThat(daqian.contains("中国", "123")).isFalse();

        PhonInEngine raw = PhonInEngine.create(PhonInConfig.builder(PhoneticSpec.ZHUYIN).build());
        assertThat(raw.contains("中国", "ㄓㄨㄥ")).isTrue();
        assertThat(raw.contains("中国", "ㄅㄆㄇ")).isFalse();
    }
}
