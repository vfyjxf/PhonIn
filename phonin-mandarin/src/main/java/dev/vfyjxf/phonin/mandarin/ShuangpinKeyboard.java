package dev.vfyjxf.phonin.mandarin;

import dev.vfyjxf.phonin.Keyboard;
import dev.vfyjxf.phonin.util.Resources;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Mandarin shuangpin (双拼) {@link Keyboard} supporting all 8 mainstream / JEC schemes:
 *
 * <ul>
 *   <li>{@code flypy} (小鹤双拼)
 *   <li>{@code zrm} (自然码)
 *   <li>{@code mspy} (微软双拼)
 *   <li>{@code pyjj} (拼音加加)
 *   <li>{@code abc} (智能 ABC)
 *   <li>{@code sogou} (搜狗双拼)
 *   <li>{@code guobiao} (国标双拼)
 *   <li>{@code ziguang} (紫光双拼)
 * </ul>
 *
 * <p>Classpath {@code phonin/keymaps/shuangpin-<scheme>.tsv} tables are loaded when present;
 * built-in algebraic definitions cover {@code sogou}, {@code guobiao}, and {@code ziguang} (and any
 * syllable not in a TSV).
 */
public final class ShuangpinKeyboard implements Keyboard {

    private static final String BASE = "phonin/keymaps/shuangpin-";
    private static final Map<String, ShuangpinKeyboard> CACHE = new ConcurrentHashMap<>();

    private final String scheme;
    private final Map<String, String> table;
    private final Algebra algebra;

    private ShuangpinKeyboard(String scheme, Map<String, String> table, Algebra algebra) {
        this.scheme = scheme;
        this.table = table;
        this.algebra = algebra;
    }

    public static ShuangpinKeyboard flypy() {
        return of("flypy");
    }

    public static ShuangpinKeyboard zrm() {
        return of("zrm");
    }

    public static ShuangpinKeyboard mspy() {
        return of("mspy");
    }

    public static ShuangpinKeyboard pyjj() {
        return of("pyjj");
    }

    public static ShuangpinKeyboard abc() {
        return of("abc");
    }

    public static ShuangpinKeyboard sogou() {
        return of("sogou");
    }

    public static ShuangpinKeyboard guobiao() {
        return of("guobiao");
    }

    public static ShuangpinKeyboard ziguang() {
        return of("ziguang");
    }

    /**
     * Load (and cache) the shuangpin keyboard for {@code scheme}.
     */
    public static ShuangpinKeyboard of(String scheme) {
        Objects.requireNonNull(scheme, "scheme");
        String key = scheme.toLowerCase(Locale.ROOT);
        ShuangpinKeyboard cached = CACHE.get(key);
        if (cached != null) {
            return cached;
        }
        Map<String, String> tsv = tryLoadTsv(key);
        Algebra alg = builtinAlgebra(key);
        if (tsv == null && alg == null) {
            throw new IllegalArgumentException("Unknown shuangpin scheme: " + scheme);
        }
        ShuangpinKeyboard created =
                new ShuangpinKeyboard(
                        key, tsv == null ? Collections.<String, String>emptyMap() : tsv, alg);
        ShuangpinKeyboard prior = CACHE.putIfAbsent(key, created);
        return prior != null ? prior : created;
    }

    @Override
    public String id() {
        return "shuangpin:" + scheme;
    }

    @Override
    public boolean isIdentity() {
        return false;
    }

    @Override
    public String encode(String tonelessSyllable) {
        if (tonelessSyllable == null || tonelessSyllable.isEmpty()) {
            return null;
        }
        String mapped = table.get(tonelessSyllable);
        if (mapped != null) {
            return mapped;
        }
        return algebra != null ? algebra.encode(tonelessSyllable) : null;
    }

