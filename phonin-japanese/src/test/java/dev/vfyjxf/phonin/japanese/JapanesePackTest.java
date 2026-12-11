package dev.vfyjxf.phonin.japanese;

import static org.assertj.core.api.Assertions.assertThat;

import dev.vfyjxf.phonin.PhonInConfig;
import dev.vfyjxf.phonin.PhonInEngine;
import dev.vfyjxf.phonin.PhoneticSpec;
import org.junit.jupiter.api.Test;

class JapanesePackTest {

    @Test
    void japaneseDictionaryLoadsAndMatchesRomaji() {
        PhonInEngine engine =
                PhonInEngine.create(PhonInConfig.builder(PhoneticSpec.JAPANESE).build());

        assertThat(engine.contains("一", "ichi")).isTrue();
        assertThat(engine.contains("一", "hito")).isTrue();
        assertThat(engine.contains("東京", "tou")).isTrue();
        assertThat(engine.contains("日本", "ni")).isTrue();
        assertThat(engine.contains("日本", "zzzz")).isFalse();
    }
}
