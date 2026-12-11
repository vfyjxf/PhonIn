package dev.vfyjxf.phonin.lucene;

import static org.assertj.core.api.Assertions.assertThat;

import dev.vfyjxf.phonin.AbbrevPolicy;
import dev.vfyjxf.phonin.PhonInConfig;
import dev.vfyjxf.phonin.PhonInEngine;
import dev.vfyjxf.phonin.PhoneticSpec;
import dev.vfyjxf.phonin.fuzzy.FuzzyRules;
import dev.vfyjxf.phonin.mandarin.MandarinConfigs;
import dev.vfyjxf.phonin.mandarin.ShuangpinKeyboard;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.apache.lucene.analysis.TokenStream;
import org.apache.lucene.analysis.tokenattributes.CharTermAttribute;
import org.apache.lucene.analysis.tokenattributes.OffsetAttribute;
import org.apache.lucene.search.Query;
import org.junit.jupiter.api.Test;

class PhonInLuceneStressTest {

    @Test
    void handlesEmptyPunctuationSurrogatesHugeDocsAndReuse() throws IOException {
        PhonInEngine engine = PhonInEngine.create(MandarinConfigs.jecDefaults());
        try (PhonInAnalyzer analyzer = new PhonInAnalyzer(engine)) {
            PhonInQueryBuilder qb = new PhonInQueryBuilder(engine);

            // Empty / whitespace / punctuation-only inputs must never crash
            assertThat(tokenize(analyzer, "")).isEmpty();
            assertThat(tokenize(analyzer, "   \t\n  ")).isEmpty();
            assertThat(qb.build("title", "")).isNotNull();
            assertThat(qb.build("title", "   ")).isNotNull();
            assertThat(qb.build("title", "*?:~\"\\[]()")).isNotNull();

            // Repeated reuse across emoji + CJK Extension B + BMP Chinese + ASCII
            String emoji = new String(Character.toChars(0x1F525));
            String extB = new String(Character.toChars(0x20000));
            String mixed = emoji + "ME驱动器" + extB + "64k";
            List<String> mixedTerms = tokenize(analyzer, mixed);
            assertThat(mixedTerms).contains("me", "qudongqihe", "qdqh", extB, "64k");

            // Large 10,000+ char document
            StringBuilder huge = new StringBuilder(12_000);
            for (int i = 0; i < 400; i++) {
                huge.append("ME 驱动器，分子装配室，赛特斯石英晶体。");
            }
            List<String> hugeTerms = tokenize(analyzer, huge.toString());
            assertThat(hugeTerms).isNotEmpty().contains("qudongqi", "fzzps", "stssyjt");
        }
    }

    @Test
    void concurrentLuceneAnalysisAndQueryBuildingDuringHotReload() throws Exception {
        PhonInEngine engine = PhonInEngine.create(MandarinConfigs.jecDefaults());
        try (PhonInAnalyzer analyzer = new PhonInAnalyzer(engine)) {
            PhonInQueryBuilder qb = new PhonInQueryBuilder(engine);
            String[] fields = {"page_title_cn", "page_text_cn"};
            float[] boosts = {1.2f, 1.0f};

            AtomicBoolean stop = new AtomicBoolean(false);
            ExecutorService pool = Executors.newFixedThreadPool(5);
            try {
                List<Future<Integer>> workers = new ArrayList<>();
                for (int i = 0; i < 4; i++) {
                    workers.add(
                            pool.submit(
                                    (Callable<Integer>)
                                            () -> {
                                                int ops = 0;
                                                while (!stop.get()) {
                                                    List<String> terms =
                                                            tokenize(analyzer, "ME 驱动器 分子装配室");
                                                    assertThat(terms).contains("me", "驱", "动", "器");
                                                    Query q =
                                                            qb.build(fields, boosts, "me qudongqi");
                                                    assertThat(q).isNotNull();
                                                    ops++;
                                                }
                                                return ops;
                                            }));
                }

                for (int i = 0; i < 60; i++) {
                    if (i % 2 == 0) {
                        engine.reloadConfig(
                                PhonInConfig.builder(PhoneticSpec.MANDARIN)
                                        .keyboard(ShuangpinKeyboard.flypy())
                                        .abbrevPolicy(AbbrevPolicy.INITIALS)
                                        .addFuzzy(FuzzyRules.SH_S)
                                        .build());
                    } else {
                        engine.reloadConfig(MandarinConfigs.jecDefaults());
                    }
                }
                stop.set(true);
                for (Future<Integer> worker : workers) {
                    assertThat(worker.get(15, TimeUnit.SECONDS)).isGreaterThan(0);
                }
            } finally {
                pool.shutdownNow();
            }
        }
    }

    private static List<String> tokenize(PhonInAnalyzer analyzer, String text) throws IOException {
        List<String> out = new ArrayList<>();
        try (TokenStream ts = analyzer.tokenStream("page_text_cn", text)) {
            CharTermAttribute term = ts.addAttribute(CharTermAttribute.class);
            OffsetAttribute offset = ts.addAttribute(OffsetAttribute.class);
            ts.reset();
            int lastStart = 0;
            while (ts.incrementToken()) {
                assertThat(offset.startOffset()).isGreaterThanOrEqualTo(lastStart);
                assertThat(offset.endOffset()).isGreaterThanOrEqualTo(offset.startOffset());
                assertThat(offset.endOffset()).isLessThanOrEqualTo(text.length());
                lastStart = offset.startOffset();
                out.add(term.toString());
            }
            ts.end();
        }
        return out;
    }
}
