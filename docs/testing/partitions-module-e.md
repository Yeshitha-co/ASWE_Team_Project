# Equivalence partitions: Module E

Module E owns client registration, the API-key filter, client isolation, and the shared error codes. Operations 5 and 6 are included because their routes use the same filter and the same 404 isolation rule. Business partitions for impact targets and report fields stay in the Module C and Module D partition docs.

`ApiTestBase` registers one client. `asClient(rawKey)` sends a chosen key. `OperationsSecurityApiTest` and `ClientIsolationApiTest` register a second client.

## POST /api/clients

No API key and no body are read.

| Input | Partition | Example | Expected | Test |
| --- | --- | --- | --- | --- |
| request | valid, no key and no body | empty POST | 201, `clientId` and `apiKey` | `SecurityWebTest`, `ApiTestBase.registerClient` |
| request | valid, repeated | two POSTs | two different ids and keys | `OperationsSecurityApiTest.twoRegisteredClientsReceiveIndependentKeys` |
| body | ignored | a `clientId` field | 201, server-generated id | `SecurityWebTest` |
| stored key | hash only | register, then inspect the row | raw key is not stored | `SecurityWebTest` |

## X-API-Key

The filter runs before controller lookup. A missing controller still returns 401 when the key is missing or unknown.

| Input | Partition | Example | Expected | Test |
| --- | --- | --- | --- | --- |
| header | missing | no header on a protected path | 401 `MISSING_API_KEY` | `ClientIsolationApiTest.missingAndInvalidKeysAre401`, `OperationsSecurityApiTest.impactAndReportRequireAnApiKey` |
| header | blank | spaces | 401 `MISSING_API_KEY` | `SecurityWebTest` |
| header | unknown | `not-a-real-key` | 401 `INVALID_API_KEY` | both classes above |
| header | valid | key from registration | request reaches the controller | `asCaller()` in API tests |
| route | registration exempt | POST `/api/clients` | 201 without a key | `ApiTestBase` |
| route | impact, no key | POST `/api/impact-analyses` | 401 `MISSING_API_KEY` | `OperationsSecurityApiTest` |
| route | impact id, no key | GET `/api/impact-analyses/missing-impact` | 401 `MISSING_API_KEY` | `OperationsSecurityApiTest` |
| route | report, no key | GET `.../compliance-report` | 401 `MISSING_API_KEY` | `OperationsSecurityApiTest` |
| route | no controller, valid key | GET `/api/no-such-route` | 404 `NOT_FOUND` | `ErrorHandlingApiTest.unknownPathIs404` |
| route | real handler throws | GET `/api/test/errors/unexpected` | 500 `INTERNAL_ERROR` | `ErrorHandlingApiTest.unexpectedExceptionDoesNotLeakInternals` |

## Client isolation

A second registered client is an independent partition from "unknown id". Both return 404. They do not return 403, and they do not return the first client's body.

| Input | Partition | Example | Expected | Test |
| --- | --- | --- | --- | --- |
| policy read | other client | client B GET client A's policy | 404 `POLICY_NOT_FOUND` | `ClientIsolationApiTest` |
| asset read | other client | client B GET client A's asset | 404 `ASSET_NOT_FOUND` | `ClientIsolationApiTest` |
| lineage | other client | client B GET ancestors | 404 `ASSET_NOT_FOUND` | `ClientIsolationApiTest` |
| decision | other client | client B GET client A's decision | 404 `DECISION_NOT_FOUND` | `ClientIsolationApiTest` |
| report | other client | client B GET client A's report | 404 `ASSET_NOT_FOUND` | `OperationsSecurityApiTest.otherClientCannotReadComplianceReport` |
| impact | other client | client B GET client A's `impactId` | 404 `IMPACT_NOT_FOUND` | `OperationsSecurityApiTest.otherClientCannotReadAnImpactAnalysis` |

`IMPACT_NOT_FOUND` (404) comes from Module C on `main`. This branch does not add a second copy.

## Class and integration notes

`ApiKeyFilter`, `SecurityConfig`, `ClientRegistrationService`, and `GlobalExceptionHandler` are covered together by `SecurityWebTest` and `ClientIsolationApiTest`. Those tests start the real filter chain and the real controllers. They are the internal integration tests for Module E. `OperationsSecurityApiTest` reuses `ApiTestBase` rather than a second server. The external database check for the `api_clients` table is `AssetPersistenceRestartTest` when `DB_URL` is set, and Module B's PostgreSQL tests once that branch is merged. CI sets `DB_URL` to the workflow's PostgreSQL service container.
