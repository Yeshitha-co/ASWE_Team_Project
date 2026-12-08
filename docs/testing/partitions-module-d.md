# Equivalence partitions: Module D (use decisions and compliance report)

This document lists the inputs of Module D's major units and endpoints, separates valid and invalid equivalence partitions, and identifies boundary values at, below and above each applicable limit. Each partition is mapped to a test method where that mapping can be verified from the available test sources. Unmapped cases are explicitly identified for the final test audit.

**Test classes** (in `src/test/java/com/licensegraph/decision/`):

| Short name | Class | Kind |
|---|---|---|
| Eval | `UseDecisionServiceImplTest` | Unit test of policy evaluation, inherited blocking paths, obligations and decision recording; other module interfaces mocked. D10 replacement tests were added for T4 |
| DecCtl | `UseDecisionControllerTest` | Controller class test using standalone MockMvc, mocked services and the real `GlobalExceptionHandler` |
| RepSvc | `ComplianceReportServiceImplTest` | Unit test of report assembly, all five intended uses, lineage paths, saved history and conflict-query integration; collaborators mocked |
| RepCtl | `ComplianceReportControllerTest` | Controller class test using standalone MockMvc, mocked services and the real `GlobalExceptionHandler` |
| RepAPI | `ComplianceReportApiTest` | Full HTTP/API and internal integration test with Module E's `ApiTestBase`, real Module A/B/C/D services, H2, API-key authentication and no mocked services |

Shared setup: Eval and RepSvc construct small lineage graphs (a target alone, a chain and a diamond) and mock the module interfaces. RepSvc reuses `mockAssetWithPolicy`, `mockPolicyWithoutObligations`, `mockNoObligations` and `mockEmptyDecisionHistory`. RepAPI uses `@BeforeEach` to register a restricted Dataset-A, Model-B and Model-C, plus the two derivations Dataset-A → Model-B → Model-C. The `registerPolicy`, `registerAsset`, `recordDerivation` and `recordDecision` helpers are reused across HTTP tests. `ApiTestBase` registers the test client and supplies `asCaller()`.

## `POST /api/use-decisions` and `UseDecisionService.decideAndRecord(clientId, target, use)`

### Request fields, intended use and authentication

| Input | Partition | Example values | Expected | Test |
|---|---|---|---|---|
| `assetId` | Valid: registered, nonblank asset | `Model-C` | 201 with stored decision ID and result | DecCtl `shouldCreateDecisionUsingPost` |
| `assetId` | Invalid: blank | `""` | 400 `VALIDATION_ERROR` | DecCtl `shouldRejectInvalidPostRequest` (multiple invalid fields in one request) |
| `assetId` | Invalid: missing | field omitted | 400 `VALIDATION_ERROR` | Not separately mapped in supplied POST tests; verify on final `main` |
| `version` | Valid: minimum positive integer | `1` (boundary) | 201 when the asset exists | DecCtl `shouldCreateDecisionUsingPost` |
| `version` | Invalid: zero, immediately below minimum | `0` | 400 `VALIDATION_ERROR` | DecCtl `shouldRejectInvalidPostRequest` (combined invalid request) |
| `version` | Invalid: negative | `-1` | 400 `VALIDATION_ERROR` | No isolated POST test verified; the history/report endpoints test `-1` below |
| `version` | Valid: above minimum | `2`, if version 2 is registered | 201 | No isolated POST test verified; check final branch |
| `version` | Invalid: nonnumeric | `"one"` | 400 request validation/type error | No isolated POST test verified; check final branch |
| `intendedUse` | Valid: known use | `commercial` | 201; use passed to `decideAndRecord` | DecCtl `shouldCreateDecisionUsingPost` |
| `intendedUse` | Other valid values | `redistribution`, `derivative`, `ai-training`, `internal` | Corresponding use evaluated and recorded | RepSvc `shouldEvaluateAllIntendedUsesInComplianceReport` verifies all five via pure evaluation, not POST recording; additional POST cases not mapped |
| `intendedUse` | Invalid: unknown enum | `resell`, `unknown-use` | 400 `INVALID_INTENDED_USE` | DecCtl `shouldRejectUnknownIntendedUse`, `unknownIntendedUseReturnsInvalidIntendedUse` |
| `intendedUse` | Invalid: null | `null` | 400 `VALIDATION_ERROR` | DecCtl `shouldRejectInvalidPostRequest` |
| `X-API-Key` | Valid authenticated client | test client's key | Authenticated operation | RepAPI exercises authenticated Module D requests; dedicated POST-key partition not mapped here |
| `X-API-Key` | Missing / invalid | absent / incorrect key | 401 `MISSING_API_KEY` / `INVALID_API_KEY` | RepAPI `missingApiKeyReturns401`, `invalidApiKeyReturns401` cover the compliance-report endpoint |
| Audit side effect | A successful POST | one commercial evaluation | One saved decision record | Eval `shouldSaveDecisionWhenDecideAndRecordIsCalled`; DecCtl `shouldCreateDecisionUsingPost` |

