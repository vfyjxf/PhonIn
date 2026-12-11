package dev.vfyjxf.phonin.lucene;

import static org.assertj.core.api.Assertions.assertThat;

import dev.vfyjxf.phonin.AbbrevPolicy;
import dev.vfyjxf.phonin.PhonInConfig;
import dev.vfyjxf.phonin.PhonInEngine;
import dev.vfyjxf.phonin.PhoneticSpec;
import dev.vfyjxf.phonin.fuzzy.FuzzyRules;
import dev.vfyjxf.phonin.index.PhoneticTokenOptions;
import dev.vfyjxf.phonin.lucene.shadow.ClassFileRemapper;
import dev.vfyjxf.phonin.lucene.shadow.RelocatedLuceneBridge;
import dev.vfyjxf.phonin.mandarin.MandarinConfigs;
import dev.vfyjxf.phonin.mandarin.ShuangpinKeyboard;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.apache.lucene.analysis.Analyzer;
import org.apache.lucene.analysis.TokenStream;
import org.apache.lucene.analysis.standard.StandardTokenizer;
import org.apache.lucene.analysis.tokenattributes.CharTermAttribute;
import org.apache.lucene.analysis.tokenattributes.OffsetAttribute;
import org.apache.lucene.document.Document;
import org.apache.lucene.document.Field;
import org.apache.lucene.document.TextField;
import org.apache.lucene.index.DirectoryReader;
import org.apache.lucene.index.IndexWriter;
import org.apache.lucene.index.IndexWriterConfig;
import org.apache.lucene.search.IndexSearcher;
import org.apache.lucene.search.Query;
import org.apache.lucene.search.ScoreDoc;
import org.apache.lucene.search.TopDocs;
import org.apache.lucene.search.uhighlight.UnifiedHighlighter;
import org.apache.lucene.store.ByteBuffersDirectory;
import org.apache.lucene.store.Directory;
import org.junit.jupiter.api.Test;

class PhonInLuceneTest {

    @Test
    void ae2GuideMeStyleSearchWithPinyinInitialsFuzzyShuangpinAndHighlight() throws Exception {
        PhonInEngine engine = PhonInEngine.create(MandarinConfigs.jecDefaults());
        PhonInAnalyzer analyzer = new PhonInAnalyzer(engine);
        PhonInQueryBuilder qb = new PhonInQueryBuilder(engine);

        try (Directory dir = new ByteBuffersDirectory()) {
            try (IndexWriter writer = new IndexWriter(dir, new IndexWriterConfig(analyzer))) {
                addPage(writer, "ME 驱动器", "ME Drive 用于存放 ME 存储元件并提供网络存储容量。");
                addPage(writer, "充能赛特斯石英晶体", "将赛特斯石英晶体放入充能器即可获得充能赛特斯石英晶体。");
                addPage(writer, "分子装配室", "配合样板供应器执行合成配方，支持加速卡。");
                addPage(writer, "重型装卸装置", "用于高速装卸流体与物品的辅助设备。");
            }

            try (DirectoryReader reader = DirectoryReader.open(dir)) {
                IndexSearcher searcher = new IndexSearcher(reader);
                String[] fields = {"title", "body"};
                float[] boosts = {3.0f, 1.0f};

                // Mixed English + initials ("me qdq" -> ME 驱动器)
                assertThat(searchTitles(searcher, qb.build(fields, boosts, "me qdq")))
                        .containsExactly("ME 驱动器");

                // Full pinyin ("chongneng" -> 充能赛特斯石英晶体)
                assertThat(searchTitles(searcher, qb.build(fields, boosts, "chongneng")))
                        .contains("充能赛特斯石英晶体");

                // Initials ("fzzps" -> 分子装配室)
                assertThat(searchTitles(searcher, qb.build(fields, boosts, "fzzps")))
                        .containsExactly("分子装配室");

                // Prefix typing ("qudon" -> 驱动器)
                assertThat(searchTitles(searcher, qb.build(fields, boosts, "qudon")))
                        .containsExactly("ME 驱动器");

                // Compound fuzzy canonical query ("zuanxie" -> 装卸 with zh<->z + ang<->an!)
                Query fuzzyQuery = qb.build(fields, boosts, "zuanxie");
                assertThat(searchTitles(searcher, fuzzyQuery)).containsExactly("重型装卸装置");

                // UnifiedHighlighter produces clean snippet with exact offsets
                UnifiedHighlighter highlighter =
                        UnifiedHighlighter.builder(searcher, analyzer).build();
                TopDocs topDocs = searcher.search(fuzzyQuery, 5);
                String[] frags = highlighter.highlight("title", fuzzyQuery, topDocs);
                assertThat(frags).isNotEmpty();
                assertThat(frags[0]).contains("装卸");
            }
        }
    }

