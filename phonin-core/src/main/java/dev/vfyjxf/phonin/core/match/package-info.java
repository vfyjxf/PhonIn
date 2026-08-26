/**
 * The matching kernel: the direct {@link dev.vfyjxf.phonin.core.match.Matcher}, the shared
 * {@link dev.vfyjxf.phonin.core.match.Backtrack} recursion, the per-call {@link
 * dev.vfyjxf.phonin.core.match.MatchContext}, and the memoizing {@link
 * dev.vfyjxf.phonin.core.match.Accelerator} used by compiled queries and searchers.
 *
 * <p>Every path funnels through one policy applier ({@code CharNodes}), so cached and uncached
 * results cannot diverge.
 */
package dev.vfyjxf.phonin.core.match;
