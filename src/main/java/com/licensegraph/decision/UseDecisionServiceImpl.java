
package com.licensegraph.decision;

import com.licensegraph.asset.AssetLookup;
import com.licensegraph.asset.AssetView;
import com.licensegraph.common.AssetRef;
import com.licensegraph.common.Decision;
import com.licensegraph.common.IntendedUse;
import com.licensegraph.common.LineageGraph;
import com.licensegraph.common.Obligation;
import com.licensegraph.common.PolicyRef;
import com.licensegraph.common.exception.NotFoundException;
import com.licensegraph.lineage.LineageQueryService;
import com.licensegraph.policy.PolicyLookup;
import com.licensegraph.policy.PolicyRules;
import com.licensegraph.policy.PolicyView;
import com.licensegraph.policy.RuleOutcome;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;

/**
 * Implements lineage-aware use decision evaluation for Module D.
 *
 * <p>Coordinates asset lookup (Module B), policy evaluation (Module A),
 * and lineage queries (Module C) to determine whether a requested use
 * is permitted for an asset and its ancestors.
 *
 * <p>The service combines policy outcomes, identifies blocking paths,
 * and collects applicable license obligations. Evaluation and audit
 * persistence are kept separate so decisions can be evaluated
 * without modifying stored data.
 *
 * <p>AI-assisted: AI assistance was used to review the decision
 * evaluation implementation, refine documentation, organize imports,
 * resolve Checkstyle warnings, and implement hypothetical policy
 * replacements for T4 impact analysis.
 */
@Service
public class UseDecisionServiceImpl implements UseDecisionService {

    private final AssetLookup assetLookup;
    private final PolicyLookup policyLookup;
    private final PolicyRules policyRules;
    private final LineageQueryService lineageQueryService;

    private final PolicyEvaluation policyEvaluation;
    private final BlockingPathBuilder blockingPathBuilder;
    private final DecisionAuditStore decisionAuditStore;

    /**
     * Creates the decision service with its required collaborators.
     *
     * @param assetLookup retrieves stored asset versions
     * @param policyLookup retrieves the policies attached to assets
     * @param policyRules evaluates permissions and obligations
     * @param lineageQueryService retrieves an asset's ancestry graph
     * @param decisionAuditStore persists completed decision records
     */
    public UseDecisionServiceImpl(
            AssetLookup assetLookup,
            PolicyLookup policyLookup,
            PolicyRules policyRules,
            LineageQueryService lineageQueryService,
            DecisionAuditStore decisionAuditStore) {

        this.assetLookup = assetLookup;
        this.policyLookup = policyLookup;
        this.policyRules = policyRules;
        this.lineageQueryService = lineageQueryService;
        this.decisionAuditStore = decisionAuditStore;

        this.policyEvaluation = new PolicyEvaluation();
        this.blockingPathBuilder = new BlockingPathBuilder();
    }

    /**
     * Evaluates an intended use across the target asset's lineage.
     *
     * <p>Checks the original policy associated with each asset in
     * the ancestry graph. Any denying policy contributes a blocking
     * path from the target to the restricting asset.
     *
     * <p>This method is read-only and does not persist a decision.
     *
     * @param clientId authenticated client identifier
     * @param target asset version being evaluated
     * @param use intended use being evaluated
     * @return combined decision, blocking paths, evaluated policies,
     *         and applicable obligations
     * @throws NotFoundException if an asset or its policy cannot be found
     */
    @Override
    public UseDecisionResult evaluate(
            String clientId,
            AssetRef target,
            IntendedUse use) {

        // Evaluate using the original policies without replacements.
        return evaluateWithReplacements(
                clientId,
                target,
                use,
                Map.of());
    }

