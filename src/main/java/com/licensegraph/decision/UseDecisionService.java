
package com.licensegraph.decision;

import com.licensegraph.common.AssetRef;
import com.licensegraph.common.IntendedUse;
import com.licensegraph.common.PolicyRef;
import java.util.Map;

/**
 * Evaluates intended use across an asset's lineage (Section 10, Module D).
 *
 * <p>{@code evaluate} and {@code evaluateWithReplacements} are pure
 * evaluation operations. Neither method persists decisions.
 * {@code decideAndRecord} evaluates and stores an audit row.
 *
 * <p>AI-assisted: Extended the evaluation contract to support
 * hypothetical policy-version replacements for T4 impact analysis.
 */
public interface UseDecisionService {

    UseDecisionResult evaluate(
            String clientId,
            AssetRef target,
            IntendedUse use);

    /**
     * Evaluates an intended use with hypothetical policy replacements.
     *
     * @param clientId authenticated client identifier
     * @param target asset being evaluated
     * @param use intended use being evaluated
     * @param replacements mapping of original policies to replacements
     * @return hypothetical use decision without persisting it
     */
    UseDecisionResult evaluateWithReplacements(
            String clientId,
            AssetRef target,
            IntendedUse use,
            Map<PolicyRef, PolicyRef> replacements);

    UseDecisionRecord decideAndRecord(
            String clientId,
            AssetRef target,
            IntendedUse use);
}