    @Override
    public String[] encodeAll(String tonelessSyllable) {
        String primary = encode(tonelessSyllable);
        if (primary == null || primary.isEmpty()) {
            return new String[0];
        }
        String[] extras = zeroInitialExtras(scheme, tonelessSyllable);
        if (extras == null || extras.length == 0) {
            return new String[] {primary};
        }
        String[] combined = new String[1 + extras.length];
        int count = 0;
        combined[count++] = primary;
        for (String extra : extras) {
            boolean dup = false;
            for (int i = 0; i < count; i++) {
                if (combined[i].equals(extra)) {
                    dup = true;
                    break;
                }
            }
            if (!dup) {
                combined[count++] = extra;
            }
        }
        return count == combined.length ? combined : Arrays.copyOf(combined, count);
    }

    private static String[] zeroInitialExtras(String scheme, String syl) {
        if ("zrm".equals(scheme)) {
            switch (syl) {
                case "a":
                    return new String[] {"oa"};
                case "ai":
                    return new String[] {"ol", "ai"};
                case "an":
                    return new String[] {"oj", "an"};
                case "ang":
                    return new String[] {"oh"};
                case "ao":
                    return new String[] {"ok", "ao"};
                case "e":
                    return new String[] {"oe"};
                case "ei":
                    return new String[] {"oz", "ei"};
                case "en":
                    return new String[] {"of", "en"};
                case "eng":
                    return new String[] {"og"};
                case "er":
                    return new String[] {"or"};
                case "ou":
                    return new String[] {"ou"};
                default:
                    return null;
            }
        }
        if ("flypy".equals(scheme)) {
            switch (syl) {
                case "ai":
                case "an":
                case "ao":
                case "ei":
                case "en":
                case "ou":
                    return new String[] {syl};
                default:
                    return null;
            }
        }
        return null;
    }

    @Override
    public String normalizeQuery(String query) {
        return Keyboard.normalizeLatin(query);
    }

    public String scheme() {
        return scheme;
    }

    private static Map<String, String> tryLoadTsv(String scheme) {
        String path = BASE + scheme + ".tsv";
        try (InputStream in = Resources.open(ShuangpinKeyboard.class, path)) {
            if (in == null) {
                return null;
            }
            Map<String, String> map = new HashMap<>(512);
            try (BufferedReader r =
                    new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
                String line;
                while ((line = r.readLine()) != null) {
                    if (line.isEmpty() || line.charAt(0) == '#') {
                        continue;
                    }
                    String[] c = line.split("\t", -1);
                    if (c.length < 2) {
                        continue;
                    }
                    String syl = c[0].trim();
                    String code = c[1].trim();
                    if (!syl.isEmpty() && !code.isEmpty()) {
                        map.put(syl, code);
                    }
                }
            }
            return Collections.unmodifiableMap(map);
        } catch (IOException e) {
            throw new IllegalStateException("Failed to load shuangpin keymap: " + scheme, e);
        }
    }

    //region algebraic definitions for sogou / guobiao / ziguang (matching PinIn / RIME tables)

    private static Algebra builtinAlgebra(String scheme) {
        switch (scheme) {
            case "sogou":
            case "sougou":
                return SOGOU;
            case "guobiao":
                return GUOBIAO;
            case "ziguang":
                return ZIGUANG;
            default:
                return null;
        }
    }

    private static final Algebra SOGOU =
            Algebra.builder()
                    .zeroPrefix("o")
                    .initial("zh", "v")
                    .initial("ch", "i")
                    .initial("sh", "u")
                    .finals(
                            "iu", "q", "ia", "w", "ua", "w", "er", "r", "uan", "r", "ue", "t", "ve",
                            "t", "uai", "y", "ing", "y", "uo", "o", "un", "p", "iong", "s", "ong",
                            "s", "iang", "d", "uang", "d", "en", "f", "eng", "g", "ang", "h", "an",
                            "j", "ao", "k", "ai", "l", "ei", "z", "ie", "x", "iao", "c", "ui", "v",
                            "ou", "b", "in", "n", "ian", "m")
                    .build();

