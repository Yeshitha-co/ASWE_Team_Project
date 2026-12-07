package edu.columbia.licensegraph.client;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class ApiKeyStoreTest {

    @TempDir
    Path tempDirectory;

    @Test
    void savesAndLoadsCredentials() {
        ApiKeyStore store = new ApiKeyStore(tempDirectory);
        String instance = "test-instance";

        store.save(
                instance,
                "http://localhost:8080",
                "sample-api-key");

        assertEquals(
                "sample-api-key",
                store.getApiKey(instance));

        assertEquals(
                "http://localhost:8080",
                store.getServiceUrl(instance));
    }

    @Test
    void rejectsInvalidInstanceNames() {
        ApiKeyStore store = new ApiKeyStore(tempDirectory);

        assertThrows(
                IllegalArgumentException.class,
                () -> store.save(
                        "../unsafe",
                        "http://localhost:8080",
                        "sample-api-key"));
    }

    /**
     * AI-assisted:
     */
    @Test
    void reportsMissingCredentials() {
        ApiKeyStore store = new ApiKeyStore(tempDirectory);

        assertThrows(
                ApiClientException.class,
                () -> store.getApiKey("not-registered-yet"));
    }

    @Test
    void rejectsBlankServiceUrl() {
        ApiKeyStore store = new ApiKeyStore(tempDirectory);

        assertThrows(
                IllegalArgumentException.class,
                () -> store.save(
                        "test-instance",
                        " ",
                        "sample-api-key")
        );
    }

    /**
     * AI-assisted:
     */
    @Test
    void rejectsBlankApiKey() {
        ApiKeyStore store = new ApiKeyStore(tempDirectory);

        assertThrows(
                IllegalArgumentException.class,
                () -> store.save(
                        "test-instance",
                        "http://localhost:8080",
                        " ")
        );
    }

    @Test
    void rejectsCredentialsFileMissingApiKey() throws Exception {
        java.nio.file.Files.writeString(
                tempDirectory.resolve("incomplete.properties"),
                "serviceUrl=http://localhost:8080\n"
        );

        ApiKeyStore store = new ApiKeyStore(tempDirectory);

        assertThrows(
                ApiClientException.class,
                () -> store.getApiKey("incomplete")
        );
    }

    @Test
    void rejectsBlankApiKeyInCredentialsFile() throws Exception {
        java.nio.file.Files.writeString(
                tempDirectory.resolve("blank-key.properties"),
                "serviceUrl=http://localhost:8080\n"
                        + "apiKey=   \n"
        );

        ApiKeyStore store = new ApiKeyStore(tempDirectory);

        assertThrows(
                ApiClientException.class,
                () -> store.getApiKey("blank-key")
        );
    }

    /**
     * AI-assisted:
     */
    @Test
    void rejectsCredentialsFileMissingServiceUrl() throws Exception {
        java.nio.file.Files.writeString(
                tempDirectory.resolve("missing-url.properties"),
                "apiKey=sample-api-key\n"
        );

        ApiKeyStore store = new ApiKeyStore(tempDirectory);

        assertThrows(
                ApiClientException.class,
                () -> store.getServiceUrl("missing-url")
        );
    }

    @Test
    void rejectsBlankServiceUrlInCredentialsFile() throws Exception {
        java.nio.file.Files.writeString(
                tempDirectory.resolve("blank-url.properties"),
                "serviceUrl=   \n"
                        + "apiKey=sample-api-key\n"
        );

        ApiKeyStore store = new ApiKeyStore(tempDirectory);

        assertThrows(
                ApiClientException.class,
                () -> store.getServiceUrl("blank-url")
        );
    }
}