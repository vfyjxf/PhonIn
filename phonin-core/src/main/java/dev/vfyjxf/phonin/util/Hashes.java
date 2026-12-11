package dev.vfyjxf.phonin.util;

/**
 * Deterministic 64-bit FNV-1a hashing helpers for config and dictionary fingerprinting.
 */
public final class Hashes {

    public static final long FNV_OFFSET_BASIS = 0xcbf29ce484222325L;
    private static final long FNV_PRIME = 0x100000001b3L;

    private Hashes() {}

    public static long mixInt(long hash, int value) {
        hash ^= (value & 0xFFL);
        hash *= FNV_PRIME;
        hash ^= ((value >>> 8) & 0xFFL);
        hash *= FNV_PRIME;
        hash ^= ((value >>> 16) & 0xFFL);
        hash *= FNV_PRIME;
        hash ^= ((value >>> 24) & 0xFFL);
        hash *= FNV_PRIME;
        return hash;
    }

    public static long mixLong(long hash, long value) {
        hash = mixInt(hash, (int) value);
        return mixInt(hash, (int) (value >>> 32));
    }

    public static long mixString(long hash, String s) {
        if (s == null) {
            return mixInt(hash, -1);
        }
        hash = mixInt(hash, s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            hash ^= (c & 0xFFL);
            hash *= FNV_PRIME;
            hash ^= ((c >>> 8) & 0xFFL);
            hash *= FNV_PRIME;
        }
        return hash;
    }
}
