
package com.licensegraph.decision;

import com.licensegraph.common.AssetRef;

/**
 * Generates read-only compliance reports for asset versions.
 *
 * <p>The report includes lineage, effective restrictions,
 * attribution obligations, decision history, and conflicts.
 *
 * <p>AI-assisted: Defined the T4 compliance report service
 * contract for Operation 6.
 */
public interface ComplianceReportService {

    /**
     * Generates a compliance report for the requested asset.
     *
     * @param clientId authenticated client identifier
     * @param asset asset version to report on
     * @param includeHistory whether to include all saved decisions
     * @return complete read-only compliance report
     */
    ComplianceReport report(
            String clientId,
            AssetRef asset,
            boolean includeHistory);
}
