package dev.vfyjxf.phonin.korean;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class KoreanKeyboardTest {

    @Test
    void bulsik2AndChoseongEncodeHangul() {
        assertThat(KoreanKeyboard.bulsik2().encode("한")).isEqualTo("gks");
        assertThat(KoreanKeyboard.bulsik2().encode("한글")).isEqualTo("gksrmf");
        assertThat(KoreanKeyboard.choseong().encode("한글")).isEqualTo("gr");
        assertThat(KoreanConfigs.bulsik2().keyboard().id()).isEqualTo("korean:bulsik2");
    }
}
