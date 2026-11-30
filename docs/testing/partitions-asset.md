# Equivalence partitions: Module B (assets and conflict checks)

This document lists every input of Module B's major units and endpoints, splits each input into valid and invalid partitions, and gives the boundary values at, above and below each limit. Each partition is mapped to the test that covers it.

**Test classes** (all in `src/test/java/com/licensegraph/asset/` unless a path is given):

| Short name | Class | Kind |
|---|---|---|
| Svc | `AssetServiceTest` | Unit test: Mockito doubles for `AssetRepository` and A's `PolicyLookup` |
| SvcIT | `AssetServiceIntegrationTest` | Internal integration test: real service, repository and H2; only `PolicyLookup` is mocked |
| Ctl | `AssetControllerTest` | Unit test of the controller (`@WebMvcTest`, service mocked) |
| API | `AssetApiTest` | API test over HTTP on the full app (extends E's `ApiTestBase`) |
| Repo | `AssetRepositoryTest` | Repository test on H2 |
| Look | `JpaAssetLookupTest` | Repository-backed `AssetLookup` on H2 |
| Chk | `PolicyDerivationConflictCheckerTest` | Class test of the conflict checker, with assets and policies mocked |
| ChkIT | `PolicyDerivationConflictCheckerIntegrationTest` | Internal integration test: checker, `JpaAssetLookup` and H2 |
| PG | `AssetPersistenceRestartTest`, `persistence/PostgresSchemaIntegrationTest`, `persistence/PostgresRestartApiIntegrationTest` | External integration tests against PostgreSQL |

The invalid request cases in Svc are one parameterized test, `invalidRequestGives400ValidationError`. The case names below appear in its output. The valid boundary cases are likewise in `validBoundaryRequestIsRegistered`.

## `POST /api/assets` and `AssetService.register(clientId, request)`

| Input | Partition | Example values | Expected | Test |
|---|---|---|---|---|
| body | Valid JSON object | the dataset-A body | 201, `Location: /api/assets/dataset-A/versions/1` | API `registersAssetAndReadsItBack`, Ctl `postRegistersAssetAndReturns201WithLocation` |
| body | Missing (null) | no body | 400 `VALIDATION_ERROR` | Svc "no body" |
| body | Malformed JSON | `{ "assetId": ` | 400 `VALIDATION_ERROR` | API `malformedJsonGives400ValidationError` |
| assetId | Valid: 1–255 of `[A-Za-z0-9._-]` | `a` (lower boundary), `dataset-A`, `data.set_A-1`, 255 × `a` (upper boundary) | 201 | Svc "assetId of 1 character", "assetId of 255 characters", "assetId with '.', '_' and '-'" |
| assetId | Invalid: too long | 256 × `a` (just above the limit) | 400 `VALIDATION_ERROR` | Svc "assetId of 256 characters" |
| assetId | Invalid: missing or blank | absent, `"  "` | 400 `VALIDATION_ERROR` | Svc "missing assetId", "blank assetId", API `missingFieldGives400ValidationError` |
| assetId | Invalid: forbidden character | `my/model`, `model:v2`, `my model` | 400 `VALIDATION_ERROR` | Svc "slash in assetId", "colon in assetId", "space in assetId", API `idWithSlashGives400ValidationError` |
| version | Valid: positive integer | `1` (boundary), `2`, `2147483647` (largest int) | 201 | API `registersAssetAndReadsItBack`, API `oldVersionIsUnchangedAfterNewVersionWithAnotherPolicy`, Svc "largest int version" |
| version | Invalid: zero or negative | `0` (boundary), `-1` | 400 `VALIDATION_ERROR` | Svc "zero version", "negative version" |
| version | Invalid: missing | absent | 400 `VALIDATION_ERROR` | Svc "missing version" |
| version | Invalid: not a number | `"one"` | 400 `VALIDATION_ERROR` | API `nonNumericVersionGives400ValidationError` |
| (assetId, version) | New for this client | first `dataset-A:v1` | 201 | API `registersAssetAndReadsItBack` |
| (assetId, version) | Already registered by this client | `dataset-A:v1` twice | 409 `DUPLICATE_ASSET_VERSION`; the original is unchanged | Svc `repeatedAssetVersionGives409`, API `repeatedVersionGives409`, SvcIT `registeringSameVersionAgainKeepsOriginal` |
| (assetId, version) | Duplicate caught by the database (two requests at once) | unique constraint violated on insert | 409 `DUPLICATE_ASSET_VERSION`, cause kept | Svc `simultaneousDuplicateCaughtByUniqueConstraintGives409`, Repo `sameAssetVersionTwiceForOneClientViolatesUniqueConstraint`, PG `postgresDuplicateErrorIsRecognisedButOtherFailuresAreNot` |
| (assetId, version) | Registered only by another client | client 2 registers `dataset-A:v1` | 201 | SvcIT `anotherClientMayRegisterTheSameAssetVersion`, Repo `differentClientsMayOwnTheSameAssetVersion` |
| type | Valid: one of four, any case | `dataset`, `model`, `code`, `derived-dataset`, `DATASET` | 201; the response uses kebab case | Svc `acceptsKebabCaseDerivedDatasetType`, "type model", "type code", "type in upper case", Ctl `getReturnsAssetWithKebabCaseType` |
| type | Invalid: unknown | `spreadsheet` | 400 `INVALID_ASSET_TYPE` | Svc `unknownTypeGives400InvalidAssetType`, API `unknownTypeGives400InvalidAssetType` |
| type | Invalid: missing or blank | absent, `"  "` | 400 `VALIDATION_ERROR` | Svc "missing type", "blank type" |
| policyId | Valid: same rule as assetId | `license-A` | 201 | API `registersAssetAndReadsItBack` |
| policyId | Invalid: missing or forbidden character | absent, `license/A` | 400 `VALIDATION_ERROR` | Svc "missing policyId", "policyId with a slash" |
| policyVersion | Valid: registered version of the caller's policy | `license-A`, `1` | 201, linked to exactly that version | Svc `registersValidAssetLinkedToExactPolicyVersion` |
| policyVersion | Invalid: zero, negative or missing | `0` (boundary), `-1`, absent | 400 `VALIDATION_ERROR` | Svc "zero policyVersion", "negative policyVersion", "missing policyVersion" |
| policyVersion | Invalid: not a number | `"one"` | 400 `VALIDATION_ERROR` | API `nonNumericPolicyVersionGives400ValidationError` |
| policyVersion | Unregistered version | `license-A:v9` | 422 `UNKNOWN_POLICY_REFERENCE`; nothing stored | Svc `unknownPolicyVersionGives422AndStoresNothing`, API `unknownPolicyVersionGives422` |
| policyVersion | Another client's policy | client 2 uses client 1's `license-A:v1` | 422 `UNKNOWN_POLICY_REFERENCE` | API `anotherClientsPolicyIsUnknownToo` |
| metadata | Valid: absent, empty, or up to 2000 characters | absent, `""`, 2000 × `x` (boundary) | 201 | API `registersAssetAndReadsItBack`, Svc "empty metadata", Svc `metadataAtMaximumLengthIsAccepted` |
| metadata | Invalid: over 2000 characters | 2001 × `x` (just above the limit) | 400 `VALIDATION_ERROR` | Svc "metadata too long" |
| metadata | Invalid: contains the NUL character | `"bad\u0000byte"` | 400 `VALIDATION_ERROR` (PostgreSQL cannot store NUL) | Svc "NUL character in metadata", PG `nulCharacterInMetadataIsRejectedNotReportedAsDuplicate` |
| clientId in body | Ignored: the client always comes from the API key | `"clientId": "someone-else"` | Stored for the key's client | Ctl `postIgnoresClientIdInBody` |
| X-API-Key | Missing | no header | 401 `MISSING_API_KEY` | API `requestWithoutKeyGives401` |
| (database) | Insert fails for a reason other than a duplicate | integrity error not on `uk_assets_client_asset_version` | Rethrown, so 500 (not 409) | Svc `otherIntegrityFailureIsRethrownNotReportedAsDuplicate`, Svc `constraintNameIsFoundInNestedCauseAnyCase` |

## `GET /api/assets/{assetId}/versions/{version}` and `AssetService.get(clientId, assetId, version)`

| Input | Partition | Example values | Expected | Test |
|---|---|---|---|---|
| (assetId, version) | The caller's stored asset | `dataset-A`, `1` | 200 with the stored fields | Svc `getReturnsStoredAsset`, API `registersAssetAndReadsItBack` |
| (assetId, version) | Unknown asset or version | `model-Z`, `1`; `dataset-A`, `2` | 404 `ASSET_NOT_FOUND` | Svc `getMissingAssetGives404`, API `missingAssetGives404` |
| (assetId, version) | Another client's asset | client 2 reads client 1's `dataset-A:v1` | 404 `ASSET_NOT_FOUND`, never 403 | SvcIT `anotherClientsAssetGives404`, API `anotherClientsAssetGives404Not403` |
| version | Zero or negative | `0` (boundary), `-1` | 404 `ASSET_NOT_FOUND`, no query | Svc `getNonPositiveVersionGives404WithoutQuerying`, API `zeroOrNegativeVersionInPathGives404` |
| version | Not a number | `one` | 400 `VALIDATION_ERROR` | API `nonNumericVersionInPathGives400ValidationError` |
| stored data | An old version after a new version with another policy | `dataset-A:v1` (license-A:v1) and then `dataset-A:v2` (license-A:v2) | v1 unchanged | SvcIT and API `oldVersionIsUnchangedAfterNewVersionWithAnotherPolicy` |
| stored data | After an application restart (PostgreSQL) | stored asset | Still returned | PG `assetIsStillThereAfterRestart`, PG `everyModulesDataSurvivesARestart` |

## `AssetLookup` (`JpaAssetLookup`), used by Modules C and D

| Input | Partition | Example values | Expected | Test |
|---|---|---|---|---|
| findAsset(ref) | The caller's asset | `dataset-A:v1` | The view with its type and policy | Look `findsOwnAssetAsView` |
| findAsset(ref) | Unknown asset or version | `dataset-A:v2`, `model-B:v1` | Empty | Look `missingAssetOrVersionIsEmpty` |
| findAsset(ref) | Another client's asset | client 2 asks for `dataset-A:v1` | Empty | Look `anotherClientsAssetIsEmpty` |
| findAssetsByPolicy(policy) | No assets at all | empty database | Empty list | Look `findAssetsByPolicyWithNoAssetsAtAllIsEmpty` |
| findAssetsByPolicy(policy) | Assets only on other policy versions | `license-A:v2`, `license-B:v1` | Empty list | Look `findAssetsByPolicyWithOnlyOtherPolicyVersionsIsEmpty` |
| findAssetsByPolicy(policy) | Only another client's assets | client 2 has 2 assets on `license-A:v1` | Empty for client 1 | Look `findAssetsByPolicyIgnoresAnotherClientsAssets` |
| findAssetsByPolicy(policy) | One or a few assets, mixed with others | 3 of 5 assets match | Exactly the 3, sorted | Look `findsAssetsByExactPolicyVersionForCallerOnlyInOrder`, Repo `findsAssetsByExactPolicyVersion` |
| findAssetsByPolicy(policy) | Many assets | 40 assets, versions 1 and 10 | All 40, by id, then numeric version (v1 before v10) | Look `findAssetsByPolicyReturnsManyAssetsSortedByIdThenNumericVersion` |

## `DerivationConflictChecker.check(clientId, inputs, upstreamByInput)`

| Input | Partition | Example values | Expected | Test |
|---|---|---|---|---|
| upstream policy | Allows derivatives and AI training | clean A-B-C chain | No conflicts | Chk `noConflictOnCleanChain`, ChkIT `cleanChainHasNoConflicts` |
| upstream policy | `derivatives=false` on the direct input | dataset-A, license-A | One `derivatives` conflict, for every relation | Chk `conflictOnDirectInputWhenDerivativesForbidden`, Chk `derivativesForbiddenIsFlaggedForEveryRelation` |
| upstream policy | `derivatives=false` two generations up | dataset-A above model-C | Conflict on dataset-A with its exact policy version | Chk `conflictTwoGenerationsUp`, ChkIT `reportsDatasetTwoGenerationsUpWithItsExactPolicyVersion` |
| relation | `trained-on`, with `aiTraining=false` upstream | direct, or two generations up | `aiTraining` conflict | Chk `trainedOnInputFlagsAiTrainingForbidden`, Chk `aiTrainingForbiddenTwoGenerationsUpIsFlaggedForTrainedOnInput` |
| relation | Any other relation, with `aiTraining=false` | fine-tuned-from, merged-from, filtered-from, derived-from | No `aiTraining` conflict | Chk `aiTrainingIsNotFlaggedForOtherRelations` |
| inputs | Several inputs sharing an ancestor | diamond | The shared ancestor is reported once | Chk `sharedAncestorInDiamondIsReportedOnce` |
| inputs | One trained-on input and one other input | diamond | `aiTraining` only above the trained-on input | Chk `aiTrainingOnlyChecksTheTrainedOnInputsUpstream` |
| result order | Several conflicts | two assets, two fields each | Sorted by asset, then field | Chk `multipleConflictsAreSortedByAssetThenField` |
| upstreamByInput | No graph for an input, a null map, or a graph without nodes | `Map.of()`, `null`, `nodes = null` | The input alone is checked | Chk `inputWithoutGraphIsCheckedOnItsOwn`, Chk `noGraphMapAtAllChecksEachInputOnItsOwn`, Chk `graphWithoutNodesChecksTheInputOnItsOwn` |
| upstreamByInput | A graph that leaves out the input itself | nodes `{dataset-A}` for input model-B | The input is still checked | Chk `graphWithoutTheInputItselfStillChecksTheInput` |
| stored data | An asset or policy is missing | model-B not found | Skipped, never fails | Chk `unknownAssetOrPolicyIsSkippedNotFailed` |
| clientId | Another client's graph | client-b with client-a's chain | No conflicts | ChkIT `anotherClientsGraphFindsNoAssetsAndNoConflicts` |
| (through the API) | A derivation through the full app | trained on a no-derivatives dataset | 201 with conflicts | API `derivationReportsUpstreamConflictsDirectlyAndTwoGenerationsUp` |

## Class tests, integration tests and reuse

- **Class tests:** `PolicyDerivationConflictCheckerTest` covers the checker's public `check` together with its private helpers `upstreamOf` and `findPolicy`. `AssetServiceTest` covers `register`, `get` and the validation helpers they share.
- **Internal integration tests (real objects, no mocks between them):**
  - `AssetServiceIntegrationTest`: `AssetService`, `AssetRepository` and H2.
  - `PolicyDerivationConflictCheckerIntegrationTest`: the checker, `JpaAssetLookup`, `AssetRepository` and H2.
  - `JpaAssetLookupTest`: `JpaAssetLookup` and `AssetRepository`.

  Only Module A's `PolicyLookup` is mocked, at the module boundary.
- **External integration tests (PostgreSQL):** `AssetPersistenceRestartTest`, `PostgresSchemaIntegrationTest` and `PostgresRestartApiIntegrationTest`. Each class comment says what it integrates with. They run when `DB_URL` is set.
- **Reuse:**
  - `AssetServiceIntegrationTest` runs `AssetService` with the real repository and H2 in place of the mocked repository in `AssetServiceTest`. Its `oldVersionIsUnchangedAfterNewVersionWithAnotherPolicy` is the same scenario as the API test of that name, one layer down.
  - `PolicyDerivationConflictCheckerIntegrationTest` reuses the same `ConflictFixtures` graphs as the unit test, which come from Module C's `LineageFixtures`, with real stored assets instead of mocked lookups.
- **Shared setup:**
  - `ConflictFixtures` holds the graphs.
  - E's `ApiTestBase` registers the caller for API tests.
  - `AssetServiceTest` shares its Mockito doubles and its `datasetA(...)` and `request(...)` builders across tests.
