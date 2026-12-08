package com.licensegraph.policy;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;
import static org.junit.jupiter.api.Assertions.assertEquals;

import com.licensegraph.support.ApiTestBase;
import io.restassured.response.Response;
import java.util.List;
import org.junit.jupiter.api.Test;

class PolicyApiTest extends ApiTestBase {

    private String policyJson(
            String policyId, int version, boolean derivatives, boolean shareAlike) {
        return """
                {
                  "policyId": "%s",
                  "version": %d,
                  "commercialUse": true,
                  "redistribution": true,
                  "derivatives": %b,
                  "aiTraining": true,
                  "attributionRequired": true,
                  "shareAlike": %b
                }
                """.formatted(policyId, version, derivatives, shareAlike);
    }

    private Response createPolicy(String policyId, int version) {
        return asCaller()
                .contentType("application/json")
                .body(policyJson(policyId, version, true, false))
                .when()
                .post("/api/policies");
    }

    @Test
    void createPolicyWithValidRequestReturnsCreated() {
        createPolicy("policy-valid", 1)
                .then()
                .statusCode(201)
                .body("policyId", equalTo("policy-valid"))
                .body("version", equalTo(1))
                .body("commercialUse", equalTo(true))
                .body("redistribution", equalTo(true))
                .body("derivatives", equalTo(true))
                .body("aiTraining", equalTo(true))
                .body("attributionRequired", equalTo(true))
                .body("shareAlike", equalTo(false));
    }

    @Test
    void createPolicyWithoutApiKeyReturnsUnauthorized() {
        given()
                .contentType("application/json")
                .body(policyJson("policy-no-key", 1, true, false))
                .when()
                .post("/api/policies")
                .then()
                .statusCode(401)
                .body("code", equalTo("MISSING_API_KEY"));
    }

    @Test
    void createPolicyWithBlankPolicyIdReturnsBadRequest() {
        createPolicy(" ", 1)
                .then()
                .statusCode(400);
    }

    @Test
    void createPolicyWithInvalidPolicyIdCharactersReturnsBadRequest() {
        createPolicy("policy with spaces", 1)
                .then()
                .statusCode(400);
    }

    @Test
    void createPolicyWithPolicyIdOfExactly100CharactersReturnsCreated() {
        String policyId = "p".repeat(100);

        createPolicy(policyId, 1)
                .then()
                .statusCode(201)
                .body("policyId", equalTo(policyId));
    }

    @Test
    void createPolicyWithPolicyIdLongerThan100CharactersReturnsBadRequest() {
        createPolicy("p".repeat(101), 1)
                .then()
                .statusCode(400);
    }

    @Test
    void createPolicyWithVersionZeroReturnsBadRequest() {
        createPolicy("policy-zero-version", 0)
                .then()
                .statusCode(400);
    }

    @Test
    void createPolicyWithMissingRequiredFieldReturnsBadRequest() {
        String request = """
                {
                  "policyId": "policy-missing-field",
                  "version": 1,
                  "commercialUse": true,
                  "redistribution": true,
                  "derivatives": true,
                  "aiTraining": true,
                  "attributionRequired": true
                }
                """;

        asCaller()
                .contentType("application/json")
                .body(request)
                .when()
                .post("/api/policies")
                .then()
                .statusCode(400);
    }

    @Test
    void createPolicyWithInvalidShareAlikeCombinationReturnsBadRequest() {
        asCaller()
                .contentType("application/json")
                .body(policyJson("policy-invalid-combination", 1, false, true))
                .when()
                .post("/api/policies")
                .then()
                .statusCode(400)
                .body("code", equalTo("INVALID_POLICY_COMBINATION"));
    }

    @Test
    void createDuplicatePolicyVersionReturnsConflict() {
        createPolicy("policy-duplicate", 1)
                .then()
                .statusCode(201);

        createPolicy("policy-duplicate", 1)
                .then()
                .statusCode(409);
    }

    @Test
    void createDifferentVersionsOfSamePolicyReturnsCreated() {
        createPolicy("policy-multiple-versions", 1)
                .then()
                .statusCode(201);

        createPolicy("policy-multiple-versions", 2)
                .then()
                .statusCode(201);
    }

    @Test
    void findPolicyVersionsReturnsVersionsInAscendingOrder() {
        createPolicy("policy-version-order", 3)
                .then()
                .statusCode(201);

        createPolicy("policy-version-order", 1)
                .then()
                .statusCode(201);

        createPolicy("policy-version-order", 2)
                .then()
                .statusCode(201);

        List<Integer> versions = asCaller()
                .when()
                .get("/api/policies/policy-version-order/versions")
                .then()
                .statusCode(200)
                .extract()
                .jsonPath()
                .getList("version", Integer.class);

        assertEquals(List.of(1, 2, 3), versions);
    }

    @Test
    void findSpecificPolicyVersionReturnsMatchingVersion() {
        createPolicy("policy-specific-version", 1)
                .then()
                .statusCode(201);

        createPolicy("policy-specific-version", 2)
                .then()
                .statusCode(201);

        asCaller()
                .when()
                .get("/api/policies/policy-specific-version/versions/2")
                .then()
                .statusCode(200)
                .body("policyId", equalTo("policy-specific-version"))
                .body("version", equalTo(2));
    }

    @Test
    void findPolicyVersionsForUnknownPolicyReturnsNotFound() {
        asCaller()
                .when()
                .get("/api/policies/policy-does-not-exist/versions")
                .then()
                .statusCode(404);
    }

    @Test
    void findUnknownPolicyVersionReturnsNotFound() {
        createPolicy("policy-missing-version", 1)
                .then()
                .statusCode(201);

        asCaller()
                .when()
                .get("/api/policies/policy-missing-version/versions/2")
                .then()
                .statusCode(404);
    }

    @Test
    void findPolicyVersionWithZeroVersionReturnsNotFound() {
        asCaller()
                .when()
                .get("/api/policies/policy-any/versions/0")
                .then()
                .statusCode(404);
    }

    @Test
    void anotherClientCannotReadPolicyVersions() {
        createPolicy("policy-private", 1)
                .then()
                .statusCode(201);

        String otherApiKey =
                registerAnotherClient().jsonPath().getString("apiKey");

        given()
                .header("X-API-Key", otherApiKey)
                .when()
                .get("/api/policies/policy-private/versions")
                .then()
                .statusCode(404);
    }

    @Test
    void anotherClientCannotReadSpecificPolicyVersion() {
        createPolicy("policy-private-version", 1)
                .then()
                .statusCode(201);

        String otherApiKey =
                registerAnotherClient().jsonPath().getString("apiKey");

        given()
                .header("X-API-Key", otherApiKey)
                .when()
                .get("/api/policies/policy-private-version/versions/1")
                .then()
                .statusCode(404);
    }


    @Test
    void findPolicyVersionWithNegativeVersionReturnsNotFound() {
        asCaller()
                .when()
                .get("/api/policies/policy-any/versions/-1")
                .then()
                .statusCode(404);
    }

    @Test
    void createPolicyWithWrongApiKeyReturnsUnauthorized() {
        given()
                .header("X-API-Key", "invalid-api-key")
                .contentType("application/json")
                .body(policyJson("policy-wrong-key", 1, true, false))
                .when()
                .post("/api/policies")
                .then()
                .statusCode(401);
    }
}
