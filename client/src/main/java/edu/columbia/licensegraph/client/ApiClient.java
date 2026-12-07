package edu.columbia.licensegraph.client;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

public class ApiClient {

    private final String serviceUrl;
    private final HttpClient httpClient;
    private final ObjectMapper objectMapper;

    public ApiClient(String serviceUrl) {
        if (serviceUrl == null || serviceUrl.isBlank()) {
            throw new IllegalArgumentException("Service URL is required.");
        }

        this.serviceUrl = serviceUrl.replaceAll("/+$", "");
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .build();
        this.objectMapper = new ObjectMapper()
                .findAndRegisterModules();
    }

    /**
     * AI-assisted:
     */
    public <T> T get(String path, String apiKey, Class<T> responseType) {
        HttpRequest.Builder builder = HttpRequest.newBuilder()
                .uri(URI.create(serviceUrl + path))
                .timeout(Duration.ofSeconds(30))
                .GET();

        addApiKey(builder, apiKey);
        return send(builder.build(), responseType);
    }

    public <T> T post(
            String path,
            Object requestBody,
            String apiKey,
            Class<T> responseType) {

        try {
            String json = objectMapper.writeValueAsString(requestBody);

            HttpRequest.Builder builder = HttpRequest.newBuilder()
                    .uri(URI.create(serviceUrl + path))
                    .timeout(Duration.ofSeconds(30))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(json));

            addApiKey(builder, apiKey);
            return send(builder.build(), responseType);
        } catch (IOException exception) {
            throw new ApiClientException(
                    "Could not serialize the request as JSON.", exception);
        }
    }

    /**
     * AI-assisted:
     */
    private void addApiKey(HttpRequest.Builder builder, String apiKey) {
        if (apiKey != null && !apiKey.isBlank()) {
            builder.header("X-API-Key", apiKey);
        }
    }

    private <T> T send(HttpRequest request, Class<T> responseType) {
        HttpResponse<String> response;

        try {
            response = httpClient.send(
                    request,
                    HttpResponse.BodyHandlers.ofString());

        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new ApiClientException(
                    "The request was interrupted.", exception);

        } catch (IOException exception) {
            throw new ApiClientException(
                    "Could not reach the LicenseGraph service at "
                            + serviceUrl
                            + ". Check the service URL and network connection.",
                    exception);
        }

        String body = response.body();

        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            throw createApiException(response.statusCode(), body);
        }

        if (responseType == Void.class || body == null || body.isBlank()) {
            return null;
        }

        try {
            return objectMapper.readValue(body, responseType);

        } catch (IOException | IllegalArgumentException exception) {
            throw new ApiClientException(
                    "Invalid service response format: "
                            + exception.getMessage(),
                    exception);
        }
    }

    private ApiClientException createApiException(
            int statusCode, String responseBody) {

        String message = "Service returned HTTP " + statusCode;
        String errorCode = null;

        try {
            JsonNode json = objectMapper.readTree(responseBody);

            if (json.hasNonNull("message")) {
                message = json.get("message").asText();
            }

            if (json.hasNonNull("code")) {
                errorCode = json.get("code").asText();
            } else if (json.hasNonNull("errorCode")) {
                errorCode = json.get("errorCode").asText();
            }
        } catch (IOException | IllegalArgumentException ignored) {
            // Keep the HTTP status message if the error body is not JSON.
        }

        if (errorCode != null && !errorCode.isBlank()) {
            message = errorCode + ": " + message;
        }

        return new ApiClientException(message);
    }


    public <T> T post(
            String path,
            String apiKey,
            Class<T> responseType) {

        HttpRequest.Builder builder = HttpRequest.newBuilder()
                .uri(URI.create(serviceUrl + path))
                .timeout(Duration.ofSeconds(30))
                .POST(HttpRequest.BodyPublishers.noBody());

        addApiKey(builder, apiKey);
        return send(builder.build(), responseType);
    }
}