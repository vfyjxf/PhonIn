package dev.vfyjxf.phonin.lucene.shadow;

import dev.vfyjxf.phonin.PhonInEngine;
import dev.vfyjxf.phonin.index.PhoneticTokenOptions;
import java.io.IOException;
import java.io.InputStream;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Runtime bridge enabling {@code phonin-lucene} to operate natively against <em>already-shaded</em>
 * Lucene packages inside third-party mods (such as Applied Energistics 2's GuideME, which relocates
 * {@code org.apache.lucene} to {@code guideme.internal.shaded.lucene}).
 *
 * <p>How it works:
 *
 * <ol>
 *   <li>Reads the standard {@code phonin-lucene} {@code .class} resources from this JAR.
 *   <li>Rewrites {@code org/apache/lucene/} references in the constant pool to the target mod's
 *       relocated package via {@link ClassFileRemapper} (pure JDK, zero ASM dependency).
 *   <li>Defines the remapped classes inside a cached child {@link ClassLoader} delegating Lucene
 *       classes to the host mod's classloader and {@code phonin-core} classes to PhonIn's
 *       classloader.
 * </ol>
 *
 * <p>The returned {@code Analyzer}, {@code TokenFilter}, and {@code Query} objects are genuine
 * subclasses of the host mod's shaded Lucene classes and run at full native JVM speed.
 */
public final class RelocatedLuceneBridge {

    private static final String STANDARD_LUCENE_INTERNAL = "org/apache/lucene/";
    private static final String PHONIN_LUCENE_INTERNAL = "dev/vfyjxf/phonin/lucene/";

    private static final List<String> BRIDGE_CLASSES =
            Collections.unmodifiableList(
                    Arrays.asList(
                            "PhonInTokenizer",
                            "PhonInTokenFilter",
                            "PhonInAnalyzer",
                            "PhonInAnalyzer$LowerCaseTokenFilter",
                            "PhonInQueryBuilder",
                            "PhonInQueryBuilder$QueryTerm"));

    private static final ConcurrentHashMap<CacheKey, RelocatedLuceneBridge> CACHE =
            new ConcurrentHashMap<>();

    private final String lucenePackagePrefix;
    private final String relocatedPackageDot;
    private final ClassLoader bridgeClassLoader;

    private final MethodHandle newAnalyzerHandle;
    private final MethodHandle newTokenFilterHandle;
    private final MethodHandle newQueryBuilderHandle;
    private final MethodHandle buildSingleFieldHandle;
    private final MethodHandle buildMultiFieldHandle;

    private RelocatedLuceneBridge(
            String lucenePackagePrefix, String relocatedPackageDot, ClassLoader bridgeClassLoader)
            throws ReflectiveOperationException {
        this.lucenePackagePrefix = lucenePackagePrefix;
        this.relocatedPackageDot = relocatedPackageDot;
        this.bridgeClassLoader = bridgeClassLoader;

        MethodHandles.Lookup lookup = MethodHandles.publicLookup();
        Class<?> analyzerClass =
                bridgeClassLoader.loadClass(relocatedPackageDot + ".PhonInAnalyzer");
        Class<?> filterClass =
                bridgeClassLoader.loadClass(relocatedPackageDot + ".PhonInTokenFilter");
        Class<?> qbClass = bridgeClassLoader.loadClass(relocatedPackageDot + ".PhonInQueryBuilder");
        Class<?> tokenStreamClass =
                bridgeClassLoader.loadClass(lucenePackagePrefix + ".analysis.TokenStream");
        Class<?> queryClass = bridgeClassLoader.loadClass(lucenePackagePrefix + ".search.Query");

        this.newAnalyzerHandle =
                lookup.findConstructor(
                        analyzerClass,
                        MethodType.methodType(
                                void.class, PhonInEngine.class, PhoneticTokenOptions.class));
        this.newTokenFilterHandle =
                lookup.findConstructor(
                        filterClass,
                        MethodType.methodType(
                                void.class,
                                tokenStreamClass,
                                PhonInEngine.class,
                                PhoneticTokenOptions.class));
        this.newQueryBuilderHandle =
                lookup.findConstructor(
                        qbClass,
                        MethodType.methodType(void.class, PhonInEngine.class, boolean.class));
        this.buildSingleFieldHandle =
                lookup.findVirtual(
                        qbClass,
                        "build",
                        MethodType.methodType(queryClass, String.class, String.class));
        this.buildMultiFieldHandle =
                lookup.findVirtual(
                        qbClass,
                        "build",
                        MethodType.methodType(
                                queryClass, String[].class, float[].class, String.class));
    }

    /**
     * Obtain (or build and cache) a bridge targeting the relocated Lucene package {@code
     * lucenePackagePrefix} (e.g. {@code "guideme.internal.shaded.lucene"}) loaded by {@code
     * hostClassLoader}.
     */
    public static RelocatedLuceneBridge forPrefix(
            String lucenePackagePrefix, ClassLoader hostClassLoader) {
        Objects.requireNonNull(lucenePackagePrefix, "lucenePackagePrefix");
        Objects.requireNonNull(hostClassLoader, "hostClassLoader");
        String cleanPrefix = stripTrailingDot(lucenePackagePrefix.trim());
        CacheKey key = new CacheKey(cleanPrefix, hostClassLoader);
        return CACHE.computeIfAbsent(key, RelocatedLuceneBridge::create);
    }

    /**
     * Convenience factory for Applied Energistics 2's GuideME ({@code
     * guideme.internal.shaded.lucene}).
     */
    public static RelocatedLuceneBridge forGuideMe(ClassLoader guideMeClassLoader) {
        return forPrefix("guideme.internal.shaded.lucene", guideMeClassLoader);
    }

