
package com.licensegraph.decision;

import com.licensegraph.asset.AssetLookup;
import com.licensegraph.asset.AssetView;
import com.licensegraph.common.AssetRef;
import com.licensegraph.common.IntendedUse;
import com.licensegraph.common.LineageEdge;
import com.licensegraph.common.LineageGraph;
import com.licensegraph.common.Obligation;
import com.licensegraph.common.exception.NotFoundException;
import com.licensegraph.lineage.LineageQueryService;
import com.licensegraph.policy.PolicyLookup;
import com.licensegraph.policy.PolicyRules;
import com.licensegraph.policy.PolicyView;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;

/**
 * Builds read-only compliance reports for an asset and its lineage.
 *
 * <p>Collects ancestry, attached policies, effective restrictions,
 * license obligations with lineage paths, and stored decision history.
 *
 * <p>AI-assisted: T4 Module D implementation for ancestry,
 * restrictions, attribution paths, and decision history.
 */
@Service
public class ComplianceReportServiceImpl implements ComplianceReportService {

    private final AssetLookup assetLookup;
    private final LineageQueryService lineageQueryService;
    private final UseDecisionService useDecisionService;
    private final PolicyLookup policyLookup;
    private final PolicyRules policyRules;
    private final DecisionAuditStore decisionAuditStore;

    /**
     * Creates the compliance report service.
     *
     * @param assetLookup retrieves client-scoped assets
     * @param lineageQueryService retrieves ancestry graphs
     * @param useDecisionService evaluates effective restrictions
     * @param policyLookup retrieves client-scoped policies
     * @param policyRules calculates and merges obligations
     * @param decisionAuditStore retrieves stored decision records
     */
    public ComplianceReportServiceImpl(
            AssetLookup assetLookup,
            LineageQueryService lineageQueryService,
            UseDecisionService useDecisionService,
            PolicyLookup policyLookup,
            PolicyRules policyRules,
            DecisionAuditStore decisionAuditStore) {

        this.assetLookup = assetLookup;
        this.lineageQueryService = lineageQueryService;
        this.useDecisionService = useDecisionService;
        this.policyLookup = policyLookup;
        this.policyRules = policyRules;
        this.decisionAuditStore = decisionAuditStore;
    }

