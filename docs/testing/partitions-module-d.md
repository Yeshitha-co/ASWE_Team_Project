# Equivalence partitions: Module D (use decisions and compliance report)

This document lists the inputs of Module D's major units and endpoints, divides each input into valid and invalid equivalence partitions, and records boundary values at, just above, and below each applicable limit. Each tested partition is mapped to the relevant unit, controller, or HTTP API test. Cases without an independently verified test are identified as coverage checks rather than described as passing.

**Test classes** (in `src/test/java/com/licensegraph/decision/`):

| Short name | Class | Kind |
|---|---|---|
| Eval | `UseDecisionServiceImplTest` | Unit test of policy evaluation, inherited blocking paths, obligations and decision recording; other module interfaces mocked. D10 replacement tests were added for T4 |
| DecCtl | `UseDecisionControllerTest` | Controller class test using standalone MockMvc, mocked services and the real `GlobalExceptionHandler` |
| UseAPI | `UseDecisionApiTest` | HTTP API and internal integration tests using Module E's `ApiTestBase`, real Module A/B/D services, H2 and API-key authentication; 27 annotated test methods, including parameterized tests |
| RepSvc | `ComplianceReportServiceImplTest` | Unit test of report assembly, all five intended uses, lineage paths, saved history and conflict-query integration; collaborators mocked |
| RepCtl | `ComplianceReportControllerTest` | Controller class test using standalone MockMvc, mocked services and the real `GlobalExceptionHandler` |
| RepAPI | `ComplianceReportApiTest` | Full HTTP/API and internal integration test with Module E's `ApiTestBase`, real Module A/B/C/D services, H2, API-key authentication and no mocked services |

Shared setup: Eval and RepSvc construct small lineage graphs (a target alone, a chain and a diamond) and mock the module interfaces. RepSvc reuses `mockAssetWithPolicy`, `mockPolicyWithoutObligations`, `mockNoObligations` and `mockEmptyDecisionHistory`. UseAPI registers a restrictive policy and `model-C:v1` in `@BeforeEach`. Its `registerAssetVersion`, `postDecision`, `decisionBody`, and `saveDecision` helpers reduce duplicate setup; `registerAnotherClient()` is used to check client isolation. Parameterized tests group blank asset IDs, nonpositive versions, and valid intended-use values. RepAPI registers Dataset-A, Model-B, Model-C, and the derivation chain in `@BeforeEach`, and reuses `registerPolicy`, `registerAsset`, `recordDerivation`, and `recordDecision`. Both API classes extend `ApiTestBase`, which supplies `asCaller()` and an authenticated test client.

## `POST /api/use-decisions` and `UseDecisionService.decideAndRecord(clientId, target, use)`

### Request fields, version boundaries and authentication

