package edu.columbia.licensegraph.client;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GateClientTest {

    @TempDir
    Path tempDir;

    private HttpServer server;
    private String originalUserHome;
    private PrintStream originalOut;
    private ByteArrayOutputStream capturedOutput;

    private final AtomicReference<String> capturedMethod =
            new AtomicReference<>();
    private final AtomicReference<String> capturedPath =
            new AtomicReference<>();
    private final AtomicReference<String> capturedApiKey =
            new AtomicReference<>();
    private final AtomicReference<String> capturedBody =
            new AtomicReference<>("");

    @BeforeEach
    void setUp() throws IOException {
        originalUserHome = System.getProperty("user.home");
        originalOut = System.out;
        capturedOutput = new ByteArrayOutputStream();
        System.setOut(new PrintStream(capturedOutput, true,
                StandardCharsets.UTF_8));

        server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);

        server.createContext("/", exchange -> {
            capturedMethod.set(exchange.getRequestMethod());
            capturedPath.set(exchange.getRequestURI().toString());
            capturedApiKey.set(exchange.getRequestHeaders()
                    .getFirst("X-API-Key"));
            capturedBody.set(new String(
                    exchange.getRequestBody().readAllBytes(),
                    StandardCharsets.UTF_8));

            String response;

            if (exchange.getRequestURI().getPath()
                    .equals("/api/impact-analyses")) {
                response = """
                        {
                          "impactId": "impact-test-123",
                          "affectedCount": 2
                        }
                        """;
            } else {
                response = """
                        {
                          "target": {"assetId": "Model-B", "version": 1},
                          "assets": [],
                          "derivations": [],
                          "effectiveRestrictions": {},
                          "attributions": [],
                          "decisionHistory": [],
                          "conflicts": []
                        }
                        """;
            }

            byte[] bytes = response.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders()
                    .set("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, bytes.length);

            try (var output = exchange.getResponseBody()) {
                output.write(bytes);
            }
        });

        server.start();

        System.setProperty("user.home", tempDir.toString());
        saveTestCredentials();
    }

    @AfterEach
    void tearDown() {
        if (server != null) {
            server.stop(0);
        }

        System.setOut(originalOut);

        if (originalUserHome != null) {
            System.setProperty("user.home", originalUserHome);
        } else {
            System.clearProperty("user.home");
        }
    }

    private void saveTestCredentials() throws IOException {
        Path directory = tempDir.resolve(".licensegraph-gate");
        Files.createDirectories(directory);

        Properties properties = new Properties();
        properties.setProperty(
                "serviceUrl",
                "http://localhost:" + server.getAddress().getPort());
        properties.setProperty("apiKey", "test-api-key");

        try (var output = Files.newOutputStream(
                directory.resolve("test.properties"))) {
            properties.store(output, "Test credentials");
        }
    }

    @Test
    void reportSendsGetRequestWithCorrectPathAndApiKey() {
        GateClient.main(new String[] {
                "report",
                "--instance", "test",
                "--asset", "Model-B:1",
                "--include-history", "true"
        });

        assertEquals("GET", capturedMethod.get());
        assertEquals(
                "/api/assets/Model-B/versions/1/compliance-report"
                        + "?includeHistory=true",
                capturedPath.get());
        assertEquals("test-api-key", capturedApiKey.get());
        assertTrue(capturedOutput.toString(StandardCharsets.UTF_8)
                .contains("Model-B"));
    }

    @Test
    void impactPolicySendsCorrectPostRequest() {
        GateClient.main(new String[] {
                "impact",
                "--instance", "test",
                "--policy", "policy-1:1",
                "--current-version", "2"
        });

        assertEquals("POST", capturedMethod.get());
        assertEquals("/api/impact-analyses", capturedPath.get());
        assertEquals("test-api-key", capturedApiKey.get());

        String body = capturedBody.get();

        assertTrue(body.contains("\"targetType\":\"policy\""));
        assertTrue(body.contains("\"targetId\":\"policy-1\""));
        assertTrue(body.contains("\"previousVersion\":1"));
        assertTrue(body.contains("\"currentVersion\":2"));
        assertTrue(body.contains("\"changeType\":\"policy-replaced\""));

        assertTrue(capturedOutput.toString(StandardCharsets.UTF_8)
                .contains("impact-test-123"));
    }

    @Test
    void impactAssetSendsCorrectPostRequest() {
        GateClient.main(new String[] {
                "impact",
                "--instance", "test",
                "--asset", "Model-B:1"
        });

        assertEquals("POST", capturedMethod.get());
        assertEquals("/api/impact-analyses", capturedPath.get());

        String body = capturedBody.get();

        assertTrue(body.contains("\"targetType\":\"asset\""));
        assertTrue(body.contains("\"targetId\":\"Model-B\""));
        assertTrue(body.contains("\"previousVersion\":1"));
        assertTrue(body.contains("\"changeType\":\"asset-withdrawn\""));
        assertTrue(!body.contains("\"currentVersion\""));
    }
}