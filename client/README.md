# LicenseGraph Gate Client

## Overview

The LicenseGraph Gate Client is a standalone Java command-line application for interacting with the LicenseGraph service. It supports client registration, loading policies and assets from a JSON manifest, requesting usage decisions, retrieving compliance reports, and analyzing the impact of policy replacements and asset withdrawals.

The client is implemented in Java 17 and uses Maven for building and testing.

### Supported commands


| Command | Purpose |
|---|---|
| `register` | Register a client instance and save its credentials locally. |
| `load` | Submit policies, assets, and derivation relationships from a JSON manifest. |
| `gate` | Request a usage decision for an asset and intended use. |
| `report` | Retrieve a compliance report for an asset version, optionally including decision history. |
| `impact` | Analyze the impact of a policy replacement or asset withdrawal. |

## Requirements

- Java Development Kit (JDK) 17 or later.
- Apache Maven.
- A running LicenseGraph service accessible from the client machine.

The deployed LicenseGraph service URL is:

[https://licensegraph-3ap32tan3a-ue.a.run.app](https://licensegraph-3ap32tan3a-ue.a.run.app)

## Project structure

client/
|-- demo/
|   `-- manifest.json
|-- src/
|   |-- main/
|   |   `-- java/
|   |       `-- edu/columbia/licensegraph/client/
|   |           |-- ApiClient.java
|   |           |-- ApiClientException.java
|   |           |-- ApiKeyStore.java
|   |           |-- ClientRegistrationResponse.java
|   |           |-- CommandLineParser.java
|   |           |-- GateClient.java
|   |           `-- ManifestLoader.java
|   `-- test/
|       `-- java/
|           `-- edu/columbia/licensegraph/client/
|-- pom.xml
`-- README.md


## Build and test

Run these commands from the repository root.

### Run automated tests

```powershell
mvn -f client/pom.xml clean test
```

### Build the executable JAR

```powershell
mvn -f client/pom.xml clean package
```

The executable JAR is generated at:

```text
client/target/licensegraph-gate-client-2.0.0-t4-shaded.jar
```

The shaded JAR includes the runtime dependencies required by the client.

To display the available commands and their syntax, run:

```powershell
java -jar client/target/licensegraph-gate-client-2.0.0-t4-shaded.jar
```

## Connecting to the LicenseGraph service

The client connects to the backend using its service base URL and appends the relevant API endpoints to that URL when sending requests.

Use the deployed URL above instead.

### 1. Register a client instance

```powershell
java -jar client/target/licensegraph-gate-client-2.0.0-t4-shaded.jar register --instance demo-client --service-url "<SERVICE_BASE_URL>"
```

Replace `<SERVICE_BASE_URL>` with the public service URL.

The client sends a registration request to `/api/clients`. On successful registration, the service returns a client ID and API key. The client saves the returned credentials and service URL locally.

### 2. Authentication

For authenticated requests, the client sends the saved API key in the `X-API-Key` HTTP header.

Registration does not require an existing API key. Subsequent operations, including loading records, requesting usage decisions, retrieving compliance reports, and running impact analyses, use the credentials saved for the selected client instance.

## Client instances

The `--instance` argument identifies which locally saved client configuration to use. Each instance has its own saved credentials and service URL.

For example, register two instances:

```powershell
java -jar client/target/licensegraph-gate-client-2.0.0-t4-shaded.jar register --instance demo-client --service-url "<SERVICE_BASE_URL>"
java -jar client/target/licensegraph-gate-client-2.0.0-t4-shaded.jar register --instance test-client --service-url "<SERVICE_BASE_URL>"
```

The client stores these configurations under:

```text
~/.licensegraph-gate/
```

Each instance has a separate properties file. When you run a command with `--instance demo-client`, the client uses that instance's saved credentials. When you specify `--instance test-client`, it uses the other configuration.

The service returns a client ID during registration. To verify that the backend identifies and tracks separate clients correctly, test with two registered instances and inspect the service's records or logs. The backend's multi-instance behavior should also be verified using two different machines.

## Loading policies and assets

The client loads data from a JSON manifest containing three top-level arrays:

- `policies`: policy definitions.
- `assets`: asset records and their policy references.
- `derivations`: relationships between output assets and their inputs.

A sample manifest is available at `client/demo/manifest.json`.

Load the sample manifest using:

```powershell
java -jar client/target/licensegraph-gate-client-2.0.0-t4-shaded.jar load --instance demo-client client/demo/manifest.json
```

The client validates the manifest and submits policies, assets, and derivation relationships to the service in that order.

The sample manifest contains:

| Record type | IDs | Version |
|---|---|---|
| Policies | `load-license-A`, `load-license-B`, `load-license-C` | 1 |
| Assets | `Load-Dataset-A`, `Load-Model-B`, `Load-Model-C` | 1 |

The derivation relationships are:

```text
Load-Dataset-A:1
    └── Load-Model-B:1
            └── Load-Model-C:1
```

`Load-Model-B:1` is derived from `Load-Dataset-A:1`, and `Load-Model-C:1` is derived from `Load-Model-B:1`.

The sample policies have different usage permissions. For example, `load-license-A` sets `commercialUse` to `false`, while `load-license-C` sets `redistribution` to `false`.

## Requesting a usage decision

Use `gate` to request a usage decision for an asset version and intended use.

Syntax:

```text
gate --instance <name> --asset <assetId:version> --use <purpose>
```

Supported purposes:

- `commercial`
- `redistribution`
- `derivative`
- `ai-training`
- `internal`

Example:

```powershell
java -jar client/target/licensegraph-gate-client-2.0.0-t4-shaded.jar gate --instance demo-client --asset Load-Model-C:1 --use redistribution
```

The client sends a request to `/api/use-decisions`. It displays the returned decision ID, asset, intended use, decision, and evaluated policies. Blocking paths and obligations are displayed when provided by the service.

The decision depends on the backend's policy-evaluation logic and the records loaded into the service.


## Compliance reports

Use `report` to retrieve a compliance report for an asset version.

Syntax:

```text
report --instance <name> --asset <assetId:version> [--include-history true|false]
```

Example:

```powershell
java -jar client/target/licensegraph-gate-client-2.0.0-t4-shaded.jar report --instance demo-client --asset Load-Model-C:1
```

To include decision history in the report:

```powershell
java -jar client/target/licensegraph-gate-client-2.0.0-t4-shaded.jar report --instance demo-client --asset Load-Model-C:1 --include-history true
```

The `--include-history` option is optional and defaults to `false`. Only `true` and `false` are accepted.

The client sends a GET request to:

```text
/api/assets/{assetId}/versions/{version}/compliance-report
```

The request includes the `includeHistory` query parameter. The client displays the compliance report as formatted JSON. Depending on the service response, the report can contain the target asset, related assets, derivation relationships, effective usage restrictions, attributions, policy conflicts, and decision history.



## Impact analysis

Use `impact` to analyze the effects of a policy replacement or asset withdrawal.

### Policy replacement

Syntax:

```text
impact --instance <name> --policy <policyId:previousVersion> --current-version <newVersion>
```

Example:

```powershell
java -jar client/target/licensegraph-gate-client-2.0.0-t4-shaded.jar impact --instance demo-client --policy load-license-C:1 --current-version 2
```

The previous and current versions must be positive and different. The policy versions must also exist in the backend.

The client submits a POST request to `/api/impact-analyses` with `targetType` set to `policy` and `changeType` set to `policy-replaced`.

### Asset withdrawal

Syntax:

```text
impact --instance <name> --asset <assetId:version>
```

Example:

```powershell
java -jar client/target/licensegraph-gate-client-2.0.0-t4-shaded.jar impact --instance demo-client --asset Load-Model-C:1
```

The client submits a POST request to `/api/impact-analyses` with `targetType` set to `asset` and `changeType` set to `asset-withdrawn`.

Specify exactly one of `--policy` or `--asset`. The `--current-version` option is required for policy replacement and must not be supplied for asset withdrawal.

The client displays the returned impact analysis, including the impact ID and affected-asset count when those fields are provided by the service.


## Manual End-to-End Tests

Run these tests against the deployed backend.

### Test 1: Register a client

```powershell
java -jar client/target/licensegraph-gate-client-2.0.0-t4-shaded.jar register --instance demo-client --service-url "<SERVICE_BASE_URL>"
```

**Expected result:** Registration succeeds, the client ID is displayed, and the credentials are saved locally.

### Test 2: Load the sample manifest

```powershell
java -jar client/target/licensegraph-gate-client-2.0.0-t4-shaded.jar load --instance demo-client client/demo/manifest.json
```

**Expected result:** The client validates the manifest and submits three policies, three assets, and two derivation relationships. The submission results are displayed.

### Test 3: Request a usage decision

```powershell
java -jar client/target/licensegraph-gate-client-2.0.0-t4-shaded.jar gate --instance demo-client --asset Load-Model-C:1 --use redistribution
```

**Expected result:** The client displays a `DENY` decision for redistribution of `Load-Model-C:1`, based on the sample policy restrictions. The gate result is displayed as `NO-GO`, and the command exits with code `1` to signal that the requested use is not permitted.

**Gate exit codes:**
- `0`: The gate decision is `ALLOW` (`GO`).
- `1`: The gate decision is `DENY` (`NO-GO`), or the command fails because of invalid input, an API error, or another error.

### Test 4: Retrieve a compliance report

```powershell
java -jar client/target/licensegraph-gate-client-2.0.0-t4-shaded.jar report --instance demo-client --asset Load-Model-C:1
```


**Expected result:** The client retrieves and displays the compliance report for `Load-Model-C:1`. The report includes the information returned by the backend, such as related assets, derivation relationships, effective restrictions, and attributions. To request decision history explicitly, add `--include-history true`.

### Test 5: Register a second client instance

```powershell
java -jar client/target/licensegraph-gate-client-2.0.0-t4-shaded.jar register --instance test-client --service-url "<SERVICE_BASE_URL>"
```

Then request a compliance report using the second instance:

```powershell
java -jar client/target/licensegraph-gate-client-2.0.0-t4-shaded.jar report --instance test-client --asset Load-Model-C:1
```

**Expected result:** `test-client` requests the compliance report for `Load-Model-C:1`, which was loaded by `demo-client`. The service responds with HTTP `404` and error code `ASSET_NOT_FOUND`. The client prints that code and exits with code `1`. It does not return `403`, and it does not print `demo-client`'s report.

For the full multi-instance requirement, repeat the test from two different machines and verify that both clients can use the service concurrently.

### Test 6: Invalid manifest

Create a copy of `client/demo/manifest.json`, remove a required field from one of its records, and save it as `client/demo/invalid-manifest.json`. Then run:

```powershell
java -jar client/target/licensegraph-gate-client-2.0.0-t4-shaded.jar load --instance demo-client client/demo/invalid-manifest.json
```

**Expected result:** The client reports a manifest validation error.

### Test 7: Instance without saved credentials

```powershell
java -jar client/target/licensegraph-gate-client-2.0.0-t4-shaded.jar report --instance missing-client --asset Load-Model-C:1
```

**Expected result:** The client reports that credentials or configuration for the selected instance are unavailable.

### Test 8: Policy replacement impact analysis

**Prerequisite:** The sample manifest creates only version 1 of `load-license-C`, with `redistribution` set to `false`. The client has no command that posts one policy version, so register version 2 with `POST /api/policies` before the impact command. Use the `apiKey` saved for `demo-client` in `~/.licensegraph-gate/demo-client.properties`. Version 2 keeps the other permissions from version 1 and sets `redistribution` to `true`.

```powershell
curl.exe -sS -D - -X POST "$env:SERVICE_BASE_URL/api/policies" `
  -H "Content-Type: application/json" `
  -H "X-API-Key: <demo-client apiKey>" `
  -d "{\"policyId\":\"load-license-C\",\"version\":2,\"commercialUse\":true,\"redistribution\":true,\"derivatives\":true,\"aiTraining\":true,\"attributionRequired\":false,\"shareAlike\":false}"
```

Expect HTTP `201`. Then run:

```powershell
java -jar client/target/licensegraph-gate-client-2.0.0-t4-shaded.jar impact --instance demo-client --policy load-license-C:1 --current-version 2
```

**Expected result:** The analysis reports `affectedCount` `1`, and the affected asset is `Load-Model-C` version 1. `Load-Model-C` is the only asset on `load-license-C`, and nothing is derived from it. The Test 3 redistribution decision appears in `changedDecisions` with `oldResult` `deny` and `newResult` `allow`: version 2 allows redistribution, and the ancestor policies already allow it. The stored decision stays `DENY`. This is the result the service implementation and `ImpactAnalysisApiTest.policyReplacedTurnsStoredDenyIntoAllow` describe. It has not been confirmed by running this checklist on Cloud Run.

### Test 9: Asset withdrawal impact analysis

```powershell
java -jar client/target/licensegraph-gate-client-2.0.0-t4-shaded.jar impact --instance demo-client --asset Load-Model-C:1
```

**Expected result:** The analysis reports `affectedCount` `1`, and the affected asset is `Load-Model-C` version 1. The Test 3 redistribution decision appears in `changedDecisions` with `oldResult` `deny` and `newResult` `no-longer-valid`. Withdrawing an asset marks each stored decision on an affected asset `no-longer-valid`, and `Load-Model-C` has no downstream assets. The stored decision stays `DENY`. This matches `ImpactAnalysisApiTest.assetWithNoDescendantsAffectsOnlyItself` and the withdrawal case in that class. It has not been confirmed by running this checklist on Cloud Run.

The policy replacement test requires version 2 of that policy to exist. A locally mocked client test passing does not guarantee the deployed backend will accept the request.

## Troubleshooting

| Symptom | What to check |
|---|---|
| Connection failure | Confirm that the backend is running and the configured service URL is reachable. |
| Registration failure | Check the service response and confirm that `/api/clients` is available. |
| Authentication failure | Confirm that the selected instance has saved credentials and that the API key is valid. |
| Manifest validation error | Check the JSON structure, required fields, field types, and referenced records. |
| API request failure | Inspect the service error response and confirm that the backend supports the requested endpoint and payload. |
| Compliance report error | Confirm that the asset ID and version exist and that the deployed service supports the compliance-report endpoint. |
| Impact analysis error | Confirm that the impact-analysis endpoint is deployed, the referenced asset or policy versions exist, and the request uses the correct arguments. |

## Implementation details

- **Language:** Java 17
- **Build tool:** Maven
- **JSON processing:** Jackson
- **Testing framework:** JUnit 5
- **Authentication header:** `X-API-Key`
- **Executable:** `client/target/licensegraph-gate-client-2.0.0-t4-shaded.jar`