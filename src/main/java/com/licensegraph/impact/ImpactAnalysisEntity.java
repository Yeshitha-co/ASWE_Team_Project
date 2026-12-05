package com.licensegraph.impact;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import java.time.Instant;

/**
 * AI-assisted: One stored impact analysis (C14). Insert-only: rows are never updated.
 *
 * <p>The full {@link ImpactResult} is kept as JSON, the same approach Module D uses for
 * decision history. Only the columns used for lookups are separate.
 */
@Entity
@Table(name = "impact_analysis",
        indexes = @Index(name = "ix_impact_by_client", columnList = "client_id, impact_id"))
public class ImpactAnalysisEntity {

    @Id
    @Column(name = "impact_id", nullable = false, length = 36)
    private String impactId;

    @Column(name = "client_id", nullable = false)
    private String clientId;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "result_json", nullable = false, columnDefinition = "text")
    private String resultJson;

    /** Required by JPA; not used by application code. */
    protected ImpactAnalysisEntity() {
        // Hibernate creates instances through this constructor.
    }

    /** Creates a row for a finished analysis. */
    ImpactAnalysisEntity(String impactId, String clientId, Instant createdAt, String resultJson) {
        this.impactId = impactId;
        this.clientId = clientId;
        this.createdAt = createdAt;
        this.resultJson = resultJson;
    }

    String getResultJson() {
        return resultJson;
    }
}