package edu.columbia.licensegraph.client;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

class ApiClientTest {

    private HttpServer server;
    private String serviceUrl;
    private String receivedApiKey;
    private String receivedRequestBody;

    /**
     * AI-assisted:
     */
    @BeforeEach
    void setUp() throws IOException {
        server = HttpServer.create(
                new InetSocketAddress("localhost", 0), 0);

        server.createContext("/test", exchange -> {
            receivedApiKey = exchange.getRequestHeaders()
                    .getFirst("X-API-Key");

            byte[] response = """
                    {"message":"success"}
                    """.getBytes(StandardCharsets.UTF_8);

            exchange.getResponseHeaders()
                    .set("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, response.length);
            exchange.getResponseBody().write(response);
            exchange.close();
        });

        server.createContext("/error", exchange -> {
            byte[] response = """
                    {"code":"INVALID_REQUEST","message":"Invalid input"}
                    """.getBytes(StandardCharsets.UTF_8);

            exchange.sendResponseHeaders(400, response.length);
            exchange.getResponseBody().write(response);
            exchange.close();
        });

        server.createContext("/plain-error", exchange -> {
            byte[] body = "Internal server error".getBytes(
                    java.nio.charset.StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(500, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });

        server.createContext("/invalid-json", exchange -> {
            byte[] body = "{invalid json".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders()
                    .set("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });

        server.createContext("/empty-response", exchange -> {
            exchange.sendResponseHeaders(204, -1);
            exchange.close();
        });

        server.createContext("/post-test", exchange -> {
            receivedApiKey = exchange.getRequestHeaders()
                    .getFirst("X-API-Key");

            receivedRequestBody = new String(
                    exchange.getRequestBody().readAllBytes(),
                    StandardCharsets.UTF_8);

            byte[] response = """
            {"message":"created"}
            """.getBytes(StandardCharsets.UTF_8);

            exchange.getResponseHeaders()
                    .set("Content-Type", "application/json");
            exchange.sendResponseHeaders(201, response.length);
            exchange.getResponseBody().write(response);
            exchange.close();
        });

        server.start();
        serviceUrl = "http://localhost:" +
                server.getAddress().getPort();
    }

    @AfterEach
    void tearDown() {
        server.stop(0);
    }

    public static class TestResponse {
        public String message;
    }

    /**
     * AI-assisted:
     */
    @Test
    void getSendsApiKeyAndParsesJson() {
        ApiClient client = new ApiClient(serviceUrl);

        TestResponse response = client.get(
                "/test", "test-api-key", TestResponse.class);

        assertEquals("success", response.message);
        assertEquals("test-api-key", receivedApiKey);
    }

    @Test
    void getReportsServiceErrors() {
        ApiClient client = new ApiClient(serviceUrl);

        ApiClientException exception = assertThrows(
                ApiClientException.class,
                () -> client.get("/error", "test-api-key",
                        TestResponse.class));

        assertTrue(exception.getMessage().contains("INVALID_REQUEST"));
        assertTrue(exception.getMessage().contains("Invalid input"));
    }

    @Test
    void postSendsApiKeyAndJsonBodyAndParsesResponse() {
        ApiClient client = new ApiClient(serviceUrl);

        TestResponse response = client.post(
                "/post-test",
                java.util.Map.of("assetId", "Dataset-A", "version", 1),
                "test-api-key",
                TestResponse.class);

        assertEquals("created", response.message);
        assertEquals("test-api-key", receivedApiKey);
        assertTrue(receivedRequestBody.contains("\"assetId\":\"Dataset-A\""));
        assertTrue(receivedRequestBody.contains("\"version\":1"));
    }

    /**
     * AI-assisted:
     */
    @Test
    void postReportsServiceErrors() {
        ApiClient client = new ApiClient(serviceUrl);

        ApiClientException exception = assertThrows(
                ApiClientException.class,
                () -> client.post(
                        "/error",
                        java.util.Map.of("assetId", "Dataset-A"),
                        "test-api-key",
                        TestResponse.class));

        assertTrue(exception.getMessage().contains("INVALID_REQUEST"));
        assertTrue(exception.getMessage().contains("Invalid input"));
    }

    @Test
    void getHandlesNonJsonErrorResponse() {
        ApiClient client = new ApiClient(serviceUrl);

        ApiClientException exception = assertThrows(
                ApiClientException.class,
                () -> client.get(
                        "/plain-error", "test-api-key", String.class));

        assertTrue(exception.getMessage().contains("HTTP 500"));
    }

    /**
     * AI-assisted:
     */
    @Test
    void getHandlesInvalidJsonResponse() {
        ApiClient client = new ApiClient(serviceUrl);

        ApiClientException exception = assertThrows(
                ApiClientException.class,
                () -> client.get(
                        "/invalid-json", "test-api-key", TestResponse.class));

        assertTrue(exception.getMessage().contains("Invalid service response format"));
    }

    /**
     * AI-assisted:
     */
    @Test
    void getHandlesEmptySuccessfulResponse() {
        ApiClient client = new ApiClient(serviceUrl);

        TestResponse response = client.get(
                "/empty-response", "test-api-key", TestResponse.class);

        assertNull(response);
    }

    @Test
    void reportsConnectionFailure() {
        ApiClient client = new ApiClient(
                "http://localhost:1");

        ApiClientException exception = assertThrows(
                ApiClientException.class,
                () -> client.get(
                        "/test", "test-api-key", TestResponse.class)
        );

        assertNotNull(exception.getMessage());
        assertFalse(exception.getMessage().isBlank());
    }
}