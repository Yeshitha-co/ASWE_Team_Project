package com.licensegraph.decision;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.licensegraph.asset.AssetLookup;
import com.licensegraph.asset.AssetView;
import com.licensegraph.asset.PolicyConflict;
import com.licensegraph.common.AssetRef;
import com.licensegraph.common.Decision;
import com.licensegraph.common.IntendedUse;
import com.licensegraph.common.LineageEdge;
import com.licensegraph.common.LineageGraph;
import com.licensegraph.common.Obligation;
import com.licensegraph.common.ObligationType;
import com.licensegraph.common.PolicyRef;
import com.licensegraph.common.exception.NotFoundException;
import com.licensegraph.lineage.LineageQueryService;
import com.licensegraph.policy.PolicyLookup;
import com.licensegraph.policy.PolicyRules;
import com.licensegraph.policy.PolicyView;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Tests ancestry and effective restrictions in Module D's compliance report.
 *
 * <p>AI-assisted: T4 compliance report unit tests.
 */
class ComplianceReportServiceImplTest {

    private AssetLookup assetLookup;
    private LineageQueryService lineageQueryService;
    private ComplianceReportServiceImpl service;
    private UseDecisionService useDecisionService;
    private PolicyLookup policyLookup;
    private PolicyRules policyRules;
    private DecisionAuditStore decisionAuditStore;

    @BeforeEach
    void setUp() {
        assetLookup = mock(AssetLookup.class);
        lineageQueryService = mock(LineageQueryService.class);
        useDecisionService = mock(UseDecisionService.class);
        policyLookup = mock(PolicyLookup.class);
        policyRules = mock(PolicyRules.class);
        decisionAuditStore = mock(DecisionAuditStore.class);

        service = new ComplianceReportServiceImpl(
                assetLookup,
                lineageQueryService,
                useDecisionService,
                policyLookup,
                policyRules,
                decisionAuditStore);
    }

    /**
     * Sets up a valid policy for tests that do not focus on obligations.
     *
     * @param clientId authenticated test client
     * @param policyRef policy attached to the test asset
     */
    private void mockPolicyWithoutObligations(
            String clientId,
            PolicyRef policyRef) {

        PolicyView policyView = new PolicyView(
                policyRef,
                true, true, true, true, false, false);

        when(policyLookup.findPolicy(clientId, policyRef))
                .thenReturn(Optional.of(policyView));
    }

    /**
     * Ensures D12 and D13 tests can reach the report result without
     * defining attribution-specific obligations.
     */
    private void mockNoObligations() {
        when(policyRules.obligations(any(), any()))
                .thenReturn(List.of());
        when(policyRules.mergeObligations(any()))
                .thenReturn(List.of());
    }

    /**
     * Supplies an empty decision history for tests focused on D12-D14.
     *
     * @param clientId test client
     * @param target requested asset
     */
    private void mockEmptyDecisionHistory(
            String clientId,
            AssetRef target) {
        when(decisionAuditStore.findByTarget(clientId, target))
                .thenReturn(List.of());
    }

    /**
     * Configures an asset and its policy for attribution tests.
     *
     * @param clientId test client
     * @param asset asset to register in the mock
     * @param policy policy assigned to the asset
     * @param attributionRequired whether attribution is required
     */
    private void mockAssetWithPolicy(
            String clientId,
            AssetRef asset,
            PolicyRef policy,
            boolean attributionRequired) {

        when(assetLookup.findAsset(clientId, asset))
                .thenReturn(Optional.of(
                        new AssetView(asset, null, policy)));

        PolicyView policyView = new PolicyView(
                policy,
                true, true, true, true,
                attributionRequired, false);

        when(policyLookup.findPolicy(clientId, policy))
                .thenReturn(Optional.of(policyView));

        when(policyRules.obligations(asset, policyView))
                .thenReturn(attributionRequired
                        ? List.of(new Obligation(
                        ObligationType.ATTRIBUTION, asset, policy))
                        : List.of());
    }