    @Test
    void tokenFilterWrapsStandardTokenizerWithExactOffsetsAndHotReload() throws Exception {
        PhonInEngine engine = PhonInEngine.create(PhonInConfig.mandarinQuanpin());

        Analyzer custom =
                new Analyzer() {
                    @Override
                    protected TokenStreamComponents createComponents(String fieldName) {
                        StandardTokenizer src = new StandardTokenizer();
                        return new TokenStreamComponents(
                                src,
                                new PhonInTokenFilter(
                                        src, engine, PhoneticTokenOptions.forLuceneIndex()));
                    }
                };

        // Before hot reload: no shuangpin
        List<String> before = collectTerms(custom, "铁锭");
        assertThat(before).contains("铁", "tie", "锭", "ding");
        assertThat(before).doesNotContain("tp");

        // Hot-reload to Xiaohe shuangpin without recreating Analyzer!
        engine.reloadConfig(
                PhonInConfig.builder(PhoneticSpec.MANDARIN)
                        .keyboard(ShuangpinKeyboard.flypy())
                        .abbrevPolicy(AbbrevPolicy.INITIALS)
                        .addFuzzy(FuzzyRules.ING_IN)
                        .build());

        List<String> after = collectTerms(custom, "铁锭");
        assertThat(after).contains("tp", "dk", "din"); // flypy: tie->tp, ding->dk, fuzzy: din
        custom.close();
    }

    @Test
    void relocatedLuceneBridgeWorksAgainstGuideMeShadowedLucene() throws Exception {
        // Test against the REAL GuideME shaded Lucene JAR if present in local Gradle cache, or
        // verify ClassFileRemapper against an isolated synthetic relocated prefix!
        Path guideMeJar = findLocalGuideMeJar();
        if (guideMeJar != null) {
            try (URLClassLoader guideMeLoader =
                    new URLClassLoader(
                            new URL[] {guideMeJar.toUri().toURL()},
                            ClassLoader.getPlatformClassLoader())) {
                verifyRelocatedLuceneEndToEnd("guideme.internal.shaded.lucene", guideMeLoader);
            }
        } else {
            // Verify ClassFileRemapper rewrites constant pool UTF-8 prefixes cleanly even without
            // the external GuideME JAR on disk.
            String res = "dev/vfyjxf/phonin/lucene/PhonInAnalyzer.class";
            try (InputStream in = PhonInAnalyzer.class.getClassLoader().getResourceAsStream(res)) {
                assertThat(in).isNotNull();
                byte[] original = in.readAllBytes();
                byte[] remapped =
                        ClassFileRemapper.remap(
                                original,
                                Map.of("org/apache/lucene/", "guideme/internal/shaded/lucene/"));
                String rawText = new String(remapped, StandardCharsets.ISO_8859_1);
                assertThat(rawText).contains("guideme/internal/shaded/lucene/analysis/Analyzer");
                assertThat(rawText).doesNotContain("org/apache/lucene/");
            }
        }
    }

