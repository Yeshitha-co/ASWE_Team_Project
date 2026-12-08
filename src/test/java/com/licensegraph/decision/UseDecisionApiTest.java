package com.licensegraph.decision;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.notNullValue;

import com.licensegraph.support.ApiTestBase;
import io.restassured.response.ValidatableResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * AI-assisted
 *
 * <p>Uses Module E's ApiTestBase and real policy, asset, decision, security, and audit
 * components. Each test registers its own client, policy, and asset through public APIs.
 */
class UseDecisionApiTest extends ApiTestBase {

    private static final String DECISIONS = "/api/use-decisions";
    private static final String MODEL_ID = "model-C";
    private static final String POLICY_ID = "license-restricted";

    /** Registers a policy that disallows commercial use and one asset using it. */
    @BeforeEach
    void registerScenario() {
        asCaller()
                .contentType("application/json")
                .body("""
                        { "policyId": "license-restricted", "version": 1,
                          "commercialUse": false, "redistribution": true,
                          "derivatives": true, "aiTraining": true,
                          "attributionRequired": true, "shareAlike": false }
                        """)
                .when()
                .post("/api/policies")
                .then()
                .statusCode(201);

        registerAssetVersion(1);
    }

    private void registerAssetVersion(int version) {
        asCaller()
                .contentType("application/json")
                .body("""
                        { "assetId": "%s", "version": %d, "type": "model",
                          "policyId": "%s", "policyVersion": 1 }
                        """.formatted(MODEL_ID, version, POLICY_ID))
                .when()
                .post("/api/assets")
                .then()
                .statusCode(201);
    }

    private ValidatableResponse postDecision(String body) {
        return asCaller()
                .contentType("application/json")
                .body(body)
                .when()
                .post(DECISIONS)
                .then();
    }

    private static String decisionBody(String use, int version) {
        return """
                { "assetId": "model-C", "version": %d,
                  "intendedUse": "%s" }
                """.formatted(version, use);
    }

    private String saveDecision(String use) {
        return postDecision(decisionBody(use, 1))
                .statusCode(201)
                .extract()
                .path("decisionId");
    }

    /** A valid POST evaluates the real restrictive policy and creates an audit entry. */
    @Test
    void postCreatesDeniedDecisionWithAuditId() {
        postDecision(decisionBody("commercial", 1))
                .statusCode(201)
                .body("decisionId", notNullValue())
                .body("evaluatedAt", notNullValue())
                .body("result.target", equalTo("model-C:v1"))
                .body("result.decision", equalTo("DENY"))
                .body("result.blockingPaths", hasSize(1))
                .body("result.evaluatedPolicies[0]", equalTo("license-restricted:v1"));
    }

    /** The other four valid intended uses are allowed by the test policy. */
    @ParameterizedTest
    @ValueSource(strings = {"redistribution", "derivative", "ai-training", "internal"})
    void postAcceptsOtherValidIntendedUses(String use) {
        postDecision(decisionBody(use, 1))
                .statusCode(201)
                .body("result.decision", equalTo("ALLOW"))
                .body("result.blockingPaths", hasSize(0));
    }

    /** Version 2 is valid, just above the minimum version of 1. */
    @Test
    void postAcceptsVersionAboveLowerBoundary() {
        registerAssetVersion(2);
        postDecision(decisionBody("internal", 2))
                .statusCode(201)
                .body("result.target", equalTo("model-C:v2"));
    }

    /** An omitted assetId is rejected before any decision is recorded. */
    @Test
    void postWithoutAssetIdReturns400() {
        postDecision("""
                { "version": 1, "intendedUse": "commercial" }
                """)
                .statusCode(400)
                .body("code", equalTo("VALIDATION_ERROR"));
    }

