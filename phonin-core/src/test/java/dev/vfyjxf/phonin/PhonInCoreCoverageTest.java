package dev.vfyjxf.phonin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.vfyjxf.phonin.dict.CharEntry;
import dev.vfyjxf.phonin.dict.CharTable;
import dev.vfyjxf.phonin.dict.DictionaryOverlay;
import dev.vfyjxf.phonin.dict.DictionaryStack;
import dev.vfyjxf.phonin.dict.PolyphoneTable;
import dev.vfyjxf.phonin.dict.Reading;
import dev.vfyjxf.phonin.fuzzy.FuzzyRule;
import dev.vfyjxf.phonin.fuzzy.FuzzyRuleSet;
import dev.vfyjxf.phonin.fuzzy.FuzzyRules;
import dev.vfyjxf.phonin.index.PhoneticIndexer;
import dev.vfyjxf.phonin.index.PhoneticToken;
import dev.vfyjxf.phonin.index.PhoneticTokenKind;
import dev.vfyjxf.phonin.index.PhoneticTokenOptions;
import dev.vfyjxf.phonin.index.PinyinSegmenter;
import dev.vfyjxf.phonin.mandarin.ShuangpinKeyboard;
import dev.vfyjxf.phonin.search.PreciseSearcher;
import dev.vfyjxf.phonin.search.SimpleSearcher;
import dev.vfyjxf.phonin.search.TreeSearcher;
import dev.vfyjxf.phonin.util.Codepoints;
import dev.vfyjxf.phonin.util.IndexSet;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PhonInCoreCoverageTest {

    @Test
    void compiledQueryMatchModesPoliciesAndSpans() {
        PhonInEngine exactCase =
                PhonInEngine.create(
                        PhonInConfig.builder(PhoneticSpec.MANDARIN)
                                .casePolicy(CasePolicy.SENSITIVE)
                                .abbrevPolicy(AbbrevPolicy.OFF)
                                .tonePolicy(TonePolicy.STRICT)
                                .build());

        CompiledQuery q = exactCase.compile("Iron");
        assertThat(q.snapshot()).isSameAs(exactCase.snapshot());
        assertThat(q.normalizedQuery()).isEqualTo("Iron");
        assertThat(q.contains("Iron 铁锭")).isTrue();
        assertThat(q.contains("iron 铁锭")).isFalse();
        assertThat(q.begins("Iron 铁锭")).isTrue();
        assertThat(q.begins("My Iron")).isFalse();
        assertThat(q.matches("Iron")).isTrue();
        assertThat(q.matches("Iron 铁锭")).isFalse();
        assertThat(q.matches(null)).isFalse();
        assertThat(q.contains("")).isFalse();
        assertThat(q.contains(null)).isFalse();
        assertThat(q.begins("")).isFalse();
        assertThat(q.begins(null)).isFalse();
        assertThat(q.findFirst("Iron 铁锭")).isNotNull();
        assertThat(q.findFirst(null)).isNull();
        assertThat(q.findFirst("")).isNull();
        assertThat(q.findFirst("none")).isNull();
        assertThat(q.findAll("Iron and Iron")).hasSize(2);
        assertThat(q.findAll("")).isEmpty();
        assertThat(q.findAll(null)).isEmpty();

        // Strict tone matching
        assertThat(exactCase.contains("中国", "zhong1guo2")).isTrue();
        assertThat(exactCase.contains("中国", "zhong2guo2")).isFalse();

        // Initials & begins/matches shortcuts on engine
        PhonInEngine initials =
                PhonInEngine.create(
                        PhonInConfig.builder(PhoneticSpec.MANDARIN)
                                .tonePolicy(TonePolicy.IGNORE)
                                .abbrevPolicy(AbbrevPolicy.INITIALS)
                                .build());
        assertThat(initials.contains("中国", "zhg")).isTrue();
        assertThat(initials.begins("中国制造", "zhg")).isTrue();
        assertThat(initials.matches("中国", "zhg")).isTrue();
        assertThat(initials.findAll("中国制造中国", "zhg")).hasSize(2);

        // Empty query semantics
        CompiledQuery empty = initials.compile("");
        assertThat(empty.contains("中国")).isTrue();
        assertThat(empty.begins("中国")).isTrue();
        assertThat(empty.matches("")).isTrue();
        assertThat(empty.matches("中国")).isFalse();
        assertThat(empty.findFirst("中国")).isEqualTo(new MatchSpan(0, 0, 0, 0));
        assertThat(empty.findAll("中国")).isEmpty();

        // MatchSpan value semantics & bounds checks
        MatchSpan s1 = new MatchSpan(1, 3, 1, 3);
        MatchSpan s2 = new MatchSpan(1, 3, 1, 3);
        MatchSpan s3 = new MatchSpan(0, 2, 0, 2);
        assertThat(s1).isEqualTo(s2);
        assertThat(s1.hashCode()).isEqualTo(s2.hashCode());
        assertThat(s1).isNotEqualTo(s3);
        assertThat(s1).isNotEqualTo("other");
        assertThat(s1.codepointStart()).isEqualTo(1);
        assertThat(s1.codepointEnd()).isEqualTo(3);
        assertThat(s1.textLength()).isEqualTo(2);
        assertThat(s1.codepointLength()).isEqualTo(2);
        assertThat(s1.toString()).contains("1..3");
        assertThatThrownBy(() -> new MatchSpan(-1, 2, 0, 1))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new MatchSpan(0, 2, 3, 1))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void pinyinSegmenterHandlesComplexSyllablesAndFallbacks() {
        PhonInEngine engine =
                PhonInEngine.create(
                        PhonInConfig.builder(PhoneticSpec.MANDARIN)
                                .addFuzzy(FuzzyRules.ZH_Z)
                                .addFuzzy(FuzzyRules.ANG_AN)
                                .build());
        PhonInSnapshot snap = engine.snapshot();

        assertThat(PinyinSegmenter.segment("zuanxie", snap)).containsExactly("zuan", "xie");
        assertThat(PinyinSegmenter.segment("chongneng", snap)).containsExactly("chong", "neng");
        assertThat(PinyinSegmenter.segment("zhongguo", snap)).containsExactly("zhong", "guo");
        assertThat(PinyinSegmenter.segment("xian", snap)).isEmpty();
        assertThat(PinyinSegmenter.segment("", snap)).isEmpty();
        assertThat(PinyinSegmenter.segment(null, snap)).isEmpty();
        assertThat(PinyinSegmenter.segment("123", snap)).isEmpty();
        assertThat(PinyinSegmenter.segment("qqqq", snap)).isEmpty();
        assertThat(PinyinSegmenter.segment("zhong1guo2", snap)).isEmpty();
    }

    @Test
    void byBlockRouterAndMultiScriptEngine() {
        ByBlockRouter router = ByBlockRouter.defaults();
        assertThat(router.id()).contains("mandarin");
        assertThat(router.knownSpecs())
                .containsExactlyInAnyOrder(
                        PhoneticSpec.MANDARIN,
                        PhoneticSpec.JAPANESE,
                        PhoneticSpec.KOREAN,
                        PhoneticSpec.ZHUYIN);
        assertThat(router.route('中')).isEqualTo(PhoneticSpec.MANDARIN);
        assertThat(router.route(0x3400)).isEqualTo(PhoneticSpec.MANDARIN);
        assertThat(router.route(0xF900)).isEqualTo(PhoneticSpec.MANDARIN);
        assertThat(router.route(0x20000)).isEqualTo(PhoneticSpec.MANDARIN);
        assertThat(router.route('あ')).isEqualTo(PhoneticSpec.JAPANESE);
        assertThat(router.route(0x31F0)).isEqualTo(PhoneticSpec.JAPANESE);
        assertThat(router.route('한')).isEqualTo(PhoneticSpec.KOREAN);
        assertThat(router.route(0x1100)).isEqualTo(PhoneticSpec.KOREAN);
        assertThat(router.route(0x3131)).isEqualTo(PhoneticSpec.KOREAN);
        assertThat(router.route('ㄅ')).isEqualTo(PhoneticSpec.ZHUYIN);
        assertThat(router.route(0x31A0)).isEqualTo(PhoneticSpec.ZHUYIN);
        assertThat(router.route('A')).isNull();

        ByBlockRouter cantonese = ByBlockRouter.withHanzi(PhoneticSpec.CANTONESE);
        assertThat(cantonese.route('中')).isEqualTo(PhoneticSpec.CANTONESE);
        assertThat(cantonese).isNotEqualTo(router);
        assertThat(router).isEqualTo(ByBlockRouter.withHanzi(PhoneticSpec.MANDARIN));
        assertThat(router.hashCode())
                .isEqualTo(ByBlockRouter.withHanzi(PhoneticSpec.MANDARIN).hashCode());
        assertThat(router).isNotEqualTo("str");

        PhonInEngine multi =
                PhonInEngine.create(PhonInConfig.multiScript(ByBlockRouter.defaults()));
        assertThat(multi.config().isMultiScript()).isTrue();
        assertThat(multi.contains("中国한글", "zhongguo")).isTrue();
        assertThat(multi.contains("中国한글", "한글")).isTrue();
        assertThat(multi.extractIndexTerms("中国한글", PhoneticTokenOptions.forInMemoryIndex()))
                .contains("zhong", "guo");
    }

    @Test
    void treePreciseAndSimpleSearchersScaleThroughSliceDenseMapNodes() {
        PhonInEngine engine = PhonInEngine.create(PhonInConfig.mandarinQuanpin());
        TreeSearcher<String> tree = engine.newTreeSearcher(MatchMode.BEGINS);
        PreciseSearcher<String> precise = engine.newPreciseSearcher(MatchMode.EXACT);
        SimpleSearcher<String> simple = engine.newSimpleSearcher(MatchMode.BEGINS);

        // Spread out CJK codepoints to force NSlice -> NDense -> NMap promotions in CodepointTrie
        for (int i = 0; i < 60; i++) {
            String k = new String(Character.toChars(0x4E00 + i * 23)) + "铁";
            tree.put(k, "t" + i);
            precise.put(k, "p" + i);
            simple.put(k, "s" + i);
        }
        // Dense ASCII cluster to exercise NDense children
        for (char c = 'a'; c <= 'z'; c++) {
            String k = c + "item";
            tree.put(k, "d" + c);
            tree.put(k, "d" + c);
        }
        tree.put("铁锭", "iron");
        precise.put("铁锭", "iron");
        simple.put("铁锭", "iron");

        assertThat(tree.size()).isGreaterThan(80);
        assertThat(tree.mode()).isEqualTo(MatchMode.BEGINS);
        assertThat(tree.engine()).isSameAs(engine);
        assertThat(precise.mode()).isEqualTo(MatchMode.EXACT);
        assertThat(precise.engine()).isSameAs(engine);
        assertThat(simple.mode()).isEqualTo(MatchMode.BEGINS);
        assertThat(simple.engine()).isSameAs(engine);

        assertThat(tree.search("tie")).contains("iron");
        assertThat(tree.search("ait")).contains("da");
        assertThat(tree.search("")).isNotEmpty();
        assertThat(precise.search("tieding")).containsExactly("iron");
        assertThat(precise.search("")).isEmpty();
        assertThat(simple.search("tie")).contains("iron");
        assertThat(simple.search("")).isNotEmpty();

        tree.refresh();
        precise.refresh();
        simple.refresh();

        tree.clear();
        precise.clear();
        simple.clear();
        assertThat(tree.size()).isEqualTo(0);
        assertThat(precise.size()).isEqualTo(0);
        assertThat(simple.size()).isEqualTo(0);
    }

    @Test
    void fuzzyRulesAllFamiliesAndCustomFactories() {
        assertThat(FuzzyRules.all()).isNotEmpty();
        assertThat(FuzzyRules.byName("FUZZY_ZH_Z")).isEqualTo(FuzzyRules.ZH_Z);
        assertThat(FuzzyRules.byName(null)).isNull();

        // Cantonese
        FuzzyRuleSet yue =
                FuzzyRuleSet.of(
                        FuzzyRules.CANTONESE_N_L,
                        FuzzyRules.CANTONESE_NG_OMIT,
                        FuzzyRules.CANTONESE_GW_G);
        assertThat(yue.expandClosure("nei")).contains("nei", "lei");
        assertThat(yue.expandClosure("ngoi")).contains("ngoi", "oi");
        assertThat(yue.expandClosure("gwong")).contains("gwong", "gong");
        assertThat(yue.expandClosure("kwong")).contains("kwong", "kong");
        assertThat(yue.canonicalize("gwong")).isEqualTo(yue.canonicalize("gong"));
        assertThat(yue.canonicalize("kwong")).isEqualTo(yue.canonicalize("kong"));

        // Zhuyin
        FuzzyRuleSet zy =
                FuzzyRuleSet.of(
                        FuzzyRules.ZHUYIN_ZH_Z, FuzzyRules.ZHUYIN_CH_C, FuzzyRules.ZHUYIN_SH_S);
        assertThat(zy.expandClosure("ㄓㄨㄥ")).contains("ㄓㄨㄥ", "ㄗㄨㄥ");
        assertThat(zy.canonicalize("ㄓㄨㄥ")).isEqualTo(zy.canonicalize("ㄗㄨㄥ"));

        // Japanese Hepburn/Kunrei & long vowel
        FuzzyRuleSet jp = FuzzyRuleSet.of(FuzzyRules.JP_HEPBURN_KUNREI, FuzzyRules.JP_LONG_VOWEL);
        assertThat(jp.expandClosure("shi")).contains("shi", "si");
        assertThat(jp.expandClosure("chi")).contains("chi", "ti");
        assertThat(jp.expandClosure("tsu")).contains("tsu", "tu");
        assertThat(jp.expandClosure("fu")).contains("fu", "hu");
        assertThat(jp.expandClosure("toukyou")).contains("toukyou", "tokyo");
        assertThat(jp.expandClosure("kuuki")).contains("kuuki", "kuki");
        assertThat(jp.expandClosure("ookii")).contains("ookii", "okii");
        assertThat(jp.canonicalize("shi")).isEqualTo(jp.canonicalize("si"));
        assertThat(jp.canonicalize("toukyou")).isEqualTo(jp.canonicalize("tokyo"));

        // Custom factories
        FuzzyRule suf = FuzzyRules.finalSwap("test-suf", "ing", "in");
        FuzzyRule pre = FuzzyRules.initialSwap("test-pre", "zh", "z");
        FuzzyRule pMerge = FuzzyRules.prefixMerge("test-pm", "ng", "");
        FuzzyRule rep = FuzzyRules.replace("test-rep", "ou", "o", true);

        FuzzyRuleSet custom = FuzzyRuleSet.of(suf, pre, pMerge, rep, FuzzyRules.U_V);
        assertThat(custom.rules()).contains(suf);
        assertThat(custom.union(Collections.singletonList(FuzzyRules.L_N)).rules()).hasSize(6);
        assertThat(custom.expandClosure("zhing")).contains("zhing", "zin");
        assertThat(custom.expandClosure("lv")).contains("lv", "lu");
        assertThat(custom.expandClosure("shou")).contains("shou", "sho");
        assertThat(custom.toString()).contains("test-suf");
        assertThat(custom).isEqualTo(FuzzyRuleSet.of(suf, pre, pMerge, rep, FuzzyRules.U_V));
        assertThat(custom.hashCode())
                .isEqualTo(FuzzyRuleSet.of(suf, pre, pMerge, rep, FuzzyRules.U_V).hashCode());
        assertThat(FuzzyRuleSet.empty().isEmpty()).isTrue();
        assertThat(FuzzyRuleSet.empty().expandClosure("abc")).containsExactly("abc");
        assertThat(FuzzyRuleSet.empty().canonicalize("abc")).isEqualTo("abc");
    }

    @Test
    void dictionaryStackTsvLoadingOverlayAndPolyphoneMerge(@TempDir Path tmp) throws IOException {
        Path charTsv = tmp.resolve("custom-char.tsv");
        Files.write(
                charTsv,
                ("# comment\n" + "U+E901\ta\tlu\tlu2,lu4\n" + "U+E902\tb\tmai\tmai4\n")
                        .getBytes(StandardCharsets.UTF_8));

        Path polyTsv = tmp.resolve("custom-poly.tsv");
        Files.write(
                polyTsv,
                ("# comment\n"
                                + "U+94F6,U+884C\t银行\tyin2,hang2\n"
                                + "U+4E00,U+884C\t一行\tyi1,xing2\n")
                        .getBytes(StandardCharsets.UTF_8));

        CharTable fromStream =
                DictionaryStack.readCharTsv(
                        PhoneticSpec.MANDARIN,
                        new ByteArrayInputStream(
                                "U+E903\tx\txin\txin1\n".getBytes(StandardCharsets.UTF_8)));
        assertThat(fromStream.get(0xE903)).isNotNull();
        assertThat(fromStream.size()).isEqualTo(1);
        assertThat(fromStream.contentHash()).isNotZero();

        CharTable fromStream2 =
                DictionaryStack.readCharTsv(
                        PhoneticSpec.MANDARIN,
                        new ByteArrayInputStream(
                                "U+E904\tj\tjin\tjin1\n".getBytes(StandardCharsets.UTF_8)));
        CharTable merged = fromStream.merge(fromStream2);
        assertThat(merged.size()).isEqualTo(2);

        DictionaryOverlay overlay =
                DictionaryOverlay.builder(PhoneticSpec.MANDARIN)
                        .put(0xE901, "lu1")
                        .put('测', "ce4")
                        .build();
        assertThat(overlay.spec()).isEqualTo(PhoneticSpec.MANDARIN);

        PolyphoneTable p1 =
                PolyphoneTable.readTsv(PhoneticSpec.MANDARIN, Files.newInputStream(polyTsv));
        PolyphoneTable p2 =
                PolyphoneTable.builder(PhoneticSpec.MANDARIN).add("长短", "chang2", "duan3").build();
        PolyphoneTable pMerged = p1.merge(p2);
        assertThat(pMerged.size()).isEqualTo(3);
        assertThat(pMerged.contentHash()).isNotZero();
        assertThat(pMerged.segment(Codepoints.toCodepoints("银行长短")))
                .containsExactly("yin2", "hang2", "chang2", "duan3");

        DictionaryStack stack =
                DictionaryStack.builder()
                        .loadClasspath(PhoneticSpec.MANDARIN)
                        .loadCharFile(PhoneticSpec.MANDARIN, charTsv)
                        .loadPolyphoneFile(PhoneticSpec.MANDARIN, polyTsv)
                        .overlay(overlay)
                        .build();
        assertThat(stack.charEntry(PhoneticSpec.MANDARIN, 0xE901)).isNotNull();
        assertThat(stack.charEntry(PhoneticSpec.MANDARIN, 0xE902)).isNotNull();
        assertThat(stack.contentHash()).isNotZero();

        // Reading value semantics
        Reading r1 = new Reading(PhoneticSpec.MANDARIN, "zhong1", "zhong");
        Reading r2 = Reading.of(PhoneticSpec.MANDARIN, "zhong1");
        Reading r3 = Reading.of(PhoneticSpec.MANDARIN, "zhong4");
        assertThat(r1).isEqualTo(r2);
        assertThat(r1.hashCode()).isEqualTo(r2.hashCode());
        assertThat(r1).isNotEqualTo(r3);
        assertThat(r1).isNotEqualTo("str");
        assertThat(r1.toString()).isEqualTo("zhong1");

        CharEntry entry = stack.charEntry(PhoneticSpec.MANDARIN, 0xE901);
        assertThat(entry.readings()).hasSize(1);
    }

    @Test
    void engineReloadListenersWeakListenersAndConfigEquality() {
        PhonInEngine engine = PhonInEngine.createMandarin();
        AtomicInteger strongHits = new AtomicInteger();
        AtomicInteger weakHits = new AtomicInteger();

        PhonInEngine.ReloadListener strong = snap -> strongHits.incrementAndGet();
        PhonInEngine.ReloadListener weak = snap -> weakHits.incrementAndGet();
        engine.addReloadListener(strong);
        engine.addWeakReloadListener(weak);

        long v0 = engine.generation();
        engine.reloadConfig(b -> b.addFuzzy(FuzzyRules.ZH_Z));
        assertThat(engine.generation()).isEqualTo(v0 + 1);
        assertThat(strongHits.get()).isEqualTo(1);
        assertThat(weakHits.get()).isEqualTo(1);

        engine.removeReloadListener(strong);
        engine.reloadDictionaries(
                b ->
                        b.overlay(
                                DictionaryOverlay.builder(PhoneticSpec.MANDARIN)
                                        .put(0xE905, "ce4")
                                        .build()));
        assertThat(strongHits.get()).isEqualTo(1);
        assertThat(weakHits.get()).isEqualTo(2);

        engine.reload(PhonInConfig.mandarinQuanpin(), engine.dictionaries());
        assertThat(weakHits.get()).isEqualTo(3);
        assertThat(engine.newBestSearcher(MatchMode.CONTAINS)).isInstanceOf(TreeSearcher.class);

        // Config equality / toBuilder / fingerprint
        PhonInConfig c1 =
                PhonInConfig.builder(PhoneticSpec.MANDARIN)
                        .abbrevPolicy(AbbrevPolicy.INITIALS)
                        .addFuzzy(FuzzyRules.ZH_Z)
                        .build();
        PhonInConfig c2 = c1.toBuilder().build();
        assertThat(c1).isEqualTo(c2);
        assertThat(c1.hashCode()).isEqualTo(c2.hashCode());
        assertThat(c1.fingerprint()).isEqualTo(c2.fingerprint());
        assertThat(c1).isNotEqualTo(PhonInConfig.mandarinQuanpin());
        assertThat(c1).isNotEqualTo("other");

        assertThat(
                        PhonInConfig.builder(PhoneticSpec.MANDARIN)
                                .keyboard(null)
                                .build()
                                .keyboard()
                                .isIdentity())
                .isTrue();
    }

    @Test
    void phoneticIndexerAllOptionsAndIndexSetUtilities() {
        PolyphoneTable poly =
                PolyphoneTable.builder(PhoneticSpec.MANDARIN).add("银行", "yin2", "hang2").build();

        PhonInEngine engine =
                PhonInEngine.builder(
                                PhonInConfig.builder(PhoneticSpec.MANDARIN)
                                        .keyboard(ShuangpinKeyboard.flypy())
                                        .polyphoneMode(PolyphoneMode.PRECISE)
                                        .addFuzzy(FuzzyRules.ZH_Z)
                                        .addFuzzy(FuzzyRules.ANG_AN)
                                        .build())
                        .loadClasspathDefaults()
                        .polyphoneTable(PhoneticSpec.MANDARIN, poly)
                        .build();

        PhoneticTokenOptions allOpts =
                PhoneticTokenOptions.builder()
                        .emitOriginal(true)
                        .emitFullPinyin(true)
                        .emitJoinedPinyin(true)
                        .emitInitials(true)
                        .emitSyllablePrefixes(true)
                        .emitShuangpin(true)
                        .emitFuzzyCanonical(true)
                        .emitFuzzyExpanded(true)
                        .lowercaseOriginal(false)
                        .maxJoinedRunLength(16)
                        .maxPolyphoneExpansion(8)
                        .build();
        assertThat(allOpts).isEqualTo(allOpts);
        assertThat(allOpts.hashCode()).isNotZero();
        assertThat(allOpts).isNotEqualTo(PhoneticTokenOptions.forLuceneIndex());
        assertThat(allOpts).isNotEqualTo("other");

        List<PhoneticToken> tokens =
                PhoneticIndexer.tokenize("ME 银行装甲!", engine.snapshot(), allOpts);
        assertThat(tokens)
                .anyMatch(t -> t.term().equals("ME") && t.kind() == PhoneticTokenKind.ORIGINAL);
        assertThat(tokens)
                .anyMatch(
                        t -> t.term().equals("hang") && t.kind() == PhoneticTokenKind.FULL_PINYIN);
        assertThat(tokens).anyMatch(t -> t.kind() == PhoneticTokenKind.SYLLABLE_PREFIX);
        assertThat(tokens).anyMatch(t -> t.kind() == PhoneticTokenKind.SHUANGPIN);
        assertThat(tokens).anyMatch(t -> t.kind() == PhoneticTokenKind.FUZZY_CANONICAL);
        assertThat(tokens).anyMatch(t -> t.kind() == PhoneticTokenKind.INITIALS);
        assertThat(tokens.get(0)).isEqualTo(tokens.get(0));
        assertThat(tokens.get(0).hashCode()).isNotZero();
        assertThat(tokens.get(0).toString()).contains("ME");
        assertThat(PhoneticIndexer.tokenize("", engine.snapshot(), allOpts)).isEmpty();
        assertThat(PhoneticIndexer.extractIndexTerms("", engine.snapshot(), allOpts)).isEmpty();

        // IndexSet coverage
        IndexSet set = new IndexSet();
        assertThat(set.isEmpty()).isTrue();
        set.set(0);
        set.set(3);
        set.set(-1);
        set.set(32);
        assertThat(set.isEmpty()).isFalse();
        assertThat(set.get(0)).isTrue();
        assertThat(set.get(3)).isTrue();
        assertThat(set.get(2)).isFalse();
        assertThat(set.get(-1)).isFalse();
        assertThat(set.get(32)).isFalse();
        IndexSet other = new IndexSet(1 << 5);
        set.merge(other);
        assertThat(set.get(5)).isTrue();
        IndexSet one = new IndexSet(1);
        one.merge(other);
        assertThat(one.value()).isEqualTo(1 << 5);
        IndexSet one2 = new IndexSet(1);
        one2.mergeBits(1 << 4);
        assertThat(one2.value()).isEqualTo(1 << 4);
        one2.mergeBits(1 << 6);
        assertThat(one2.get(4)).isTrue();
        assertThat(one2.get(6)).isTrue();
        assertThat(IndexSet.none().isEmpty()).isTrue();
    }

    @Test
    void fastPathOptimizationBranchCoverage() {
        // 1. PhonInSnapshot BMP fast path: q0 < 64 (digits/space), q0 >= 128 (Hanzi), surrogates
        PhonInEngine engine =
                PhonInEngine.create(
                        PhonInConfig.builder(PhoneticSpec.MANDARIN)
                                .abbrevPolicy(AbbrevPolicy.INITIALS)
                                .addFuzzy(FuzzyRules.ZH_Z)
                                .addFuzzy(FuzzyRules.ANG_AN)
                                .build());

        assertThat(engine.contains("ME 123 铁锭", "123")).isTrue();
        assertThat(engine.contains("ME 123 铁锭", "999")).isFalse();
        assertThat(engine.contains("铁锭 123", " 1")).isTrue();
        assertThat(engine.contains("重型装卸装置", "装卸")).isTrue();
        assertThat(engine.contains("重型装卸装置", "量子")).isFalse();

        String extCp = new String(Character.toChars(0x20000));
        String ext = extCp + "铁锭";
        assertThat(engine.contains(ext, "tie")).isTrue();
        assertThat(engine.contains(ext, "铁")).isTrue();
        assertThat(engine.contains("铁" + ext, "tie")).isTrue();
        assertThat(engine.contains("铁" + ext, "tieding")).isTrue();
        assertThat(engine.contains("铁" + ext, "tie" + extCp)).isTrue();
        assertThat(engine.begins(ext, extCp)).isTrue();
        assertThat(engine.matches(ext, extCp + "tieding")).isTrue();
        assertThat(engine.findFirst(ext, "tie")).isNotNull();
        assertThat(engine.findAll(ext, "tie")).hasSize(1);
        assertThat(engine.extractIndexTerms(ext, PhoneticTokenOptions.forInMemoryIndex()))
                .contains("tie", "ding");

        // 2. BucketIndex non-ASCII buckets + Zhuyin non-ASCII surface firsts
        PhonInEngine zhuyin =
                PhonInEngine.create(PhonInConfig.builder(PhoneticSpec.ZHUYIN).build());
        TreeSearcher<String> zyTree = zhuyin.newTreeSearcher(MatchMode.CONTAINS);
        for (int i = 0; i < 40; i++) {
            String s = new String(Character.toChars(0x4E00 + i * 17)) + "中";
            zyTree.put(s, "z" + i);
        }
        zyTree.put("中国", "cn");
        assertThat(zyTree.search("ㄓㄨㄥ")).contains("cn");
        assertThat(zyTree.search("中")).contains("cn");
        assertThat(zyTree.search("不存在")).isEmpty();

        // 3. TreeSearcher high-fanout NMap with Hanzi query, ASCII miss, and hot reload rebuild
        TreeSearcher<String> cnTree = engine.newTreeSearcher(MatchMode.CONTAINS);
        for (int i = 0; i < 60; i++) {
            cnTree.put(new String(Character.toChars(0x4E00 + i * 19)) + "铁锭", "i" + i);
        }
        cnTree.put("重型装卸装置", "heavy");
        assertThat(cnTree.search("装卸")).contains("heavy");
        assertThat(cnTree.search("qqqqq")).isEmpty();
        assertThat(cnTree.search("z")).contains("heavy");
        engine.reloadConfig(b -> b.addFuzzy(FuzzyRules.SH_S));
        assertThat(cnTree.search("zuanxie")).contains("heavy");

        // 4. PhoneticIndexer.extractIndexTerms non-standard options + Shuangpin + polyphone DFS
        PhonInEngine spEngine =
                PhonInEngine.create(
                        PhonInConfig.builder(PhoneticSpec.MANDARIN)
                                .keyboard(ShuangpinKeyboard.flypy())
                                .addFuzzy(FuzzyRules.ZH_Z)
                                .addFuzzy(FuzzyRules.ANG_AN)
                                .build());
        PhoneticTokenOptions customOpts =
                PhoneticTokenOptions.builder()
                        .emitOriginal(true)
                        .emitFullPinyin(true)
                        .emitJoinedPinyin(true)
                        .emitInitials(true)
                        .emitSyllablePrefixes(true)
                        .emitShuangpin(true)
                        .emitFuzzyCanonical(true)
                        .emitFuzzyExpanded(true)
                        .lowercaseOriginal(true)
                        .maxPolyphoneExpansion(4)
                        .maxJoinedRunLength(16)
                        .build();
        assertThat(spEngine.extractIndexTerms("重行长短 ME", customOpts))
                .contains("me", "zhong", "zho", "hang", "xing", "chang", "zhang");
        assertThat(spEngine.extractIndexTerms("重行长短", PhoneticTokenOptions.forInMemoryIndex()))
                .contains("zhong", "hang", "xing");
        assertThat(spEngine.tokenize("重行长短", PhoneticTokenOptions.forLuceneIndex())).isNotEmpty();
    }
}
