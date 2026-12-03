package com.licensegraph.impact;

import java.util.Optional;

/**
 * AI-assisted: Operation 5, impact analysis (Section 9, Module C).
 *
 * <p>Implemented by Module C and used by its controller. Every call is scoped to the
 * calling client. Running an analysis stores one new record and never changes a stored
 * decision.
 */
public interface ImpactAnalysisService {

    /**
     * Finds every asset downstream of the changed target and the stored decisions whose
     * result would change, then stores the result.
     *
     * @param clientId the calling client
     * @param request a request that already passed field validation
     * @return the stored result with its new impactId
     */
    ImpactResult analyze(String clientId, ImpactRequest request);

    /**
     * Loads a stored analysis.
     *
     * @param clientId the calling client
     * @param impactId id returned by {@link #analyze}
     * @return the result, or empty when the id is unknown or belongs to another client
     */
    Optional<ImpactResult> findById(String clientId, String impactId);
}