    /** Blank and whitespace-only asset IDs are invalid. */
    @ParameterizedTest
    @ValueSource(strings = {"", "   "})
    void postWithBlankAssetIdReturns400(String assetId) {
        postDecision("""
                { "assetId": "%s", "version": 1, "intendedUse": "commercial" }
                """.formatted(assetId))
                .statusCode(400)
                .body("code", equalTo("VALIDATION_ERROR"));
    }

    /** Boundary values 0 and -1 are below the minimum allowed version. */
    @ParameterizedTest
    @ValueSource(ints = {0, -1})
    void postWithNonPositiveVersionReturns400(int version) {
        postDecision(decisionBody("commercial", version))
                .statusCode(400)
                .body("code", equalTo("VALIDATION_ERROR"));
    }

    @Test
    void postWithoutVersionReturns400() {
        postDecision("""
                { "assetId": "model-C", "intendedUse": "commercial" }
                """)
                .statusCode(400)
                .body("code", equalTo("VALIDATION_ERROR"));
    }

    @Test
    void postWithNonnumericVersionReturns400() {
        postDecision("""
                { "assetId": "model-C", "version": "one",
                  "intendedUse": "commercial" }
                """)
                .statusCode(400)
                .body("code", equalTo("VALIDATION_ERROR"));
    }

    @Test
    void postWithoutIntendedUseReturns400() {
        postDecision("""
                { "assetId": "model-C", "version": 1 }
                """)
                .statusCode(400)
                .body("code", equalTo("VALIDATION_ERROR"));
    }

    @Test
    void postWithUnknownIntendedUseReturns400() {
        postDecision(decisionBody("resell", 1))
                .statusCode(400)
                .body("code", equalTo("INVALID_INTENDED_USE"))
                .body("details.field", equalTo("intendedUse"));
    }

    @Test
    void postForUnknownAssetReturns404() {
        postDecision("""
                { "assetId": "ghost", "version": 1, "intendedUse": "commercial" }
                """)
                .statusCode(404)
                .body("code", equalTo("ASSET_NOT_FOUND"));
    }

    /** Reading the saved decision by id returns the original result. */
    @Test
    void getByIdReturnsSavedDecision() {
        String decisionId = saveDecision("commercial");

        asCaller()
                .when()
                .get(DECISIONS + "/" + decisionId)
                .then()
                .statusCode(200)
                .body("decisionId", equalTo(decisionId))
                .body("result.target", equalTo("model-C:v1"))
                .body("result.decision", equalTo("DENY"));
    }

    @Test
    void getByIdForUnknownDecisionReturns404() {
        asCaller()
                .when()
                .get(DECISIONS + "/does-not-exist")
                .then()
                .statusCode(404)
                .body("code", equalTo("DECISION_NOT_FOUND"));
    }

    /** A second client cannot read the original client's saved decision. */
    @Test
    void getByIdForAnotherClientReturns404() {
        String decisionId = saveDecision("commercial");
        String otherKey = registerAnotherClient().jsonPath().getString("apiKey");

        given()
                .header("X-API-Key", otherKey)
                .when()
                .get(DECISIONS + "/" + decisionId)
                .then()
                .statusCode(404)
                .body("code", equalTo("DECISION_NOT_FOUND"));
    }

    /** History lists the client's saved decisions without creating new entries. */
    @Test
    void historyReturnsAllSavedDecisions() {
        saveDecision("commercial");
        saveDecision("internal");

        asCaller()
                .queryParam("assetId", MODEL_ID)
                .queryParam("version", 1)
                .when()
                .get(DECISIONS)
                .then()
                .statusCode(200)
                .body("$", hasSize(2));
    }

    @Test
    void historyForOwnedAssetWithoutDecisionsIsEmpty() {
        asCaller()
                .queryParam("assetId", MODEL_ID)
                .queryParam("version", 1)
                .when()
                .get(DECISIONS)
                .then()
                .statusCode(200)
                .body("$", hasSize(0));
    }