    private void verifyRelocatedLuceneEndToEnd(String prefix, ClassLoader hostLoader)
            throws Exception {
        PhonInEngine engine = PhonInEngine.create(MandarinConfigs.jecDefaults());
        RelocatedLuceneBridge bridge = RelocatedLuceneBridge.forPrefix(prefix, hostLoader);

        Object analyzer = bridge.newAnalyzer(engine);
        Class<?> analyzerClass = hostLoader.loadClass(prefix + ".analysis.Analyzer");
        assertThat(analyzerClass.isInstance(analyzer)).isTrue();

        // Use GuideME's real IndexSchema field names (title_zh / text_zh)
        Class<?> schemaClass = hostLoader.loadClass("guideme.internal.search.IndexSchema");
        Method getTitleField = schemaClass.getDeclaredMethod("getTitleField", String.class);
        Method getTextField = schemaClass.getDeclaredMethod("getTextField", String.class);
        getTitleField.setAccessible(true);
        getTextField.setAccessible(true);
        String titleField = (String) getTitleField.invoke(null, "zh");
        String textField = (String) getTextField.invoke(null, "zh");

        // Build a real shaded ByteBuffersDirectory + IndexWriter + IndexSearcher
        Class<?> dirClass = hostLoader.loadClass(prefix + ".store.Directory");
        Class<?> bbDirClass = hostLoader.loadClass(prefix + ".store.ByteBuffersDirectory");
        Object dir = bbDirClass.getDeclaredConstructor().newInstance();

        Class<?> iwcClass = hostLoader.loadClass(prefix + ".index.IndexWriterConfig");
        Object iwc = iwcClass.getDeclaredConstructor(analyzerClass).newInstance(analyzer);

        Class<?> iwClass = hostLoader.loadClass(prefix + ".index.IndexWriter");
        Object writer = iwClass.getDeclaredConstructor(dirClass, iwcClass).newInstance(dir, iwc);

        Class<?> docClass = hostLoader.loadClass(prefix + ".document.Document");
        Class<?> textFieldClass = hostLoader.loadClass(prefix + ".document.TextField");
        Class<?> storeEnum = hostLoader.loadClass(prefix + ".document.Field$Store");
        Object storeYes = Enum.valueOf(storeEnum.asSubclass(Enum.class), "YES");
        Class<?> indexableFieldClass = hostLoader.loadClass(prefix + ".index.IndexableField");
        Constructor<?> tfCtor =
                textFieldClass.getDeclaredConstructor(String.class, String.class, storeEnum);
        Method addField = docClass.getMethod("add", indexableFieldClass);
        Method addDoc = iwClass.getMethod("addDocument", Iterable.class);

        String[][] pages = {
            {"ME 驱动器", "ME Drive 用于存放 ME 存储元件并提供网络存储容量。"},
            {"充能赛特斯石英晶体", "将赛特斯石英晶体放入充能器即可获得充能赛特斯石英晶体。"},
            {"分子装配室", "配合样板供应器执行合成配方，支持加速卡。"},
            {"重型装卸装置", "用于高速装卸流体与物品的辅助设备。"}
        };
        for (String[] page : pages) {
            Object doc = docClass.getDeclaredConstructor().newInstance();
            addField.invoke(doc, tfCtor.newInstance(titleField, page[0], storeYes));
            addField.invoke(doc, tfCtor.newInstance(textField, page[1], storeYes));
            addDoc.invoke(writer, doc);
        }

        // Hot-reload to Xiaohe shuangpin without recreating the relocated Analyzer!
        engine.reloadConfig(
                PhonInConfig.builder(PhoneticSpec.MANDARIN)
                        .keyboard(ShuangpinKeyboard.flypy())
                        .abbrevPolicy(AbbrevPolicy.INITIALS)
                        .addFuzzy(FuzzyRules.ZH_Z)
                        .addFuzzy(FuzzyRules.ANG_AN)
                        .build());
        Object shuangpinDoc = docClass.getDeclaredConstructor().newInstance();
        addField.invoke(shuangpinDoc, tfCtor.newInstance(titleField, "铁锭", storeYes));
        addField.invoke(shuangpinDoc, tfCtor.newInstance(textField, "由铁矿石熔炼而成的铁锭。", storeYes));
        addDoc.invoke(writer, shuangpinDoc);
        iwClass.getMethod("close").invoke(writer);

        Class<?> drClass = hostLoader.loadClass(prefix + ".index.DirectoryReader");
        Object reader = drClass.getMethod("open", dirClass).invoke(null, dir);
        Class<?> irClass = hostLoader.loadClass(prefix + ".index.IndexReader");
        Class<?> isClass = hostLoader.loadClass(prefix + ".search.IndexSearcher");
        Object searcher = isClass.getDeclaredConstructor(irClass).newInstance(reader);
        Class<?> queryClass = hostLoader.loadClass(prefix + ".search.Query");
        Method searchMethod = isClass.getMethod("search", queryClass, int.class);
        Object storedFields = irClass.getMethod("storedFields").invoke(reader);
        Method storedDoc = storedFields.getClass().getMethod("document", int.class);
        Method getFieldVal = docClass.getMethod("get", String.class);

        // 1. Test GuideME's REAL GuideQueryParser.parse(...) directly with PhonInAnalyzer
        //    (including uppercase prefix queries relying on PhonInAnalyzer.normalize!)
        Class<?> gqpClass = hostLoader.loadClass("guideme.internal.search.GuideQueryParser");
        Method gqpParse =
                gqpClass.getMethod("parse", String.class, analyzerClass, Collection.class);
        List<String> langs = Collections.singletonList("zh");

        Object qPrefix = gqpParse.invoke(null, "QUdon", analyzer, langs);
        assertThat(
                        relocatedTitles(
                                searchMethod,
                                searcher,
                                storedFields,
                                storedDoc,
                                getFieldVal,
                                titleField,
                                qPrefix))
                .contains("ME 驱动器");

        Object qInitials = gqpParse.invoke(null, "FZZPS", analyzer, langs);
        assertThat(
                        relocatedTitles(
                                searchMethod,
                                searcher,
                                storedFields,
                                storedDoc,
                                getFieldVal,
                                titleField,
                                qInitials))
                .contains("分子装配室");

        Object qShuangpin = gqpParse.invoke(null, "tpdk", analyzer, langs);
        assertThat(
                        relocatedTitles(
                                searchMethod,
                                searcher,
                                storedFields,
                                storedDoc,
                                getFieldVal,
                                titleField,
                                qShuangpin))
                .contains("铁锭");

        // 2. Hot-reload back to Quanpin + fuzzy and test RelocatedLuceneBridge.buildQuery
        //    for substring pinyin + compound fuzzy
        engine.reloadConfig(MandarinConfigs.jecDefaults());
        String[] fields = {titleField, textField};
        float[] boosts = {3.0f, 1.0f};
        Object qFuzzy = bridge.buildQuery(engine, true, fields, boosts, "zuanxie");
        assertThat(
                        relocatedTitles(
                                searchMethod,
                                searcher,
                                storedFields,
                                storedDoc,
                                getFieldVal,
                                titleField,
                                qFuzzy))
                .containsExactly("重型装卸装置");

        Object qSubstring = bridge.buildQuery(engine, true, fields, boosts, "saitesi");
        assertThat(
                        relocatedTitles(
                                searchMethod,
                                searcher,
                                storedFields,
                                storedDoc,
                                getFieldVal,
                                titleField,
                                qSubstring))
                .containsExactly("充能赛特斯石英晶体");

        // 3. Test GuideME's REAL classic Highlighter + QueryScorer + SimpleHTMLFormatter
        Class<?> fmtClass = hostLoader.loadClass(prefix + ".search.highlight.SimpleHTMLFormatter");
        Class<?> fmtIface = hostLoader.loadClass(prefix + ".search.highlight.Formatter");
        Class<?> scorerClass = hostLoader.loadClass(prefix + ".search.highlight.QueryScorer");
        Class<?> scorerIface = hostLoader.loadClass(prefix + ".search.highlight.Scorer");
        Class<?> hlClass = hostLoader.loadClass(prefix + ".search.highlight.Highlighter");

        Object formatter =
                fmtClass.getDeclaredConstructor(String.class, String.class)
                        .newInstance("<b>", "</b>");
        Object scorer = scorerClass.getDeclaredConstructor(queryClass).newInstance(qFuzzy);
        Object highlighter =
                hlClass.getDeclaredConstructor(fmtIface, scorerIface)
                        .newInstance(formatter, scorer);
        Method getBestFragment =
                hlClass.getMethod("getBestFragment", analyzerClass, String.class, String.class);
        String fragment =
                (String) getBestFragment.invoke(highlighter, analyzer, titleField, "重型装卸装置");
        assertThat(fragment).isNotNull().contains("<b>").contains("装");

        irClass.getMethod("close").invoke(reader);
        dirClass.getMethod("close").invoke(dir);
    }

