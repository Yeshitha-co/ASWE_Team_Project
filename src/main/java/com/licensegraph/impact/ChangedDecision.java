package com.licensegraph.impact;

import com.licensegraph.common.AssetRef;
import com.licensegraph.common.Decision;
import com.licensegraph.common.IntendedUse;

/**
 * AI-assisted: One stored decision whose result would change after the impact target
 * changed (C13). The stored decision itself is never modified.
 *
 * @param decisionId id of the stored decision, as returned by POST /api/use-decisions
 * @param target asset the decision was made for
 * @param use intended use the decision was made for
 * @param oldResult the stored result
 * @param newResult the result after the change, or no-longer-valid for a withdrawn asset
 */
public record ChangedDecision(
        String decisionId,
        AssetRef target,
        IntendedUse use,
        Decision oldResult,
        ImpactOutcome newResult) {
}