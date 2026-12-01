package edu.columbia.licensegraph.client;

import java.util.Map;
import com.fasterxml.jackson.databind.JsonNode;
import java.nio.file.Path;

public class GateClient {


    /**
     * AI-assisted:
     */
    public static void main(String[] args) {
        if (args.length == 0) {
            printUsage();
            System.exit(1);
            return;
        }

        String command = args[0];

        try {
            switch (command) {
                case "register":
                    Map<String, String> options =
                            new CommandLineParser().parseOptions(args, 1);
                    register(options);
                    break;

                case "load":
                    Map<String, String> loadOptions =
                            new CommandLineParser().parseOptions(args, 1);
                    load(loadOptions);
                    break;

                case "gate":
                    Map<String, String> gateOptions =
                            new CommandLineParser().parseOptions(args, 1);
                    gate(gateOptions);
                    break;

                case "report":
                    Map<String, String> reportOptions =
                            new CommandLineParser().parseOptions(args, 1);
                    report(reportOptions);
                    break;

                case "impact":
                    System.out.println(
                            "Impact analysis is not yet available: "
                                    + "the backend API is not implemented.");
                    System.exit(1);
                    return;

                default:
                    System.err.println("Unknown command: " + command);
                    printUsage();
                    System.exit(1);
                    return;
            }
        } catch (IllegalArgumentException | ApiClientException exception) {
            System.err.println("Error: " + exception.getMessage());
            System.exit(1);
        } catch (Exception exception) {
            System.err.println(
                    "Unexpected error: " + exception.getMessage());
            System.exit(1);
        }
    }

    private static void printUsage() {
        System.out.println("LicenseGraph Gate Client");
        System.out.println("Commands:");
        System.out.println("  register --instance <name> --service-url <url>");
        System.out.println("  load --instance <name> <manifest.json>");
        System.out.println("  gate --instance <name> --asset <id:version> --use <purpose>");
        System.out.println("  report --instance <name> --asset <id:version>");
        System.out.println("  impact --instance <name> --policy <id:version>");
    }

    /**
     * AI-assisted:
     */
    private static void register(Map<String, String> options) {
        String instance = options.get("--instance");
        String serviceUrl = options.get("--service-url");

        if (instance == null || serviceUrl == null) {
            throw new IllegalArgumentException(
                    "Usage: register --instance <name> --service-url <url>");
        }

        ApiClient apiClient = new ApiClient(serviceUrl);

        ClientRegistrationResponse response = apiClient.post(
                "/api/clients",
                null,
                ClientRegistrationResponse.class);

        if (response == null
                || response.clientId == null
                || response.apiKey == null
                || response.apiKey.isBlank()) {
            throw new ApiClientException(
                    "Registration response is missing the client ID or API key.");
        }

        ApiKeyStore store = new ApiKeyStore();
        store.save(instance, serviceUrl, response.apiKey);

        System.out.println("Registration successful.");
        System.out.println("Client ID: " + response.clientId);
        System.out.println("Instance: " + instance);
        System.out.println("Credentials saved locally.");
    }

    private static void gate(Map<String, String> options) {
        String instance = options.get("--instance");
        String asset = options.get("--asset");
        String use = options.get("--use");

        if (instance == null || asset == null || use == null) {
            throw new IllegalArgumentException(
                    "Usage: gate --instance <name> "
                            + "--asset <id:version> --use <purpose>");
        }

        String[] assetParts = asset.split(":", -1);

        if (assetParts.length != 2
                || assetParts[0].isBlank()
                || assetParts[1].isBlank()) {
            throw new IllegalArgumentException(
                    "Asset must use the format <assetId>:<version>.");
        }

        int version;

        try {
            version = Integer.parseInt(assetParts[1]);
            if (version <= 0) {
                throw new NumberFormatException();
            }
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException(
                    "Asset version must be a positive integer.");
        }

        if (!java.util.Set.of(
                "commercial",
                "redistribution",
                "derivative",
                "ai-training",
                "internal").contains(use)) {
            throw new IllegalArgumentException(
                    "Invalid use. Choose commercial, redistribution, "
                            + "derivative, ai-training, or internal.");
        }

        ApiKeyStore store = new ApiKeyStore();
        String serviceUrl = store.getServiceUrl(instance);
        String apiKey = store.getApiKey(instance);

        ApiClient apiClient = new ApiClient(serviceUrl);

        Map<String, Object> request = Map.of(
                "assetId", assetParts[0],
                "version", version,
                "intendedUse", use);

        JsonNode response = apiClient.post(
                "/api/use-decisions",
                request,
                apiKey,
                JsonNode.class);

        JsonNode result = response.path("result");

        System.out.println("Use decision recorded.");
        System.out.println("Decision ID: "
                + response.path("decisionId").asText());
        System.out.println("Asset: " + result.path("target").asText());
        System.out.println("Use: " + result.path("use").asText());
        System.out.println("Decision: " + result.path("decision").asText());

        JsonNode policies = result.path("evaluatedPolicies");
        System.out.println("Evaluated policies:");

        for (JsonNode policy : policies) {
            System.out.println("  - " + policy.asText());
        }

        JsonNode blockingPaths = result.path("blockingPaths");

        if (blockingPaths.isArray() && !blockingPaths.isEmpty()) {
            System.out.println("Blocking paths:");

            for (JsonNode blockingPath : blockingPaths) {
                System.out.println("  Path: "
                        + blockingPath.path("path").toString());
                System.out.println("  Blocking policy: "
                        + blockingPath.path("blockingPolicy").asText());
                System.out.println("  Blocking field: "
                        + blockingPath.path("blockingField").asText());
            }
        }

        JsonNode obligations = result.path("obligations");

        if (obligations.isArray() && !obligations.isEmpty()) {
            System.out.println("Obligations:");

            for (JsonNode obligation : obligations) {
                System.out.println("  - "
                        + obligation.path("type").asText()
                        + " | source: "
                        + obligation.path("source").asText()
                        + " | policy: "
                        + obligation.path("policy").asText());
            }
        }
    }

