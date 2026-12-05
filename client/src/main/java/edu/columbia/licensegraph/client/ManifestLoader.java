package edu.columbia.licensegraph.client;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.HashSet;

public class ManifestLoader {

    private static final Set<String> RELATIONS = Set.of(
            "trained-on",
            "fine-tuned-from",
            "merged-from",
            "filtered-from",
            "derived-from"
    );

    private final ObjectMapper objectMapper =
            new ObjectMapper().findAndRegisterModules();

    /**
     * AI-assisted:
     */
    public JsonNode readAndValidate(Path manifestPath) {
        if (manifestPath == null || !Files.isRegularFile(manifestPath)) {
            throw new ApiClientException(
                    "Manifest file does not exist: " + manifestPath);
        }

        final JsonNode root;

        try {
            root = objectMapper.readTree(manifestPath.toFile());
        } catch (IOException exception) {
            throw new ApiClientException(
                    "Could not read manifest JSON: " + exception.getMessage(),
                    exception);
        }

        if (root == null || !root.isObject()) {
            throw new ApiClientException(
                    "Manifest must contain a JSON object.");
        }

        validatePolicies(root.get("policies"));
        validateAssets(root.get("assets"));
        validateAssetPolicyReferences(
                root.get("policies"),
                root.get("assets"));
        validateDerivations(root.get("derivations"));
        validateDerivationAssetReferences(
                root.get("assets"),
                root.get("derivations"));

        return root;
    }

    private void validatePolicies(JsonNode policies) {
        requireArray(policies, "policies");

        Set<String> policyVersions = new HashSet<>();

        for (JsonNode policy : policies) {
            requireText(policy, "policyId");
            requirePositiveInteger(policy, "version");

            requireBoolean(policy, "commercialUse");
            requireBoolean(policy, "redistribution");
            requireBoolean(policy, "derivatives");
            requireBoolean(policy, "aiTraining");
            requireBoolean(policy, "attributionRequired");
            requireBoolean(policy, "shareAlike");

            String policyId = policy.get("policyId").asText();
            int version = policy.get("version").asInt();
            String reference = policyId + ":" + version;

            if (!policyVersions.add(reference)) {
                throw new ApiClientException(
                        "Duplicate policy version in manifest: "
                                + reference);
            }
        }
    }
    private void validateAssets(JsonNode assets) {
        requireArray(assets, "assets");

        Set<String> assetVersions = new HashSet<>();

        for (JsonNode asset : assets) {
            requireText(asset, "assetId");
            requirePositiveInteger(asset, "version");
            requireText(asset, "type");
            requireText(asset, "policyId");
            requirePositiveInteger(asset, "policyVersion");

            JsonNode metadata = asset.get("metadata");
            if (metadata != null
                    && !metadata.isNull()
                    && !metadata.isTextual()) {
                throw new ApiClientException(
                        "Asset metadata must be a string when provided.");
            }

            String assetId = asset.get("assetId").asText();
            int version = asset.get("version").asInt();
            String reference = assetId + ":" + version;

            if (!assetVersions.add(reference)) {
                throw new ApiClientException(
                        "Duplicate asset version in manifest: "
                                + reference);
            }
        }
    }

    private void validateAssetPolicyReferences(
            JsonNode policies, JsonNode assets) {

        Set<String> policyVersions = new HashSet<>();

        for (JsonNode policy : policies) {
            String policyId = policy.get("policyId").asText();
            int version = policy.get("version").asInt();

            policyVersions.add(policyId + ":" + version);
        }

        for (JsonNode asset : assets) {
            String policyId = asset.get("policyId").asText();
            int policyVersion = asset.get("policyVersion").asInt();

            String reference = policyId + ":" + policyVersion;

            if (!policyVersions.contains(reference)) {
                throw new ApiClientException(
                        "Asset '" + asset.get("assetId").asText()
                                + "' references missing policy: "
                                + reference);
            }
        }
    }


    private void validateDerivationAssetReferences(
            JsonNode assets, JsonNode derivations) {

        Set<String> assetVersions = new HashSet<>();

        for (JsonNode asset : assets) {
            String assetId = asset.get("assetId").asText();
            int version = asset.get("version").asInt();

            assetVersions.add(assetId + ":" + version);
        }

        for (JsonNode derivation : derivations) {
            JsonNode output = derivation.get("output");

            if (output != null && output.isObject()
                    && output.has("assetId")
                    && output.has("version")) {
                String outputReference =
                        output.get("assetId").asText()
                                + ":" + output.get("version").asText();

                if (!assetVersions.contains(outputReference)) {
                    throw new ApiClientException(
                            "Derivation references missing output asset: "
                                    + outputReference);
                }
            }

            JsonNode inputs = derivation.get("inputs");

            if (inputs != null && inputs.isArray()) {
                for (JsonNode input : inputs) {
                    if (input.has("assetId") && input.has("version")) {
                        String inputReference =
                                input.get("assetId").asText()
                                        + ":" + input.get("version").asText();

                        if (!assetVersions.contains(inputReference)) {
                            throw new ApiClientException(
                                    "Derivation references missing input asset: "
                                            + inputReference);
                        }
                    }
                }
            }
        }
    }

    /**
     * AI-assisted:
     */
    private void validateDerivations(JsonNode derivations) {
        requireArray(derivations, "derivations");

        for (JsonNode derivation : derivations) {
            JsonNode output = derivation.get("output");
            if (output == null || !output.isObject()) {
                throw new ApiClientException(
                        "Each derivation must contain an output object.");
            }

            validateAssetReference(output);

            JsonNode inputs = derivation.get("inputs");
            if (inputs == null || !inputs.isArray()
                    || inputs.isEmpty()) {
                throw new ApiClientException(
                        "Each derivation must contain at least one input.");
            }

            for (JsonNode input : inputs) {
                validateAssetReference(input);
                requireText(input, "relation");

                String relation = input.get("relation").asText();
                if (!RELATIONS.contains(relation)) {
                    throw new ApiClientException(
                            "Unsupported derivation relation: " + relation);
                }
            }
        }
    }

    private void validateAssetReference(JsonNode reference) {
        if (reference == null || !reference.isObject()) {
            throw new ApiClientException(
                    "Asset references must be JSON objects.");
        }

        requireText(reference, "assetId");
        requirePositiveInteger(reference, "version");
    }

    private void requireArray(JsonNode node, String field) {
        if (node == null || !node.isArray()) {
            throw new ApiClientException(
                    "Manifest field '" + field + "' must be a JSON array.");
        }
    }

    private void requireText(JsonNode node, String field) {
        JsonNode value = node == null ? null : node.get(field);

        if (value == null || !value.isTextual()
                || value.asText().isBlank()) {
            throw new ApiClientException(
                    "Missing or invalid text field: " + field);
        }
    }

    private void requirePositiveInteger(JsonNode node, String field) {
        JsonNode value = node == null ? null : node.get(field);

        if (value == null || !value.isIntegralNumber()
                || !value.canConvertToInt() || value.asInt() < 1) {
            throw new ApiClientException(
                    "Field '" + field
                            + "' must be a positive integer.");
        }
    }

    private void requireBoolean(JsonNode node, String field) {
        JsonNode value = node == null ? null : node.get(field);

        if (value == null || !value.isBoolean()) {
            throw new ApiClientException(
                    "Missing or invalid boolean field: " + field);
        }
    }
}