package dev.vfyjxf.phonin;

import static org.assertj.core.api.Assertions.assertThat;

import dev.vfyjxf.phonin.dict.DictionaryOverlay;
import dev.vfyjxf.phonin.dict.DictionaryStack;
import dev.vfyjxf.phonin.dict.PolyphoneTable;
import dev.vfyjxf.phonin.fuzzy.FuzzyRuleSet;
import dev.vfyjxf.phonin.fuzzy.FuzzyRules;
import dev.vfyjxf.phonin.index.PhoneticToken;
import dev.vfyjxf.phonin.index.PhoneticTokenOptions;
import dev.vfyjxf.phonin.korean.KoreanConfigs;
import dev.vfyjxf.phonin.mandarin.MandarinConfigs;
import dev.vfyjxf.phonin.mandarin.ShuangpinKeyboard;
import dev.vfyjxf.phonin.search.PreciseSearcher;
import dev.vfyjxf.phonin.search.SimpleSearcher;
import dev.vfyjxf.phonin.search.TreeSearcher;
import dev.vfyjxf.phonin.zhuyin.DaqianKeyboard;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class PhonInRefactorTest {

    @Test
    void compoundFuzzyClosureAndCanonicalization() {
        FuzzyRuleSet rules = FuzzyRuleSet.of(FuzzyRules.ZH_Z, FuzzyRules.ANG_AN);
        Set<String> closure = rules.expandClosure("zhuang");
        assertThat(closure).containsExactlyInAnyOrder("zhuang", "zuang", "zhuan", "zuan");
        assertThat(rules.canonicalize("zhuang")).isEqualTo("zuan");
        assertThat(rules.canonicalize("zuang")).isEqualTo("zuan");
        assertThat(rules.canonicalize("zhuan")).isEqualTo("zuan");
        assertThat(rules.canonicalize("zuan")).isEqualTo("zuan");

        PhonInEngine engine =
                PhonInEngine.create(
                        PhonInConfig.builder(PhoneticSpec.MANDARIN)
                                .abbrevPolicy(AbbrevPolicy.INITIALS)
                                .addFuzzy(FuzzyRules.ZH_Z)
                                .addFuzzy(FuzzyRules.ANG_AN)
                                .addFuzzy(FuzzyRules.SH_S)
                                .addFuzzy(FuzzyRules.L_N)
                                .build());

        // Compound fuzzy: 装(zhuang) matched by zuan, 上(shang) matched by san
        assertThat(engine.contains("装甲板", "zuanjiaban")).isTrue();
        assertThat(engine.contains("上游", "sanyou")).isTrue();
        // Southern Mandarin l<->n
        assertThat(engine.contains("牛奶", "liunai")).isTrue();
        assertThat(engine.contains("蓝莓", "nanmei")).isTrue();
    }

    @Test
    void literalCaseInsensitiveAndSupplementaryPlaneMatching() {
        DictionaryOverlay overlay =
                DictionaryOverlay.builder(PhoneticSpec.MANDARIN)
                        .put(0x20000, "qiu1") // CJK Extension B supplementary-plane character
                        .build();

        PhonInEngine engine =
                PhonInEngine.builder(
                                PhonInConfig.builder(PhoneticSpec.MANDARIN)
                                        .abbrevPolicy(AbbrevPolicy.INITIALS)
                                        .build())
                        .loadClasspathDefaults()
                        .overlay(overlay)
                        .build();

        assertThat(engine.contains("Iron 铁锭", "iron")).isTrue();
        assertThat(engine.contains("Iron 铁锭", "IRON td")).isTrue();
        assertThat(engine.contains("ME 驱动器", "me qdq")).isTrue();

        String extB = new String(Character.toChars(0x20000));
        assertThat(engine.contains("前缀" + extB + "后缀", extB)).isTrue();
        assertThat(engine.contains("前缀" + extB + "后缀", "qiu")).isTrue();

        MatchSpan span = engine.findFirst("Iron 铁锭", "td");
        assertThat(span).isNotNull();
        assertThat(span.slice("Iron 铁锭")).isEqualTo("铁锭");
        assertThat(span.textStart()).isEqualTo(5);
        assertThat(span.textEnd()).isEqualTo(7);
    }

    @Test
    void isolatedDictionaryOverlaysNeverCollide() {
        // JEC-style chemical element PUA overlay on engineA only
        DictionaryOverlay jecOverlay =
                DictionaryOverlay.builder(PhoneticSpec.MANDARIN)
                        .put(0x9FCF, "mai4") // 钅麦
                        .put(0xE900, "lu2") // PUA chemical element
                        .build();

        PhonInEngine engineA =
                PhonInEngine.builder(MandarinConfigs.jecDefaults())
                        .loadClasspathDefaults()
                        .overlay(jecOverlay)
                        .build();
        PhonInEngine engineB = PhonInEngine.create(MandarinConfigs.jecDefaults());

        String pua = new String(Character.toChars(0xE900));
        assertThat(engineA.contains(pua + "锭", "luding")).isTrue();
        assertThat(engineB.contains(pua + "锭", "luding")).isFalse();
    }

    @Test
    void allShuangpinDaqianAndKoreanKeyboardsWork() {
        PhonInEngine engine = PhonInEngine.create(MandarinConfigs.shuangpin("flypy"));
        assertThat(engine.matches("中国", "vsgo")).isTrue();

        // Hot-reload across all 8 shuangpin schemes!
        engine.reloadConfig(MandarinConfigs.shuangpin("mspy"));
        assertThat(engine.contains("阿", "oa")).isTrue();

        engine.reloadConfig(MandarinConfigs.shuangpin("sogou"));
        assertThat(engine.matches("中国", "vsgo")).isTrue();

        engine.reloadConfig(MandarinConfigs.shuangpin("guobiao"));
        assertThat(engine.matches("中国", "vsgo")).isTrue();

        engine.reloadConfig(MandarinConfigs.shuangpin("ziguang"));
        assertThat(engine.matches("中国", "uhgo")).isTrue();

        // Shuangpin + compound fuzzy closure!
        engine.reloadConfig(
                PhonInConfig.builder(PhoneticSpec.MANDARIN)
                        .keyboard(ShuangpinKeyboard.flypy())
                        .addFuzzy(FuzzyRules.ZH_Z)
                        .addFuzzy(FuzzyRules.ANG_AN)
                        .build());
        assertThat(engine.contains("装", "zr")).isTrue(); // zhuang -> zuan -> flypy zr

        // Zhuyin Daqian keyboard (中 ㄓㄨㄥ -> 5j/)
        PhonInEngine zy = PhonInEngine.create(DaqianKeyboard.config());
        assertThat(zy.contains("中国", "5j/")).isTrue();

        // Korean 2-bulsik & choseong
        PhonInEngine kr = PhonInEngine.create(KoreanConfigs.bulsik2());
        assertThat(kr.contains("한글", "gksrmf")).isTrue();
        kr.reloadConfig(KoreanConfigs.choseong());
        assertThat(kr.contains("한글", "gr")).isTrue();
    }

    @Test
    void hotReloadTreeAndPreciseSearchersConcurrently() throws Exception {
        PolyphoneTable poly =
                PolyphoneTable.builder(PhoneticSpec.MANDARIN)
                        .add("银行", "yin2", "hang2")
                        .add("一行", "yi1", "xing2")
                        .build();

        PhonInEngine engine =
                PhonInEngine.builder(
                                PhonInConfig.builder(PhoneticSpec.MANDARIN)
                                        .abbrevPolicy(AbbrevPolicy.INITIALS)
                                        .polyphoneMode(PolyphoneMode.PRECISE)
                                        .build())
                        .loadClasspathDefaults()
                        .polyphoneTable(PhoneticSpec.MANDARIN, poly)
                        .build();

        TreeSearcher<String> tree = engine.newTreeSearcher(MatchMode.CONTAINS);
        PreciseSearcher<String> precise = engine.newPreciseSearcher(MatchMode.CONTAINS);
        SimpleSearcher<String> simple = engine.newSimpleSearcher(MatchMode.CONTAINS);

        String[] items = {"银行", "一行", "中国制造", "重庆火锅", "装甲板", "Iron 铁锭"};
        for (String item : items) {
            tree.put(item, item);
            precise.put(item, item);
            simple.put(item, item);
        }

        // Verify PRECISE disambiguation before reload
        assertThat(precise.search("yinhang")).containsExactly("银行");
        assertThat(precise.search("yinxing")).isEmpty();
        assertThat(precise.search("yixing")).containsExactly("一行");

        // Verify hot reload immediately updates TreeSearcher & PreciseSearcher without rebuild
        assertThat(tree.search("zongqing")).isEmpty();
        AtomicInteger reloadCount = new AtomicInteger();
        engine.addReloadListener(snap -> reloadCount.incrementAndGet());

        engine.reloadConfig(b -> b.addFuzzy(FuzzyRules.ZH_Z).addFuzzy(FuzzyRules.ANG_AN));
        assertThat(reloadCount.get()).isEqualTo(1);
        assertThat(tree.search("zongqing")).containsExactly("重庆火锅");
        assertThat(tree.search("zuanjiaban")).containsExactly("装甲板");
        assertThat(precise.search("zuanjiaban")).containsExactly("装甲板");
        assertThat(simple.search("zuanjiaban")).containsExactly("装甲板");

        // Concurrent reader + hot-reload writer stress test
        AtomicBoolean stop = new AtomicBoolean(false);
        ExecutorService pool = Executors.newFixedThreadPool(4);
        try {
            List<Future<Integer>> futures = new ArrayList<>();
            for (int t = 0; t < 3; t++) {
                futures.add(
                        pool.submit(
                                (Callable<Integer>)
                                        () -> {
                                            int ops = 0;
                                            while (!stop.get()) {
                                                assertThat(tree.search("zhongguo"))
                                                        .contains("中国制造");
                                                assertThat(precise.search("yinhang"))
                                                        .contains("银行");
                                                assertThat(engine.contains("Iron 铁锭", "iron td"))
                                                        .isTrue();
                                                ops++;
                                            }
                                            return ops;
                                        }));
            }
            for (int i = 0; i < 60; i++) {
                boolean enableFuzzy = (i % 2 == 0);
                engine.reloadConfig(
                        b ->
                                b.fuzzy(FuzzyRules.ZH_Z, enableFuzzy)
                                        .fuzzy(FuzzyRules.ANG_AN, enableFuzzy));
            }
            stop.set(true);
            for (Future<Integer> f : futures) {
                assertThat(f.get()).isGreaterThan(0);
            }
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void phoneticIndexerProducesValidMonotonicTokenGraph() {
        PhonInEngine engine = PhonInEngine.create(MandarinConfigs.jecDefaults());
        List<PhoneticToken> tokens =
                engine.tokenize("ME 铁锭", PhoneticTokenOptions.forLuceneIndex());

        assertThat(tokens).isNotEmpty();
        int lastStart = 0;
        for (int i = 0; i < tokens.size(); i++) {
            PhoneticToken tok = tokens.get(i);
            assertThat(tok.startOffset()).isGreaterThanOrEqualTo(lastStart);
            assertThat(tok.endOffset()).isGreaterThanOrEqualTo(tok.startOffset());
            assertThat(tok.positionIncrement()).isGreaterThanOrEqualTo(i == 0 ? 1 : 0);
            assertThat(tok.positionLength()).isGreaterThanOrEqualTo(1);
            lastStart = tok.startOffset();
        }

        Set<String> terms =
                engine.extractIndexTerms("ME 铁锭", PhoneticTokenOptions.forInMemoryIndex());
        assertThat(terms).contains("me", "铁", "锭", "tie", "ding", "tieding", "td", "din", "tiedin");
    }

    @Test
    void emptyDictionaryStackFallbackIsSafe() {
        PhonInEngine empty =
                PhonInEngine.builder(PhonInConfig.mandarinQuanpin())
                        .dictionaries(
                                b ->
                                        b.putCharTable(
                                                PhoneticSpec.MANDARIN,
                                                DictionaryStack.empty()
                                                        .charTable(PhoneticSpec.MANDARIN)))
                        .build();
        assertThat(empty.contains("Hello World", "hello")).isTrue();
        assertThat(empty.contains("中国", "zhong")).isFalse();
    }
}