## `GET /api/use-decisions/{decisionId}`

| Input | Partition | Example | Expected | Test |
|---|---|---|---|---|
| `decisionId` | Valid: existing ID for the caller | `decision-456` | 200; saved decision returned without re-evaluation | DecCtl `shouldRetrieveDecisionById` |
| `decisionId` | Invalid: no such ID | `missing-decision`, `nope` | 404 `DECISION_NOT_FOUND` | DecCtl `shouldReturn404WhenDecisionDoesNotExist`, `missingDecisionUsesSharedErrorBody` |
| `decisionId`, `clientId` | Invalid: ID belongs to another client | client 2 reads client 1's ID | 404 `DECISION_NOT_FOUND` without reading client 1's record | DecCtl `shouldNotExposeAnotherClientsDecision` |

## `GET /api/use-decisions?assetId=...&version=...`

| Input | Partition | Example values | Expected | Test |
|---|---|---|---|---|
| `assetId` | Valid: existing asset belonging to caller | `Model-C` | 200; list of audit records | DecCtl `shouldRetrieveDecisionHistory` |
| `assetId` | Invalid: omitted | no `assetId` query parameter | 400 `VALIDATION_ERROR` | DecCtl `shouldRejectMissingAssetIdInHistory`, `historyWithBadVersionReturnsValidationError` |
| `assetId` | Invalid: empty | `""` | 400 `VALIDATION_ERROR` | DecCtl `shouldRejectBlankAssetIdInHistory` |
| `version` | Valid: minimum | `1` | 200 for accessible asset | DecCtl `shouldRetrieveDecisionHistory` |
| `version` | Invalid: omitted | no `version` | 400 `VALIDATION_ERROR` | DecCtl `shouldRejectMissingVersionInHistory`, `historyWithBadVersionReturnsValidationError` |
| `version` | Invalid: at/below lower bound | `0` (below minimum), `-1` | 400 `VALIDATION_ERROR` | DecCtl `shouldRejectZeroVersionInHistory`, `shouldRejectNegativeVersionInHistory` |
| `version` | Invalid: nonnumeric | `abc` | 400 `VALIDATION_ERROR` | DecCtl `shouldRejectNonnumericVersionInHistory` |
| Audit records | One stored record | one decision for Model-C | 200 with that decision | DecCtl `shouldRetrieveDecisionHistory` |
| Audit records | Empty (boundary) | asset exists; no decisions | 200 and empty array | DecCtl `shouldReturnEmptyHistoryForOwnedAsset` |
| Client-scoped asset | Another client's asset | client 2 queries Model-C belonging to client 1 | 404 `DECISION_NOT_FOUND`, no audit lookup | DecCtl `shouldRejectAnotherClientsDecisionHistory` |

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

- **Class tests:** Eval tests `UseDecisionServiceImpl` with mocked Module A/B/C collaborators, including policy decisions, blocking paths, obligations and audit writes. RepSvc tests `ComplianceReportServiceImpl` with mocked collaborators and uses the actual `PolicyRulesImpl.mergeObligations` behavior in attribution tests. DecCtl and RepCtl use standalone MockMvc with mocked services and the shared exception handler.
- **Internal integration tests:** RepAPI runs the complete compliance-report flow with real policy and asset registration, real derivations, recorded decisions, conflict storage and lookup, and the H2 database. This exercises Module B → Module C → Module D for D15-B, with no service mocks.
- **External HTTP/API tests:** RepAPI runs against a real Spring Boot server started by `ApiTestBase` on a random port, using the API-key filter. No separate Module D PostgreSQL restart test is established by the supplied sources; PostgreSQL persistence tests are documented by their owning modules.
- **Reuse:** RepAPI's `@BeforeEach` chain and request helpers avoid repeating setup. RepSvc's helper methods configure policy lookup and obligations across the target-only, chain and diamond cases. Every test client is scoped by `ClientContext` or `X-API-Key`.

## Coverage and final test audit

During the D15-B follow-up, the developer reported `BUILD SUCCESS` for:

```bash
mvn test -Dtest=ComplianceReportServiceImplTest,ComplianceReportControllerTest,ComplianceReportApiTest
mvn checkstyle:check
mvn clean verify
```

A prior JaCoCo screenshot showed **98% instruction coverage** and **93% branch coverage** for `com.licensegraph.decision`. Those measurements predate the final D15-B change and must be rechecked on the final merged `main` before claiming final release coverage. Checkstyle success does not prove the separate PMD ruleset is clean; use the team's PMD report for that evidence.

**Final audit:** Confirm the exact method names of the three D10 replacement tests on merged `main` (the PR description confirms empty map, DENY-to-ALLOW and missing replacement coverage). Verify the explicitly unmapped input partitions above and add tests if required by the T4 plan. Re-run final verification after all Module D and Module C changes are merged.
