package dev.vfyjxf.phonin.cantonese;

import static org.assertj.core.api.Assertions.assertThat;

import dev.vfyjxf.phonin.PhonInConfig;
import dev.vfyjxf.phonin.PhonInEngine;
import dev.vfyjxf.phonin.PhoneticSpec;
import org.junit.jupiter.api.Test;

class CantonesePackTest {

    @Test
    void cantoneseDictionaryLoadsAndMatchesJyutping() {
        PhonInEngine engine =
                PhonInEngine.create(PhonInConfig.builder(PhoneticSpec.CANTONESE).build());

        assertThat(engine.contains("香港", "hoeng")).isTrue();
        assertThat(engine.contains("香港", "gong")).isTrue();
        assertThat(engine.contains("香港", "hoenggong")).isTrue();
        assertThat(engine.contains("廣東", "gwong")).isTrue();
        assertThat(engine.contains("香港", "zzzz")).isFalse();
    }
}
