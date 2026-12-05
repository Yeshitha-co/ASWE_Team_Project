package com.licensegraph.decision;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasSize;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import com.licensegraph.support.ApiTestBase;
import io.restassured.response.Response;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Runs compliance-report API tests through the real HTTP application.
 *
 * <p>Registers policies, assets, and derivations using the public APIs.
 * Tests client isolation, validation, lineage, obligations, and decision history.
 *
 * <p>AI-assisted: T4 Module D full HTTP integration tests.
 */
class ComplianceReportApiTest extends ApiTestBase {

    private static final String REPORT =
            "/api/assets/model-C/versions/1/compliance-report";

    /** Registers a three-asset chain with an upstream restricted license. */
    @BeforeEach
    void registerScenario() {
        registerPolicy("license-restricted", false, true);
        registerPolicy("license-open", true, false);
        registerAsset("dataset-A", "dataset", "license-restricted");
        registerAsset("model-B", "model", "license-open");
        registerAsset("model-C", "model", "license-open");
        recordDerivation("model-B", "dataset-A", "trained-on");
        recordDerivation("model-C", "model-B", "fine-tuned-from");
    }

    private void registerPolicy(
            String policyId, boolean commercialUse, boolean attributionRequired) {
        asCaller()
                .contentType("application/json")
                .body("""
                        { "policyId": "%s", "version": 1,
                          "commercialUse": %b, "redistribution": true,
                          "derivatives": true, "aiTraining": true,
                          "attributionRequired": %b, "shareAlike": false }
                        """.formatted(policyId, commercialUse, attributionRequired))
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
                          "inputs": [ { "assetId": "%s", "version": 1,
                                        "relation": "%s" } ] }
                        """.formatted(output, input, relation))
                .when()
                .post("/api/derivations")
                .then()
                .statusCode(201);
    }

    private void recordDecision(String intendedUse) {
        asCaller()
                .contentType("application/json")
                .body("""
                        { "assetId": "model-C", "version": 1,
                          "intendedUse": "%s" }
                        """.formatted(intendedUse))
                .when()
                .post("/api/use-decisions")
                .then()
                .statusCode(201);
    }

    /** Verifies ancestry, all five use decisions, and inherited attribution. */
    @Test
    void reportIncludesLineageRestrictionsAndAttribution() {
        Response response = asCaller()
                .when()
                .get(REPORT)
                .then()
                .statusCode(200)
                .body("target.assetId", equalTo("model-C"))
                .body("target.version", equalTo(1))
                .body("assets", hasSize(3))
                .body("derivations", hasSize(2))
                .body("attributions", hasSize(1))
                .body("attributions[0].obligation.source.assetId", equalTo("dataset-A"))
                .body("attributions[0].paths", hasSize(1))
                .body("attributions[0].paths[0]", hasSize(3))
                .body("decisionHistory", hasSize(0))
                .extract()
                .response();

        Map<String, Object> restrictions =
                response.jsonPath().getMap("effectiveRestrictions");
        assertEquals(5, restrictions.size());

        // Support either enum-style or JSON-style map keys.
        Object commercial = restrictions.containsKey("COMMERCIAL")
                ? restrictions.get("COMMERCIAL") : restrictions.get("commercial");
        assertNotNull(commercial);
        Map<?, ?> commercialResult = (Map<?, ?>) commercial;
        assertEquals("deny", commercialResult.get("decision"));
    }

    /** A diamond must return one obligation with both ancestry paths. */
    @Test
    void diamondLineageRetainsBothAttributionPaths() {
        registerAsset("model-D", "model", "license-open");
        recordDerivation("model-D", "dataset-A", "trained-on");
        recordDerivation("model-C", "model-D", "merged-from");

        asCaller()
                .when()
                .get(REPORT)
                .then()
                .statusCode(200)
                .body("assets", hasSize(4))
                .body("derivations", hasSize(4))
                .body("attributions", hasSize(1))
                .body("attributions[0].paths", hasSize(2))
                .body("attributions[0].paths[0]", hasSize(3))
                .body("attributions[0].paths[1]", hasSize(3));
    }

    /** Omitting includeHistory must keep only the latest record per use. */
    @Test
    void defaultHistoryReturnsLatestRecordPerUse() {
        recordDecision("commercial");
        recordDecision("commercial");
        recordDecision("ai-training");

        asCaller()
                .when()
                .get(REPORT)
                .then()
                .statusCode(200)
                .body("decisionHistory", hasSize(2));
    }

    /** Explicit true must return every stored audit record. */
    @Test
    void fullHistoryReturnsAllSavedDecisions() {
        recordDecision("commercial");
        recordDecision("commercial");
        recordDecision("ai-training");

        asCaller()
                .queryParam("includeHistory", "true")
                .when()
                .get(REPORT)
                .then()
                .statusCode(200)
                .body("decisionHistory", hasSize(3));
    }

    /** An explicit false value must use the default latest-only behavior. */
    @Test
    void explicitFalseReturnsLatestOnly() {
        recordDecision("commercial");
        recordDecision("commercial");

        asCaller()
                .queryParam("includeHistory", "false")
                .when()
                .get(REPORT)
                .then()
                .statusCode(200)
                .body("decisionHistory", hasSize(1));
    }

    /** Generating a report must not append audit records. */
    @Test
    void generatingReportDoesNotSaveDecisions() {
        asCaller().when().get(REPORT).then().statusCode(200);
        asCaller().when().get(REPORT).then().statusCode(200);

        asCaller()
                .queryParam("assetId", "model-C")
                .queryParam("version", 1)
                .when()
                .get("/api/use-decisions")
                .then()
                .statusCode(200)
                .body("$", hasSize(0));
    }

    /** An unrecognized query value must produce a validation error. */
    @Test
    void invalidHistoryParameterReturns400() {
        asCaller()
                .queryParam("includeHistory", "yes")
                .when()
                .get(REPORT)
                .then()
                .statusCode(400)
                .body("code", equalTo("VALIDATION_ERROR"))
                .body("details.field", equalTo("includeHistory"));
    }

    /** Bad path versions must be validation errors rather than server errors. */
    @Test
    void invalidVersionsReturn400() {
        for (String version : List.of("abc", "0", "-1")) {
            asCaller()
                    .when()
                    .get("/api/assets/model-C/versions/{version}/compliance-report", version)
                    .then()
                    .statusCode(400)
                    .body("code", equalTo("VALIDATION_ERROR"))
                    .body("details.field", equalTo("version"));
        }
    }

    /** An unknown asset must be reported as not found. */
    @Test
    void unknownAssetReturns404() {
        asCaller()
                .when()
                .get("/api/assets/ghost/versions/1/compliance-report")
                .then()
                .statusCode(404)
                .body("code", equalTo("ASSET_NOT_FOUND"));
    }

    /** A second client must not see the first client's report. */
    @Test
    void anotherClientsAssetReturns404() {
        String otherKey = registerAnotherClient().jsonPath().getString("apiKey");

        given()
                .header("X-API-Key", otherKey)
                .when()
                .get(REPORT)
                .then()
                .statusCode(404)
                .body("code", equalTo("ASSET_NOT_FOUND"));
    }

    /** Authentication is enforced by the real API-key filter. */
    @Test
    void missingApiKeyReturns401() {
        given()
                .when()
                .get(REPORT)
                .then()
                .statusCode(401)
                .body("code", equalTo("MISSING_API_KEY"));
    }

    /** An invalid API key must also be rejected by the filter. */
    @Test
    void invalidApiKeyReturns401() {
        given()
                .header("X-API-Key", "not-a-valid-api-key")
                .when()
                .get(REPORT)
                .then()
                .statusCode(401)
                .body("code", equalTo("INVALID_API_KEY"));
    }

    /**
     * AI-assisted: D15-B verifies that the compliance report includes
     * conflicts stored by Module C when recording a derivation.
     */
    @Test
    void reportIncludesStoredPolicyConflicts() {
        // Register a policy that forbids creating derivatives.
        asCaller()
                .contentType("application/json")
                .body("""
                        { "policyId": "license-no-derivatives", "version": 1,
                          "commercialUse": true, "redistribution": true,
                          "derivatives": false, "aiTraining": true,
                          "attributionRequired": false, "shareAlike": false }
                        """)
                .when()
                .post("/api/policies")
                .then()
                .statusCode(201);

        // Register a dataset using the restrictive policy.
        registerAsset(
                "dataset-conflicted",
                "dataset",
                "license-no-derivatives");

        // Deriving model-B from this dataset records a policy conflict.
        asCaller()
                .contentType("application/json")
                .body("""
                        {
                          "output": { "assetId": "model-B", "version": 1 },
                          "inputs": [
                            {
                              "assetId": "dataset-conflicted",
                              "version": 1,
                              "relation": "trained-on"
                            }
                          ]
                        }
                        """)
                .when()
                .post("/api/derivations")
                .then()
                .statusCode(201)
                .body("conflicts", hasSize(1))
                .body("conflicts[0].field", equalTo("derivatives"));

        // model-C inherits the conflict through model-B.

        // model-C inherits the conflict through model-B.
        asCaller()
                .when()
                .get(REPORT)
                .then()
                .statusCode(200)
                .body("conflicts", hasSize(1))
                .body("conflicts[0].source.assetId",
                        equalTo("dataset-conflicted"))
                .body("conflicts[0].source.version",
                        equalTo(1))
                .body("conflicts[0].policy.policyId",
                        equalTo("license-no-derivatives"))
                .body("conflicts[0].policy.version",
                        equalTo(1))
                .body("conflicts[0].field",
                        equalTo("derivatives"));

    }

}
