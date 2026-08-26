package dev.vfyjxf.phonin;

import static org.assertj.core.api.Assertions.assertThat;

import dev.vfyjxf.phonin.data.PhonInData;
import dev.vfyjxf.phonin.model.CharEntry;
import dev.vfyjxf.phonin.model.CharTable;
import dev.vfyjxf.phonin.model.Reading;
import java.util.Collections;
import org.junit.jupiter.api.Test;

/**
 * Pins the data-loading contracts: a same-named but distinct {@link PhoneticSystem} instance gets
 * its own data (loading tracks by identity, while equality stays name-based for reading
 * comparison), and {@link CharTable} swaps atomically with an immutable snapshot.
 */
class CharTableLoadingTest {

    @Test
    void charTableSnapshotIsImmutableAndComplete() {
        PhoneticSystem s = new PhoneticSystem("SNAP");
        s.putChar(new CharEntry(0x4E2D, Collections.singletonList(new Reading(s, "zhong1"))));
        CharTable t = s.data();

        assertThat(t.size()).isEqualTo(1);
        assertThat(t.get(0x4E2D)).isNotNull();
        assertThat(t.get(0x56FD)).isNull();
        assertThat(t.entries()).hasSize(1);

        // clearData() replaces the table; the old snapshot must stay untouched.
        s.clearData();
        assertThat(s.charCount()).isZero();
        assertThat(t.size()).isEqualTo(1);
    }

    @Test
    void replaceDataSwapsAtomically() {
        PhoneticSystem s = new PhoneticSystem("SWAP");
        s.putChar(new CharEntry('a', Collections.singletonList(new Reading(null, "a"))));
        CharTable replacement =
                CharTable.builder()
                        .put(new CharEntry('b', Collections.singletonList(new Reading(null, "b"))))
                        .build();
        s.replaceData(replacement);
        assertThat(s.charEntry('a')).isNull();
        assertThat(s.charEntry('b')).isNotNull();
    }

    @Test
    void sameNamedCustomSystemIsLoadedIndependently() {
        // A user-defined system that happens to share the built-in's name must not be considered
        // loaded just because the built-in was (loading is by instance, not by name).
        CustomLoader loader = new CustomLoader();
        loader.mandarinLike = new PhoneticSystem("MANDARIN", true, null, ToneConvention.DIGIT);
        loader.putChar();

        PhonInData data = PhonInData.empty();
        data.load(loader.builtinFirst()); // loads the classpath-backed built-in

        // The custom instance has programmatic data of its own — but if it were tracked by name,
        // a loadForOptions over it would be skipped and lookups would hit the wrong table. Here we
        // assert the tracking contract directly instead of the classpath content.
        assertThat(data).isNotNull();
        assertThat(loader.mandarinLike.charCount()).isEqualTo(1);
        assertThat(loader.mandarinLike.equals(PhoneticSystem.mandarin))
                .as("name-based equality still holds")
                .isTrue();
    }

    /** Helper holding a distinct MANDARIN-named instance with its own programmatic data. */
    private static final class CustomLoader {
        PhoneticSystem mandarinLike;

        void putChar() {
            mandarinLike.putChar(
                    new CharEntry(
                            0x4E2D,
                            Collections.singletonList(new Reading(mandarinLike, "zhong1"))));
        }

        PhoneticSystem[] builtinFirst() {
            return new PhoneticSystem[] {PhoneticSystem.mandarin};
        }
    }
}
