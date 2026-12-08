# LicenseGraph

LicenseGraph records versioned license policies and assets, stores how assets were derived from one another, and decides whether an intended use is allowed. A decision considers the asset and its ancestors. If any policy in that lineage blocks the use, the result is deny, with the blocking path and any obligations.

This repository is the second iteration (T4). It implements all six operations from the proposal: register a policy, register an asset, record a derivation, check intended use, impact analysis (Operation 5), and the lineage and compliance report (Operation 6). The sample client program is in [`client/`](client/README.md), and the service runs on Google Cloud Run (see [Cloud service](#cloud-service)).

## Contents

- [Tech stack](#tech-stack)
- [Modules](#modules)
- [Package structure](#package-structure)
- [Prerequisites](#prerequisites)
- [Build and run](#build-and-run)
- [Tests and coverage](#tests-and-coverage)
  - [Database integration tests (PostgreSQL)](#database-integration-tests-postgresql)
- [Style checks](#style-checks)
- [Static analysis](#static-analysis)
- [Database](#database)
  - [Run with PostgreSQL](#run-with-postgresql)
  - [Schema](#schema)
- [Current status](#current-status)
- [Project board](#project-board)
- [Client registration](#client-registration)
- [Multiple client instances](#multiple-client-instances)
- [Client program](#client-program)
- [Cloud service](#cloud-service)
- [Continuous integration](#continuous-integration)
- [API routes](#api-routes)
- [API documentation](#api-documentation)
  - [Module A: Policies](#module-a-policies)
  - [Module B: Assets](#module-b-assets)
  - [Module C: Lineage](#module-c-lineage)
  - [Module D: Use decisions](#module-d-use-decisions)
  - [Operation 5: Impact analysis (Module C)](#operation-5-impact-analysis-module-c)
  - [Operation 6: Compliance report (Module D)](#operation-6-compliance-report-module-d)
  - [Error format](#error-format)
  - [Interfaces between modules](#interfaces-between-modules)
- [Differences from the proposal](#differences-from-the-proposal)
- [Third-party code](#third-party-code)

## Tech stack

- Java 17
- Spring Boot 3.4.5
- Maven

## Modules

| Module | Responsibility |
| --- | --- |
| A. Policy Registry and Use Rules | Store versioned license policies and evaluate what one policy allows, including obligations. |
| B. Asset Registry, Persistence and Conflict Checks | Store immutable asset versions linked to a policy version, own database setup, and report policy conflicts on new derivations. |
| C. Lineage Graph Engine | Record derivation edges, reject cycles, answer ancestor and descendant queries, and run impact analysis (Operation 5). |
| D. Use Decisions and Audit Log | Combine an asset and its ancestors into allow or deny, explain blocking paths, keep an insert-only decision history, and build the compliance report (Operation 6). |
| E. Platform and Security | Provide the shared skeleton and contracts, identify callers by API key, and keep each client limited to its own records. |

Modules call each other only through interfaces. The call direction is D to C to B to A.

## Package structure

```
com.licensegraph
├── common          shared records, enums, and exceptions
├── policy          Module A contracts
├── asset           Module B contracts
├── lineage         Module C contracts
├── impact          Module C impact analysis (Operation 5)
├── decision        Module D contracts and the compliance report (Operation 6)
├── security        Module E contracts
└── config          application configuration
```

The client program is a separate Maven project in `client/` (package `edu.columbia.licensegraph.client`). It talks to the service only over HTTP.

Shared names print as `model-C:v1` and `license-A:v1`. JSON fields are camelCase. Enum values are lowercase kebab-case, such as `ai-training` and `fine-tuned-from`. `AssetRef` and `PolicyRef` serialize as objects (`assetId` / `policyId` plus `version`).

## Prerequisites

- JDK 17
- Maven 3.9 or later

Confirm the compiler before building:

```bash
java -version
mvn -version
```

Both should report Java 17. If another JDK is first on `PATH`, point `JAVA_HOME` at a JDK 17 and put it ahead of other Java installs:

```bash
export JAVA_HOME=/path/to/jdk-17
export PATH="$JAVA_HOME/bin:$PATH"
```

On this machine, Homebrew’s JDK 17 is:

```bash
export JAVA_HOME="$(brew --prefix openjdk@17)/libexec/openjdk.jdk/Contents/Home"
export PATH="$JAVA_HOME/bin:$PATH"
```

## Build and run

From the project root:

```bash
mvn clean test
mvn spring-boot:run
```

`mvn clean test` compiles the project and runs the unit tests. `mvn spring-boot:run` starts the application. Spring Boot’s default port is 8080. Cloud Run sets `PORT`; `application.yml` binds `server.port` to that value and keeps 8080 when `PORT` is unset.

The container build is the `Dockerfile` at the repository root: a JDK 17 Maven stage and a JRE 17 runtime. It starts the `postgres` profile and reads `DB_URL`, `DB_USER`, and `DB_PASSWORD` from the environment. Deployment steps and the public URL live in [`docs/deploy.md`](docs/deploy.md). The public URL is not filled in until a Cloud Run request has been checked. A local container is not that URL.

## Tests and coverage

```bash
mvn test      # unit and API tests on in-memory H2
mvn verify    # tests, then the JaCoCo coverage report and the coverage check
```

`mvn verify` writes the coverage report to `target/site/jacoco/index.html` and fails the build if branch coverage across the project is below 80%. It also fails on a PMD violation or a Checkstyle warning. The coverage report for this release is committed in [`reports/jacoco/`](reports/jacoco/index.html).

API tests use REST Assured on top of Module E's `ApiTestBase`, which starts the application on a random port and registers a client with its own API key; for example, `AssetApiTest` and `DerivationApiTest` cover the asset and lineage endpoints and every error code over HTTP.

### Database integration tests (PostgreSQL)

These external integration tests run against a real PostgreSQL database. Each class comment says what it integrates with.

| Test | Checks |
|---|---|
| `persistence/PostgresSchemaIntegrationTest` | The `postgres` profile settings. That credentials come only from the environment. That every module's table exists, including `impact_analysis`. That each unique, check and foreign key constraint rejects bad rows. |
| `persistence/PostgresRestartApiIntegrationTest` | A client, policy, assets, an edge with a conflict, a decision and an impact analysis are written through the API. The service restarts, and everything is read back with the same API key, along with a compliance report, with clients still kept apart. |
| `asset/AssetPersistenceRestartTest` | An asset survives a restart. The real PostgreSQL duplicate error maps to 409, and other errors do not. |

They run only when `DB_URL` is set. GitHub Actions sets `DB_URL` to its PostgreSQL service container, so they run on every pull request (see [Continuous integration](#continuous-integration)). Locally, start PostgreSQL as described in [Run with PostgreSQL](#run-with-postgresql), set `DB_URL`, `DB_USER` and `DB_PASSWORD`, then run:

```bash
mvn test -Dtest='Postgres*Test,AssetPersistenceRestartTest'
```

Without `DB_URL`, `mvn test` skips them and runs everything else on H2.

Equivalence partitions, boundary values and the test that covers each are documented per module under [`docs/testing/`](docs/testing/), for example [`partitions-asset.md`](docs/testing/partitions-asset.md).

## Style checks

Checkstyle runs through the Maven Checkstyle Plugin 3.6.0 with the ruleset in `config/checkstyle/checkstyle.xml`: Google Java Style, adapted to this project's 4-space indentation, with a 100-character line limit. It checks production and test code. The rules are warnings in the ruleset, and `mvn verify` fails when any warning is reported. PMD 3.26.0 uses `config/pmd/ruleset.xml` (quickstart plus errorprone) and also fails `mvn verify`. Disabled PMD rules and their reasons are recorded with Module B's static-analysis reports.

```bash
mvn checkstyle:check        # print violations to the console
mvn checkstyle:checkstyle   # HTML report in target/reports/checkstyle.html, XML in target/checkstyle-result.xml
```

## Static analysis

PMD 7 runs through the Maven PMD Plugin 3.26.0 with the ruleset in [`config/pmd/ruleset.xml`](config/pmd/ruleset.xml): PMD's **quickstart** ruleset plus its **errorprone** category, on the service code in `src/main/java`.

```bash
mvn pmd:pmd     # report in target/pmd.xml and target/reports/pmd.html
mvn pmd:check   # print violations and fail if there are any
```

Run PMD on JDK 17, as CI does. On newer JDKs, PMD cannot read the JDK's class files, and some rules then report less.

| Report | Where |
|---|---|
| First run, before any fixes | [`reports/static-analysis/before/`](reports/static-analysis/before/) |
| After the fixes (0 findings) | [`reports/static-analysis/after/`](reports/static-analysis/after/) |
| Every finding and what was done about it | [`reports/static-analysis/triage.md`](reports/static-analysis/triage.md) |

The first run found a real bug in `AssetService`. Every database insert failure was reported as 409 `DUPLICATE_ASSET_VERSION`, so on PostgreSQL an asset with a NUL character in its metadata was "already registered" even though it was never stored. The bug is fixed and covered by tests. The other findings in Modules C, D and E were fixed when CI started failing on any PMD finding, and the after report lists none.

Rules turned off, with the reason for each:

| Rule | Reason |
|---|---|
| `AvoidLiteralsInIfCondition` (errorprone) | The literals are the API rules themselves (`version < 1`, a cycle of length 1). A named constant for `1` would make the checks harder to read. |
| `AvoidFieldNameMatchingMethodName` (errorprone) | `code()` and `details()` are record-style accessors for fields of the same name, the convention Java records use. |
| `GuardLogStatement` (quickstart) | SLF4J `{}` placeholders already defer formatting, and the only call logs at error level, which is always on. |

## Database

The service runs on one of two databases, chosen by Spring profile:

| Profile | Database | Used for | Data after restart |
| --- | --- | --- | --- |
| `test` (default) | H2, in memory | Unit tests, API tests, CI, quick local runs | Lost |
| `postgres` | PostgreSQL | Demo and deployment | Kept |

If no profile is given, the `test` profile is used, so `mvn test` and CI need no database setup.

Configuration lives in `src/main/resources`:

- `application.yml`: settings shared by both profiles
- `application-test.yml`: H2 connection
- `application-postgres.yml`: PostgreSQL connection, read from the `DB_URL`, `DB_USER` and `DB_PASSWORD` environment variables. Credentials are never committed.

### Run with PostgreSQL

Only needed to run against a persistent database. Tests and everyday development use H2 and need no setup.

1. Install PostgreSQL, using the [installer](https://www.postgresql.org/download/) or `brew install postgresql@17`, and make sure the server is running. With the installer, the command-line tools are in `/Library/PostgreSQL/17/bin` on macOS. Add that folder to `PATH` if `psql` is not found.

2. Create a user and a database for LicenseGraph. Connect as the PostgreSQL superuser: `postgres` for the installer, or your macOS username for Homebrew.

   ```bash
   psql -h localhost -U postgres -c "CREATE USER licensegraph WITH PASSWORD 'choose-a-password';"
   psql -h localhost -U postgres -c "CREATE DATABASE licensegraph OWNER licensegraph;"
   ```

   **With Docker instead of steps 1 and 2:** if you have [Docker Desktop](https://www.docker.com/products/docker-desktop/), the included `docker-compose.yml` starts PostgreSQL with the user and database already created. Data is kept in a Docker volume between restarts.

   ```bash
   export DB_USER=licensegraph
   export DB_PASSWORD=choose-a-password
   docker compose up -d
   ```

   Stop it with `docker compose down`. `docker compose down -v` also deletes the data.

3. Start the application with the `postgres` profile:

   ```bash
   export DB_URL=jdbc:postgresql://localhost:5432/licensegraph
   export DB_USER=licensegraph
   export DB_PASSWORD=choose-a-password
   mvn spring-boot:run -Dspring-boot.run.profiles=postgres
   ```

4. Confirm the tables were created:

   ```bash
   psql -h localhost -U licensegraph -d licensegraph -c '\dt'
   ```

   With Docker: `docker compose exec postgres psql -U licensegraph -d licensegraph -c '\dt'`.

To start over with an empty database, drop and recreate it (with Docker, run `docker compose down -v` and then `docker compose up -d`):

```bash
psql -h localhost -U postgres -c "DROP DATABASE licensegraph;"
psql -h localhost -U postgres -c "CREATE DATABASE licensegraph OWNER licensegraph;"
```

### Schema

The schema is in [`docs/schema.sql`](docs/schema.sql): the seven tables (`license_policies` for A, `assets` for B, `derivation_edge`, `derivation_edge_conflict` and `impact_analysis` for C, `decision_audit` for D, `api_clients` for E), with their keys and unique constraints. It is generated from the entities and documents the database; the application does not run it. It can also create an empty database by hand:

```bash
psql -h localhost -U licensegraph -d licensegraph -f docs/schema.sql
```

We do not use versioned migrations such as Flyway. The T2 plan listed them for Iteration 2, but every schema change in T4 only adds tables or columns, which Hibernate's `update` mode applies at startup without touching existing data. Keeping one source of truth (the entities) avoids keeping SQL migrations and entities in step by hand. The Flyway dependency was removed.

## Current status

All six operations are implemented, tested and deployed, and the sample client is in `client/`.

First iteration (T2): Operations 1 to 4, API keys and client separation, the H2 and PostgreSQL profiles, Checkstyle and JaCoCo.

Second iteration (T4):

- Module A: the sample client program in [`client/`](client/README.md) (`register`, `load`, `gate`, `report`, `impact`), and `policyId` limited to 100 characters.
- Module B: PMD static analysis with a triage and before and after reports ([Static analysis](#static-analysis)), PostgreSQL integration tests for every module's tables that run in CI, `findAssetsByPolicy` for impact analysis, the asset partitions in [`docs/testing/partitions-asset.md`](docs/testing/partitions-asset.md), and the README.
- Module C: Operation 5, impact analysis ([Operation 5](#operation-5-impact-analysis-module-c)).
- Module D: Operation 6, the compliance report ([Operation 6](#operation-6-compliance-report-module-d)), and the policy-replacement evaluation that Operation 5 uses.
- Module E: the Dockerfile, Cloud Run and Cloud SQL, GitHub Actions, the 80% branch-coverage gate, the multi-instance tests, and the deploy, mentor and release guides.

The release is tagged `v2.0.0-t4` as described in [`docs/release.md`](docs/release.md).

## Project board

Both iterations are recorded on the public GitHub Project [LicenseGraph — T2 First Iteration](https://github.com/users/rileytyh/projects/1). The [T4 — Second Iteration](https://github.com/users/rileytyh/projects/1/views/2) view lists the second-iteration tasks. Each item has an owner, a status, and links to the related pull requests.

The six original items are the first iteration. The T4 items were added on December 7, 2026, during release preparation, from the work plan and the merged pull requests. This board was not used to track T4 work while that work was in progress.

## Client registration

`POST /api/clients` needs no API key and no body.

```bash
curl -i -X POST http://localhost:8080/api/clients
```

`201 Created`:

```json
{ "clientId": "generated-uuid", "apiKey": "shown-once" }
```

The database stores `clientId` and the SHA-256 hex digest of `apiKey`. A later request cannot read the raw key back. Send the key on later calls as `X-API-Key`. A request to any other path without that header returns `401` with `code` `MISSING_API_KEY`. A wrong key returns `401` with `code` `INVALID_API_KEY`. A `clientId` field in the registration body is ignored.

## Multiple client instances

The service tells instances apart by API key. Each call to `POST /api/clients` creates one client and one raw key. The key is returned once. Later requests are scoped to the `clientId` stored with that key's hash. Two laptops, or two `--instance` names in the client program, each register and then send their own `X-API-Key`. They do not share rows.

A read or write that names another client's policy, asset, derivation, or decision returns the same 404 that an unknown id returns (`POLICY_NOT_FOUND`, `ASSET_NOT_FOUND`, or `DECISION_NOT_FOUND`). It does not return 403, and it does not return the other client's body. Operation 5 uses `IMPACT_NOT_FOUND` the same way. Operation 6 uses `ASSET_NOT_FOUND` for another client's asset. Both routes are in this tree. The filter requires a key on both paths.

API tests register the second client through `ApiTestBase.registerAnotherClient()` and send that key with `asClient(rawKey)`.

## Client program

[`client/`](client/README.md) is the sample client: a Java 17 command-line program, built separately with Maven. It plays the "model release CI gate" from the proposal and also uses Operations 5 and 6.

```bash
mvn -f client/pom.xml clean package
java -jar client/target/licensegraph-gate-client-2.0.0-t4-shaded.jar register --instance laptop-1 --service-url https://licensegraph-3ap32tan3a-ue.a.run.app
```

| Command | Operations |
| --- | --- |
| `register` | client registration |
| `load` | 1, 2 and 3, from a JSON manifest such as [`client/demo/manifest.json`](client/demo/manifest.json) |
| `gate` | 4. Exits with status 0 on allow (GO) and 1 on deny (NO-GO), so a CI pipeline can stop a release. |
| `report` | 6 |
| `impact` | 5 |

Each `--instance` name keeps its own API key under `~/.licensegraph-gate/`, so two instances, on one machine or on two, are two separate clients of the service. [`client/README.md`](client/README.md) has every command and the manual end-to-end tests.

## Cloud service

[`docs/deploy.md`](docs/deploy.md) is the Cloud Run and Cloud SQL procedure. **Public service URL:** https://licensegraph-3ap32tan3a-ue.a.run.app

That URL is Cloud Run in project `licensegraph-aswe-2026`, region `us-east1`. Revision `licensegraph-00004-4xv` was built from commit `9290610` and serves Operations 1 through 6. Register with `POST /api/clients`, then send the returned key as `X-API-Key`. Two registrations get two keys. A client cannot read another client's records. The database is Cloud SQL PostgreSQL, so a new Cloud Run revision keeps the data. A policy stored before this revision was still readable after it.

[`docs/mentor-drive.md`](docs/mentor-drive.md) is the mentor path: the URL, `POST /api/clients`, and the [Postman collection](docs/postman/LicenseGraph.postman_collection.json). Release steps are in [`docs/release.md`](docs/release.md). Partition notes for Module E are in [`docs/testing/partitions-module-e.md`](docs/testing/partitions-module-e.md). Cloud Run uses the Cloud SQL Java Connector. A local `DB_URL` stays a normal PostgreSQL JDBC URL and does not set `socketFactory`.

The service scales to zero when idle, so the first request after a quiet period can take 10 to 20 seconds while an instance starts.

## Continuous integration

[`.github/workflows/ci.yml`](.github/workflows/ci.yml) runs on every pull request and on every push to `main`. One job, `verify`, on Ubuntu:

1. Starts a PostgreSQL 17 service container and sets `DB_URL`, `DB_USER` and `DB_PASSWORD` to it. The password is local to the runner, not a cloud credential.
2. Checks out the code and sets up JDK 17 (Temurin) with the Maven cache.
3. Checks that `pom.xml` still has the PMD plugin, the 80% coverage minimum and Checkstyle's `failOnViolation`, so the gates cannot be removed quietly.
4. Runs `mvn -B verify`: compile, every unit, API and PostgreSQL integration test, the JaCoCo report and 80% branch-coverage check, PMD, and Checkstyle. Any failure fails the job.
5. Fails the job if `AssetPersistenceRestartTest` was skipped, which would mean the database tests did not run.
6. Builds the HTML reports and uploads them as the `licensegraph-ci-reports` artifact: Surefire test results, JaCoCo, Checkstyle and PMD.

The check shows on every pull request. The reports from the release commit's run go in [`reports/ci/`](reports/ci/README.md).

## API routes

All routes from both iterations are implemented. Every route requires an `X-API-Key` header except client registration.

| Method | Route | Module | Success |
| --- | --- | --- | --- |
| POST | `/api/clients` | E | 201, API key returned once |
| POST | `/api/policies` | A | 201 |
| GET | `/api/policies/{policyId}/versions` | A | 200 |
| GET | `/api/policies/{policyId}/versions/{version}` | A | 200 |
| POST | `/api/assets` | B | 201 |
| GET | `/api/assets/{assetId}/versions/{version}` | B | 200 |
| POST | `/api/derivations` | C | 201, including any conflicts |
| GET | `/api/assets/{assetId}/versions/{version}/ancestors` | C | 200 |
| GET | `/api/assets/{assetId}/versions/{version}/descendants` | C | 200 |
| POST | `/api/use-decisions` | D | 201, including a decision id |
| GET | `/api/use-decisions/{decisionId}` | D | 200 |
| GET | `/api/use-decisions?assetId=&version=` | D | 200 |
| POST | `/api/impact-analyses` | C | 201, including an impact id |
| GET | `/api/impact-analyses/{impactId}` | C | 200 |
| GET | `/api/assets/{assetId}/versions/{version}/compliance-report` | D | 200 |

Policies, assets, edges, decisions and impact analyses are insert-only. Another client’s record returns 404, not 403.

## API documentation

Each module documents its endpoints below: inputs, outputs, side effects, status and error codes, call order, and correct and bad-usage examples. Client registration (Module E) is described in [Client registration](#client-registration).

The usual call order for a client is: register (`POST /api/clients`), register policies, register assets that point to those policies, record derivations between assets, then check intended use. Operations 5 and 6 only read what those calls stored, so they come last. Run an impact analysis after registering a replacement policy version or when an asset is withdrawn, and request a compliance report for any registered asset.

### Module A: Policies

Stores versioned license policies and decides what one policy allows. Every policy belongs to the client that registered it, and the pair (`policyId`, `version`) is unique per client: a new version never overwrites an earlier one, so decisions stay tied to the terms in force when they were made. Other modules read policies only through `PolicyLookup` and `PolicyRules`, never the database.

#### `POST /api/policies`

Registers a new policy version for the caller.

**Call order:** first, before any asset that uses the policy. Assets name an exact policy version (`POST /api/assets`).

**Request body.** Every field is required.

| Field | Rules |
| --- | --- |
| `policyId` | letters, digits, `.`, `_`, `-` |
| `version` | integer, at least 1 |
| `commercialUse` | `true` or `false`: may the asset be used commercially |
| `redistribution` | `true` or `false`: may the asset be redistributed |
| `derivatives` | `true` or `false`: may derivative works be made |
| `aiTraining` | `true` or `false`: may the asset be used as AI training data |
| `attributionRequired` | `true` or `false`: does use require attribution |
| `shareAlike` | `true` or `false`: must derivatives carry the same terms; needs `derivatives: true` |

The owning client comes from the API key.

**Side effects:** stores one new policy version. Policies cannot be edited or deleted.

**Success:** `201 Created` with the stored policy.

```http
POST /api/policies
X-API-Key: <your key>
Content-Type: application/json

{ "policyId": "license-A", "version": 1, "commercialUse": false, "redistribution": true,
  "derivatives": true, "aiTraining": true, "attributionRequired": true, "shareAlike": false }
```

```json
{
  "policyId": "license-A",
  "version": 1,
  "commercialUse": false,
  "redistribution": true,
  "derivatives": true,
  "aiTraining": true,
  "attributionRequired": true,
  "shareAlike": false
}
```

**Errors**

| Status | Code | When |
| --- | --- | --- |
| 400 | `VALIDATION_ERROR` | a field is missing, `policyId` has characters outside the allowed set, or `version` is below 1; the message names each field |
| 400 | `INVALID_POLICY_COMBINATION` | `shareAlike` is `true` but `derivatives` is `false` |
| 409 | `DUPLICATE_POLICY_VERSION` | the caller already registered this `policyId` and `version` |

**Bad usage:** share-alike without derivatives.

```json
{
  "timestamp": "2026-10-26T16:27:58Z",
  "status": 400,
  "code": "INVALID_POLICY_COMBINATION",
  "message": "A policy requiring share-alike must allow derivatives",
  "path": "/api/policies"
}
```

**Bad usage:** registering the same version twice.

```json
{
  "timestamp": "2026-10-26T16:27:57Z",
  "status": 409,
  "code": "DUPLICATE_POLICY_VERSION",
  "message": "Policy version already exists: license-A:v1",
  "path": "/api/policies"
}
```

#### `GET /api/policies/{policyId}/versions`

Lists every version of one of the caller's policies, oldest first.

**Side effects:** none.

**Success:** `200 OK` with an array of policies in the same shape as registration.

```http
GET /api/policies/license-A/versions
X-API-Key: <your key>
```

**Errors**

| Status | Code | When |
| --- | --- | --- |
| 404 | `POLICY_NOT_FOUND` | the caller has no policy with this id (including another client's policy) |

#### `GET /api/policies/{policyId}/versions/{version}`

Reads one version of one of the caller's policies.

**Side effects:** none.

**Success:** `200 OK` with the policy.

**Errors**

| Status | Code | When |
| --- | --- | --- |
| 404 | `POLICY_NOT_FOUND` | the version does not exist or belongs to another client |

**Bad usage:** reading a version that was never registered.

```json
{
  "timestamp": "2026-10-26T16:27:58Z",
  "status": 404,
  "code": "POLICY_NOT_FOUND",
  "message": "Policy not found: license-A:v9",
  "path": "/api/policies/license-A/versions/9"
}
```

#### Use rules and obligations

`PolicyRules` decides what one policy allows. Module D applies it to the requested asset and every ancestor. Each intended use maps to one policy field:

| Intended use | Field checked |
| --- | --- |
| `commercial` | `commercialUse` |
| `redistribution` | `redistribution` |
| `derivative` | `derivatives` |
| `ai-training` | `aiTraining` |
| `internal` | none, always allowed |

A check returns whether the use is allowed and, when it is not, the blocking field (for example `commercialUse`).

Policies also add obligations, which never change ALLOW or DENY:

- **attribution**, when `attributionRequired` is `true`
- **share-alike**, when `shareAlike` is `true`

Each obligation names its type, the asset it comes from and that asset's policy version. When obligations from several assets are merged, each type is kept once per source asset, sorted by asset and then type.

### Module B: Assets

Stores immutable, versioned assets (datasets, models, code and derived datasets). Each asset version is linked to one exact policy version and owned by the client that registered it. Module B also checks new derivations for upstream policy conflicts, which Module C reports in its derivation response.

#### `POST /api/assets`

Registers a new asset version for the caller.

**Call order:** register the policy version first (`POST /api/policies`). Derivations (`POST /api/derivations`) can only reference assets registered here.

**Request body**

| Field | Required | Rules |
| --- | --- | --- |
| `assetId` | yes | 1 to 255 characters: letters, digits, `.`, `_`, `-` |
| `version` | yes | positive integer |
| `type` | yes | `dataset`, `model`, `code` or `derived-dataset` |
| `policyId` | yes | same rules as `assetId`; must name a policy registered by the caller |
| `policyVersion` | yes | positive integer; that exact policy version must exist for the caller |
| `metadata` | no | free text, at most 2000 characters, for example a name or source reference |

The owning client always comes from the API key. A `clientId` in the body is ignored.

**Side effects:** stores one new asset version. Nothing is ever updated: assets cannot be edited or deleted, and linking an asset to a different policy means registering a new asset version. Earlier versions stay unchanged.

**Success:** `201 Created`, with a `Location` header pointing at the new asset and the stored asset as the body.

```http
POST /api/assets
X-API-Key: <your key>
Content-Type: application/json

{ "assetId": "dataset-A", "version": 1, "type": "dataset", "policyId": "license-A", "policyVersion": 1 }
```

```http
HTTP/1.1 201 Created
Location: /api/assets/dataset-A/versions/1

{
  "assetId": "dataset-A",
  "version": 1,
  "name": "dataset-A:v1",
  "type": "dataset",
  "policyId": "license-A",
  "policyVersion": 1,
  "policy": "license-A:v1",
  "createdAt": "2026-10-22T15:04:05.123456Z"
}
```

`metadata` appears in the response only when it was supplied.

**Errors,** checked in this order:

| Status | Code | When |
| --- | --- | --- |
| 400 | `VALIDATION_ERROR` | a required field is missing, an id has characters outside the allowed set, a version is not a positive integer, or `metadata` is too long; `details.field` names the field |
| 400 | `INVALID_ASSET_TYPE` | `type` is not one of the four types |
| 409 | `DUPLICATE_ASSET_VERSION` | the caller already registered this `assetId` and `version` |
| 422 | `UNKNOWN_POLICY_REFERENCE` | the caller has no policy with this `policyId` and `policyVersion` |

Another client may register an asset with the same id and version; each client only sees its own.

**Bad usage:** registering the same version twice.

```json
{
  "timestamp": "2026-10-22T15:04:06Z",
  "status": 409,
  "code": "DUPLICATE_ASSET_VERSION",
  "message": "Asset version already exists: dataset-A:v1",
  "path": "/api/assets"
}
```

**Bad usage:** pointing at a policy version that does not exist (`"policyVersion": 9`).

```json
{
  "timestamp": "2026-10-22T15:04:07Z",
  "status": 422,
  "code": "UNKNOWN_POLICY_REFERENCE",
  "message": "Unknown policy reference: license-A:v9",
  "path": "/api/assets"
}
```

#### `GET /api/assets/{assetId}/versions/{version}`

Reads one asset version owned by the caller.

**Side effects:** none.

**Success:** `200 OK` with the same body as registration.

```http
GET /api/assets/dataset-A/versions/1
X-API-Key: <your key>
```

**Errors**

| Status | Code | When |
| --- | --- | --- |
| 404 | `ASSET_NOT_FOUND` | the version does not exist, belongs to another client, or is not a positive integer |

Another client's asset returns 404, never 403, so clients cannot tell whether someone else's asset exists.

**Bad usage:** reading another client's asset, or a version that was never registered.

```json
{
  "timestamp": "2026-10-22T15:04:08Z",
  "status": 404,
  "code": "ASSET_NOT_FOUND",
  "message": "Asset not found: dataset-A:v2",
  "path": "/api/assets/dataset-A/versions/2"
}
```

#### Conflict checks on new derivations

This is not an endpoint. When a derivation is recorded (`POST /api/derivations`, Module C), Module C passes each input's upstream graph (the input and all of its ancestors) to Module B's `DerivationConflictChecker`. For every asset in those graphs, the checker reads the asset's exact policy version and reports:

| Field | Reported when |
| --- | --- |
| `derivatives` | the policy has `derivatives=false`, for any relation |
| `aiTraining` | the policy has `aiTraining=false` and the input's relation is `trained-on` |

Each conflict names the asset, the policy version and the field. An asset reached through several inputs is reported once per field, and conflicts are sorted by asset and field. Conflicts are reported and stored with the derivation, but they never reject it: only structural problems such as cycles do.

Example: if `license-A:v1` had `derivatives=false`, recording Model-B as trained on Dataset-A stores the edge and returns one conflict naming `dataset-A:v1`, `license-A:v1` and `derivatives`. The same conflict is found further down the chain too: deriving Model-D from Model-C reports it again, because Dataset-A is among Model-C's ancestors.

### Module C: Lineage

Records which asset versions were derived from which, keeps the graph free of cycles, and answers ancestry and descendant questions. Edges are stored from input to output and belong to the client that recorded them.

#### `POST /api/derivations`

Records that one output asset was produced from one or more input assets.

**Call order:** register every asset involved first (`POST /api/assets`).

**Request body**

| Field | Required | Rules |
| --- | --- | --- |
| `output` | yes | `{ "assetId": ..., "version": ... }`, a positive version |
| `inputs` | yes | a non-empty list of `{ "assetId", "version", "relation" }` |
| `inputs[].relation` | yes | `trained-on`, `fine-tuned-from`, `merged-from`, `filtered-from` or `derived-from` |

**What it does,** in this order:

1. Checks that the output and every input exist for the caller.
2. Rejects any input that would make an asset its own ancestor (including an asset derived from itself).
3. Rejects an edge that is already stored or repeated in the same request.
4. Asks Module B's conflict checker for upstream policy conflicts, then stores every edge along with the conflicts that came from its own input, and returns them. Conflicts never reject the request.

All four steps run in one transaction under a per-client lock, so if any check fails nothing from the request is saved, and two simultaneous requests cannot form a cycle together.

**Success:** `201 Created` with the created edges, any conflicts, and how many ancestors the output now has.

```http
POST /api/derivations
X-API-Key: <your key>
Content-Type: application/json

{ "output": { "assetId": "model-B", "version": 1 },
  "inputs": [ { "assetId": "dataset-A", "version": 1, "relation": "trained-on" } ] }
```

```json
{
  "output": "model-B:v1",
  "created": [ { "input": "dataset-A:v1", "output": "model-B:v1", "relation": "trained-on" } ],
  "conflicts": [],
  "ancestorCount": 1
}
```

Each conflict looks like `{ "source": "dataset-A:v1", "policy": "license-A:v1", "field": "derivatives" }` (see [Conflict checks on new derivations](#conflict-checks-on-new-derivations)).

**Errors**

| Status | Code | When |
| --- | --- | --- |
| 400 | `VALIDATION_ERROR` | a field is missing, `inputs` is empty, a version is not positive, or `relation` is not one of the five values |
| 409 | `CYCLE_DETECTED` | an input already descends from the output; `details.cyclePath` lists the loop |
| 409 | `DUPLICATE_EDGE` | the same input, output and relation is already stored or repeated in the request |
| 422 | `UNKNOWN_INPUT_ASSET` | the output or an input does not exist for the caller |

**Bad usage:** with Model-B trained on Dataset-A and Model-C fine-tuned from Model-B, recording Dataset-A as derived from Model-C.

```json
{
  "timestamp": "2026-10-26T16:53:11Z",
  "status": 409,
  "code": "CYCLE_DETECTED",
  "message": "Edge model-B:v1 -> dataset-A:v1 would create a cycle",
  "path": "/api/derivations",
  "details": { "cyclePath": ["dataset-A:v1", "model-C:v1", "model-B:v1", "dataset-A:v1"] }
}
```

**Bad usage:** an input that was never registered.

```json
{
  "timestamp": "2026-10-26T16:42:53Z",
  "status": 422,
  "code": "UNKNOWN_INPUT_ASSET",
  "message": "Unknown asset in request: ghost:v1",
  "path": "/api/derivations"
}
```

#### `GET /api/assets/{assetId}/versions/{version}/ancestors` and `.../descendants`

Return everything an asset was built from (ancestors) or everything built from it (descendants), as a subgraph: the asset itself, every reachable asset, and the edges between them with their relations. In a diamond, a shared ancestor appears once.

**Side effects:** none.

**Success:** `200 OK`.

```http
GET /api/assets/model-C/versions/1/ancestors
X-API-Key: <your key>
```

```json
{
  "root": "model-C:v1",
  "nodes": ["dataset-A:v1", "model-B:v1", "model-C:v1"],
  "edges": [
    { "input": "model-B:v1", "output": "model-C:v1", "relation": "fine-tuned-from" },
    { "input": "dataset-A:v1", "output": "model-B:v1", "relation": "trained-on" }
  ]
}
```

**Errors**

| Status | Code | When |
| --- | --- | --- |
| 404 | `ASSET_NOT_FOUND` | the asset version does not exist, belongs to another client, or is not a positive integer |

### Module D: Use decisions

Decides whether an asset version may be used for a purpose by checking the policy of the asset and of every ancestor, explains each block with a lineage path, and keeps an insert-only history of decisions.

#### `POST /api/use-decisions`

Evaluates one intended use and records the decision.

**Call order:** after the asset, its ancestors and their policies are registered and the derivations are recorded.

**Request body**

| Field | Required | Rules |
| --- | --- | --- |
| `assetId` | yes | the asset to evaluate |
| `version` | yes | positive integer |
| `intendedUse` | yes | `commercial`, `redistribution`, `derivative`, `ai-training` or `internal` |

**What it does:** loads the asset and its ancestors (Module C), reads each one's exact policy version (Module A), and checks the intended use against every policy with Module A's rules. If any policy blocks the use, the decision is `DENY`, with one shortest path from the requested asset back to each blocking asset. Obligations from every policy are merged; they never change the decision. `internal` is always allowed.

**Side effects:** stores the decision, with the policy versions it was based on and a timestamp. Stored decisions are never changed.

**Success:** `201 Created`.

```http
POST /api/use-decisions
X-API-Key: <your key>
Content-Type: application/json

{ "assetId": "model-C", "version": 1, "intendedUse": "commercial" }
```

```json
{
  "decisionId": "4e28c554-4793-43d9-9c60-d6a2f2f88233",
  "evaluatedAt": "2026-10-26T16:53:11.901571Z",
  "result": {
    "target": "model-C:v1",
    "use": "commercial",
    "decision": "DENY",
    "blockingPaths": [
      { "path": ["model-C:v1", "model-B:v1", "dataset-A:v1"],
        "blockingPolicy": "license-A:v1", "blockingField": "commercialUse" }
    ],
    "evaluatedPolicies": ["license-A:v1", "license-B:v1", "license-C:v1"],
    "obligations": [ { "type": "attribution", "source": "dataset-A:v1", "policy": "license-A:v1" } ]
  }
}
```

Model-B and Model-C allow commercial use on their own; the decision is `DENY` because of Dataset-A two generations up. An allowed use returns `"decision": "ALLOW"` with an empty `blockingPaths`.

**Errors**

| Status | Code | When |
| --- | --- | --- |
| 400 | `VALIDATION_ERROR` | `assetId` or `intendedUse` is missing, or `version` is not positive |
| 400 | `INVALID_INTENDED_USE` | `intendedUse` is not one of the five values; `details.field` is `intendedUse` |
| 404 | `ASSET_NOT_FOUND` | the asset version does not exist for the caller |

**Bad usage:** an intended use that does not exist.

```json
{
  "timestamp": "2026-10-26T16:53:11Z",
  "status": 400,
  "code": "INVALID_INTENDED_USE",
  "message": "Unknown intended use: resell (expected commercial, redistribution, derivative, ai-training or internal)",
  "path": "/api/use-decisions",
  "details": { "field": "intendedUse" }
}
```

#### `GET /api/use-decisions/{decisionId}`

Reads one stored decision, in the same shape as the `POST` response.

**Side effects:** none. Policies are not re-evaluated.

**Errors**

| Status | Code | When |
| --- | --- | --- |
| 404 | `DECISION_NOT_FOUND` | no decision with this id, or it belongs to another client |

```json
{
  "timestamp": "2026-10-26T16:53:12Z",
  "status": 404,
  "code": "DECISION_NOT_FOUND",
  "message": "Decision not found: nope",
  "path": "/api/use-decisions/nope"
}
```

#### `GET /api/use-decisions?assetId=&version=`

Lists every stored decision for one of the caller's asset versions, as an array of decisions. An asset with no decisions returns an empty array.

**Side effects:** none.

**Errors**

| Status | Code | When |
| --- | --- | --- |
| 400 | `VALIDATION_ERROR` | `assetId` or `version` is missing, or `version` is not a positive integer; `details.field` names it |

### Operation 5: Impact analysis (Module C)

Answers "if this asset is withdrawn, or this policy version is replaced, which downstream assets and stored decisions are affected?" The analysis is stored and can be read again by its id.

#### `POST /api/impact-analyses`

**Call order:** after the assets, derivations and decisions it should look at are stored. For `policy-replaced`, register the replacement policy version first (`POST /api/policies`).

**Request body**

| Field | Required | Rules |
| --- | --- | --- |
| `targetType` | yes | `asset` or `policy` |
| `targetId` | yes | the asset id or policy id that changed |
| `previousVersion` | yes | positive integer: the version in use before the change |
| `currentVersion` | for `policy-replaced` only | positive integer, different from `previousVersion`. Must be left out for `asset-withdrawn`. |
| `changeType` | yes | `asset-withdrawn` (with `targetType` `asset`) or `policy-replaced` (with `targetType` `policy`) |

**What it does,** in this order:

1. Finds where the change starts. For an asset, that is the asset version itself. For a policy, it is every one of the caller's asset versions linked to `previousVersion` of that policy (Module B's `findAssetsByPolicy`).
2. Walks downstream from those assets through the lineage graph (Module C). Every asset reached is affected, the starting assets included, each with its shortest path back to the changed source.
3. Reads the stored decisions for every affected asset (Module D). For `asset-withdrawn`, each one is now `no-longer-valid`. For `policy-replaced`, each one is evaluated again as if the asset used `currentVersion` instead of `previousVersion`.
4. Lists only the decisions whose result would change, with the old and new results.

**Side effects:** stores the analysis, with its request and results, under a new `impactId`. Stored decisions, assets and policies are never changed.

**Success:** `201 Created`. In this example, `dataset-A:v1` uses `license-A:v1`, which forbids commercial use, and `model-C:v1` was fine-tuned from `model-B:v1`, which was trained on `dataset-A:v1`. A stored decision said `model-C:v1` may not be used commercially. `license-A:v2` allows commercial use.

```http
POST /api/impact-analyses
X-API-Key: <your key>
Content-Type: application/json

{ "targetType": "policy", "targetId": "license-A", "previousVersion": 1,
  "currentVersion": 2, "changeType": "policy-replaced" }
```

```json
{
  "impactId": "b7a1bab8-2b82-42f4-ac7c-1b81daf09590",
  "request": { "targetType": "policy", "targetId": "license-A", "previousVersion": 1,
               "currentVersion": 2, "changeType": "policy-replaced" },
  "createdAt": "2026-12-07T03:51:28.398233Z",
  "affectedCount": 3,
  "affectedAssets": [
    { "asset": { "assetId": "dataset-A", "version": 1 },
      "path": [ { "assetId": "dataset-A", "version": 1 } ] },
    { "asset": { "assetId": "model-B", "version": 1 },
      "path": [ { "assetId": "model-B", "version": 1 }, { "assetId": "dataset-A", "version": 1 } ] },
    { "asset": { "assetId": "model-C", "version": 1 },
      "path": [ { "assetId": "model-C", "version": 1 }, { "assetId": "model-B", "version": 1 },
                { "assetId": "dataset-A", "version": 1 } ] }
  ],
  "changedDecisions": [
    { "decisionId": "c95f0a97-2c7b-41ea-9325-06c1218322fb",
      "target": { "assetId": "model-C", "version": 1 },
      "use": "commercial", "oldResult": "deny", "newResult": "allow" }
  ]
}
```

The same graph with `{ "targetType": "asset", "targetId": "dataset-A", "previousVersion": 1, "changeType": "asset-withdrawn" }` affects the same three assets, and the stored decision's `newResult` is `no-longer-valid`.

**Errors**

| Status | Code | When |
| --- | --- | --- |
| 400 | `VALIDATION_ERROR` | a required field is missing, a version is not positive, `targetType` or `changeType` is not a known value, the target type and change type do not match, or `currentVersion` is missing, equal to `previousVersion`, or given for `asset-withdrawn` |
| 404 | `ASSET_NOT_FOUND` | the asset version does not exist for the caller |
| 404 | `POLICY_NOT_FOUND` | `previousVersion` of the policy does not exist for the caller |
| 422 | `UNKNOWN_POLICY_REFERENCE` | `currentVersion` of the policy has not been registered |

**Bad usage:** a replacement version for a withdrawn asset.

```json
{
  "timestamp": "2026-12-07T03:51:28Z",
  "status": 400,
  "code": "VALIDATION_ERROR",
  "message": "currentVersion is only allowed for policy-replaced",
  "path": "/api/impact-analyses"
}
```

#### `GET /api/impact-analyses/{impactId}`

Reads a stored analysis, in the same shape as the `POST` response. Nothing is computed again.

**Side effects:** none.

**Errors**

| Status | Code | When |
| --- | --- | --- |
| 404 | `IMPACT_NOT_FOUND` | no analysis with this id, or it belongs to another client |

### Operation 6: Compliance report (Module D)

Gives one structured account of where an asset version came from and what applies to it.

#### `GET /api/assets/{assetId}/versions/{version}/compliance-report`

**Call order:** after the asset is registered. The report is fuller once its derivations, and any decisions, are stored.

**Query parameter**

| Parameter | Required | Rules |
| --- | --- | --- |
| `includeHistory` | no | `true` returns every stored decision for the asset. `false`, the default, returns only the newest decision for each intended use. |

**What it does:** reads the asset's full ancestry (Module C) and each asset's exact policy version (Modules B and A). It evaluates all five intended uses without storing any decision (Module D). It merges the obligations of every policy, keeping one entry per obligation and source with every lineage path that leads to it. It adds the stored decisions and any conflicts recorded on the lineage's edges.

**Side effects:** none. No decision is stored.

**Success:** `200 OK`. The response has these fields:

| Field | Contents |
| --- | --- |
| `target` | the asset version the report is for |
| `assets` | the asset and every ancestor, each with its type and exact policy version, sorted by id |
| `derivations` | every edge in the ancestry, with its relation |
| `effectiveRestrictions` | one entry per intended use (`commercial`, `redistribution`, `derivative`, `ai-training`, `internal`), each a full decision with blocking paths and obligations, as in `POST /api/use-decisions` |
| `attributions` | each obligation once, with every path from the asset to the obligation's source |
| `decisionHistory` | stored decisions for this asset, newest first |
| `conflicts` | policy conflicts recorded on the lineage's derivation edges |

For the example in Operation 5, before the policy was replaced:

```http
GET /api/assets/model-C/versions/1/compliance-report
X-API-Key: <your key>
```

```json
{
  "target": { "assetId": "model-C", "version": 1 },
  "assets": [
    { "ref": { "assetId": "dataset-A", "version": 1 }, "type": "dataset",
      "policy": { "policyId": "license-A", "version": 1 } },
    "... model-B:v1 and model-C:v1 ..."
  ],
  "derivations": [
    { "input": { "assetId": "dataset-A", "version": 1 },
      "output": { "assetId": "model-B", "version": 1 }, "relation": "trained-on" },
    "... model-B:v1 to model-C:v1, fine-tuned-from ..."
  ],
  "effectiveRestrictions": {
    "commercial": { "use": "commercial", "decision": "deny", "blockingPaths": [ "..." ] },
    "...": "redistribution, derivative, ai-training and internal"
  },
  "attributions": [
    { "obligation": { "type": "attribution",
                      "source": { "assetId": "dataset-A", "version": 1 },
                      "policy": { "policyId": "license-A", "version": 1 } },
      "paths": [ [ { "assetId": "model-C", "version": 1 }, { "assetId": "model-B", "version": 1 },
                   { "assetId": "dataset-A", "version": 1 } ] ] }
  ],
  "decisionHistory": [ "... the stored commercial decision ..." ],
  "conflicts": []
}
```

**Errors**

| Status | Code | When |
| --- | --- | --- |
| 400 | `VALIDATION_ERROR` | `version` is not a positive integer, or `includeHistory` is not `true` or `false`; `details.field` names it |
| 404 | `ASSET_NOT_FOUND` | the asset version does not exist for the caller, including another client's asset |

**Bad usage:**

```json
{
  "timestamp": "2026-12-07T03:51:34Z",
  "status": 400,
  "code": "VALIDATION_ERROR",
  "message": "includeHistory must be true or false",
  "path": "/api/assets/model-C/versions/1/compliance-report",
  "details": { "field": "includeHistory" }
}
```

### Error format

Every error uses the same body. `details` is included only when there is something to add, such as the field that failed validation or the path of a cycle:

```json
{
  "timestamp": "2026-10-23T17:12:30Z",
  "status": 409,
  "code": "CYCLE_DETECTED",
  "message": "Edge model-B:v1 -> dataset-A:v1 would create a cycle",
  "path": "/api/derivations",
  "details": { "cyclePath": ["dataset-A:v1", "model-C:v1", "model-B:v1", "dataset-A:v1"] }
}
```

`401 MISSING_API_KEY` and `401 INVALID_API_KEY` are returned by the API-key filter. The other codes are mapped by `GlobalExceptionHandler` when a module throws the matching shared exception.

| Status | Codes |
| --- | --- |
| 400 | `VALIDATION_ERROR`, `INVALID_INTENDED_USE`, `INVALID_POLICY_COMBINATION`, `INVALID_ASSET_TYPE` |
| 401 | `MISSING_API_KEY`, `INVALID_API_KEY` |
| 404 | `ASSET_NOT_FOUND`, `POLICY_NOT_FOUND`, `DECISION_NOT_FOUND`, `IMPACT_NOT_FOUND` |
| 409 | `DUPLICATE_POLICY_VERSION`, `DUPLICATE_ASSET_VERSION`, `DUPLICATE_EDGE`, `CYCLE_DETECTED` |
| 422 | `UNKNOWN_POLICY_REFERENCE`, `UNKNOWN_INPUT_ASSET` |

### Interfaces between modules

Modules call each other through these Java interfaces, never through each other's tables. Each lookup takes the caller's client id, so another client's records come back empty.

| Interface | Owner | Used by | Purpose |
| --- | --- | --- | --- |
| `PolicyLookup.findPolicy` | A | B, C (Operation 5), D | one policy version's fields |
| `PolicyRules.check` / `obligations` / `mergeObligations` | A | D | allowed or blocked for one use, and the obligations, merged without duplicates |
| `AssetLookup.findAsset` | B | C, D | an asset version's type and exact policy version |
| `AssetLookup.findAssetsByPolicy` | B | C (Operation 5) | every asset version linked to an exact policy version |
| `DerivationConflictChecker.check` | B | C | upstream policy conflicts for a new derivation |
| `LineageQueryService.findAncestors` / `findDescendants` | C | D, C (Operation 5) | an asset with all its ancestors or descendants, with edges |
| `UseDecisionService.evaluate` / `decideAndRecord` | D | D | a decision, without or with saving it |
| `UseDecisionService.evaluateWithReplacements` | D | C (Operation 5) | a decision as if some assets used a different policy version, without saving it |
| `DecisionAuditStore.findByTarget` | D | C (Operation 5), D | the stored decisions for an asset version |

## Differences from the proposal

The service does what the T1 proposal describes, with these differences:

| Proposal | What was built | Why |
| --- | --- | --- |
| Gradle, with the Gradle wrapper | Maven (`pom.xml`), with no wrapper. Install Maven 3.9 or later (see [Prerequisites](#prerequisites)). | The project was set up with Maven in the first iteration and kept. The JaCoCo, Checkstyle and PMD plugins all run in `mvn verify`. |
| Operation 1 takes an optional `metadata` field and says whether a new version was created | No policy `metadata`. Every successful `POST /api/policies` creates a new version; repeating an existing version is `409 DUPLICATE_POLICY_VERSION`. | Policies are insert-only, so "was a new version created" is always yes on success. |
| Error codes such as `unknown_policy`, `duplicate_version`, `cycle_detected` | Upper-case codes, more specific per module: `UNKNOWN_POLICY_REFERENCE`, `DUPLICATE_ASSET_VERSION`, `DUPLICATE_POLICY_VERSION`, `CYCLE_DETECTED` and so on (see the error table above). | One shared `ErrorCode` enum across the five modules. |
| Conflicts and obligations are stored state | Conflicts found when recording a derivation are stored with the edge they came from. Obligations are computed from the policies whenever they are needed, not stored. | Obligations follow directly from stored policy versions, so storing them would duplicate data. |
| Operation 5 "records any re-evaluated decisions" | The impact analysis is stored, and the changed decisions are part of it. No new decision records are written, and the original decisions are never changed. | The original decisions stay as they were made, as the proposal requires, and the analysis shows what would change. |
| Three possible client programs | One client program that combines the CI gate (`gate`) with the report (`report`, Operation 6) and impact analysis (`impact`, Operation 5) | One program shows all six operations in the demo. |
| A relational database, PostgreSQL in deployment | Cloud SQL PostgreSQL 17 behind Cloud Run, H2 for tests. The schema comes from Hibernate (`ddl-auto: update`), with no migration tool. | See [Schema](#schema). |
| GitHub Projects for tasks | Both iterations are recorded on the public project [LicenseGraph — T2 First Iteration](https://github.com/users/rileytyh/projects/1), including the [T4 — Second Iteration](https://github.com/users/rileytyh/projects/1/views/2) view. Items have owners, statuses, and pull-request links. | The T4 rows were added on December 7, 2026, during release preparation. |

## Third-party code

LicenseGraph does not copy any third-party source code into the repository. It uses the following libraries, which Maven downloads from Maven Central as declared in `pom.xml`:

| Library | Used for | License |
| --- | --- | --- |
| Spring Boot 3.4.5 (web, validation, data JPA, test starters) | Web server, REST controllers, dependency injection, configuration, test support | Apache 2.0 |
| Spring Data JPA and Hibernate ORM 6.6.13 | Mapping entities to database tables and generating queries | Apache 2.0 (Spring Data), LGPL 2.1 (Hibernate) |
| Jackson 2.18 | JSON serialization of requests and responses | Apache 2.0 |
| H2 Database 2.3.232 | In-memory database for the `test` profile | MPL 2.0 or EPL 1.0 |
| PostgreSQL JDBC Driver 42.7.5 | Connecting to PostgreSQL in the `postgres` profile | BSD 2-Clause |
| JUnit 5.11 | Unit and integration tests | EPL 2.0 |
| Mockito 5.14 | Test doubles for other modules' interfaces | MIT |
| AssertJ 3.26 | Test assertions | Apache 2.0 |
| JaCoCo 0.8.15 | Test coverage report and branch-coverage check | EPL 2.0 |
| Spring Security 6.4.5 | API-key authentication filter | Apache 2.0 |
| REST Assured 5.5.1 | API tests over HTTP | Apache 2.0 |
| Checkstyle 9.3 (Maven Checkstyle Plugin 3.6.0) | Style checks | LGPL 2.1 |
| PMD 7 via Maven PMD Plugin 3.26.0 | Static analysis (`config/pmd/ruleset.xml`) | BSD-style / Apache 2.0 |
| Cloud SQL JDBC Socket Factory 1.31.0 | JDBC connections from Cloud Run to Cloud SQL | Apache 2.0 |

The client program in `client/` uses Jackson 2.18.3 (JSON) and JUnit 5.11.4 (tests), and the Maven Shade Plugin 3.6.0 to build a single runnable JAR. The GitHub Actions workflow uses the `actions/checkout`, `actions/setup-java` and `actions/upload-artifact` actions (MIT) and the `postgres:17` Docker image (PostgreSQL License). The service image is built from the `maven:3.9.9-eclipse-temurin-17` and `eclipse-temurin:17-jre-jammy` images.

Code written with AI assistance is marked with an `AI-assisted:` comment in the source files, as described in [`AI_Documentation.md`](AI_Documentation.md).