| Input | Partition | Example values | Expected | Test |
|---|---|---|---|---|
| `assetId` | Valid: caller owns registered asset | `model-C` | 201; decision and audit ID returned | UseAPI `postCreatesDeniedDecisionWithAuditId`; DecCtl `shouldCreateDecisionUsingPost` |
| `assetId` | Invalid: omitted | field missing | 400 `VALIDATION_ERROR` | UseAPI `postWithoutAssetIdReturns400` |
| `assetId` | Invalid: empty or whitespace-only | `""`, `"   "` | 400 `VALIDATION_ERROR` | UseAPI `postWithBlankAssetIdReturns400` (parameterized) |
| `assetId` | Invalid: unknown asset | `ghost` | 404 `ASSET_NOT_FOUND` | UseAPI `postForUnknownAssetReturns404` |
| `assetId` / client | Invalid: owned by another client | client 2 requests client 1's `model-C` | 404 `ASSET_NOT_FOUND`; no cross-client access | UseAPI `postForAnotherClientsAssetReturns404` |
| `version` | Valid: minimum positive integer | `1` (lower boundary) | 201 when registered | UseAPI `postCreatesDeniedDecisionWithAuditId` |
| `version` | Valid: immediately above minimum | `2` (registered before POST) | 201; result refers to `model-C:v2` | UseAPI `postAcceptsVersionAboveLowerBoundary` |
| `version` | Invalid: immediately below minimum | `0` | 400 `VALIDATION_ERROR` | UseAPI `postWithNonPositiveVersionReturns400` (`0`) |
| `version` | Invalid: negative | `-1` | 400 `VALIDATION_ERROR` | UseAPI `postWithNonPositiveVersionReturns400` (`-1`) |
| `version` | Invalid: omitted | field missing | 400 `VALIDATION_ERROR` | UseAPI `postWithoutVersionReturns400` |
| `version` | Invalid: wrong type | `"one"` | 400 `VALIDATION_ERROR` | UseAPI `postWithNonnumericVersionReturns400` |
| `intendedUse` | Valid: restrictive commercial policy | `commercial` | 201, `DENY`, one blocking path | UseAPI `postCreatesDeniedDecisionWithAuditId` |
| `intendedUse` | Valid: all four other enum values | `redistribution`, `derivative`, `ai-training`, `internal` | 201, `ALLOW` for the scenario's policy | UseAPI `postAcceptsOtherValidIntendedUses` (parameterized) |
| `intendedUse` | Invalid: omitted | field missing | 400 `VALIDATION_ERROR` | UseAPI `postWithoutIntendedUseReturns400` |
| `intendedUse` | Invalid: unknown value | `resell` | 400 `INVALID_INTENDED_USE`, field `intendedUse` | UseAPI `postWithUnknownIntendedUseReturns400`; DecCtl `unknownIntendedUseReturnsInvalidIntendedUse` |
| `intendedUse` | Invalid: explicit `null` | `null` | 400 `VALIDATION_ERROR` | DecCtl `shouldRejectInvalidPostRequest` tests combined invalid fields; isolated HTTP case **not verified** |
| `intendedUse` | Invalid: blank | `""`, `"   "` | Reject invalid use | **Coverage check:** no dedicated UseAPI blank-use case in the supplied file |
| `X-API-Key` | Valid | key from `asCaller()` | Authorized request | UseAPI `postCreatesDeniedDecisionWithAuditId` and all successful POST cases |
| `X-API-Key` | Invalid: missing | header omitted | 401 `MISSING_API_KEY` | UseAPI `postWithoutApiKeyReturns401` |
| `X-API-Key` | Invalid: incorrect | `not-a-valid-api-key` | 401 `INVALID_API_KEY` | UseAPI `invalidApiKeyReturns401` (GET path; common API-key filter) |
| Audit side effect | Successful POST | one commercial decision | New `decisionId`, `evaluatedAt`, and stored result | UseAPI `postCreatesDeniedDecisionWithAuditId`, `getByIdReturnsSavedDecision`; Eval `shouldSaveDecisionWhenDecideAndRecordIsCalled` |

## `GET /api/use-decisions/{decisionId}`

| Input | Partition | Example | Expected | Test |
|---|---|---|---|---|
| `decisionId` | Valid: saved ID owned by caller | ID returned from POST | 200; same stored result and ID | UseAPI `getByIdReturnsSavedDecision`; DecCtl `shouldRetrieveDecisionById` |
| `decisionId` | Invalid: unknown | `does-not-exist` | 404 `DECISION_NOT_FOUND` | UseAPI `getByIdForUnknownDecisionReturns404`; DecCtl `shouldReturn404WhenDecisionDoesNotExist` |
| `decisionId` / client | Invalid: ID belongs to another client | client 2 reads client 1's saved ID | 404 `DECISION_NOT_FOUND` | UseAPI `getByIdForAnotherClientReturns404`; DecCtl `shouldNotExposeAnotherClientsDecision` |
| `X-API-Key` | Valid | caller key | 200 for accessible ID | UseAPI `getByIdReturnsSavedDecision` |
| `X-API-Key` | Missing | no header | 401 `MISSING_API_KEY` | UseAPI `getEndpointsWithoutApiKeyReturn401` (GET by ID and GET history) |
| `X-API-Key` | Invalid | wrong key | 401 `INVALID_API_KEY` | UseAPI `invalidApiKeyReturns401` tests GET history through shared filter; no dedicated GET-by-ID invalid-key case |

## `GET /api/use-decisions?assetId=...&version=...`

