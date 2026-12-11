package dev.vfyjxf.phonin;

/**
 * Policy for tone matching.
 */
public enum TonePolicy {
    /**
     * Strip tones and match toneless syllables (default).
     */
    IGNORE,
    /**
     * Match tone-bearing normalized surfaces when using the identity keyboard.
     */
    STRICT
}
