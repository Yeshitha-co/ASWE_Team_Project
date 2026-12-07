package com.licensegraph.persistence;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.equalToIgnoringCase;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;

import com.licensegraph.LicenseGraphApplication;
import io.restassured.http.ContentType;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.web.servlet.context.ServletWebServerApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;

/**
 * AI-assisted: External integration test: data written through the API by every module is still
 * there after the whole service restarts on PostgreSQL (Module B, task B15).
 *
 * <p><b>Integrates with:</b> PostgreSQL through the {@code postgres} profile, and the full
 * service over HTTP: client registration and API keys (E), policies (A), assets (B), derivation
 * edges with their conflicts (C), stored decisions (D), a stored impact analysis (C, Operation 5)
 * and the compliance report built from all of them (D, Operation 6). The first application is
 * shut down completely before the second starts, so everything read back must come from the
 * database.
 *
 * <p>Reuses the request bodies of the module API tests ({@code AssetApiTest},
 * {@code DerivationApiTest}, {@code ImpactAnalysisApiTest}) with suffixed ids.
 *
 * <p>Ids carry a random suffix so repeated runs against the same database never collide. Runs
 * only when {@code DB_URL} is set (CI PostgreSQL service container, or a local database).
 */
@EnabledIfEnvironmentVariable(named = "DB_URL", matches = ".+")
class PostgresRestartApiIntegrationTest {

    private final String suffix = UUID.randomUUID().toString().substring(0, 8);
    private final String licenseA = "license-A-" + suffix;
    private final String datasetA = "dataset-A-" + suffix;
    private final String modelB = "model-B-" + suffix;

    @Test
    void everyModulesDataSurvivesRestart() {
        String apiKey;
        String otherKey;
        String decisionId;
        String impactId;

        try (ConfigurableApplicationContext first = startService()) {
            int port = portOf(first);
            apiKey = registerClient(port);
            otherKey = registerClient(port);

            call(port, apiKey).body("""
                    {"policyId": "%s", "version": 1, "commercialUse": false,
                     "redistribution": true, "derivatives": false, "aiTraining": true,
                     "attributionRequired": true, "shareAlike": false}
                    """.formatted(licenseA)).post("/api/policies").then().statusCode(201);
            registerAsset(port, apiKey, datasetA, "dataset").then().statusCode(201);
            registerAsset(port, apiKey, modelB, "model").then().statusCode(201);
            // license-A forbids derivatives, so this edge is stored with one conflict.
            call(port, apiKey).body("""
                    {"output": {"assetId": "%s", "version": 1},
                     "inputs": [{"assetId": "%s", "version": 1, "relation": "trained-on"}]}
                    """.formatted(modelB, datasetA)).post("/api/derivations")
                    .then().statusCode(201).body("conflicts", hasSize(1));
            decisionId = call(port, apiKey).body("""
                    {"assetId": "%s", "version": 1, "intendedUse": "commercial"}
                    """.formatted(modelB)).post("/api/use-decisions")
                    .then().statusCode(201).body("result.decision", equalTo("DENY"))
                    .extract().path("decisionId");
            // Operation 5: withdrawing dataset-A affects both assets and the stored decision.
            impactId = call(port, apiKey).body("""
                    {"targetType": "asset", "targetId": "%s", "previousVersion": 1,
                     "changeType": "asset-withdrawn"}
                    """.formatted(datasetA)).post("/api/impact-analyses")
                    .then().statusCode(201).body("affectedCount", equalTo(2))
                    .extract().path("impactId");
        }

        try (ConfigurableApplicationContext second = startService()) {
            int port = portOf(second);

            // E: the same API key still authenticates, because only its hash was stored.
            // A: the policy version and its terms.
            call(port, apiKey).get("/api/policies/{id}/versions/1", licenseA)
                    .then().statusCode(200)
                    .body("commercialUse", equalTo(false))
                    .body("derivatives", equalTo(false));
            // B: the asset and its exact policy link; a repeat is still a duplicate.
            call(port, apiKey).get("/api/assets/{id}/versions/1", modelB)
                    .then().statusCode(200)
                    .body("type", equalTo("model"))
                    .body("policy", equalTo(licenseA + ":v1"));
            registerAsset(port, apiKey, modelB, "model")
                    .then().statusCode(409).body("code", equalTo("DUPLICATE_ASSET_VERSION"));
            // C: the edge, read from both ends.
            call(port, apiKey).get("/api/assets/{id}/versions/1/ancestors", modelB)
                    .then().statusCode(200)
                    .body("nodes", hasItem(datasetA + ":v1"))
                    .body("edges.relation", contains("trained-on"));
            call(port, apiKey).get("/api/assets/{id}/versions/1/descendants", datasetA)
                    .then().statusCode(200)
                    .body("nodes", hasItem(modelB + ":v1"));
            // D: the stored decision, by id and in the history.
            call(port, apiKey).get("/api/use-decisions/{id}", decisionId)
                    .then().statusCode(200)
                    .body("result.decision", equalTo("DENY"));
            call(port, apiKey).queryParam("assetId", modelB).queryParam("version", 1)
                    .get("/api/use-decisions")
                    .then().statusCode(200)
                    .body("decisionId", hasItem(decisionId));
            // C, Operation 5: the stored analysis is read back, not computed again.
            call(port, apiKey).get("/api/impact-analyses/{id}", impactId)
                    .then().statusCode(200)
                    .body("affectedCount", equalTo(2))
                    .body("changedDecisions.decisionId", contains(decisionId))
                    .body("changedDecisions.newResult", contains("no-longer-valid"));
            // D, Operation 6: the report is built from the stored policy, assets, edge,
            // conflict and decision.
            call(port, apiKey).get("/api/assets/{id}/versions/1/compliance-report", modelB)
                    .then().statusCode(200)
                    .body("assets", hasSize(2))
                    .body("derivations.relation", contains("trained-on"))
                    .body("effectiveRestrictions.commercial.decision",
                            equalToIgnoringCase("deny"))
                    .body("decisionHistory.decisionId", contains(decisionId))
                    .body("conflicts.field", hasItem("derivatives"));
            // Client separation is kept too: the other client still sees nothing.
            call(port, otherKey).get("/api/assets/{id}/versions/1", modelB)
                    .then().statusCode(404);
            call(port, otherKey).get("/api/use-decisions/{id}", decisionId)
                    .then().statusCode(404);
            call(port, otherKey).get("/api/impact-analyses/{id}", impactId)
                    .then().statusCode(404).body("code", equalTo("IMPACT_NOT_FOUND"));
            call(port, otherKey).get("/api/assets/{id}/versions/1/compliance-report", modelB)
                    .then().statusCode(404).body("code", equalTo("ASSET_NOT_FOUND"));
        }
    }