| Input | Partition | Example values | Expected | Test |
|---|---|---|---|---|
| `assetId` | Valid: owned, registered asset | `model-C` | 200; list of caller's saved decisions | UseAPI `historyReturnsAllSavedDecisions`; DecCtl `shouldRetrieveDecisionHistory` |
| `assetId` | Invalid: missing | no `assetId` query parameter | 400 `VALIDATION_ERROR`, field `assetId` | UseAPI `historyWithoutAssetIdReturns400` |
| `assetId` | Invalid: empty or whitespace-only | `""`, `"   "` | 400 `VALIDATION_ERROR` | UseAPI `historyWithBlankAssetIdReturns400` (parameterized) |
| `assetId` | Invalid: unknown | `ghost` | 404 `DECISION_NOT_FOUND` | UseAPI `historyForUnknownAssetReturns404` |
| `assetId` / client | Invalid: another client's asset | client 2 requests client 1's history | 404 `DECISION_NOT_FOUND` | UseAPI `historyForAnotherClientsAssetReturns404`; DecCtl `shouldRejectAnotherClientsDecisionHistory` |
| `version` | Valid: minimum | `1` | 200 | UseAPI `historyReturnsAllSavedDecisions` |
| `version` | Invalid: immediately below minimum | `0` | 400 `VALIDATION_ERROR` | UseAPI `historyWithNonPositiveVersionReturns400` (`0`) |
| `version` | Invalid: negative | `-1` | 400 `VALIDATION_ERROR` | UseAPI `historyWithNonPositiveVersionReturns400` (`-1`) |
| `version` | Invalid: missing | query parameter omitted | 400 `VALIDATION_ERROR`, field `version` | UseAPI `historyWithoutVersionReturns400` |
| `version` | Invalid: nonnumeric | `abc` | 400 | UseAPI `historyWithNonnumericVersionReturns400`; DecCtl `shouldRejectNonnumericVersionInHistory` additionally checks shared validation |
| `version` | Valid: above minimum | registered `2` | 200; records scoped to that asset version | **Coverage check:** no UseAPI version-2 history test in the supplied file |
| Audit records | Two stored records | commercial and internal for `model-C:v1` | 200, array of size 2 | UseAPI `historyReturnsAllSavedDecisions` |
| Audit records | None (zero boundary) | owned asset, no decisions | 200, empty array | UseAPI `historyForOwnedAssetWithoutDecisionsIsEmpty`; DecCtl `shouldReturnEmptyHistoryForOwnedAsset` |
| `X-API-Key` | Valid | `asCaller()` | Authorized history | UseAPI `historyReturnsAllSavedDecisions` |
| `X-API-Key` | Missing | no header | 401 `MISSING_API_KEY` | UseAPI `getEndpointsWithoutApiKeyReturn401` |
| `X-API-Key` | Invalid | incorrect key | 401 `INVALID_API_KEY` | UseAPI `invalidApiKeyReturns401` |

## `UseDecisionService.evaluate(clientId, target, use)` and `evaluateWithReplacements(...)`

### Effective policy evaluation, blocking paths and obligations

| Input | Partition | Example | Expected | Test |
|---|---|---|---|---|
| Target/lineage | Valid: target with two ancestors | Dataset-A → Model-B → Model-C | All attached policies considered | Eval `shouldDenyCommercialUseWhenDatasetLicenseBlocks` |
| Policy permissions | At least one ancestor blocks use | Dataset-A has `commercialUse=false` | `DENY` with blocking path Model-C → Model-B → Dataset-A and blocking policy | Eval `shouldDenyCommercialUseWhenDatasetLicenseBlocks` |
| Policy permissions | Every lineage policy permits use | all `commercialUse=true` | `ALLOW` | Eval `shouldAllowWhenAllPoliciesPermitCommercialUse` |
| Blocking graph | Diamond with multiple routes | two routes to blocker | Multiple blocking paths preserved | Eval `shouldFindMultipleBlockingPaths` |
| Obligations | Restriction and attribution coexist | commercial use blocked; attribution required | `DENY` plus attribution obligation | Eval `shouldIncludeAttributionObligationEvenWhenDenied` |
| Target asset | Invalid: missing from client asset lookup | unknown `AssetRef` | `NotFoundException` | Eval `shouldThrowNotFoundWhenAssetIsMissing` |
| Attached policy | Invalid: missing policy | unknown `PolicyRef` | `NotFoundException` | Eval `shouldThrowNotFoundWhenPolicyIsMissing` |
| Side effects | Pure `evaluate(...)` call | evaluate a use without POST | No saved decision | RepSvc `shouldEvaluateAllIntendedUsesInComplianceReport` verifies no `decideAndRecord`; RepAPI `generatingReportDoesNotSaveDecisions` verifies report reads do not create audit records |

