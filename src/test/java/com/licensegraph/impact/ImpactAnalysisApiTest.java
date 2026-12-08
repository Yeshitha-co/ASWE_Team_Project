package com.licensegraph.impact;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.equalToIgnoringCase;
import static org.hamcrest.Matchers.hasSize;

import com.licensegraph.support.ApiTestBase;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * AI-assisted: REST Assured API tests for Operation 5 (C15, C17).
 *
 * <p>Each test gets a fresh client from {@link ApiTestBase} and the T2 running example through
 * the real endpoints of Modules A, B, C and D: license-A:v1 forbids commercial use, Dataset-A
 * is on license-A:v1, Model-B was trained on Dataset-A, Model-C was fine-tuned from Model-B, and
 * one commercial-use decision for Model-C (DENY) is stored.
 */
class ImpactAnalysisApiTest extends ApiTestBase {

    private static final String WITHDRAW_DATASET_A = """
            { "targetType": "asset", "targetId": "dataset-A", "previousVersion": 1,
              "changeType": "asset-withdrawn" }
            """;

    private String denyDecisionId;

    /** Registers the running example and one stored DENY decision for Model-C. */
    @BeforeEach
    void registerRunningExample() {
        registerPolicy("license-A", 1, false);
        registerPolicy("license-A", 2, true);
        registerPolicy("license-A", 3, false);
        registerPolicy("license-B", 1, true);
        registerPolicy("license-C", 1, true);
        registerAsset("dataset-A", "dataset", "license-A");
        registerAsset("model-B", "model", "license-B");
        registerAsset("model-C", "model", "license-C");
        recordDerivation("model-B", "dataset-A", "trained-on");
        recordDerivation("model-C", "model-B", "fine-tuned-from");
        denyDecisionId = asCaller()
                .contentType("application/json")
                .body("""
                        { "assetId": "model-C", "version": 1, "intendedUse": "commercial" }
                        """)
                .when()
                .post("/api/use-decisions")
                .then()
                .statusCode(201)
                .body("result.decision", equalTo("DENY"))
                .extract()
                .path("decisionId");
    }

    @Test
    void assetWithdrawnListsChainWithPathsAndMarksDecisionNoLongerValid() {
        postImpact(WITHDRAW_DATASET_A)
                .statusCode(201)
                .body("affectedCount", equalTo(3))
                .body("affectedAssets.asset.assetId", contains("dataset-A", "model-B", "model-C"))
                .body("affectedAssets[2].path.assetId",
                        contains("model-C", "model-B", "dataset-A"))
                .body("changedDecisions", hasSize(1))
                .body("changedDecisions[0].decisionId", equalTo(denyDecisionId))
                .body("changedDecisions[0].oldResult", equalTo("deny"))
                .body("changedDecisions[0].newResult", equalTo("no-longer-valid"));
    }

    @Test
    void assetWithNoDescendantsAffectsOnlyItself() {
        postImpact("""
                { "targetType": "asset", "targetId": "model-C", "previousVersion": 1,
                  "changeType": "asset-withdrawn" }
                """)
                .statusCode(201)
                .body("affectedCount", equalTo(1))
                .body("affectedAssets[0].path.assetId", contains("model-C"))
                .body("changedDecisions", hasSize(1));
    }

    @Test
    void storedDecisionIsUnchangedAfterAnalysis() {
        postImpact(WITHDRAW_DATASET_A).statusCode(201);

        asCaller()
                .when()
                .get("/api/use-decisions/" + denyDecisionId)
                .then()
                .statusCode(200)
                .body("result.decision", equalTo("DENY"));
    }

    @Test
    void policyReplacedTurnsStoredDenyIntoAllow() {
        postImpact("""
                { "targetType": "policy", "targetId": "license-A", "previousVersion": 1,
                  "currentVersion": 2, "changeType": "policy-replaced" }
                """)
                .statusCode(201)
                .body("affectedCount", equalTo(3))
                .body("affectedAssets[2].path.assetId",
                        contains("model-C", "model-B", "dataset-A"))
                .body("changedDecisions", hasSize(1))
                .body("changedDecisions[0].decisionId", equalTo(denyDecisionId))
                .body("changedDecisions[0].oldResult", equalTo("deny"))
                .body("changedDecisions[0].newResult", equalTo("allow"));

        asCaller()
                .when()
                .get("/api/use-decisions/" + denyDecisionId)
                .then()
                .statusCode(200)
                .body("result.decision", equalTo("DENY"));
    }