    @Test
    void historyWithoutAssetIdReturns400() {
        asCaller()
                .queryParam("version", 1)
                .when()
                .get(DECISIONS)
                .then()
                .statusCode(400)
                .body("code", equalTo("VALIDATION_ERROR"))
                .body("details.field", equalTo("assetId"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   "})
    void historyWithBlankAssetIdReturns400(String assetId) {
        asCaller()
                .queryParam("assetId", assetId)
                .queryParam("version", 1)
                .when()
                .get(DECISIONS)
                .then()
                .statusCode(400)
                .body("code", equalTo("VALIDATION_ERROR"));
    }

    @Test
    void historyWithoutVersionReturns400() {
        asCaller()
                .queryParam("assetId", MODEL_ID)
                .when()
                .get(DECISIONS)
                .then()
                .statusCode(400)
                .body("code", equalTo("VALIDATION_ERROR"))
                .body("details.field", equalTo("version"));
    }

    @ParameterizedTest
    @ValueSource(ints = {0, -1})
    void historyWithNonPositiveVersionReturns400(int version) {
        asCaller()
                .queryParam("assetId", MODEL_ID)
                .queryParam("version", version)
                .when()
                .get(DECISIONS)
                .then()
                .statusCode(400)
                .body("code", equalTo("VALIDATION_ERROR"));
    }

    @Test
    void historyWithNonnumericVersionReturns400() {
        asCaller()
                .queryParam("assetId", MODEL_ID)
                .queryParam("version", "abc")
                .when()
                .get(DECISIONS)
                .then()
                .statusCode(400);
    }

    @Test
    void historyForUnknownAssetReturns404() {
        asCaller()
                .queryParam("assetId", "ghost")
                .queryParam("version", 1)
                .when()
                .get(DECISIONS)
                .then()
                .statusCode(404)
                .body("code", equalTo("DECISION_NOT_FOUND"));
    }

    /** A second client receives 404, not an empty history for somebody else's asset. */
    @Test
    void historyForAnotherClientsAssetReturns404() {
        saveDecision("commercial");
        String otherKey = registerAnotherClient().jsonPath().getString("apiKey");

        given()
                .header("X-API-Key", otherKey)
                .queryParam("assetId", MODEL_ID)
                .queryParam("version", 1)
                .when()
                .get(DECISIONS)
                .then()
                .statusCode(404)
                .body("code", equalTo("DECISION_NOT_FOUND"));
    }

    @Test
    void postForAnotherClientsAssetReturns404() {
        String otherKey = registerAnotherClient().jsonPath().getString("apiKey");

        given()
                .header("X-API-Key", otherKey)
                .contentType("application/json")
                .body(decisionBody("commercial", 1))
                .when()
                .post(DECISIONS)
                .then()
                .statusCode(404)
                .body("code", equalTo("ASSET_NOT_FOUND"));
    }

    @Test
    void postWithoutApiKeyReturns401() {
        given()
                .contentType("application/json")
                .body(decisionBody("commercial", 1))
                .when()
                .post(DECISIONS)
                .then()
                .statusCode(401)
                .body("code", equalTo("MISSING_API_KEY"));
    }

    @Test
    void getEndpointsWithoutApiKeyReturn401() {
        given()
                .when()
                .get(DECISIONS + "/does-not-exist")
                .then()
                .statusCode(401)
                .body("code", equalTo("MISSING_API_KEY"));

        given()
                .queryParam("assetId", MODEL_ID)
                .queryParam("version", 1)
                .when()
                .get(DECISIONS)
                .then()
                .statusCode(401)
                .body("code", equalTo("MISSING_API_KEY"));
    }

    @Test
    void invalidApiKeyReturns401() {
        given()
                .header("X-API-Key", "not-a-valid-api-key")
                .when()
                .get(DECISIONS)
                .then()
                .statusCode(401)
                .body("code", equalTo("INVALID_API_KEY"));
    }
}