    @Test
    void shouldIncludeFullAncestryAndAttachedPolicies() {
        String clientId = "client-1";

        AssetRef datasetA = new AssetRef("Dataset-A", 1);
        AssetRef modelB = new AssetRef("Model-B", 1);
        AssetRef modelC = new AssetRef("Model-C", 1);

        PolicyRef licenseA = new PolicyRef("License-A", 1);
        PolicyRef licenseB = new PolicyRef("License-B", 1);
        PolicyRef licenseC = new PolicyRef("License-C", 1);

        LineageEdge firstEdge =
                new LineageEdge(datasetA, modelB, null);
        LineageEdge secondEdge =
                new LineageEdge(modelB, modelC, null);

        LineageGraph graph = new LineageGraph(
                modelC,
                Set.of(datasetA, modelB, modelC),
                List.of(firstEdge, secondEdge));

        when(lineageQueryService.findAncestors(clientId, modelC))
                .thenReturn(graph);

        when(assetLookup.findAsset(clientId, datasetA))
                .thenReturn(Optional.of(
                        new AssetView(datasetA, null, licenseA)));

        when(assetLookup.findAsset(clientId, modelB))
                .thenReturn(Optional.of(
                        new AssetView(modelB, null, licenseB)));

        when(assetLookup.findAsset(clientId, modelC))
                .thenReturn(Optional.of(
                        new AssetView(modelC, null, licenseC)));

        mockPolicyWithoutObligations(clientId, licenseA);
        mockPolicyWithoutObligations(clientId, licenseB);
        mockPolicyWithoutObligations(clientId, licenseC);
        mockNoObligations();

        mockEmptyDecisionHistory(clientId, modelC);

        ComplianceReport report =
                service.report(clientId, modelC, false);

        assertEquals(modelC, report.target());

        assertEquals(3, report.assets().size());

        assertEquals(
                Set.of(datasetA, modelB, modelC),
                report.assets().stream()
                        .map(AssetView::ref)
                        .collect(java.util.stream.Collectors.toSet()));

        assertEquals(
                Set.of(licenseA, licenseB, licenseC),
                report.assets().stream()
                        .map(AssetView::policy)
                        .collect(java.util.stream.Collectors.toSet()));

        assertEquals(
                List.of(firstEdge, secondEdge),
                report.derivations());
    }

    @Test
    void shouldIncludeTargetWhenAssetHasNoAncestors() {
        String clientId = "client-1";

        AssetRef target = new AssetRef("Model-C", 1);
        PolicyRef policy = new PolicyRef("License-C", 1);

        LineageGraph graph = new LineageGraph(
                target,
                Set.of(),
                List.of());

        when(lineageQueryService.findAncestors(clientId, target))
                .thenReturn(graph);

        when(assetLookup.findAsset(clientId, target))
                .thenReturn(Optional.of(
                        new AssetView(target, null, policy)));

        mockPolicyWithoutObligations(clientId, policy);
        mockNoObligations();

        mockEmptyDecisionHistory(clientId, target);

        ComplianceReport report =
                service.report(clientId, target, false);

        assertEquals(1, report.assets().size());
        assertEquals(target, report.assets().get(0).ref());
        assertEquals(policy, report.assets().get(0).policy());
        assertTrue(report.derivations().isEmpty());
    }

    @Test
    void shouldRejectMissingAncestryAsset() {
        String clientId = "client-1";

        AssetRef datasetA = new AssetRef("Dataset-A", 1);
        AssetRef modelC = new AssetRef("Model-C", 1);

        LineageGraph graph = new LineageGraph(
                modelC,
                Set.of(datasetA, modelC),
                List.of(new LineageEdge(datasetA, modelC, null)));

        when(lineageQueryService.findAncestors(clientId, modelC))
                .thenReturn(graph);

        when(assetLookup.findAsset(clientId, datasetA))
                .thenReturn(Optional.empty());

        assertThrows(
                NotFoundException.class,
                () -> service.report(clientId, modelC, false));
    }

