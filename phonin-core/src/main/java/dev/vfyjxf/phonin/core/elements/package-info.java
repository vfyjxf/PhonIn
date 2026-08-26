/**
 * Per-codepoint match units: {@link dev.vfyjxf.phonin.core.elements.CharNode} (the lattice for one
 * codepoint), {@link dev.vfyjxf.phonin.core.elements.Phoneme} (one reading's surfaces) and the
 * policy applier that builds them. Constructed per call via the context caches; instances are
 * immutable once built and shared read-only within a call.
 */
package dev.vfyjxf.phonin.core.elements;
