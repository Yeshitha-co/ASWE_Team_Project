package edu.columbia.licensegraph.client;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class ManifestLoaderTest {

    @TempDir
    Path tempDir;

    private final ManifestLoader loader = new ManifestLoader();

    /**
     * AI-assisted:
     */
    @Test
    void readsValidEmptyManifest() throws Exception {
        Path file = tempDir.resolve("manifest.json");

        Files.writeString(file,
                """
                        {
                          "policies": [],
                          "assets": [],
                          "derivations": []
                        }
                        """);

        JsonNode result = loader.readAndValidate(file);

        assertTrue(result.get("policies").isArray());
        assertTrue(result.get("assets").isArray());
        assertTrue(result.get("derivations").isArray());
    }

    @Test
    void rejectsMissingManifestSection() throws Exception {
        Path file = tempDir.resolve("manifest.json");

        Files.writeString(file,
                """
                        {
                          "policies": [],
                          "assets": []
                        }
                        """);

        assertThrows(ApiClientException.class,
                () -> loader.readAndValidate(file));
    }

    @Test
    void rejectsUnsupportedDerivationRelation() throws Exception {
        Path file = tempDir.resolve("manifest.json");

        Files.writeString(file,
                """
                        {
                          "policies": [],
                          "assets": [],
                          "derivations": [
                            {
                              "output": {
                                "assetId": "model-B",
                                "version": 1
                              },
                              "inputs": [
                                {
                                  "assetId": "dataset-A",
                                  "version": 1,
                                  "relation": "invalid-relation"
                                }
                              ]
                            }
                          ]
                        }
                        """);

        ApiClientException exception = assertThrows(
                ApiClientException.class,
                () -> loader.readAndValidate(file));

        assertTrue(exception.getMessage()
                .contains("Unsupported derivation relation"));
    }

    /**
     * AI-assisted:
     */
    @Test
    void rejectsAssetReferencingMissingPolicy() throws Exception {
        Path file = tempDir.resolve("manifest.json");

        Files.writeString(file,
                """
                        {
                          "policies": [
                            {
                              "policyId": "license-A",
                              "version": 1,
                              "commercialUse": true,
                              "redistribution": true,
                              "derivatives": true,
                              "aiTraining": true,
                              "attributionRequired": false,
                              "shareAlike": false
                            }
                          ],
                          "assets": [
                            {
                              "assetId": "model-B",
                              "version": 1,
                              "type": "model",
                              "policyId": "missing-license",
                              "policyVersion": 1
                            }
                          ],
                          "derivations": []
                        }
                        """);

        ApiClientException exception = assertThrows(
                ApiClientException.class,
                () -> loader.readAndValidate(file));

        assertTrue(exception.getMessage()
                .contains("missing-license"));
    }

    @Test
    void rejectsDuplicatePolicyVersions() throws Exception {
        Path file = tempDir.resolve("manifest.json");

        Files.writeString(file,
                """
                        {
                          "policies": [
                            {
                              "policyId": "license-A",
                              "version": 1,
                              "commercialUse": true,
                              "redistribution": true,
                              "derivatives": true,
                              "aiTraining": true,
                              "attributionRequired": false,
                              "shareAlike": false
                            },
                            {
                              "policyId": "license-A",
                              "version": 1,
                              "commercialUse": false,
                              "redistribution": true,
                              "derivatives": true,
                              "aiTraining": true,
                              "attributionRequired": false,
                              "shareAlike": false
                            }
                          ],
                          "assets": [],
                          "derivations": []
                        }
                        """);

        ApiClientException exception = assertThrows(
                ApiClientException.class,
                () -> loader.readAndValidate(file));

        assertTrue(exception.getMessage().contains("license-A"));
    }

    /**
     * AI-assisted:
     */
    @Test
    void rejectsDuplicateAssetVersions() throws Exception {
        Path file = tempDir.resolve("manifest.json");

        Files.writeString(file,
                """
                        {
                          "policies": [
                            {
                              "policyId": "license-A",
                              "version": 1,
                              "commercialUse": true,
                              "redistribution": true,
                              "derivatives": true,
                              "aiTraining": true,
                              "attributionRequired": false,
                              "shareAlike": false
                            }
                          ],
                          "assets": [
                            {
                              "assetId": "model-B",
                              "version": 1,
                              "type": "model",
                              "policyId": "license-A",
                              "policyVersion": 1
                            },
                            {
                              "assetId": "model-B",
                              "version": 1,
                              "type": "model",
                              "policyId": "license-A",
                              "policyVersion": 1
                            }
                          ],
                          "derivations": []
                        }
                        """);

        ApiClientException exception = assertThrows(
                ApiClientException.class,
                () -> loader.readAndValidate(file));

        assertTrue(exception.getMessage().contains("model-B"));
    }


    @Test
    void rejectsDerivationReferencingMissingAsset() throws Exception {
        Path file = tempDir.resolve("manifest.json");

        Files.writeString(file,
                """
                        {
                          "policies": [
                            {
                              "policyId": "license-A",
                              "version": 1,
                              "commercialUse": true,
                              "redistribution": true,
                              "derivatives": true,
                              "aiTraining": true,
                              "attributionRequired": false,
                              "shareAlike": false
                            }
                          ],
                          "assets": [
                            {
                              "assetId": "model-B",
                              "version": 1,
                              "type": "model",
                              "policyId": "license-A",
                              "policyVersion": 1
                            }
                          ],
                          "derivations": [
                            {
                              "output": {
                                "assetId": "model-B",
                                "version": 1
                              },
                              "inputs": [
                                {
                                  "assetId": "missing-dataset",
                                  "version": 1,
                                  "relation": "trained-on"
                                }
                              ]
                            }
                          ]
                        }
                        """);

        ApiClientException exception = assertThrows(
                ApiClientException.class,
                () -> loader.readAndValidate(file));

        assertTrue(exception.getMessage()
                .contains("missing-dataset"));
    }

    @Test
    void rejectsMalformedJson() throws Exception {
        Path file = tempDir.resolve("malformed.json");
        Files.writeString(file, "{ invalid json }");

        assertThrows(
                ApiClientException.class,
                () -> loader.readAndValidate(file)
        );
    }

    @Test
    void rejectsNonObjectManifestRoot() throws Exception {
        Path file = tempDir.resolve("array-root.json");
        Files.writeString(file, "[]");

        assertThrows(
                ApiClientException.class,
                () -> loader.readAndValidate(file)
        );
    }

    /**
     * AI-assisted:
     */
    @Test
    void rejectsNonArrayPoliciesSection() throws Exception {
        Path file = tempDir.resolve("wrong-section-type.json");

        Files.writeString(file,
                """
                        {
                          "policies": {},
                          "assets": [],
                          "derivations": []
                        }
                        """);

        ApiClientException exception = assertThrows(
                ApiClientException.class,
                () -> loader.readAndValidate(file)
        );

        assertTrue(exception.getMessage().contains("policies"));
    }

    @Test
    void rejectsBlankPolicyId() throws Exception {
        Path file = tempDir.resolve("blank-policy-id.json");

        Files.writeString(file,
                """
                        {
                          "policies": [
                            {
                              "policyId": " ",
                              "version": 1,
                              "commercialUse": true,
                              "redistribution": true,
                              "derivatives": true,
                              "aiTraining": true,
                              "attributionRequired": false,
                              "shareAlike": false
                            }
                          ],
                          "assets": [],
                          "derivations": []
                        }
                        """);

        ApiClientException exception = assertThrows(
                ApiClientException.class,
                () -> loader.readAndValidate(file)
        );

        assertTrue(exception.getMessage().contains("policyId"));
    }

    @Test
    void rejectsNegativeAssetVersion() throws Exception {
        Path file = tempDir.resolve("negative-asset-version.json");

        Files.writeString(file,
                """
                        {
                          "policies": [
                            {
                              "policyId": "license-A",
                              "version": 1,
                              "commercialUse": true,
                              "redistribution": true,
                              "derivatives": true,
                              "aiTraining": true,
                              "attributionRequired": false,
                              "shareAlike": false
                            }
                          ],
                          "assets": [
                            {
                              "assetId": "model-A",
                              "version": -1,
                              "type": "model",
                              "policyId": "license-A",
                              "policyVersion": 1
                            }
                          ],
                          "derivations": []
                        }
                        """);

        ApiClientException exception = assertThrows(
                ApiClientException.class,
                () -> loader.readAndValidate(file)
        );

        assertTrue(exception.getMessage().contains("version"));
    }

    /**
     * AI-assisted:
     */
    @Test
    void rejectsZeroPolicyVersion() throws Exception {
        Path file = tempDir.resolve("zero-policy-version.json");

        Files.writeString(file,
                """
                        {
                          "policies": [
                            {
                              "policyId": "license-A",
                              "version": 0,
                              "commercialUse": true,
                              "redistribution": true,
                              "derivatives": true,
                              "aiTraining": true,
                              "attributionRequired": false,
                              "shareAlike": false
                            }
                          ],
                          "assets": [],
                          "derivations": []
                        }
                        """);

        ApiClientException exception = assertThrows(
                ApiClientException.class,
                () -> loader.readAndValidate(file)
        );

        assertTrue(exception.getMessage().contains("positive integer"));
    }

    @Test
    void rejectsStringForBooleanPolicyField() throws Exception {
        Path file = tempDir.resolve("invalid-boolean.json");

        Files.writeString(file,
                """
                        {
                          "policies": [
                            {
                              "policyId": "license-A",
                              "version": 1,
                              "commercialUse": "true",
                              "redistribution": true,
                              "derivatives": true,
                              "aiTraining": true,
                              "attributionRequired": false,
                              "shareAlike": false
                            }
                          ],
                          "assets": [],
                          "derivations": []
                        }
                        """);

        ApiClientException exception = assertThrows(
                ApiClientException.class,
                () -> loader.readAndValidate(file)
        );

        assertTrue(exception.getMessage().contains("commercialUse"));
    }

    @Test
    void rejectsObjectForAssetMetadata() throws Exception {
        Path file = tempDir.resolve("invalid-metadata.json");

        Files.writeString(file,
                """
                        {
                          "policies": [
                            {
                              "policyId": "license-A",
                              "version": 1,
                              "commercialUse": true,
                              "redistribution": true,
                              "derivatives": true,
                              "aiTraining": true,
                              "attributionRequired": false,
                              "shareAlike": false
                            }
                          ],
                          "assets": [
                            {
                              "assetId": "model-B",
                              "version": 1,
                              "type": "model",
                              "policyId": "license-A",
                              "policyVersion": 1,
                              "metadata": {"owner": "team"}
                            }
                          ],
                          "derivations": []
                        }
                        """);

        ApiClientException exception = assertThrows(
                ApiClientException.class,
                () -> loader.readAndValidate(file)
        );

        assertTrue(exception.getMessage().contains("metadata"));
    }

    @Test
    void rejectsMissingManifestFile() {
        Path file = tempDir.resolve("does-not-exist.json");

        ApiClientException exception = assertThrows(
                ApiClientException.class,
                () -> loader.readAndValidate(file)
        );

        assertTrue(exception.getMessage().contains("does not exist"));
    }

    /**
     * AI-assisted:
     */
    @Test
    void rejectsDerivationWithEmptyInputs() throws Exception {
        Path file = tempDir.resolve("empty-derivation-inputs.json");

        Files.writeString(file,
                """
                        {
                          "policies": [],
                          "assets": [],
                          "derivations": [
                            {
                              "output": {
                                "assetId": "model-B",
                                "version": 1
                              },
                              "inputs": []
                            }
                          ]
                        }
                        """);

        ApiClientException exception = assertThrows(
                ApiClientException.class,
                () -> loader.readAndValidate(file)
        );

        assertTrue(exception.getMessage().contains("at least one input"));
    }

    @Test
    void rejectsNonObjectDerivationOutput() throws Exception {
        Path file = tempDir.resolve("invalid-derivation-output.json");

        Files.writeString(file,
                """
                        {
                          "policies": [],
                          "assets": [],
                          "derivations": [
                            {
                              "output": "model-B:1",
                              "inputs": [
                                {
                                  "assetId": "dataset-A",
                                  "version": 1,
                                  "relation": "trained-on"
                                }
                              ]
                            }
                          ]
                        }
                        """);

        ApiClientException exception = assertThrows(
                ApiClientException.class,
                () -> loader.readAndValidate(file)
        );

        assertTrue(exception.getMessage().contains("output object"));
    }

    @Test
    void rejectsMissingAssetId() throws Exception {
        Path file = tempDir.resolve("missing-asset-id.json");

        Files.writeString(file,
                """
                        {
                          "policies": [
                            {
                              "policyId": "license-A",
                              "version": 1,
                              "commercialUse": true,
                              "redistribution": true,
                              "derivatives": true,
                              "aiTraining": true,
                              "attributionRequired": false,
                              "shareAlike": false
                            }
                          ],
                          "assets": [
                            {
                              "version": 1,
                              "type": "model",
                              "policyId": "license-A",
                              "policyVersion": 1
                            }
                          ],
                          "derivations": []
                        }
                        """);

        ApiClientException exception = assertThrows(
                ApiClientException.class,
                () -> loader.readAndValidate(file)
        );

        assertTrue(exception.getMessage().contains("assetId"));
    }

    /**
     * AI-assisted:
     */
    @Test
    void rejectsNonObjectDerivationInput() throws Exception {
        Path file = tempDir.resolve("non-object-derivation-input.json");

        Files.writeString(file,
                """
                        {
                          "policies": [
                                    {
                                      "policyId": "license-A",
                                      "version": 1,
                                      "commercialUse": true,
                                      "redistribution": true,
                                      "derivatives": true,
                                      "aiTraining": true,
                                      "attributionRequired": false,
                                      "shareAlike": false
                                    }
                                  ],
                          "assets": [
                            {
                              "assetId": "model-A",
                              "version": 1,
                              "type": "model",
                              "policyId": "license-A",
                              "policyVersion": 1
                            }
                          ],
                          "derivations": [
                            {
                              "output": {
                                "assetId": "model-A",
                                "version": 1
                              },
                              "inputs": ["not-an-object"]
                            }
                          ]
                        }
                        """);

        ApiClientException exception = assertThrows(
                ApiClientException.class,
                () -> loader.readAndValidate(file)
        );

        assertTrue(exception.getMessage().contains("JSON objects"));
    }

    @Test
    void rejectsMissingDerivationRelation() throws Exception {
        Path file = tempDir.resolve("missing-derivation-relation.json");

        Files.writeString(file,
                """
                        {
                          "policies": [
                            {
                              "policyId": "license-A",
                              "version": 1,
                              "commercialUse": true,
                              "redistribution": true,
                              "derivatives": true,
                              "aiTraining": true,
                              "attributionRequired": false,
                              "shareAlike": false
                            }
                          ],
                          "assets": [
                            {
                              "assetId": "model-A",
                              "version": 1,
                              "type": "model",
                              "policyId": "license-A",
                              "policyVersion": 1
                            },
                            {
                              "assetId": "model-B",
                              "version": 1,
                              "type": "model",
                              "policyId": "license-A",
                              "policyVersion": 1
                            }
                          ],
                          "derivations": [
                            {
                              "output": {
                                "assetId": "model-B",
                                "version": 1
                              },
                              "inputs": [
                                {
                                  "assetId": "model-A",
                                  "version": 1
                                }
                              ]
                            }
                          ]
                        }
                        """);

        ApiClientException exception = assertThrows(
                ApiClientException.class,
                () -> loader.readAndValidate(file)
        );

        assertTrue(exception.getMessage().contains("relation"));
    }

    @Test
    void rejectsFractionalAssetVersion() throws Exception {
        Path file = tempDir.resolve("fractional-asset-version.json");

        Files.writeString(file,
                """
                        {
                          "policies": [
                            {
                              "policyId": "license-A",
                              "version": 1,
                              "commercialUse": true,
                              "redistribution": true,
                              "derivatives": true,
                              "aiTraining": true,
                              "attributionRequired": false,
                              "shareAlike": false
                            }
                          ],
                          "assets": [
                            {
                              "assetId": "model-A",
                              "version": 1.5,
                              "type": "model",
                              "policyId": "license-A",
                              "policyVersion": 1
                            }
                          ],
                          "derivations": []
                        }
                        """);

        ApiClientException exception = assertThrows(
                ApiClientException.class,
                () -> loader.readAndValidate(file)
        );

        assertTrue(exception.getMessage().contains("version"));
    }

    /**
     * AI-assisted:
     */
    @Test
    void rejectsMissingAssetType() throws Exception {
        Path file = tempDir.resolve("missing-asset-type.json");

        Files.writeString(file,
                """
                        {
                          "policies": [
                            {
                              "policyId": "license-A",
                              "version": 1,
                              "commercialUse": true,
                              "redistribution": true,
                              "derivatives": true,
                              "aiTraining": true,
                              "attributionRequired": false,
                              "shareAlike": false
                            }
                          ],
                          "assets": [
                            {
                              "assetId": "model-A",
                              "version": 1,
                              "policyId": "license-A",
                              "policyVersion": 1
                            }
                          ],
                          "derivations": []
                        }
                        """);

        ApiClientException exception = assertThrows(
                ApiClientException.class,
                () -> loader.readAndValidate(file)
        );

        assertTrue(exception.getMessage().contains("type"));
    }

    @Test
    void rejectsUnsupportedRelationInDerivationInput() throws Exception {
        Path file = tempDir.resolve("unsupported-input-relation.json");

        Files.writeString(file,
                """
                        {
                          "policies": [
                            {
                              "policyId": "license-A",
                              "version": 1,
                              "commercialUse": true,
                              "redistribution": true,
                              "derivatives": true,
                              "aiTraining": true,
                              "attributionRequired": false,
                              "shareAlike": false
                            }
                          ],
                          "assets": [
                            {
                              "assetId": "model-A",
                              "version": 1,
                              "type": "model",
                              "policyId": "license-A",
                              "policyVersion": 1
                            },
                            {
                              "assetId": "model-B",
                              "version": 1,
                              "type": "model",
                              "policyId": "license-A",
                              "policyVersion": 1
                            }
                          ],
                          "derivations": [
                            {
                              "output": {
                                "assetId": "model-B",
                                "version": 1
                              },
                              "inputs": [
                                {
                                  "assetId": "model-A",
                                  "version": 1,
                                  "relation": "invented-relation"
                                }
                              ]
                            }
                          ]
                        }
                        """);

        ApiClientException exception = assertThrows(
                ApiClientException.class,
                () -> loader.readAndValidate(file)
        );

        assertTrue(exception.getMessage().contains("Unsupported derivation relation"));
    }

    @Test
    void rejectsBlankAssetPolicyId() throws Exception {
        Path file = tempDir.resolve("blank-asset-policy-id.json");

        Files.writeString(file,
                """
                        {
                          "policies": [
                            {
                              "policyId": "license-A",
                              "version": 1,
                              "commercialUse": true,
                              "redistribution": true,
                              "derivatives": true,
                              "aiTraining": true,
                              "attributionRequired": false,
                              "shareAlike": false
                            }
                          ],
                          "assets": [
                            {
                              "assetId": "model-A",
                              "version": 1,
                              "type": "model",
                              "policyId": "   ",
                              "policyVersion": 1
                            }
                          ],
                          "derivations": []
                        }
                        """);

        ApiClientException exception = assertThrows(
                ApiClientException.class,
                () -> loader.readAndValidate(file)
        );

        assertTrue(exception.getMessage().contains("policyId"));
    }

    @Test
    void rejectsBlankDerivationRelation() throws Exception {
        Path file = tempDir.resolve("blank-derivation-relation.json");

        Files.writeString(file,
                """
                {
                  "policies": [
                    {
                      "policyId": "license-A",
                      "version": 1,
                      "commercialUse": true,
                      "redistribution": true,
                      "derivatives": true,
                      "aiTraining": true,
                      "attributionRequired": false,
                      "shareAlike": false
                    }
                  ],
                  "assets": [
                    {
                      "assetId": "model-A",
                      "version": 1,
                      "type": "model",
                      "policyId": "license-A",
                      "policyVersion": 1
                    },
                    {
                      "assetId": "model-B",
                      "version": 1,
                      "type": "model",
                      "policyId": "license-A",
                      "policyVersion": 1
                    }
                  ],
                  "derivations": [
                    {
                      "output": {
                        "assetId": "model-B",
                        "version": 1
                      },
                      "inputs": [
                        {
                          "assetId": "model-A",
                          "version": 1,
                          "relation": "   "
                        }
                      ]
                    }
                  ]
                }
                """);

        ApiClientException exception = assertThrows(
                ApiClientException.class,
                () -> loader.readAndValidate(file)
        );

        assertTrue(exception.getMessage().contains("relation"));
    }

    /**
     * AI-assisted:
     */
    @Test
    void rejectsMissingAssetPolicyVersion() throws Exception {
        Path file = tempDir.resolve("missing-asset-policy-version.json");

        Files.writeString(file,
                """
                {
                  "policies": [
                    {
                      "policyId": "license-A",
                      "version": 1,
                      "commercialUse": true,
                      "redistribution": true,
                      "derivatives": true,
                      "aiTraining": true,
                      "attributionRequired": false,
                      "shareAlike": false
                    }
                  ],
                  "assets": [
                    {
                      "assetId": "model-A",
                      "version": 1,
                      "type": "model",
                      "policyId": "license-A"
                    }
                  ],
                  "derivations": []
                }
                """);

        ApiClientException exception = assertThrows(
                ApiClientException.class,
                () -> loader.readAndValidate(file)
        );

        assertTrue(exception.getMessage().contains("policyVersion"));
    }

    /**
     * AI-assisted:
     */
    @Test
    void rejectsFractionalDerivationReferenceVersion() throws Exception {
        Path file = tempDir.resolve("fractional-derivation-reference-version.json");

        Files.writeString(file,
                """
                {
                  "policies": [
                    {
                      "policyId": "license-A",
                      "version": 1,
                      "commercialUse": true,
                      "redistribution": true,
                      "derivatives": true,
                      "aiTraining": true,
                      "attributionRequired": false,
                      "shareAlike": false
                    }
                  ],
                  "assets": [
                    {
                      "assetId": "model-A",
                      "version": 1,
                      "type": "model",
                      "policyId": "license-A",
                      "policyVersion": 1
                    },
                    {
                      "assetId": "model-B",
                      "version": 1,
                      "type": "model",
                      "policyId": "license-A",
                      "policyVersion": 1
                    }
                  ],
                  "derivations": [
                    {
                      "output": {
                        "assetId": "model-B",
                        "version": 1
                      },
                      "inputs": [
                        {
                          "assetId": "model-A",
                          "version": 1.5,
                          "relation": "derived-from"
                        }
                      ]
                    }
                  ]
                }
                """);

        ApiClientException exception = assertThrows(
                ApiClientException.class,
                () -> loader.readAndValidate(file)
        );

        assertTrue(exception.getMessage().contains("version"));
    }

    @Test
    void rejectsMissingAssetsSection() throws Exception {
        Path file = tempDir.resolve("missing-assets-section.json");

        Files.writeString(file,
                """
                {
                  "policies": [],
                  "derivations": []
                }
                """);

        ApiClientException exception = assertThrows(
                ApiClientException.class,
                () -> loader.readAndValidate(file)
        );

        assertTrue(exception.getMessage().contains("assets"));
    }

    @Test
    void rejectsMissingDerivationsSection() throws Exception {
        Path file = tempDir.resolve("missing-derivations-section.json");

        Files.writeString(file,
                """
                {
                  "policies": [],
                  "assets": []
                }
                """);

        ApiClientException exception = assertThrows(
                ApiClientException.class,
                () -> loader.readAndValidate(file)
        );

        assertTrue(exception.getMessage().contains("derivations"));
    }

    /**
     * AI-assisted:
     */
    @Test
    void rejectsMissingPoliciesSection() throws Exception {
        Path file = tempDir.resolve("missing-policies-section.json");

        Files.writeString(file,
                """
                {
                  "assets": [],
                  "derivations": []
                }
                """);

        ApiClientException exception = assertThrows(
                ApiClientException.class,
                () -> loader.readAndValidate(file)
        );

        assertTrue(exception.getMessage().contains("policies"));
    }
}