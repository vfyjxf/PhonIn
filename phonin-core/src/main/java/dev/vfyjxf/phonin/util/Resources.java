package dev.vfyjxf.phonin.util;

import java.io.InputStream;

/**
 * Classpath resource lookup helper tolerant of modular / shaded classloaders (e.g. Minecraft mod
 * loaders).
 */
public final class Resources {

    private Resources() {}

    public static InputStream open(Class<?> anchor, String path) {
        InputStream in = anchor.getClassLoader().getResourceAsStream(path);
        if (in != null) {
            return in;
        }
        ClassLoader tccl = Thread.currentThread().getContextClassLoader();
        return tccl != null ? tccl.getResourceAsStream(path) : null;
    }
}
