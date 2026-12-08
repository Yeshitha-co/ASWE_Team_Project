# Equivalence partitions: Module C (lineage graph and impact analysis)

This document lists every input of Module C's major units and endpoints, splits each input into valid and invalid partitions, and gives the boundary values at, above and below each limit. Each partition is mapped to the test that covers it.

**Test classes** (in `src/test/java/com/licensegraph/lineage/` and `src/test/java/com/licensegraph/impact/`):

| Short name | Class | Kind |
|---|---|---|
| Val | `impact/ImpactRequestValidatorTest` | Unit test of the cross-field rules. Plain Java, no Spring, no database |
| ImpAPI | `impact/ImpactAnalysisApiTest` | API test over HTTP on the full app (extends E's `ApiTestBase`). Also the internal integration test for Operation 5: the real `ImpactAnalysisServiceImpl`, `LineageQueryServiceImpl`, B's `JpaAssetLookup`, A's `PolicyLookup`, D's `DecisionAuditStore` and `evaluateWithReplacements`, and H2, with no test doubles |
| Qry | `lineage/LineageQueryServiceImplTest` | Class test of `LineageQueryServiceImpl` on H2 (`@DataJpaTest`, real repository); only B's `AssetLookup` is mocked |
| Svc | `lineage/DerivationServiceImplTest` | Internal integration test: `DerivationServiceImpl`, `LineageQueryServiceImpl`, the repository and H2 together; B's `AssetLookup` and `DerivationConflictChecker` are mocked |
| Ctl | `lineage/DerivationControllerTest` | Unit test of the controller (`@WebMvcTest`, services mocked) |
| DerAPI | `lineage/DerivationApiTest` | API test over HTTP on the full app |
| PG | `persistence/PostgresSchemaIntegrationTest`, `persistence/PostgresRestartApiIntegrationTest` | External integration tests against PostgreSQL, including the `derivation_edge`, `derivation_edge_conflict` and `impact_analysis` tables |

Shared setup: `LineageFixtures` holds the asset references and graph shapes used by Qry and Svc. ImpAPI builds the running example (Dataset-A, Model-B, Model-C, one stored decision) once in `@BeforeEach`, and its helpers `registerPolicy`, `registerAsset`, `recordDerivation` and `postImpact` are reused by every test. The invalid request bodies in ImpAPI are one parameterized test, `invalidFieldGives400`, and the case names below appear in its output.

## `POST /api/impact-analyses` and `ImpactAnalysisService.analyze(clientId, request)`

### Request fields (Bean Validation and `ImpactRequestValidator`)

| Input | Partition | Example values | Expected | Test |
|---|---|---|---|---|
| targetType | Valid: `asset` | `asset` | 201 | ImpAPI `assetWithdrawnListsChainWithPathsAndMarksDecisionNoLongerValid` |
| targetType | Valid: `policy` | `policy` | 201 | ImpAPI `policyReplacedTurnsStoredDenyIntoAllow` |
| targetType | Invalid: unknown value | `banana` | 400 `VALIDATION_ERROR` | ImpAPI "unknown targetType" |
| targetType | Invalid: missing | field left out | 400 `VALIDATION_ERROR` | ImpAPI "missing targetType" |
| targetId | Valid: id of the caller's asset or policy | `dataset-A`, `license-A` | 201 | ImpAPI `assetWithdrawnListsChainWithPathsAndMarksDecisionNoLongerValid`, `policyReplacedTurnsStoredDenyIntoAllow` |
| targetId | Invalid: blank | `"  "` | 400 `VALIDATION_ERROR` | ImpAPI "blank targetId" |
| targetId | Invalid: asset not registered | `nope` | 404 `ASSET_NOT_FOUND` | ImpAPI `unknownAssetIs404` |
| targetId | Invalid: asset registered only by another client | client 2 withdraws client 1's `dataset-A` | 404 `ASSET_NOT_FOUND` | ImpAPI `anotherClientsAssetIs404` |
| targetId | Invalid: policy not registered | `license-Z` | 404 `POLICY_NOT_FOUND` | ImpAPI `unknownPreviousPolicyIs404` |
| previousVersion | Valid: positive integer | `1` (boundary), `2` | 201 | ImpAPI `assetWithdrawnListsChainWithPathsAndMarksDecisionNoLongerValid`, `policyReplacedTurnsStoredAllowIntoDeny` |
| previousVersion | Invalid: zero or negative | `0` (boundary), `-1` | 400 `VALIDATION_ERROR` | ImpAPI `versionZeroIs400`, "negative previousVersion" |
| previousVersion | Invalid: missing | field left out | 400 `VALIDATION_ERROR` | ImpAPI "missing previousVersion" |
| previousVersion | Invalid: not a number | `"one"` | 400 `VALIDATION_ERROR` | ImpAPI "non-numeric previousVersion" |
| currentVersion | Valid for policy-replaced: newer, registered version | `1` to `2`, `1` to `3` | 201 | ImpAPI `policyReplacedTurnsStoredDenyIntoAllow`, `policyReplacedWithSameRulesChangesNoDecision`; Val `policyReplacedWithNewerVersionIsValid` |
| currentVersion | Valid for policy-replaced: older version | `2` to `1` | accepted | Val `policyReplacedWithOlderVersionIsValid` |
| currentVersion | Valid for asset-withdrawn: absent | field left out | accepted | Val `assetWithdrawnWithoutCurrentVersionIsValid` |
| currentVersion | Invalid: missing for policy-replaced | field left out | 400 `VALIDATION_ERROR` | Val `policyReplacedWithoutCurrentVersionIsRejected` |
| currentVersion | Invalid: equal to previousVersion | `1` and `1` (boundary), `1000` and `1000` (values above the Integer cache) | 400 `VALIDATION_ERROR` | Val `policyReplacedWithSameVersionIsRejected`, `sameLargeVersionsAreRejected` |
| currentVersion | Invalid: given for asset-withdrawn | `2` | 400 `VALIDATION_ERROR` | Val `assetWithdrawnWithCurrentVersionIsRejected` |
| currentVersion | Invalid: not a registered policy version | `9` | 422 `UNKNOWN_POLICY_REFERENCE` | ImpAPI `unknownCurrentPolicyVersionIs422` |
| changeType | Valid: matches targetType | `asset` + `asset-withdrawn`, `policy` + `policy-replaced` | 201 | ImpAPI `assetWithdrawnListsChainWithPathsAndMarksDecisionNoLongerValid`, `policyReplacedTurnsStoredDenyIntoAllow` |
| changeType | Invalid: does not match targetType | `asset` + `policy-replaced`, `policy` + `asset-withdrawn` | 400 `VALIDATION_ERROR` | ImpAPI `wrongTargetAndChangePairIs400`; Val `assetTargetWithPolicyReplacedIsRejected`, `policyTargetWithAssetWithdrawnIsRejected` |
| changeType | Invalid: unknown value | `asset-deleted` | 400 `VALIDATION_ERROR` | ImpAPI "unknown changeType" |
| changeType | Invalid: missing | field left out | 400 `VALIDATION_ERROR` | ImpAPI "missing changeType" |
| X-API-Key | Valid key | the caller's key | 201 | every ImpAPI test |
| X-API-Key | Missing | no header | 401 | ImpAPI `missingApiKeyIs401` |

### Graph shape (downstream walk, C12)

| Input | Partition | Example | Expected | Test |
|---|---|---|---|---|
| Graph below the source | Chain | Dataset-A to Model-B to Model-C | 3 affected; Model-C path `[model-C, model-B, dataset-A]` | ImpAPI `assetWithdrawnListsChainWithPathsAndMarksDecisionNoLongerValid` |
| Graph below the source | Diamond (two paths of equal length) | Dataset-A to Model-B and Model-D, both to Model-E | 5 affected, each listed once; Model-E reached by the shortest path, tie broken by asset id (`model-B` before `model-D`) | ImpAPI `diamondListsEachAssetOnceWithShortestPath` |
| Graph below the source | No descendants (boundary) | withdraw Model-C | 1 affected, path `[model-C]` | ImpAPI `assetWithNoDescendantsAffectsOnlyItself` |
| Assets on the previous policy version | One or more | license-A:v1 has Dataset-A | those assets and their descendants | ImpAPI `policyReplacedTurnsStoredDenyIntoAllow` |
| Assets on the previous policy version | None (boundary) | license-A:v3 has no assets | 201, 0 affected, no changed decisions | ImpAPI `policyWithNoAssetsAffectsNothing` |

### Stored decisions (C13)

| Input | Partition | Example | Expected | Test |
|---|---|---|---|---|
| Change type | asset-withdrawn | stored DENY for Model-C | listed with `newResult` `no-longer-valid` | ImpAPI `assetWithdrawnListsChainWithPathsAndMarksDecisionNoLongerValid` |
| Re-run result | DENY becomes ALLOW | license-A v1 to v2 | listed, `deny` to `allow` | ImpAPI `policyReplacedTurnsStoredDenyIntoAllow` |
| Re-run result | ALLOW becomes DENY | license-A v2 to v3 for an asset on v2 | listed, `allow` to `deny` | ImpAPI `policyReplacedTurnsStoredAllowIntoDeny` |
| Re-run result | Unchanged | license-A v1 to v3 (same restriction) | 3 affected, no changed decisions | ImpAPI `policyReplacedWithSameRulesChangesNoDecision` |
| Stored history | Read only | after an analysis | the stored decision is still DENY | ImpAPI `storedDecisionIsUnchangedAfterAnalysis` |

## `GET /api/impact-analyses/{impactId}` and `ImpactAnalysisService.findById(clientId, impactId)`

| Input | Partition | Example | Expected | Test |
|---|---|---|---|---|
| impactId | Valid: returned by POST to this client | the id from a POST | 200, same body | ImpAPI `getReturnsTheStoredAnalysis` |
| impactId | Invalid: unknown | `does-not-exist` | 404 `IMPACT_NOT_FOUND` | ImpAPI `getUnknownIdIs404` |
| impactId | Invalid: belongs to another client | client 2 reads client 1's id | 404 `IMPACT_NOT_FOUND` | ImpAPI `anotherClientCannotReadTheAnalysis` |
| Storage | Survives a restart on PostgreSQL | write, restart, read | same analysis | PG `PostgresRestartApiIntegrationTest` |

## `POST /api/derivations` and `DerivationService.record(clientId, request)`

| Input | Partition | Example values | Expected | Test |
|---|---|---|---|---|
| inputs | Valid: one input | Dataset-A to Model-B | 201 with the created edge and ancestor count | DerAPI `recordsDerivationAndReturnsCreatedEdge`, Svc `simpleChainAddsOneEdgeAndCountsAncestors`, Ctl `postReturns201WithCreatedEdgesAndAncestorCount` |
| inputs | Valid: several inputs | two parents of one model | one edge each, each with its own relation | Svc `multipleParentsCreateOneEdgeEach`, `eachEdgeKeepsItsOwnRelationLabel` |
| inputs | Invalid: empty list (boundary) | `[]` | 400 `VALIDATION_ERROR` | DerAPI `emptyInputsGive400`, Svc `emptyInputsAreRejected`, Ctl `postWithoutInputsIs400AndNeverReachesTheService` |
| relation | Valid: known value in kebab case | `trained-on`, `fine-tuned-from` | 201 | DerAPI `recordsDerivationAndReturnsCreatedEdge` |
| relation | Invalid: unknown | `copied-from` | 400 `VALIDATION_ERROR` | DerAPI `unknownRelationGives400` |
| output.version | Invalid: missing | field left out | 400 `VALIDATION_ERROR` | Ctl `postWithMissingVersionIs400` |
| asset | Invalid: not registered | unknown output | 404 `ASSET_NOT_FOUND` | DerAPI `unknownAssetGives404` |
| asset | Invalid: registered only by another client | client 2's asset | 404 `ASSET_NOT_FOUND` | DerAPI `anotherClientsAssetGives404` |
| input asset | Invalid: not registered | unknown input | 422 `UNKNOWN_INPUT_ASSET`, nothing saved | DerAPI `unregisteredInputGives422`, Svc `unknownInputRejectsWholeBatch` |
| edge | Invalid: would close a cycle (self) | input equals output | 409 `CYCLE_DETECTED`, path `[X, X]` | Svc `selfCycleIsRejected`, `selfCycleReportsTwoStepPath` |
| edge | Invalid: would close a longer cycle | Model-C back to Dataset-A | 409 `CYCLE_DETECTED` with the full path, nothing saved | DerAPI `cycleGives409WithPathAndSavesNothing`, Svc `longCycleIsRejectedWithItsPath` |
| edge | Invalid: already stored | same edge twice | 409 `DUPLICATE_EDGE` | DerAPI `duplicateEdgeGives409`, Svc `duplicateStoredEdgeIsRejected` |
| edge | Invalid: repeated in one request | same input twice | 409 `DUPLICATE_EDGE` | Svc `duplicateInputInOneRequestIsRejected` |
| edge | Another client's edges | client 2 has the opposite edge | no cycle for client 1 | Svc `otherClientsEdgesDoNotCauseCycles` |
| batch | One input fails after validation | second input invalid | nothing from the batch is saved | Svc `failureAfterValidationSavesNothing` |
| concurrency | Two requests that together form a cycle | opposite edges at once | exactly one succeeds | Svc `concurrentOppositeEdgesCannotBothSucceed` |
| conflicts | Upstream policy conflict | conflict reported by B | returned and stored on the edge | Svc `conflictsAreReturnedAndKeptOnTheEdge` |
| X-API-Key | Missing | no header | 401 | DerAPI `missingApiKeyGives401` |

## `GET .../ancestors`, `GET .../descendants` and `LineageQueryService`

| Input | Partition | Example | Expected | Test |
|---|---|---|---|---|
| target | End of a chain | Model-C | every ancestor | Qry `ancestorsOfChainEndContainTheWholeChain`, DerAPI `ancestorsOfLastModelReachBackToDataset` |
| source | Start of a chain | Dataset-A | every descendant | Qry `descendantsOfDatasetReachTheWholeChain`, DerAPI `descendantsOfDatasetReachLastModel`, Ctl `descendantsReturns200` |
| shape | Diamond | shared ancestor | visited once | Qry `diamondVisitsSharedAncestorOnce` |
| target | Not registered | unknown | 404 `ASSET_NOT_FOUND` | Qry `unknownAssetIsNotFound` |
| version in path | Zero or negative | `0` | 404 | Ctl `nonPositiveVersionInLineagePathReturns404` |
| client | Another client's edges | client 2 queries | nothing of client 1 | Qry `anotherClientNeverSeesTheseEdges` |
| order | Several nodes | any graph | sorted nodes | Ctl `ancestorsReturns200WithSortedNodes` |

## `LineageQueryService.findConflicts(clientId, assets)` (used by D's compliance report)

| Input | Partition | Example | Expected | Test |
|---|---|---|---|---|
| assets | Assets with incoming edges that carry conflicts | Model-B; Model-B and Model-C | only conflicts on edges into those assets | Qry `findConflictsReadsOnlyEdgesIntoTheGivenAssets` |
| assets | Same conflict on two edges | diamond | listed once | Qry `findConflictsListsSharedConflictOnce` |
| assets | No incoming edges (boundary) | Dataset-A | empty list | Qry `findConflictsIsEmptyForAssetsWithoutIncomingEdges` |
| clientId | Another client | client 2 | empty list | Qry `findConflictsIgnoresAnotherClientsEdges` |

## Class tests, integration tests and reuse

- **Class tests:** Qry exercises `LineageQueryServiceImpl`'s three public methods together on a real repository. Val exercises every rule of `ImpactRequestValidator`.
- **Internal integration tests:** Svc runs `DerivationServiceImpl` with the real `LineageQueryServiceImpl`, repository and H2. ImpAPI runs Operation 5 end to end with the real Module A, B, C and D classes and no doubles; it is listed above as an API test and doubles as the internal integration test for `ImpactAnalysisServiceImpl`, so no separate mocked service test repeats the same cases.
- **External integration tests:** PG runs the lineage and impact tables against PostgreSQL.
- **Reuse:** the running example in ImpAPI's `@BeforeEach` is the T2 demo scenario, shared by every Operation 5 test, and `LineageFixtures` is shared by Qry and Svc.