    @Test
    void policyReplacedWithSameRulesChangesNoDecision() {
        postImpact("""
                { "targetType": "policy", "targetId": "license-A", "previousVersion": 1,
                  "currentVersion": 3, "changeType": "policy-replaced" }
                """)
                .statusCode(201)
                .body("affectedCount", equalTo(3))
                .body("changedDecisions", hasSize(0));
    }

    @Test
    void getReturnsTheStoredAnalysis() {
        String impactId = postImpact(WITHDRAW_DATASET_A)
                .statusCode(201)
                .extract()
                .path("impactId");

        asCaller()
                .when()
                .get("/api/impact-analyses/" + impactId)
                .then()
                .statusCode(200)
                .body("impactId", equalTo(impactId))
                .body("affectedCount", equalTo(3));
    }

    @Test
    void getUnknownIdIs404() {
        asCaller()
                .when()
                .get("/api/impact-analyses/does-not-exist")
                .then()
                .statusCode(404)
                .body("code", equalTo("IMPACT_NOT_FOUND"));
    }

    @Test
    void anotherClientCannotReadTheAnalysis() {
        String impactId = postImpact(WITHDRAW_DATASET_A)
                .statusCode(201)
                .extract()
                .path("impactId");
        String otherKey = registerAnotherClient().jsonPath().getString("apiKey");

        given()
                .header("X-API-Key", otherKey)
                .when()
                .get("/api/impact-analyses/" + impactId)
                .then()
                .statusCode(404)
                .body("code", equalTo("IMPACT_NOT_FOUND"));
    }

    @Test
    void wrongTargetAndChangePairIs400() {
        postImpact("""
                { "targetType": "asset", "targetId": "dataset-A", "previousVersion": 1,
                  "currentVersion": 2, "changeType": "policy-replaced" }
                """)
                .statusCode(400)
                .body("code", equalTo("VALIDATION_ERROR"));
    }

    @Test
    void versionZeroIs400() {
        postImpact("""
                { "targetType": "asset", "targetId": "dataset-A", "previousVersion": 0,
                  "changeType": "asset-withdrawn" }
                """)
                .statusCode(400)
                .body("code", equalTo("VALIDATION_ERROR"));
    }

    @Test
    void unknownAssetIs404() {
        postImpact("""
                { "targetType": "asset", "targetId": "nope", "previousVersion": 1,
                  "changeType": "asset-withdrawn" }
                """)
                .statusCode(404)
                .body("code", equalTo("ASSET_NOT_FOUND"));
    }

    @Test
    void unknownPreviousPolicyIs404() {
        postImpact("""
                { "targetType": "policy", "targetId": "license-Z", "previousVersion": 1,
                  "currentVersion": 2, "changeType": "policy-replaced" }
                """)
                .statusCode(404)
                .body("code", equalTo("POLICY_NOT_FOUND"));
    }

    @Test
    void unknownCurrentPolicyVersionIs422() {
        postImpact("""
                { "targetType": "policy", "targetId": "license-A", "previousVersion": 1,
                  "currentVersion": 9, "changeType": "policy-replaced" }
                """)
                .statusCode(422)
                .body("code", equalTo("UNKNOWN_POLICY_REFERENCE"));
    }

    @Test
    void missingApiKeyIs401() {
        given()
                .contentType("application/json")
                .body(WITHDRAW_DATASET_A)
                .when()
                .post("/api/impact-analyses")
                .then()
                .statusCode(401);
    }

    @Test
    void policyReplacedTurnsStoredAllowIntoDeny() {
        asCaller()
                .contentType("application/json")
                .body("""
                        { "assetId": "dataset-X", "version": 1, "type": "dataset",
                          "policyId": "license-A", "policyVersion": 2 }
                        """)
                .when()
                .post("/api/assets")
                .then()
                .statusCode(201);
        String allowDecisionId = asCaller()
                .contentType("application/json")
                .body("""
                        { "assetId": "dataset-X", "version": 1, "intendedUse": "commercial" }
                        """)
                .when()
                .post("/api/use-decisions")
                .then()
                .statusCode(201)
                .body("result.decision", equalToIgnoringCase("allow"))
                .extract()
                .path("decisionId");

        postImpact("""
                { "targetType": "policy", "targetId": "license-A", "previousVersion": 2,
                  "currentVersion": 3, "changeType": "policy-replaced" }
                """)
                .statusCode(201)
                .body("affectedCount", equalTo(1))
                .body("changedDecisions", hasSize(1))
                .body("changedDecisions[0].decisionId", equalTo(allowDecisionId))
                .body("changedDecisions[0].oldResult", equalTo("allow"))
                .body("changedDecisions[0].newResult", equalTo("deny"));
    }