    private static final Algebra GUOBIAO =
            Algebra.builder()
                    .zeroPrefix("o")
                    .initial("zh", "v")
                    .initial("ch", "i")
                    .initial("sh", "u")
                    .finals(
                            "iu", "q", "ia", "w", "ua", "w", "uan", "r", "er", "r", "ue", "t", "ve",
                            "t", "uai", "y", "ing", "y", "uo", "o", "un", "p", "iong", "s", "ong",
                            "s", "iang", "d", "uang", "d", "en", "f", "eng", "g", "ang", "h", "an",
                            "j", "ao", "k", "ai", "l", "ei", "z", "ie", "x", "iao", "c", "ui", "v",
                            "ou", "b", "in", "n", "ian", "m")
                    .build();

    private static final Algebra ZIGUANG =
            Algebra.builder()
                    .zeroPrefix("o")
                    .initial("zh", "u")
                    .initial("ch", "a")
                    .initial("sh", "i")
                    .finals(
                            "ao", "q", "en", "w", "an", "r", "eng", "t", "in", "y", "uai", "y",
                            "uo", "o", "ai", "p", "ang", "s", "ie", "d", "ian", "f", "iang", "g",
                            "uang", "g", "ong", "h", "iong", "h", "er", "j", "iu", "j", "ei", "k",
                            "uan", "l", "ou", "z", "ia", "x", "ua", "x", "ing", "b", "ui", "n",
                            "ue", "n", "ve", "n", "un", "m", "iao", "b")
                    .build();

    private static final class Algebra {
        private final String zeroPrefix;
        private final Map<String, String> initials;
        private final Map<String, String> finals;

        private Algebra(
                String zeroPrefix, Map<String, String> initials, Map<String, String> finals) {
            this.zeroPrefix = zeroPrefix;
            this.initials = initials;
            this.finals = finals;
        }

        String encode(String syl) {
            // Normalize j/q/x/y + ue -> ve for final lookup
            String init;
            String fin;
            if (syl.startsWith("zh") || syl.startsWith("ch") || syl.startsWith("sh")) {
                init = syl.substring(0, 2);
                fin = syl.substring(2);
            } else if ("bpmfdtnlgkhjqxrzcsyw".indexOf(syl.charAt(0)) >= 0) {
                init = syl.substring(0, 1);
                fin = syl.substring(1);
            } else {
                // Zero-initial syllable (a, ai, an, ang, ao, e, ei, en, eng, er, o, ou)
                if (syl.length() == 1) {
                    return zeroPrefix + syl;
                }
                String mappedFin = finals.get(syl);
                return mappedFin != null ? zeroPrefix + mappedFin : syl;
            }
            if (fin.isEmpty()) {
                return syl;
            }
            String mappedInit = initials.getOrDefault(init, init);
            String mappedFin = finals.getOrDefault(fin, fin);
            return mappedInit + mappedFin;
        }

        static Builder builder() {
            return new Builder();
        }

        static final class Builder {
            private String zeroPrefix = "o";
            private final Map<String, String> initials = new HashMap<>();
            private final Map<String, String> finals = new HashMap<>();

            Builder zeroPrefix(String prefix) {
                this.zeroPrefix = prefix;
                return this;
            }

            Builder initial(String pinyin, String key) {
                initials.put(pinyin, key);
                return this;
            }

            Builder finals(String... pairs) {
                for (int i = 0; i + 1 < pairs.length; i += 2) {
                    finals.put(pairs[i], pairs[i + 1]);
                }
                return this;
            }

            Algebra build() {
                return new Algebra(zeroPrefix, initials, finals);
            }
        }
    }

    //endregion

    @Override
    public boolean equals(Object o) {
        return (this == o)
                || (o instanceof ShuangpinKeyboard
                        && scheme.equals(((ShuangpinKeyboard) o).scheme));
    }

    @Override
    public int hashCode() {
        return scheme.hashCode();
    }

    @Override
    public String toString() {
        return id();
    }
}
