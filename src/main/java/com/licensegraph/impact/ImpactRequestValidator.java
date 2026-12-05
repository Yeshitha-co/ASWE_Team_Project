package com.licensegraph.impact;

import com.licensegraph.common.exception.BadRequestException;
import com.licensegraph.common.exception.ErrorCode;

/**
 * AI-assisted: Checks the rules of an impact request that compare fields (C10). Field-level
 * rules (required, positive) are already enforced by Bean Validation on {@link ImpactRequest}.
 * Every failure is 400 VALIDATION_ERROR.
 */
final class ImpactRequestValidator {

    private ImpactRequestValidator() {
        // Static helper only; never instantiated.
    }

    /** Throws 400 VALIDATION_ERROR when the fields do not fit together. */
    static void validate(ImpactRequest request) {
        if (request.targetType() == TargetType.ASSET
                && request.changeType() != ChangeType.ASSET_WITHDRAWN) {
            throw invalid("An asset target needs changeType asset-withdrawn");
        }
        if (request.targetType() == TargetType.POLICY
                && request.changeType() != ChangeType.POLICY_REPLACED) {
            throw invalid("A policy target needs changeType policy-replaced");
        }
        if (request.changeType() == ChangeType.POLICY_REPLACED) {
            if (request.currentVersion() == null) {
                throw invalid("currentVersion is required for policy-replaced");
            }
            if (request.currentVersion().equals(request.previousVersion())) {
                throw invalid("currentVersion must differ from previousVersion");
            }
        } else if (request.currentVersion() != null) {
            throw invalid("currentVersion is only allowed for policy-replaced");
        }
    }

    private static BadRequestException invalid(String message) {
        return new BadRequestException(ErrorCode.VALIDATION_ERROR, message);
    }
}