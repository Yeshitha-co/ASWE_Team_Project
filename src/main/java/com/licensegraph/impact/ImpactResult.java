package com.licensegraph.impact;

import java.time.Instant;
import java.util.List;

/**
 * AI-assisted: Outcome of one impact analysis (C12 to C15). Returned by POST with 201 and by
 * GET with 200. Stored once and never changed.
 *
 * @param impactId id used by GET /api/impact-analyses/{impactId}
 * @param request the request that produced this analysis
 * @param createdAt when the analysis ran
 * @param affectedCount number of affected assets
 * @param affectedAssets every affected asset once, with its path to the changed source
 * @param changedDecisions stored decisions whose result would change
 */
public record ImpactResult(
        String impactId,
        ImpactRequest request,
        Instant createdAt,
        int affectedCount,
        List<AffectedAsset> affectedAssets,
        List<ChangedDecision> changedDecisions) {

    /** Keeps unmodifiable copies of both lists. */
    public ImpactResult {
        affectedAssets = List.copyOf(affectedAssets);
        changedDecisions = List.copyOf(changedDecisions);
    }
}