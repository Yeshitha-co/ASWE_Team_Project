package com.licensegraph.impact;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * AI-assisted: Data access for stored impact analyses (C14). Used only inside the impact
 * package.
 */
interface ImpactAnalysisRepository extends JpaRepository<ImpactAnalysisEntity, String> {

    /** Finds one analysis only if it belongs to the client; another client's id gives empty. */
    Optional<ImpactAnalysisEntity> findByImpactIdAndClientId(String impactId, String clientId);
}