### D10: `evaluateWithReplacements(clientId, target, use, replacements)`

`replacements` is a Java `Map<PolicyRef, PolicyRef>` from an original policy version to a hypothetical version. It is an internal service contract used by Module C's Operation 5, not a separate Module D HTTP endpoint.

| Input | Partition | Example | Expected | Test |
|---|---|---|---|---|
| `replacements` | Valid: empty map (0 entries, boundary) | `Map.of()` | Same result as ordinary `evaluate(...)` | Eval: D10 empty-map test in merged PR #18; exact method name must be checked on `main` |
| `replacements` | Valid: one applicable replacement | `license-A:v1 → license-A:v2` | Re-evaluate using substitute policy; DENY may become ALLOW; use effective policies for explanations | Eval: D10 replacement-result test in PR #18; exact method name to confirm |
| Replacement policy | Invalid: replacement policy unavailable | `license-A:v9` | Reject unresolved replacement rather than silently applying old terms | Eval: D10 missing-policy test in PR #18; exact method name to confirm |
| Version boundary | Existing policy at minimum positive version | `v1` | Valid policy reference | D10 fixture; verify direct boundary assertion |
| Version boundary | Next registered positive version | `v2` | Replacement may be evaluated | D10 replacement-result test |
| Replacement map | Irrelevant key, multiple replacements | key not present in lineage, or 2 entries | Only matching source policies substituted; no writes | No dedicated test verified; inspect final D10 suite |
| Persistence | Hypothetical reevaluation | previously recorded DENY, replacement would ALLOW | Stored audit decision, asset and policies are unchanged | D10 pure-evaluation contract; confirm explicit assertion in the final D10 tests |

## `GET /api/assets/{assetId}/versions/{version}/compliance-report` and `ComplianceReportService.report(clientId, asset, includeHistory)`

### HTTP path, query parameter and authentication (D11)

| Input | Partition | Example values | Expected | Test |
|---|---|---|---|---|
| `assetId` | Valid: registered and owned | `model-C` | 200 with `target`, `assets`, `derivations`, `effectiveRestrictions`, `attributions`, `decisionHistory`, `conflicts` | RepAPI `reportIncludesLineageRestrictionsAndAttribution`; RepCtl `shouldReturnReportAndDefaultHistoryToFalse` |
| `assetId` | Invalid: unknown asset | `ghost` | 404 `ASSET_NOT_FOUND` | RepAPI `unknownAssetReturns404`; RepCtl `shouldReturnNotFoundForMissingAsset` |
| `assetId` | Invalid: owned by another client | Model-C under another API key | 404 `ASSET_NOT_FOUND` | RepAPI `anotherClientsAssetReturns404`; RepCtl `shouldNotExposeAnotherClientsAsset` |
| `version` | Valid: minimum | `1` | 200 when the asset exists | RepAPI `reportIncludesLineageRestrictionsAndAttribution` |
| `version` | Valid: above minimum | `2` if registered | 200 if registered, otherwise 404 | Dedicated version 2 report case not mapped in supplied tests |
| `version` | Invalid: immediately below/less than minimum | `0`, `-1` | 400 `VALIDATION_ERROR` | RepCtl `shouldRejectZeroVersion`, `shouldRejectNegativeVersion`; RepAPI `invalidVersionsReturn400` |
| `version` | Invalid: nonnumeric | `abc` | 400 `VALIDATION_ERROR`, not 500 | RepCtl `shouldRejectNonnumericVersion`; RepAPI `invalidVersionsReturn400` |
| `includeHistory` | Valid: absent (default boundary) | parameter omitted | 200; latest record for each intended use | RepCtl `shouldReturnReportAndDefaultHistoryToFalse`; RepAPI `defaultHistoryReturnsLatestRecordPerUse` |
| `includeHistory` | Valid: explicit false | `false` | 200; latest record per intended use | RepCtl `shouldAcceptExplicitFalseHistory`; RepAPI `explicitFalseReturnsLatestOnly` |
| `includeHistory` | Valid: true | `true` | 200; entire recorded decision history | RepCtl `shouldPassTrueWhenHistoryIsRequested`; RepAPI `fullHistoryReturnsAllSavedDecisions` |
| `includeHistory` | Invalid: other string | `sometimes`, `yes` | 400 `VALIDATION_ERROR` (`details.field=includeHistory`) | RepCtl `shouldRejectInvalidHistoryParameter`; RepAPI `invalidHistoryParameterReturns400` |
| `includeHistory` | Invalid: alternate case / blank | `TRUE`, `""` | 400 under exact-string controller validation | No separate test mapped; verify on final branch |
| `X-API-Key` | Valid: caller key | `asCaller()` | 200 with caller's report | Every successful RepAPI report test |
| `X-API-Key` | Missing | header omitted | 401 `MISSING_API_KEY` | RepAPI `missingApiKeyReturns401` |
| `X-API-Key` | Invalid | wrong key | 401 `INVALID_API_KEY` | RepAPI `invalidApiKeyReturns401` |