    @Test
    void nulCharacterInMetadataIsRejectedNotReportedAsDuplicate() {
        // Regression test for the PMD finding fixed in AssetService: PostgreSQL cannot store NUL,
        // and the failed insert used to come back as 409 DUPLICATE_ASSET_VERSION.
        try (ConfigurableApplicationContext service = startService()) {
            int port = portOf(service);
            String apiKey = registerClient(port);
            call(port, apiKey).body("""
                    {"policyId": "%s", "version": 1, "commercialUse": true,
                     "redistribution": true, "derivatives": true, "aiTraining": true,
                     "attributionRequired": false, "shareAlike": false}
                    """.formatted(licenseA)).post("/api/policies").then().statusCode(201);

            call(port, apiKey).body("""
                    {"assetId": "%s", "version": 1, "type": "dataset", "policyId": "%s",
                     "policyVersion": 1, "metadata": "bad\\u0000byte"}
                    """.formatted(datasetA, licenseA)).post("/api/assets")
                    .then().statusCode(400).body("code", equalTo("VALIDATION_ERROR"));
            call(port, apiKey).get("/api/assets/{id}/versions/1", datasetA)
                    .then().statusCode(404);
        }
    }

    private Response registerAsset(int port, String apiKey, String assetId, String type) {
        return call(port, apiKey).body("""
                {"assetId": "%s", "version": 1, "type": "%s", "policyId": "%s",
                 "policyVersion": 1}
                """.formatted(assetId, type, licenseA)).post("/api/assets");
    }

    private static String registerClient(int port) {
        String apiKey = given().port(port).post("/api/clients")
                .then().statusCode(201).extract().path("apiKey");
        assertThat(apiKey).isNotBlank();
        return apiKey;
    }

    private static RequestSpecification call(int port, String apiKey) {
        return given().port(port).header("X-API-Key", apiKey).contentType(ContentType.JSON);
    }

    private static ConfigurableApplicationContext startService() {
        return new SpringApplicationBuilder(LicenseGraphApplication.class)
                .profiles("postgres")
                .properties("server.port=0")
                .run();
    }

    private static int portOf(ConfigurableApplicationContext context) {
        return ((ServletWebServerApplicationContext) context).getWebServer().getPort();
    }
}