    /**
     * Verifies that the compliance report evaluates all intended uses.
     *
     * <p>AI-assisted: T4 D13 effective restrictions test.
     */
    @Test
    void shouldEvaluateAllIntendedUsesInComplianceReport() {
        String clientId = "client-1";
        AssetRef target = new AssetRef("Model-C", 1);
        PolicyRef policy = new PolicyRef("License-C", 1);

        LineageGraph graph = new LineageGraph(
                target,
                Set.of(target),
                List.of());

        when(lineageQueryService.findAncestors(clientId, target))
                .thenReturn(graph);

        when(assetLookup.findAsset(clientId, target))
                .thenReturn(Optional.of(
                        new AssetView(target, null, policy)));

        for (IntendedUse use : IntendedUse.values()) {
            Decision decision = use == IntendedUse.COMMERCIAL
                    ? Decision.DENY : Decision.ALLOW;

            UseDecisionResult result = new UseDecisionResult(
                    target,
                    use,
                    decision,
                    List.of(),
                    List.of(policy),
                    List.of());

            when(useDecisionService.evaluate(clientId, target, use))
                    .thenReturn(result);
        }

        mockPolicyWithoutObligations(clientId, policy);
        mockNoObligations();

        mockEmptyDecisionHistory(clientId, target);

        ComplianceReport report =
                service.report(clientId, target, false);

        assertEquals(
                IntendedUse.values().length,
                report.effectiveRestrictions().size());

        for (IntendedUse use : IntendedUse.values()) {
            UseDecisionResult result =
                    report.effectiveRestrictions().get(use);

            assertEquals(use, result.use());

            if (use == IntendedUse.COMMERCIAL) {
                assertEquals(Decision.DENY, result.decision());
            } else {
                assertEquals(Decision.ALLOW, result.decision());
            }

            verify(useDecisionService)
                    .evaluate(clientId, target, use);
        }

        // A report should never create a recorded decision.
        verify(useDecisionService, never())
                .decideAndRecord(
                        eq(clientId),
                        eq(target),
                        any(IntendedUse.class));
    }

    /**
     * Verifies that denied uses preserve their blocking paths.
     *
     * <p>AI-assisted: T4 D13 blocking-path preservation test.
     */
    @Test
    void shouldPreserveBlockingPathsInComplianceReport() {
        String clientId = "client-1";

        AssetRef datasetA = new AssetRef("Dataset-A", 1);
        AssetRef modelC = new AssetRef("Model-C", 1);

        PolicyRef licenseA = new PolicyRef("License-A", 1);
        PolicyRef licenseC = new PolicyRef("License-C", 1);

        LineageGraph graph = new LineageGraph(
                modelC,
                Set.of(datasetA, modelC),
                List.of(new LineageEdge(datasetA, modelC, null)));

        when(lineageQueryService.findAncestors(clientId, modelC))
                .thenReturn(graph);

        when(assetLookup.findAsset(clientId, datasetA))
                .thenReturn(Optional.of(
                        new AssetView(datasetA, null, licenseA)));

        when(assetLookup.findAsset(clientId, modelC))
                .thenReturn(Optional.of(
                        new AssetView(modelC, null, licenseC)));

        BlockingPath blockingPath = new BlockingPath(
                List.of(modelC, datasetA),
                licenseA,
                "commercialUse");

        for (IntendedUse use : IntendedUse.values()) {
            UseDecisionResult result = new UseDecisionResult(
                    modelC,
                    use,
                    use == IntendedUse.COMMERCIAL
                            ? Decision.DENY : Decision.ALLOW,
                    use == IntendedUse.COMMERCIAL
                            ? List.of(blockingPath) : List.of(),
                    List.of(licenseA, licenseC),
                    List.of());

            when(useDecisionService.evaluate(clientId, modelC, use))
                    .thenReturn(result);
        }

        mockPolicyWithoutObligations(clientId, licenseA);
        mockPolicyWithoutObligations(clientId, licenseC);
        mockNoObligations();

        mockEmptyDecisionHistory(clientId, modelC);

        ComplianceReport report =
                service.report(clientId, modelC, false);

        UseDecisionResult commercial =
                report.effectiveRestrictions()
                        .get(IntendedUse.COMMERCIAL);

        assertEquals(Decision.DENY, commercial.decision());
        assertEquals(1, commercial.blockingPaths().size());

        assertEquals(
                List.of(modelC, datasetA),
                commercial.blockingPaths().get(0).path());

        assertEquals(
                licenseA,
                commercial.blockingPaths().get(0).blockingPolicy());

        assertEquals(
                "commercialUse",
                commercial.blockingPaths().get(0).blockingField());

        verify(useDecisionService, never())
                .decideAndRecord(
                        eq(clientId),
                        eq(modelC),
                        any(IntendedUse.class));
    }