    /**
     * AI-assisted:
     */
    private static void load(Map<String, String> options) {
        String instance = options.get("--instance");
        String manifestPath = options.get("manifest");

        if (instance == null || manifestPath == null) {
            throw new IllegalArgumentException(
                    "Usage: load --instance <name> <manifest.json>");
        }

        ApiKeyStore store = new ApiKeyStore();
        String serviceUrl = store.getServiceUrl(instance);
        String apiKey = store.getApiKey(instance);

        ApiClient apiClient = new ApiClient(serviceUrl);
        ManifestLoader loader = new ManifestLoader();

        JsonNode manifest = loader.readAndValidate(Path.of(manifestPath));

        int count = 0;

        for (JsonNode policy : manifest.get("policies")) {
            String id = policy.path("policyId").asText();
            String version = policy.path("version").asText();

            postManifestEntry(
                    apiClient, "/api/policies", policy, apiKey,
                    "policy " + id + ":" + version);
            count++;
        }

        for (JsonNode asset : manifest.get("assets")) {
            String id = asset.path("assetId").asText();
            String version = asset.path("version").asText();

            postManifestEntry(
                    apiClient, "/api/assets", asset, apiKey,
                    "asset " + id + ":" + version);
            count++;
        }

        for (JsonNode derivation : manifest.get("derivations")) {
            JsonNode output = derivation.path("output");
            String id = output.path("assetId").asText();
            String version = output.path("version").asText();

            postManifestEntry(
                    apiClient, "/api/derivations", derivation, apiKey,
                    "derivation for " + id + ":" + version);
            count++;
        }

        System.out.println("Manifest loaded successfully.");
        System.out.println("Instance: " + instance);
        System.out.println("Records submitted: " + count);
    }

    private static void report(Map<String, String> options) {
        String instance = options.get("--instance");
        String asset = options.get("--asset");

        if (instance == null || asset == null) {
            throw new IllegalArgumentException(
                    "Usage: report --instance <name> --asset <id:version>");
        }

        String[] assetParts = asset.split(":", -1);

        if (assetParts.length != 2
                || assetParts[0].isBlank()
                || assetParts[1].isBlank()) {
            throw new IllegalArgumentException(
                    "Asset must use the format <assetId>:<version>.");
        }

        int version;

        try {
            version = Integer.parseInt(assetParts[1]);
            if (version <= 0) {
                throw new NumberFormatException();
            }
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException(
                    "Asset version must be a positive integer.");
        }

        ApiKeyStore store = new ApiKeyStore();
        String serviceUrl = store.getServiceUrl(instance);
        String apiKey = store.getApiKey(instance);

        ApiClient apiClient = new ApiClient(serviceUrl);

        String path = "/api/use-decisions?assetId="
                + java.net.URLEncoder.encode(
                assetParts[0],
                java.nio.charset.StandardCharsets.UTF_8)
                + "&version=" + version;

        JsonNode response = apiClient.get(path, apiKey, JsonNode.class);

        if (!response.isArray()) {
            throw new ApiClientException(
                    "Unexpected response: decision history was not a JSON array.");
        }

        System.out.println("Decision history for "
                + assetParts[0] + ":v" + version);


        if (response.isEmpty()) {
            System.out.println("No decisions have been recorded for this asset.");
            return;
        }

        for (JsonNode entry : response) {
            JsonNode result = entry.path("result");

            System.out.println("--------------------------------");
            System.out.println("Decision ID: "
                    + entry.path("decisionId").asText());
            System.out.println("Evaluated at: "
                    + entry.path("evaluatedAt").asText());
            System.out.println("Use: " + result.path("use").asText());
            System.out.println("Decision: "
                    + result.path("decision").asText());

            JsonNode policies = result.path("evaluatedPolicies");
            System.out.println("Evaluated policies:");

            for (JsonNode policy : policies) {
                System.out.println("  - " + policy.asText());
            }

            JsonNode obligations = result.path("obligations");

            if (obligations.isArray() && !obligations.isEmpty()) {
                System.out.println("Obligations:");

                for (JsonNode obligation : obligations) {
                    System.out.println("  - "
                            + obligation.path("type").asText()
                            + " | source: "
                            + obligation.path("source").asText()
                            + " | policy: "
                            + obligation.path("policy").asText());
                }
            }
        }

        System.out.println("--------------------------------");
        System.out.println("Total decisions: " + response.size());
    }

    private static void postManifestEntry(
            ApiClient apiClient,
            String endpoint,
            JsonNode requestBody,
            String apiKey,
            String description) {

        try {
            apiClient.post(endpoint, requestBody, apiKey, JsonNode.class);
            System.out.println("Registered " + description + ".");
        } catch (ApiClientException exception) {
            throw new ApiClientException(
                    "Failed to register " + description + ": "
                            + exception.getMessage(),
                    exception);
        }
    }
}