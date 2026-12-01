# LicenseGraph Gate Client

## Overview

The LicenseGraph Gate Client is a standalone Java command-line application for interacting with the LicenseGraph service. It supports client registration, loading policies and assets from a JSON manifest, requesting usage decisions, and retrieving usage-decision history.

The client is implemented in Java 17 and uses Maven for building and testing.

### Supported commands

| Command | Purpose |
|---|---|
| `register` | Register a client instance and save its credentials locally. |
| `load` | Submit policies, assets, and derivation relationships from a JSON manifest. |
| `gate` | Request a usage decision for an asset and intended use. |
| `report` | Retrieve usage-decision history for an asset. |
| `impact` | Not yet implemented because the backend API is unavailable. |

## Requirements

- Java Development Kit (JDK) 17 or later.
- Apache Maven.
- A running LicenseGraph service accessible from the client machine.

**Service URL:** Obtain the public deployed LicenseGraph service URL from Riley (Module E) after the cloud deployment is complete.

## Project structure

```text
client/
├── demo/
│   └── manifest.json
├── src/
│   ├── main/
│   │   └── java/
│   │       └── edu/columbia/licensegraph/client/
│   │           ├── ApiClient.java
│   │           ├── ApiClientException.java
│   │           ├── ApiKeyStore.java
│   │           ├── ClientRegistrationResponse.java
│   │           ├── CommandLineParser.java
│   │           ├── GateClient.java
│   │           └── ManifestLoader.java
│   └── test/
│       └── java/
│           └── edu/columbia/licensegraph/client/
├── pom.xml
└── README.md
```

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

After Riley provides the deployed URL, use it in the registration command below.

### 1. Register a client instance

```powershell
java -jar client/target/licensegraph-gate-client-2.0.0-t4-shaded.jar register --instance demo-client --service-url "<SERVICE_BASE_URL>"
```

Replace `<SERVICE_BASE_URL>` with the public service URL provided by Riley. Do not include the angle brackets.

The client sends a registration request to `/api/clients`. On successful registration, the service returns a client ID and API key. The client saves the returned credentials and service URL locally.

### 2. Authentication

For authenticated requests, the client sends the saved API key in the `X-API-Key` HTTP header.

Registration does not require an existing API key. Subsequent operations, including loading records, requesting usage decisions, and retrieving decision history, use the credentials saved for the selected client instance.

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

## Retrieving decision history

Use `report` to retrieve usage-decision history for an asset version.

Syntax:

```text
report --instance <name> --asset <assetId:version>
```

Example:

```powershell
java -jar client/target/licensegraph-gate-client-2.0.0-t4-shaded.jar report --instance demo-client --asset Load-Model-C:1
```

The client queries `/api/use-decisions` with the asset ID and version. It displays the returned history, including timestamps, intended uses, decisions, evaluated policies, and obligations when available.

If the service returns an empty history, the client reports that no decisions were recorded.

## Impact analysis

The command syntax shown by the client is:

```text
impact --instance <name> --policy <id:version>
```

Impact analysis is not yet implemented. The client reports that the backend API is not implemented and exits with a nonzero status.

## Manual End-to-End Tests

Run these tests against the deployed backend after obtaining the service URL from Riley. Replace `<SERVICE_BASE_URL>` with the actual URL.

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

**Expected result:** The client sends the usage-decision request and displays the decision returned by the service. If the backend enforces the sample policy's `redistribution: false` restriction, the decision should reflect that restriction.

### Test 4: Retrieve decision history

```powershell
java -jar client/target/licensegraph-gate-client-2.0.0-t4-shaded.jar report --instance demo-client --asset Load-Model-C:1
```

**Expected result:** The client displays the decision history returned by the service, including the decision from Test 3 if it was recorded and returned by the backend.

### Test 5: Register a second client instance

```powershell
java -jar client/target/licensegraph-gate-client-2.0.0-t4-shaded.jar register --instance test-client --service-url "<SERVICE_BASE_URL>"
```

Then retrieve history using the second instance:

```powershell
java -jar client/target/licensegraph-gate-client-2.0.0-t4-shaded.jar report --instance test-client --asset Load-Model-C:1
```

**Expected result:** The client uses the credentials saved for `test-client`, separately from those saved for `demo-client`. Verify backend-side client identification and request tracking through the service's records or logs.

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

### Test 8: Impact command

```powershell
java -jar client/target/licensegraph-gate-client-2.0.0-t4-shaded.jar impact --instance demo-client --policy load-license-C:1
```

**Expected result:** The client reports that impact analysis is unavailable because the backend API is not implemented and exits with a nonzero status.

## Troubleshooting

| Symptom | What to check |
|---|---|
| Connection failure | Confirm that the backend is running and the configured service URL is reachable. |
| Registration failure | Check the service response and confirm that `/api/clients` is available. |
| Authentication failure | Confirm that the selected instance has saved credentials and that the API key is valid. |
| Manifest validation error | Check the JSON structure, required fields, field types, and referenced records. |
| API request failure | Inspect the service error response and confirm that the backend supports the requested endpoint and payload. |
| Empty report | Confirm that the asset ID and version match the decisions recorded by the service. |

## Implementation details

- **Language:** Java 17
- **Build tool:** Maven
- **JSON processing:** Jackson
- **Testing framework:** JUnit 5
- **Authentication header:** `X-API-Key`
- **Executable:** `client/target/licensegraph-gate-client-2.0.0-t4-shaded.jar`