    /**
     * Checks that an inherited attribution obligation includes
     * its complete lineage path.
     *
     * <p>AI-assisted: D14 attribution path test.
     */
    @Test
    void shouldIncludeAttributionFromAncestorWithPath() {
        String clientId = "client-1";

        AssetRef datasetA = new AssetRef("Dataset-A", 1);
        AssetRef modelB = new AssetRef("Model-B", 1);
        AssetRef modelC = new AssetRef("Model-C", 1);

        PolicyRef licenseA = new PolicyRef("License-A", 1);
        PolicyRef licenseB = new PolicyRef("License-B", 1);
        final PolicyRef licenseC = new PolicyRef("License-C", 1);

        LineageGraph graph = new LineageGraph(
                modelC,
                Set.of(datasetA, modelB, modelC),
                List.of(
                        new LineageEdge(datasetA, modelB, null),
                        new LineageEdge(modelB, modelC, null)));

        when(lineageQueryService.findAncestors(clientId, modelC))
                .thenReturn(graph);

        mockAssetWithPolicy(clientId, datasetA, licenseA, true);
        mockAssetWithPolicy(clientId, modelB, licenseB, false);
        mockAssetWithPolicy(clientId, modelC, licenseC, false);

        // Use Module A's real deduplication implementation.
        when(policyRules.mergeObligations(any()))
                .thenAnswer(invocation ->
                        new com.licensegraph.policy.PolicyRulesImpl()
                                .mergeObligations(invocation.getArgument(0)));

        mockEmptyDecisionHistory(clientId, modelC);

        ComplianceReport report =
                service.report(clientId, modelC, false);

        assertEquals(1, report.attributions().size());

        AttributionWithPaths entry = report.attributions().get(0);

        assertEquals(
                new Obligation(
                        ObligationType.ATTRIBUTION, datasetA, licenseA),
                entry.obligation());

        assertEquals(
                List.of(List.of(modelC, modelB, datasetA)),
                entry.paths());
    }

    /**
     * Checks that diamond ancestry preserves both paths
     * without duplicating the source's attribution obligation.
     *
     * <p>AI-assisted: D14 diamond lineage test.
     */
    @Test
    void shouldDeduplicateAttributionAndPreserveDiamondPaths() {
        String clientId = "client-1";

        AssetRef datasetA = new AssetRef("Dataset-A", 1);
        AssetRef modelB = new AssetRef("Model-B", 1);
        AssetRef modelD = new AssetRef("Model-D", 1);
        AssetRef modelC = new AssetRef("Model-C", 1);

        PolicyRef licenseA = new PolicyRef("License-A", 1);
        PolicyRef licenseB = new PolicyRef("License-B", 1);
        final PolicyRef licenseD = new PolicyRef("License-D", 1);
        final PolicyRef licenseC = new PolicyRef("License-C", 1);

        LineageGraph graph = new LineageGraph(
                modelC,
                Set.of(datasetA, modelB, modelD, modelC),
                List.of(
                        new LineageEdge(datasetA, modelB, null),
                        new LineageEdge(datasetA, modelD, null),
                        new LineageEdge(modelB, modelC, null),
                        new LineageEdge(modelD, modelC, null)));

        when(lineageQueryService.findAncestors(clientId, modelC))
                .thenReturn(graph);

        mockAssetWithPolicy(clientId, datasetA, licenseA, true);
        mockAssetWithPolicy(clientId, modelB, licenseB, false);
        mockAssetWithPolicy(clientId, modelD, licenseD, false);
        mockAssetWithPolicy(clientId, modelC, licenseC, false);

        when(policyRules.mergeObligations(any()))
                .thenAnswer(invocation ->
                        new com.licensegraph.policy.PolicyRulesImpl()
                                .mergeObligations(invocation.getArgument(0)));

        mockEmptyDecisionHistory(clientId, modelC);

        ComplianceReport report =
                service.report(clientId, modelC, false);

        assertEquals(1, report.attributions().size());

        AttributionWithPaths entry = report.attributions().get(0);

        assertEquals(datasetA, entry.obligation().source());
        assertEquals(ObligationType.ATTRIBUTION, entry.obligation().type());

        assertEquals(
                List.of(
                        List.of(modelC, modelB, datasetA),
                        List.of(modelC, modelD, datasetA)),
                entry.paths());
    }

