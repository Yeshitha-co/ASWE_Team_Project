package com.licensegraph.impact;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.licensegraph.common.exception.BadRequestException;
import com.licensegraph.common.exception.ErrorCode;
import org.junit.jupiter.api.Test;

/**
 * AI-assisted: Unit tests for the cross-field rules of an impact request (C10, C17).
 * Each test names the partition it covers; see docs/testing/partitions-impact.md.
 */
class ImpactRequestValidatorTest {

    // Valid partitions

    @Test
    void assetWithdrawnWithoutCurrentVersionIsValid() {
        assertValid(request(TargetType.ASSET, ChangeType.ASSET_WITHDRAWN, 1, null));
    }

    @Test
    void policyReplacedWithNewerVersionIsValid() {
        assertValid(request(TargetType.POLICY, ChangeType.POLICY_REPLACED, 1, 2));
    }

    @Test
    void policyReplacedWithOlderVersionIsValid() {
        assertValid(request(TargetType.POLICY, ChangeType.POLICY_REPLACED, 2, 1));
    }

    // Invalid partitions

    @Test
    void assetTargetWithPolicyReplacedIsRejected() {
        assertRejected(request(TargetType.ASSET, ChangeType.POLICY_REPLACED, 1, 2),
                "asset target");
    }

    @Test
    void policyTargetWithAssetWithdrawnIsRejected() {
        assertRejected(request(TargetType.POLICY, ChangeType.ASSET_WITHDRAWN, 1, null),
                "policy target");
    }

    @Test
    void policyReplacedWithoutCurrentVersionIsRejected() {
        assertRejected(request(TargetType.POLICY, ChangeType.POLICY_REPLACED, 1, null),
                "currentVersion is required");
    }

    @Test
    void policyReplacedWithSameVersionIsRejected() {
        assertRejected(request(TargetType.POLICY, ChangeType.POLICY_REPLACED, 1, 1),
                "must differ");
    }

    @Test
    void sameLargeVersionsAreRejected() {
        assertRejected(request(TargetType.POLICY, ChangeType.POLICY_REPLACED, 1000, 1000),
                "must differ");
    }

    @Test
    void assetWithdrawnWithCurrentVersionIsRejected() {
        assertRejected(request(TargetType.ASSET, ChangeType.ASSET_WITHDRAWN, 1, 2),
                "only allowed for policy-replaced");
    }

    // Helpers

    private static ImpactRequest request(TargetType target, ChangeType change,
                                         Integer previous, Integer current) {
        return new ImpactRequest(target, "license-A", previous, current, change);
    }

    private static void assertValid(ImpactRequest request) {
        assertThatCode(() -> ImpactRequestValidator.validate(request)).doesNotThrowAnyException();
    }

    private static void assertRejected(ImpactRequest request, String messagePart) {
        assertThatThrownBy(() -> ImpactRequestValidator.validate(request))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining(messagePart)
                .satisfies(ex -> org.assertj.core.api.Assertions
                        .assertThat(((BadRequestException) ex).code())
                        .isEqualTo(ErrorCode.VALIDATION_ERROR));
    }
}