    private static List<String> relocatedTitles(
            Method searchMethod,
            Object searcher,
            Object storedFields,
            Method storedDoc,
            Method getFieldVal,
            String titleField,
            Object query)
            throws Exception {
        Object topDocs = searchMethod.invoke(searcher, query, 5);
        Object[] scoreDocs = (Object[]) topDocs.getClass().getField("scoreDocs").get(topDocs);
        List<String> titles = new ArrayList<>(scoreDocs.length);
        for (Object sd : scoreDocs) {
            int docId = sd.getClass().getField("doc").getInt(sd);
            Object doc = storedDoc.invoke(storedFields, docId);
            titles.add((String) getFieldVal.invoke(doc, titleField));
        }
        return titles;
    }

    private static Path findLocalGuideMeJar() {
        String gradleHome = System.getenv("GRADLE_USER_HOME");
        if (gradleHome == null || gradleHome.isEmpty()) {
            gradleHome = System.getProperty("user.home") + "/.gradle";
        }
        Path root =
                Paths.get(
                        gradleHome,
                        "caches",
                        "modules-2",
                        "files-2.1",
                        "org.appliedenergistics",
                        "guideme");
        if (!Files.isDirectory(root)) {
            return null;
        }
        try (Stream<Path> walk = Files.walk(root, 4)) {
            return walk.filter(
                            p ->
                                    p.getFileName().toString().endsWith(".jar")
                                            && !p.getFileName().toString().endsWith("-sources.jar"))
                    .findFirst()
                    .orElse(null);
        } catch (IOException e) {
            return null;
        }
    }

