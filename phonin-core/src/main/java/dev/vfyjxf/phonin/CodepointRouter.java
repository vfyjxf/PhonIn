package dev.vfyjxf.phonin;

import java.util.Collection;

/**
 * Routes each Unicode codepoint to a {@link PhoneticSpec} in multi-script matching mode.
 */
public interface CodepointRouter {

    /**
     * Stable identifier for config fingerprinting.
     */
    String id();

    /**
     * Choose the {@link PhoneticSpec} responsible for {@code codepoint}, or {@code null} for
     * literal-only matching.
     */
    PhoneticSpec route(int codepoint);

    /**
     * All systems this router may return (so dictionaries can be loaded up front).
     */
    Collection<PhoneticSpec> knownSpecs();
}
