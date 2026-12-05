package com.licensegraph.security;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import com.licensegraph.support.ApiTestBase;
import io.restassured.response.Response;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * AI-assisted: API-key and client-isolation checks for Operations 5 and 6 (E15, E17).
 *
 * <p>Missing and invalid keys are rejected before the controller runs. A second client reading
 * the first client's report or impact id gets the same 404 as an unknown id.
 */
class OperationsSecurityApiTest extends ApiTestBase {

    private static final String impactPath = "/api/impact-analyses";
    private static final String reportPath =
            "/api/assets/dataset-A/versions/1/compliance-report";

    private String otherKey;

    @BeforeEach
    void registerSecondClient() {
        otherKey = registerAnotherClient().jsonPath().getString("apiKey");
    }

    @Test
    void twoRegisteredClientsReceiveIndependentKeys() {
        Response second = registerAnotherClient();
        String otherId = second.jsonPath().getString("clientId");
        String anotherKey = second.jsonPath().getString("apiKey");

        assertNotEquals(clientId, otherId);
        assertNotEquals(apiKey, anotherKey);
        assertNotEquals(otherKey, anotherKey);
    }

    @Test
    void impactAndReportRequireAnApiKey() {
        String[] gets = {impactPath + "/missing-impact", reportPath};
        for (String path : gets) {
            given().when().get(path).then()
                    .statusCode(401)
                    .body("code", equalTo("MISSING_API_KEY"));
            given().header(ApiKeyFilter.HEADER, "not-a-real-key").when().get(path).then()
                    .statusCode(401)
                    .body("code", equalTo("INVALID_API_KEY"))
                    .body("code", not(equalTo("MISSING_API_KEY")));
        }
        given().contentType("application/json").body("{}").when().post(impactPath).then()
                .statusCode(401)
                .body("code", equalTo("MISSING_API_KEY"));
        given().header(ApiKeyFilter.HEADER, "not-a-real-key")
                .contentType("application/json")
                .body("{}")
                .when()
                .post(impactPath)
                .then()
                .statusCode(401)
                .body("code", equalTo("INVALID_API_KEY"));
    }

    @Test
    void otherClientCannotReadComplianceReport() {
        createDataset();
        asClient(otherKey).when().get(reportPath).then()
                .statusCode(404)
                .body("code", equalTo("ASSET_NOT_FOUND"));
        asCaller().when().get("/api/assets/dataset-A/versions/1").then().statusCode(200);
    }

    @Test
    void otherClientCannotReadAnImpactAnalysis() {
        createDataset();
        Response created = asCaller()
                .contentType("application/json")
                .body("{"
                        + "\"targetType\":\"asset\","
                        + "\"targetId\":\"dataset-A\","
                        + "\"previousVersion\":1,"
                        + "\"changeType\":\"asset-withdrawn\""
                        + "}")
                .when()
                .post(impactPath);
        created.then().statusCode(201);
        String impactId = created.jsonPath().getString("impactId");

        asClient(otherKey).when().get(impactPath + "/" + impactId).then()
                .statusCode(404)
                .body("code", equalTo("IMPACT_NOT_FOUND"));
        asCaller().when().get(impactPath + "/" + impactId).then().statusCode(200);
    }

    private void createDataset() {
        asCaller().contentType("application/json")
                .body("{"
                        + "\"policyId\":\"license-A\",\"version\":1,"
                        + "\"commercialUse\":false,\"redistribution\":true,"
                        + "\"derivatives\":true,\"aiTraining\":true,"
                        + "\"attributionRequired\":true,\"shareAlike\":false"
                        + "}")
                .when().post("/api/policies").then().statusCode(201);
        asCaller().contentType("application/json")
                .body("{"
                        + "\"assetId\":\"dataset-A\",\"version\":1,\"type\":\"dataset\","
                        + "\"policyId\":\"license-A\",\"policyVersion\":1"
                        + "}")
                .when().post("/api/assets").then().statusCode(201);
    }
}