### Ancestry, effective restrictions and paths (D12–D14)

| Input | Partition | Example | Expected | Test |
|---|---|---|---|---|
| Ancestor graph | No ancestors (boundary) | Model-C alone | Report contains target, no derivation edges | RepSvc `shouldIncludeTargetWhenAssetHasNoAncestors` |
| Ancestor graph | Chain | Dataset-A → Model-B → Model-C | 3 lineage assets and 2 derivation edges, with attached policies | RepSvc `shouldIncludeFullAncestryAndAttachedPolicies`; RepAPI `reportIncludesLineageRestrictionsAndAttribution` |
| Ancestor graph | Diamond | Dataset-A through Model-B and Model-D to Model-C | Every asset/edge included; two attribution paths retained | RepSvc `shouldDeduplicateAttributionAndPreserveDiamondPaths`; RepAPI `diamondLineageRetainsBothAttributionPaths` |
| Asset lookup | Missing ancestor | Dataset-A in graph, absent from asset lookup | `NotFoundException` rather than partial report | RepSvc `shouldRejectMissingAncestryAsset` |
| Intended use | Each of five enum values | `commercial`, `redistribution`, `derivative`, `ai-training`, `internal` | One effective restriction per use | RepSvc `shouldEvaluateAllIntendedUsesInComplianceReport`; RepAPI `reportIncludesLineageRestrictionsAndAttribution` (five-entry map) |
| Decision | An ancestor denies a use | upstream commercial restriction | `DENY`, with inherited blocking path and policy | RepSvc `shouldPreserveBlockingPathsInComplianceReport`; RepAPI `reportIncludesLineageRestrictionsAndAttribution` |
| Decision | Other uses permitted | license permits given use | `ALLOW` | RepSvc `shouldEvaluateAllIntendedUsesInComplianceReport` |
| Attribution obligations | None (0, lower boundary) | no policy requires attribution or share-alike | Empty `attributions` list | RepSvc `shouldReturnEmptyAttributionsWhenNoneRequired` |
| Attribution obligations | One inherited obligation | Dataset-A requires attribution | One obligation with path Model-C → Model-B → Dataset-A | RepSvc `shouldIncludeAttributionFromAncestorWithPath`; RepAPI `reportIncludesLineageRestrictionsAndAttribution` |
| Attribution obligations | Diamond with shared source | same Dataset-A reachable by two routes | One deduplicated obligation, **two** complete paths | RepSvc `shouldDeduplicateAttributionAndPreserveDiamondPaths`; RepAPI `diamondLineageRetainsBothAttributionPaths` |
| Report side effects | Read-only | Generate same report twice | No new audit record stored | RepAPI `generatingReportDoesNotSaveDecisions` |

### Saved decision history and unresolved policy conflicts (D15)

