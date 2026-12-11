package dev.vfyjxf.phonin.util;

/**
 * Compact 32-bit bitmask of consumable query character lengths (0..31) for a single text element at
 * a given query offset. Bit {@code i} set means consuming exactly {@code i} UTF-16 chars from the
 * query is valid.
 */
public final class IndexSet {

    private int value;

    public IndexSet() {
        this.value = 0;
    }

    public IndexSet(int value) {
        this.value = value;
    }

    public static IndexSet none() {
        return new IndexSet(0);
    }

    public int value() {
        return value;
    }

    public void set(int index) {
        if (index >= 0 && index < 32) {
            value |= (1 << index);
        }
    }

    public boolean get(int index) {
        return index >= 0 && index < 32 && (value & (1 << index)) != 0;
    }

    public void merge(IndexSet other) {
        value = (value == 1) ? other.value : (value | other.value);
    }

    public void mergeBits(int bits) {
        value = (value == 1) ? bits : (value | bits);
    }

    public boolean isEmpty() {
        return value == 0;
    }
}
