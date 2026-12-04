
package com.licensegraph.decision;

import com.licensegraph.asset.AssetView;
import com.licensegraph.asset.PolicyConflict;
import com.licensegraph.common.AssetRef;
import com.licensegraph.common.IntendedUse;
import com.licensegraph.common.LineageEdge;
import java.util.List;
import java.util.Map;

/**
 * Read-only compliance report for an asset and its lineage.
 *
 * <p>Combines asset ancestry, policy restrictions, attribution,
 * saved decision history, and unresolved policy conflicts.
 *
 * <p>AI-assisted: T4 Module D compliance report data structure.
 *
 * @param target asset being reported on
 * @param assets lineage assets with their attached policies
 * @param derivations derivation edges connecting the assets
 * @param effectiveRestrictions evaluations for all intended uses
 * @param attributions deduplicated obligations with lineage paths
 * @param decisionHistory previously recorded use decisions
 * @param conflicts unresolved policy conflicts
 */
public record ComplianceReport(
        AssetRef target,
        List<AssetView> assets,
        List<LineageEdge> derivations,
        Map<IntendedUse, UseDecisionResult> effectiveRestrictions,
        List<AttributionWithPaths> attributions,
        List<UseDecisionResponse> decisionHistory,
        List<PolicyConflict> conflicts) {
}