| Input | Partition | Example | Expected | Test |
|---|---|---|---|---|
| Stored decision history | Empty (0, boundary) | no prior use decisions | `decisionHistory: []` | RepAPI `reportIncludesLineageRestrictionsAndAttribution` |
| Stored decision history | Several uses, default false | two commercial decisions and one AI-training | latest commercial plus latest AI-training, sorted newest first | RepSvc `shouldReturnLatestDecisionPerUseByDefault`; RepAPI `defaultHistoryReturnsLatestRecordPerUse` |
| Stored decision history | Full history requested | `includeHistory=true`, three records | all three saved records returned | RepSvc `shouldReturnAllDecisionsWhenHistoryRequested`; RepAPI `fullHistoryReturnsAllSavedDecisions` |
| Stored decision history | Explicit false | `includeHistory=false`, two same-use records | only the newest one | RepAPI `explicitFalseReturnsLatestOnly` |
| Audit side effect | History read | GET compliance report | No audit record appended | RepAPI `generatingReportDoesNotSaveDecisions`; RepSvc `shouldReturnLatestDecisionPerUseByDefault` checks no save |
| Stored conflicts | None (0, boundary) | no conflicts on lineage edges | `conflicts: []` | RepSvc `shouldReturnEmptyConflictsWhenNoneExist` (D15-B follow-up) |
| Stored conflicts | One conflict | incoming derivation conflicts with `derivatives=false` policy | Conflict source, policy and field appear in report | RepSvc `shouldIncludeStoredPolicyConflicts`; RepAPI `reportIncludesStoredPolicyConflicts` (D15-B follow-up) |
| Stored conflicts | Target plus ancestors | Dataset-A, Model-B, Model-C; client 2 | `findConflicts` receives the correct client ID and complete reference set | RepSvc `shouldQueryConflictsUsingClientAndEntireLineage` (D15-B follow-up) |
| Conflict JSON shape | Structured source and policy | `source.assetId`, `source.version`, `policy.policyId`, `policy.version` | HTTP report contains structured references, not `"dataset-A:v1"` strings | RepAPI `reportIncludesStoredPolicyConflicts` (D15-B follow-up) |

## Class tests, integration tests and reuse

- **Class tests:** Eval tests `UseDecisionServiceImpl` with mocked Module A/B/C collaborators, including policy decisions, blocking paths, obligations, and audit writes. RepSvc tests `ComplianceReportServiceImpl` using mocked collaborators. DecCtl and RepCtl use standalone MockMvc with mocked services and the shared exception handler.
- **Internal integration tests:** UseAPI tests real policy and asset registration followed by `POST /api/use-decisions`, both GET endpoints, audit persistence, validation, and cross-client isolation with H2. RepAPI runs the compliance-report flow with real policy and asset registration, derivations, recorded decisions, and conflict storage/lookup, exercising Modules A/B/C/D without mocked services.
- **HTTP/API tests:** UseAPI and RepAPI run against the Spring Boot server started by `ApiTestBase` on a random port and exercise Module E's API-key filter. Neither is a PostgreSQL restart test; PostgreSQL persistence checks are documented by their owning modules.
- **Reuse:** UseAPI shares one restrictive-policy fixture, plus request and audit helpers; its parameterized tests share input partitions. RepAPI's `@BeforeEach` derivation chain and request helpers avoid repeated setup. RepSvc helpers configure policy lookup and obligations across target-only, chain, and diamond cases. HTTP clients are scoped by their `X-API-Key`.

## Coverage and final test audit

The D15-B follow-up previously had reported successful verification for:

```bash
mvn test -Dtest=ComplianceReportServiceImplTest,ComplianceReportControllerTest,ComplianceReportApiTest
mvn checkstyle:check
mvn clean verify
```

The newly added UseAPI source has **27 annotated test methods** (several parameterized), but those source-level counts are not a substitute for Maven's executed-test totals. Run `mvn clean test -Dtest=UseDecisionApiTest` and `mvn clean verify` using Java 17, and record the actual passing results from Surefire/CI. A previous JaCoCo screenshot showed **98% instruction coverage** and **93% branch coverage** for `com.licensegraph.decision`. Those values predate the final D15-B and UseAPI changes; replace them with final measurements. Checkstyle success does not substitute for PMD results.

**Final audit:** Confirm the exact method names of the D10 replacement tests on merged `main` (the prior PR summary confirms empty-map, DENY-to-ALLOW, and missing replacement coverage). Confirm the D15-B follow-up names against the latest branch because older local copies of RepSvc/RepAPI predate that merge. Explicit coverage checks remaining from supplied source: blank `intendedUse` in POST, standalone `null` intended use through HTTP, invalid API key on each individual endpoint, history for asset version 2, and compliance report for version 2. Add tests for any case the T4 rubric requires; do not report an unexecuted or unverified case as passing.