    private static void addPage(IndexWriter writer, String title, String body) throws IOException {
        Document doc = new Document();
        doc.add(new TextField("title", title, Field.Store.YES));
        doc.add(new TextField("body", body, Field.Store.YES));
        writer.addDocument(doc);
    }

    private static List<String> searchTitles(IndexSearcher searcher, Query query)
            throws IOException {
        TopDocs topDocs = searcher.search(query, 10);
        List<String> titles = new ArrayList<>();
        for (ScoreDoc sd : topDocs.scoreDocs) {
            titles.add(searcher.storedFields().document(sd.doc).get("title"));
        }
        return titles;
    }

    private static List<String> collectTerms(Analyzer analyzer, String text) throws IOException {
        List<String> out = new ArrayList<>();
        try (TokenStream ts = analyzer.tokenStream("f", text)) {
            CharTermAttribute term = ts.addAttribute(CharTermAttribute.class);
            OffsetAttribute offset = ts.addAttribute(OffsetAttribute.class);
            ts.reset();
            int lastStart = 0;
            while (ts.incrementToken()) {
                assertThat(offset.startOffset()).isGreaterThanOrEqualTo(lastStart);
                lastStart = offset.startOffset();
                out.add(term.toString());
            }
            ts.end();
        }
        return Collections.unmodifiableList(out);
    }
}