    /**
     * Builds a read-only compliance report for an asset version.
     *
     * @param clientId authenticated client identifier
     * @param asset requested asset version
     * @param includeHistory whether all stored decisions are requested
     * @return compliance report with ancestry, restrictions,
     *         obligations, and recorded decisions
     */
    @Override
    public ComplianceReport report(
            String clientId,
            AssetRef asset,
            boolean includeHistory) {

        // D12: Retrieve ancestry and include the target asset.
        LineageGraph graph =
                lineageQueryService.findAncestors(clientId, asset);

        Set<AssetRef> references = new HashSet<>(graph.nodes());
        references.add(asset);

        List<AssetRef> orderedReferences = references.stream()
                .sorted(Comparator.comparing(AssetRef::assetId)
                        .thenComparingInt(AssetRef::version))
                .toList();

        List<AssetView> assets = new ArrayList<>();

        for (AssetRef reference : orderedReferences) {
            AssetView assetView = assetLookup
                    .findAsset(clientId, reference)
                    .orElseThrow(() ->
                            NotFoundException.asset(reference.toString()));

            assets.add(assetView);
        }

        // D12: Preserve derivation edges and their relations.
        final List<LineageEdge> derivations = graph.edges();

        // D13: Evaluate all intended uses without recording decisions.
        Map<IntendedUse, UseDecisionResult> restrictions =
                new LinkedHashMap<>();

        for (IntendedUse use : IntendedUse.values()) {
            UseDecisionResult result =
                    useDecisionService.evaluate(clientId, asset, use);

            restrictions.put(use, result);
        }

        // D14: Collect obligations from all attached policies.
        List<Obligation> allObligations = new ArrayList<>();

        for (AssetView assetView : assets) {
            PolicyView policyView = policyLookup
                    .findPolicy(clientId, assetView.policy())
                    .orElseThrow(() -> NotFoundException.policy(
                            assetView.policy().toString()));

            allObligations.addAll(
                    policyRules.obligations(assetView.ref(), policyView));
        }

        // D14: Remove duplicate obligations by type and source.
        List<Obligation> uniqueObligations =
                policyRules.mergeObligations(allObligations);

        List<AttributionWithPaths> attributions = new ArrayList<>();

        for (Obligation obligation : uniqueObligations) {
            List<List<AssetRef>> paths =
                    findAllPaths(graph, asset, obligation.source());

            attributions.add(
                    new AttributionWithPaths(obligation, paths));
        }

        // D15-A: Retrieve previously recorded decisions for this asset.
        // This is read-only and does not create new audit records.
        List<UseDecisionRecord> storedDecisions =
                decisionAuditStore.findByTarget(clientId, asset);

        // Sort recorded decisions from newest to oldest.
        List<UseDecisionRecord> orderedDecisions =
                storedDecisions.stream()
                        .sorted(Comparator
                                .comparing(UseDecisionRecord::evaluatedAt)
                                .reversed()
                                .thenComparing(UseDecisionRecord::decisionId))
                        .toList();

        List<UseDecisionRecord> selectedDecisions;

        if (includeHistory) {
            // Return every previously recorded decision.
            selectedDecisions = orderedDecisions;
        } else {
            // Return only the newest decision for each intended use.
            Map<IntendedUse, UseDecisionRecord> latest = new HashMap<>();

            for (UseDecisionRecord record : orderedDecisions) {
                latest.putIfAbsent(record.result().use(), record);
            }

            // Records compare by value. The newest row is the instance putIfAbsent kept.
            Set<UseDecisionRecord> newest =
                    Collections.newSetFromMap(new IdentityHashMap<>());
            newest.addAll(latest.values());
            selectedDecisions = orderedDecisions.stream()
                    .filter(newest::contains)
                    .toList();
        }

        // Convert stored records into the existing API response format.
        List<UseDecisionResponse> decisionHistory =
                selectedDecisions.stream()
                        .map(UseDecisionResponse::from)
                        .toList();

        // D15-B: Conflicts will be integrated with Module C later.
        return new ComplianceReport(
                asset,
                assets,
                derivations,
                restrictions,
                attributions,
                decisionHistory,
                List.of());
    }

    /**
     * Finds every lineage path from a target to an obligation source.
     *
     * <p>Derivation edges point from input to output, so the
     * traversal follows edges backward toward their inputs.
     *
     * @param graph ancestry graph
     * @param target requested asset
     * @param source source of an obligation
     * @return all paths from target to source
     */
    private static List<List<AssetRef>> findAllPaths(
            LineageGraph graph,
            AssetRef target,
            AssetRef source) {

        List<List<AssetRef>> paths = new ArrayList<>();
        List<AssetRef> currentPath = new ArrayList<>();
        Set<AssetRef> visited = new HashSet<>();

        collectPaths(
                graph,
                target,
                source,
                currentPath,
                visited,
                paths);

        return paths;
    }

    /**
     * Recursively explores all reverse lineage paths.
     *
     * <p>Tracking nodes in the current path prevents cycles
     * without eliminating alternative diamond paths.
     *
     * @param graph ancestry graph
     * @param current current asset
     * @param source desired obligation source
     * @param currentPath path being explored
     * @param visited nodes in the current path
     * @param paths collected paths
     */
    private static void collectPaths(
            LineageGraph graph,
            AssetRef current,
            AssetRef source,
            List<AssetRef> currentPath,
            Set<AssetRef> visited,
            List<List<AssetRef>> paths) {

        if (!visited.add(current)) {
            return;
        }

        currentPath.add(current);

        if (current.equals(source)) {
            paths.add(List.copyOf(currentPath));
        } else {
            List<AssetRef> parents = graph.edges().stream()
                    .filter(edge -> edge.output().equals(current))
                    .map(LineageEdge::input)
                    .distinct()
                    .sorted(Comparator.comparing(AssetRef::assetId)
                            .thenComparingInt(AssetRef::version))
                    .toList();

            for (AssetRef parent : parents) {
                collectPaths(
                        graph,
                        parent,
                        source,
                        currentPath,
                        visited,
                        paths);
            }
        }

        // Backtrack so other branches can reuse this ancestor.
        currentPath.remove(currentPath.size() - 1);
        visited.remove(current);
    }
}
