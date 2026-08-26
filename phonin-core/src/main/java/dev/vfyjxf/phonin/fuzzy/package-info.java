/**
 * The fuzzy-phonetic extension point: a {@link dev.vfyjxf.phonin.fuzzy.FuzzyRule} exposes
 * equivalent surfaces for a syllable (zh&lt;-&gt;z, an&lt;-&gt;ang, ...). Rules are stateless,
 * immutable and thread-safe; the built-in catalogue mirroring the dataset pipeline lives in {@code
 * dev.vfyjxf.phonin.core.fuzzy.FuzzyRules}.
 */
package dev.vfyjxf.phonin.fuzzy;