    /**
     * Checks that a report contains no attribution entries
     * when no lineage policy creates an obligation.
     *
     * <p>AI-assisted: D14 empty attribution test.
     */
    @Test
    void shouldReturnEmptyAttributionsWhenNoneRequired() {
        String clientId = "client-1";

        AssetRef target = new AssetRef("Model-C", 1);
        PolicyRef policy = new PolicyRef("License-C", 1);

        when(lineageQueryService.findAncestors(clientId, target))
                .thenReturn(new LineageGraph(
                        target,
                        Set.of(target),
                        List.of()));

        mockAssetWithPolicy(clientId, target, policy, false);

        when(policyRules.mergeObligations(any()))
                .thenAnswer(invocation ->
                        new com.licensegraph.policy.PolicyRulesImpl()
                                .mergeObligations(invocation.getArgument(0)));

        mockEmptyDecisionHistory(clientId, target);

        ComplianceReport report =
                service.report(clientId, target, false);

        assertTrue(report.attributions().isEmpty());
    }

    /**
     * Checks that the default report selects the newest saved record
     * separately for each intended use, regardless of store order.
     *
     * <p>AI-assisted: T4 D15 decision history selection test.
     */
    @Test
    void shouldReturnLatestDecisionPerUseByDefault() {
        String clientId = "client-1";
        AssetRef target = new AssetRef("Model-C", 1);
        PolicyRef policy = new PolicyRef("License-C", 1);

        when(lineageQueryService.findAncestors(clientId, target))
                .thenReturn(new LineageGraph(
                        target, Set.of(target), List.of()));

        when(assetLookup.findAsset(clientId, target))
                .thenReturn(Optional.of(
                        new AssetView(target, null, policy)));

        mockPolicyWithoutObligations(clientId, policy);
        mockNoObligations();

        UseDecisionResult oldCommercial = new UseDecisionResult(
                target, IntendedUse.COMMERCIAL, Decision.DENY,
                List.of(), List.of(policy), List.of());

        UseDecisionResult newCommercial = new UseDecisionResult(
                target, IntendedUse.COMMERCIAL, Decision.ALLOW,
                List.of(), List.of(policy), List.of());

        UseDecisionResult aiTraining = new UseDecisionResult(
                target, IntendedUse.AI_TRAINING, Decision.ALLOW,
                List.of(), List.of(policy), List.of());

        // Records are intentionally unsorted to test the sorting logic.
        when(decisionAuditStore.findByTarget(clientId, target))
                .thenReturn(List.of(
                        new UseDecisionRecord(
                                "new-commercial",
                                Instant.parse("2026-11-28T12:00:00Z"),
                                newCommercial),
                        new UseDecisionRecord(
                                "old-commercial",
                                Instant.parse("2026-11-25T12:00:00Z"),
                                oldCommercial),
                        new UseDecisionRecord(
                                "ai-training",
                                Instant.parse("2026-12-01T12:00:00Z"),
                                aiTraining)));

        ComplianceReport report = service.report(clientId, target, false);

        assertEquals(2, report.decisionHistory().size());
        assertEquals(
                List.of("ai-training", "new-commercial"),
                report.decisionHistory().stream()
                        .map(UseDecisionResponse::decisionId)
                        .toList());

        verify(decisionAuditStore, never())
                .save(eq(clientId), any(UseDecisionResult.class));
    }

    /**
     * Checks that requesting full history returns every recorded
     * decision, sorted from newest to oldest.
     *
     * <p>AI-assisted: T4 D15 complete decision history test.
     */
    @Test
    void shouldReturnAllDecisionsWhenHistoryRequested() {
        String clientId = "client-1";
        AssetRef target = new AssetRef("Model-C", 1);
        PolicyRef policy = new PolicyRef("License-C", 1);

        when(lineageQueryService.findAncestors(clientId, target))
                .thenReturn(new LineageGraph(
                        target, Set.of(target), List.of()));

        when(assetLookup.findAsset(clientId, target))
                .thenReturn(Optional.of(
                        new AssetView(target, null, policy)));

        mockPolicyWithoutObligations(clientId, policy);
        mockNoObligations();

        UseDecisionResult oldResult = new UseDecisionResult(
                target, IntendedUse.COMMERCIAL, Decision.DENY,
                List.of(), List.of(policy), List.of());

        UseDecisionResult newResult = new UseDecisionResult(
                target, IntendedUse.COMMERCIAL, Decision.ALLOW,
                List.of(), List.of(policy), List.of());

        when(decisionAuditStore.findByTarget(clientId, target))
                .thenReturn(List.of(
                        new UseDecisionRecord(
                                "old-decision",
                                Instant.parse("2026-11-25T12:00:00Z"),
                                oldResult),
                        new UseDecisionRecord(
                                "new-decision",
                                Instant.parse("2026-11-28T12:00:00Z"),
                                newResult)));

        ComplianceReport report = service.report(clientId, target, true);

        assertEquals(2, report.decisionHistory().size());
        assertEquals(
                List.of("new-decision", "old-decision"),
                report.decisionHistory().stream()
                        .map(UseDecisionResponse::decisionId)
                        .toList());

        verify(decisionAuditStore, never())
                .save(eq(clientId), any(UseDecisionResult.class));
    }