    @Test
    void diamondListsEachAssetOnceWithShortestPath() {
        registerAsset("model-D", "model", "license-B");
        registerAsset("model-E", "model", "license-B");
        recordDerivation("model-D", "dataset-A", "trained-on");
        recordDerivation("model-E", "model-B", "derived-from");
        recordDerivation("model-E", "model-D", "derived-from");

        postImpact(WITHDRAW_DATASET_A)
                .statusCode(201)
                .body("affectedCount", equalTo(5))
                .body("affectedAssets.asset.assetId",
                        contains("dataset-A", "model-B", "model-D", "model-C", "model-E"))
                .body("affectedAssets[4].path.assetId",
                        contains("model-E", "model-B", "dataset-A"));
    }

    @Test
    void policyWithNoAssetsAffectsNothing() {
        postImpact("""
                { "targetType": "policy", "targetId": "license-A", "previousVersion": 3,
                  "currentVersion": 2, "changeType": "policy-replaced" }
                """)
                .statusCode(201)
                .body("affectedCount", equalTo(0))
                .body("changedDecisions", hasSize(0));
    }

    @Test
    void anotherClientsAssetIs404() {
        String otherKey = registerAnotherClient().jsonPath().getString("apiKey");

        given()
                .header("X-API-Key", otherKey)
                .contentType("application/json")
                .body(WITHDRAW_DATASET_A)
                .when()
                .post("/api/impact-analyses")
                .then()
                .statusCode(404)
                .body("code", equalTo("ASSET_NOT_FOUND"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidBodies")
    void invalidFieldGives400(String name, String body) {
        postImpact(body)
                .statusCode(400)
                .body("code", equalTo("VALIDATION_ERROR"));
    }

    static Stream<Arguments> invalidBodies() {
        return Stream.of(
                Arguments.of("unknown targetType", """
                        { "targetType": "banana", "targetId": "dataset-A",
                          "previousVersion": 1, "changeType": "asset-withdrawn" }"""),
                Arguments.of("missing targetType", """
                        { "targetId": "dataset-A", "previousVersion": 1,
                          "changeType": "asset-withdrawn" }"""),
                Arguments.of("blank targetId", """
                        { "targetType": "asset", "targetId": "  ",
                          "previousVersion": 1, "changeType": "asset-withdrawn" }"""),
                Arguments.of("negative previousVersion", """
                        { "targetType": "asset", "targetId": "dataset-A",
                          "previousVersion": -1, "changeType": "asset-withdrawn" }"""),
                Arguments.of("missing previousVersion", """
                        { "targetType": "asset", "targetId": "dataset-A",
                          "changeType": "asset-withdrawn" }"""),
                Arguments.of("non-numeric previousVersion", """
                        { "targetType": "asset", "targetId": "dataset-A",
                          "previousVersion": "one", "changeType": "asset-withdrawn" }"""),
                Arguments.of("unknown changeType", """
                        { "targetType": "asset", "targetId": "dataset-A",
                          "previousVersion": 1, "changeType": "asset-deleted" }"""),
                Arguments.of("missing changeType", """
                        { "targetType": "asset", "targetId": "dataset-A",
                          "previousVersion": 1 }"""));
    }

    // Helpers

    private io.restassured.response.ValidatableResponse postImpact(String body) {
        return asCaller()
                .contentType("application/json")
                .body(body)
                .when()
                .post("/api/impact-analyses")
                .then();
    }

    private void registerPolicy(String policyId, int version, boolean commercialUse) {
        asCaller()
                .contentType("application/json")
                .body("""
                        { "policyId": "%s", "version": %d, "commercialUse": %b,
                          "redistribution": true, "derivatives": true, "aiTraining": true,
                          "attributionRequired": true, "shareAlike": false }
                        """.formatted(policyId, version, commercialUse))
                .when()
                .post("/api/policies")
                .then()
                .statusCode(201);
    }

    private void registerAsset(String assetId, String type, String policyId) {
        asCaller()
                .contentType("application/json")
                .body("""
                        { "assetId": "%s", "version": 1, "type": "%s",
                          "policyId": "%s", "policyVersion": 1 }
                        """.formatted(assetId, type, policyId))
                .when()
                .post("/api/assets")
                .then()
                .statusCode(201);
    }

    private void recordDerivation(String output, String input, String relation) {
        asCaller()
                .contentType("application/json")
                .body("""
                        { "output": { "assetId": "%s", "version": 1 },
                          "inputs": [ { "assetId": "%s", "version": 1, "relation": "%s" } ] }
                        """.formatted(output, input, relation))
                .when()
                .post("/api/derivations")
                .then()
                .statusCode(201);
    }
}