    public String lucenePackagePrefix() {
        return lucenePackagePrefix;
    }

    public ClassLoader bridgeClassLoader() {
        return bridgeClassLoader;
    }

    /**
     * Create a genuine {@code <lucenePackagePrefix>.analysis.Analyzer} instance bound to {@code
     * engine}.
     */
    public Object newAnalyzer(PhonInEngine engine, PhoneticTokenOptions options) {
        try {
            return newAnalyzerHandle.invoke(engine, options);
        } catch (Throwable t) {
            throw new IllegalStateException("Failed to instantiate relocated PhonInAnalyzer", t);
        }
    }

    public Object newAnalyzer(PhonInEngine engine) {
        return newAnalyzer(engine, PhoneticTokenOptions.forLuceneIndex());
    }

    /**
     * Create a genuine {@code <lucenePackagePrefix>.analysis.TokenFilter} wrapping {@code
     * upstreamTokenStream}.
     */
    public Object newTokenFilter(
            Object upstreamTokenStream, PhonInEngine engine, PhoneticTokenOptions options) {
        try {
            return newTokenFilterHandle.invoke(upstreamTokenStream, engine, options);
        } catch (Throwable t) {
            throw new IllegalStateException("Failed to instantiate relocated PhonInTokenFilter", t);
        }
    }

    /**
     * Build a genuine {@code <lucenePackagePrefix>.search.Query} for a single field.
     */
    public Object buildQuery(
            PhonInEngine engine, boolean allowPrefix, String field, String queryText) {
        try {
            Object qb = newQueryBuilderHandle.invoke(engine, allowPrefix);
            return buildSingleFieldHandle.invoke(qb, field, queryText);
        } catch (Throwable t) {
            throw new IllegalStateException("Failed to build relocated Lucene Query", t);
        }
    }

    /**
     * Build a genuine {@code <lucenePackagePrefix>.search.Query} across multiple weighted fields.
     */
    public Object buildQuery(
            PhonInEngine engine,
            boolean allowPrefix,
            String[] fields,
            float[] boosts,
            String queryText) {
        try {
            Object qb = newQueryBuilderHandle.invoke(engine, allowPrefix);
            return buildMultiFieldHandle.invoke(qb, fields, boosts, queryText);
        } catch (Throwable t) {
            throw new IllegalStateException("Failed to build relocated multi-field Query", t);
        }
    }

    private static RelocatedLuceneBridge create(CacheKey key) {
        String targetInternal = key.prefix.replace('.', '/') + "/";
        String hash = Integer.toHexString(key.prefix.hashCode());
        String relocatedInternal = PHONIN_LUCENE_INTERNAL + "relocated/r" + hash + "/";
        String relocatedDot =
                relocatedInternal.substring(0, relocatedInternal.length() - 1).replace('/', '.');

        Map<String, String> replacements = new LinkedHashMap<>();
        replacements.put(STANDARD_LUCENE_INTERNAL, targetInternal);
        replacements.put(PHONIN_LUCENE_INTERNAL, relocatedInternal);

        Map<String, byte[]> remappedBytecode = new LinkedHashMap<>();
        ClassLoader sourceLoader = RelocatedLuceneBridge.class.getClassLoader();
        for (String simpleName : BRIDGE_CLASSES) {
            String resource = PHONIN_LUCENE_INTERNAL + simpleName + ".class";
            try (InputStream in = sourceLoader.getResourceAsStream(resource)) {
                if (in == null) {
                    throw new IllegalStateException(
                            "Missing phonin-lucene class resource: " + resource);
                }
                byte[] original = in.readAllBytes();
                byte[] rewritten = ClassFileRemapper.remap(original, replacements);
                remappedBytecode.put(relocatedDot + "." + simpleName, rewritten);
            } catch (IOException e) {
                throw new IllegalStateException("Failed to remap " + resource, e);
            }
        }

        ClassLoader bridgeLoader =
                new BridgeClassLoader(
                        key.hostClassLoader, PhonInEngine.class.getClassLoader(), remappedBytecode);
        try {
            return new RelocatedLuceneBridge(key.prefix, relocatedDot, bridgeLoader);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(
                    "Failed to initialize RelocatedLuceneBridge for " + key.prefix, e);
        }
    }

    private static String stripTrailingDot(String s) {
        while (s.endsWith(".")) {
            s = s.substring(0, s.length() - 1);
        }
        return s;
    }

    private static final class BridgeClassLoader extends ClassLoader {
        private final ClassLoader phoninLoader;
        private final Map<String, byte[]> classes;

        BridgeClassLoader(
                ClassLoader hostLuceneLoader,
                ClassLoader phoninLoader,
                Map<String, byte[]> classes) {
            super(hostLuceneLoader);
            this.phoninLoader = phoninLoader;
            this.classes = classes;
        }

        @Override
        protected Class<?> findClass(String name) throws ClassNotFoundException {
            byte[] bytes = classes.get(name);
            if (bytes != null) {
                return defineClass(name, bytes, 0, bytes.length);
            }
            if (name.startsWith("dev.vfyjxf.phonin.")) {
                return phoninLoader.loadClass(name);
            }
            throw new ClassNotFoundException(name);
        }
    }

    private static final class CacheKey {
        final String prefix;
        final ClassLoader hostClassLoader;

        CacheKey(String prefix, ClassLoader hostClassLoader) {
            this.prefix = prefix;
            this.hostClassLoader = hostClassLoader;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof CacheKey)) return false;
            CacheKey that = (CacheKey) o;
            return prefix.equals(that.prefix) && hostClassLoader == that.hostClassLoader;
        }

        @Override
        public int hashCode() {
            return 31 * prefix.hashCode() + System.identityHashCode(hostClassLoader);
        }
    }
}