    /**
     * Evaluates an intended use with hypothetical policy replacements.
     *
     * <p>AI-assisted: Reuses the existing lineage-aware evaluation
     * logic while allowing policy versions to be substituted.
     * For example, license-A:v1 can be evaluated as license-A:v2.
     *
     * <p>The method does not modify any stored asset, policy,
     * or decision audit record.
     *
     * @param clientId authenticated client identifier
     * @param target asset version being evaluated
     * @param use intended use being evaluated
     * @param replacements original policies mapped to replacement policies
     * @return hypothetical use decision without persisting it
     * @throws NotFoundException if a required asset or policy cannot be found
     */
    @Override
    public UseDecisionResult evaluateWithReplacements(
            String clientId,
            AssetRef target,
            IntendedUse use,
            Map<PolicyRef, PolicyRef> replacements) {

        // Retrieve the lineage and include the target even if it
        // is not explicitly present in the ancestor graph.
        LineageGraph graph =
                lineageQueryService.findAncestors(clientId, target);

        Set<AssetRef> assets = new HashSet<>(graph.nodes());
        assets.add(target);

        // Collect individual policy evaluations before combining
        // them into the final decision.
        List<RuleOutcome> outcomes = new ArrayList<>();
        List<PolicyRef> evaluatedPolicies = new ArrayList<>();
        List<Obligation> allObligations = new ArrayList<>();
        List<BlockingPath> blockingPaths = new ArrayList<>();

        for (AssetRef asset : assets) {

            // Resolve the asset within the authenticated client's scope.
            AssetView assetView =
                    assetLookup.findAsset(clientId, asset)
                            .orElseThrow(() ->
                                    NotFoundException.asset(asset.toString()));

            // Use a hypothetical policy if a replacement was supplied.
            // Otherwise, retain the asset's original policy.
            PolicyRef originalPolicy = assetView.policy();
            PolicyRef effectivePolicy =
                    replacements.getOrDefault(
                            originalPolicy,
                            originalPolicy);

            evaluatedPolicies.add(effectivePolicy);

            // Resolve the selected policy using the same client scope.
            PolicyView policyView =
                    policyLookup.findPolicy(clientId, effectivePolicy)
                            .orElseThrow(() ->
                                    NotFoundException.policy(
                                            effectivePolicy.toString()));

            // Evaluate the selected policy for the requested use.
            RuleOutcome outcome = policyRules.check(policyView, use);
            outcomes.add(outcome);

            // A denying policy contributes a blocking path explaining
            // which asset and policy caused the restriction.
            if (!outcome.allowed()) {
                BlockingPath blockingPath = blockingPathBuilder.build(
                        graph,
                        target,
                        asset,
                        effectivePolicy,
                        outcome.blockingField());

                blockingPaths.add(blockingPath);
            }

            // Collect obligations from the selected policy.
            // Obligations are reported even when the result is DENY.
            List<Obligation> obligations =
                    policyRules.obligations(asset, policyView);

            allObligations.addAll(obligations);
        }

        // Any denying policy makes the combined result DENY.
        Decision finalDecision = policyEvaluation.evaluate(outcomes);

        // Merge duplicate obligations using Module A's rules.
        List<Obligation> mergedObligations =
                policyRules.mergeObligations(allObligations);

        return new UseDecisionResult(
                target,
                use,
                finalDecision,
                blockingPaths,
                evaluatedPolicies,
                mergedObligations);
    }

    /**
     * Evaluates a requested use and persists the completed result.
     *
     * <p>Delegates evaluation to {@link #evaluate} and saves the
     * result using {@link DecisionAuditStore}.
     *
     * <p>Unlike evaluate() and evaluateWithReplacements(),
     * this method creates an audit record.
     *
     * @param clientId authenticated client identifier
     * @param target asset version being evaluated
     * @param use intended use being evaluated
     * @return persisted decision record containing its ID, timestamp,
     *         and evaluation result
     */
    @Override
    public UseDecisionRecord decideAndRecord(
            String clientId,
            AssetRef target,
            IntendedUse use) {

        UseDecisionResult result = evaluate(clientId, target, use);

        return decisionAuditStore.save(clientId, result);
    }
}