    /**
     * AI-assisted: D15-B verifies that stored lineage conflicts
     * appear in the compliance report.
     */
    @Test
    void shouldIncludeStoredPolicyConflicts() {
        String clientId = "client-1";

        AssetRef datasetA = new AssetRef("Dataset-A", 1);
        AssetRef modelC = new AssetRef("Model-C", 1);

        PolicyRef licenseA = new PolicyRef("License-A", 1);
        PolicyRef licenseC = new PolicyRef("License-C", 1);

        when(lineageQueryService.findAncestors(clientId, modelC))
                .thenReturn(new LineageGraph(
                        modelC,
                        Set.of(datasetA, modelC),
                        List.of(new LineageEdge(datasetA, modelC, null))));

        mockAssetWithPolicy(clientId, datasetA, licenseA, false);
        mockAssetWithPolicy(clientId, modelC, licenseC, false);
        mockNoObligations();
        mockEmptyDecisionHistory(clientId, modelC);

        PolicyConflict conflict = new PolicyConflict(
                datasetA,
                licenseA,
                "derivatives");

        when(lineageQueryService.findConflicts(
                clientId, Set.of(datasetA, modelC)))
                .thenReturn(List.of(conflict));

        ComplianceReport report =
                service.report(clientId, modelC, false);

        assertEquals(List.of(conflict), report.conflicts());

        verify(lineageQueryService).findConflicts(
                clientId, Set.of(datasetA, modelC));
    }

    /**
     * AI-assisted: D15-B verifies that a report without
     * stored conflicts returns an empty list.
     */
    @Test
    void shouldReturnEmptyConflictsWhenNoneExist() {
        String clientId = "client-1";

        AssetRef target = new AssetRef("Model-C", 1);
        PolicyRef policy = new PolicyRef("License-C", 1);

        when(lineageQueryService.findAncestors(clientId, target))
                .thenReturn(new LineageGraph(
                        target,
                        Set.of(target),
                        List.of()));

        mockAssetWithPolicy(clientId, target, policy, false);
        mockNoObligations();
        mockEmptyDecisionHistory(clientId, target);

        when(lineageQueryService.findConflicts(
                clientId, Set.of(target)))
                .thenReturn(List.of());

        ComplianceReport report =
                service.report(clientId, target, false);

        assertTrue(report.conflicts().isEmpty());

        verify(lineageQueryService).findConflicts(
                clientId, Set.of(target));
    }

    /**
     * AI-assisted: D15-B verifies that the conflict query
     * receives the authenticated client and complete ancestry.
     */
    @Test
    void shouldQueryConflictsUsingClientAndEntireLineage() {
        String clientId = "client-2";

        AssetRef datasetA = new AssetRef("Dataset-A", 1);
        AssetRef modelB = new AssetRef("Model-B", 1);
        AssetRef modelC = new AssetRef("Model-C", 1);

        Set<AssetRef> expectedReferences =
                Set.of(datasetA, modelB, modelC);

        when(lineageQueryService.findAncestors(clientId, modelC))
                .thenReturn(new LineageGraph(
                        modelC,
                        expectedReferences,
                        List.of(
                                new LineageEdge(datasetA, modelB, null),
                                new LineageEdge(modelB, modelC, null))));

        mockAssetWithPolicy(
                clientId, datasetA, new PolicyRef("License-A", 1), false);
        mockAssetWithPolicy(
                clientId, modelB, new PolicyRef("License-B", 1), false);
        mockAssetWithPolicy(
                clientId, modelC, new PolicyRef("License-C", 1), false);

        mockNoObligations();
        mockEmptyDecisionHistory(clientId, modelC);

        when(lineageQueryService.findConflicts(
                clientId, expectedReferences))
                .thenReturn(List.of());

        service.report(clientId, modelC, false);

        verify(lineageQueryService).findConflicts(
                clientId, expectedReferences);

        verify(lineageQueryService, never()).findConflicts(
                eq("client-1"), any());
    }

}
