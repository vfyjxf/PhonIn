package dev.vfyjxf.phonin;

import static org.assertj.core.api.Assertions.assertThat;

import dev.vfyjxf.phonin.dict.DictionaryOverlay;
import dev.vfyjxf.phonin.fuzzy.FuzzyRules;
import dev.vfyjxf.phonin.index.PhoneticToken;
import dev.vfyjxf.phonin.index.PhoneticTokenOptions;
import dev.vfyjxf.phonin.mandarin.MandarinConfigs;
import dev.vfyjxf.phonin.mandarin.ShuangpinKeyboard;
import dev.vfyjxf.phonin.search.PreciseSearcher;
import dev.vfyjxf.phonin.search.TreeSearcher;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;

class PhonInEdgeAndConcurrencyTest {

    @Test
    void handlesNullEmptyWhitespaceAndSpecialPunctuationSafely() {
        PhonInEngine engine = PhonInEngine.create(MandarinConfigs.jecDefaults());

        assertThat(engine.contains("", "")).isTrue();
        assertThat(engine.contains("铁锭", "")).isTrue();
        assertThat(engine.contains("", "tie")).isFalse();
        assertThat(engine.findFirst("铁锭", "")).isNotNull();
        assertThat(engine.matches("", "")).isTrue();
        assertThat(engine.matches("铁锭", "")).isFalse();

        String punctuation = ".*?+[]()^$\\:~\"'{}|!@#%&";
        assertThat(engine.contains("前缀" + punctuation + "铁锭", punctuation)).isTrue();
        assertThat(engine.contains("前缀" + punctuation + "铁锭", "tieding")).isTrue();
        assertThat(engine.contains("前缀" + punctuation + "铁锭", ".*?+[](")).isTrue();
        assertThat(engine.contains("   \t\n  ", "tie")).isFalse();
    }

    @Test
    void handlesLongStringsAndDensePolyphoneChainsWithoutBlowup() {
        PhonInEngine engine = PhonInEngine.create(MandarinConfigs.jecDefaults());

        StringBuilder polyChain = new StringBuilder();
        for (int i = 0; i < 120; i++) {
            polyChain.append("行长重调");
        }
        polyChain.append("赛特斯石英晶体");
        String longTarget = polyChain.toString();

        long startNanos = System.nanoTime();
        assertThat(engine.contains(longTarget, "stssyjt")).isTrue();
        assertThat(engine.contains(longTarget, "saitesi")).isTrue();
        assertThat(engine.contains(longTarget, "hangzhangzhongdiao")).isTrue();
        assertThat(engine.contains(longTarget, "xingchangchongtiao")).isTrue();
        assertThat(engine.contains(longTarget, "nonexistentqueryxyz")).isFalse();
        long elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNanos);
        assertThat(Duration.ofMillis(elapsedMs)).isLessThan(Duration.ofSeconds(5));

