package com.licensegraph.impact;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

/**
 * AI-assisted: JSON body for POST /api/impact-analyses (C10).
 *
 * <p>Bean Validation checks each field on its own and returns 400 before the service runs.
 * Rules that compare fields (target and change type pairing, currentVersion required for
 * policy-replaced, versions must differ) are checked in the service.
 *
 * @param targetType asset or policy
 * @param targetId id of the asset or policy that changed
 * @param previousVersion the version that was in use before the change
 * @param currentVersion the new policy version; only used for policy-replaced
 * @param changeType asset-withdrawn or policy-replaced
 */
public record ImpactRequest(
        @NotNull TargetType targetType,
        @NotBlank String targetId,
        @NotNull @Positive Integer previousVersion,
        @Positive Integer currentVersion,
        @NotNull ChangeType changeType) {
}