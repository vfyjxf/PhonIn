package dev.vfyjxf.phonin;

/**
 * Policy for matching phonetic abbreviations (e.g. Mandarin 简拼).
 */
public enum AbbrevPolicy {
    /**
     * Only full syllables/surfaces match (no abbreviation).
     */
    OFF,
    /**
     * Allow matching by initial consonant (e.g. {@code zh} for 中, {@code g} for 国) or first key
     * under a non-identity keyboard (e.g. shuangpin {@code v} for 中={@code vs}).
     */
    INITIALS
}