        List<PhoneticToken> tokens =
                engine.tokenize(longTarget, PhoneticTokenOptions.forLuceneIndex());
        assertThat(tokens).isNotEmpty();
        int lastStart = 0;
        for (PhoneticToken token : tokens) {
            assertThat(token.startOffset()).isGreaterThanOrEqualTo(lastStart);
            assertThat(token.endOffset()).isGreaterThanOrEqualTo(token.startOffset());
            assertThat(token.endOffset()).isLessThanOrEqualTo(longTarget.length());
            lastStart = token.startOffset();
        }
    }

    @Test
    void handlesSurrogatePairsEmojiAndSupplementaryCjkCleanly() {
        DictionaryOverlay overlay =
                DictionaryOverlay.builder(PhoneticSpec.MANDARIN)
                        .put(0x20000, "qiu1")
                        .put(0x20001, "tian3")
                        .build();

        PhonInEngine engine =
                PhonInEngine.builder(MandarinConfigs.jecDefaults())
                        .loadClasspathDefaults()
                        .overlay(overlay)
                        .build();

        String emoji = new String(Character.toChars(0x1F525));
        String extB1 = new String(Character.toChars(0x20000));
        String extB2 = new String(Character.toChars(0x20001));
        String text = emoji + "ME" + extB1 + "驱动器" + extB2 + emoji;

        assertThat(engine.contains(text, "me")).isTrue();
        assertThat(engine.contains(text, "qdq")).isTrue();
        assertThat(engine.contains(text, "qiu")).isTrue();
        assertThat(engine.contains(text, "tian")).isTrue();
        assertThat(engine.contains(text, emoji)).isTrue();

        MatchSpan span = engine.findFirst(text, "qdq");
        assertThat(span).isNotNull();
        assertThat(span.slice(text)).isEqualTo("驱动器");

        List<PhoneticToken> tokens = engine.tokenize(text, PhoneticTokenOptions.forLuceneIndex());
        assertThat(tokens).isNotEmpty();
        for (PhoneticToken tok : tokens) {
            assertThat(tok.startOffset()).isBetween(0, text.length());
            assertThat(tok.endOffset()).isBetween(tok.startOffset(), text.length());
        }
    }

    @Test
    void concurrentReadersSurviveRapidConfigAndDictionaryHotReloads() throws Exception {
        PhonInEngine engine = PhonInEngine.create(MandarinConfigs.jecDefaults());
        TreeSearcher<String> tree = engine.newTreeSearcher(MatchMode.CONTAINS);
        PreciseSearcher<String> precise = engine.newPreciseSearcher(MatchMode.CONTAINS);
        String[] corpus = {"ME 驱动器", "分子装配室", "赛特斯石英晶体", "重型装卸装置", "Iron 铁锭"};
        for (String item : corpus) {
            tree.put(item, item);
            precise.put(item, item);
        }

        AtomicBoolean stop = new AtomicBoolean(false);
        ExecutorService pool = Executors.newFixedThreadPool(6);
        try {
            List<Future<Integer>> readers = new ArrayList<>();
            for (int r = 0; r < 4; r++) {
                readers.add(
                        pool.submit(
                                (Callable<Integer>)
                                        () -> {
                                            int ops = 0;
                                            while (!stop.get()) {
                                                // Literal ASCII and exact CJK must always hold
                                                // across keyboard switches
                                                assertThat(engine.contains("Iron 铁锭", "iron"))
                                                        .isTrue();
                                                assertThat(engine.contains("ME 驱动器", "驱动器"))
                                                        .isTrue();
                                                assertThat(tree.search("Iron")).contains("Iron 铁锭");
                                                assertThat(precise.search("ME")).contains("ME 驱动器");
                                                Set<String> terms =
                                                        engine.extractIndexTerms(
                                                                "分子装配室",
                                                                PhoneticTokenOptions
                                                                        .forInMemoryIndex());
                                                assertThat(terms).contains("分", "子");
                                                ops++;
                                            }
                                            return ops;
                                        }));
            }

            Future<?> writer =
                    pool.submit(
                            () -> {
                                PhonInConfig[] configs = {
                                    MandarinConfigs.jecDefaults(),
                                    PhonInConfig.builder(PhoneticSpec.MANDARIN)
                                            .keyboard(ShuangpinKeyboard.flypy())
                                            .abbrevPolicy(AbbrevPolicy.INITIALS)
                                            .addFuzzy(FuzzyRules.ZH_Z)
                                            .build(),
                                    MandarinConfigs.shuangpin("mspy"),
                                    PhonInConfig.mandarinQuanpin()
                                };
                                for (int i = 0; i < 80; i++) {
                                    engine.reloadConfig(configs[i % configs.length]);
                                }
                            });

            writer.get(15, TimeUnit.SECONDS);
            stop.set(true);
            for (Future<Integer> reader : readers) {
                assertThat(reader.get(15, TimeUnit.SECONDS)).isGreaterThan(0);
            }
        } finally {
            pool.shutdownNow();
        }
    }
}
