# Module A: License Policy API Equivalence Partitions

This document describes the equivalence partitions and boundary values for
the license policy API. It covers policy creation, policy-version retrieval,
request validation, authentication, duplicate versions, and client isolation.

The HTTP API tests run through the application using a real HTTP server and
exercise authentication, service logic, and persistence. The existing
`PolicyControllerTest` covers controller-level behavior using mocked
dependencies.

## Test classes

| Test class | Kind | Coverage |
|---|---|---|
| `PolicyApiTest` | HTTP API integration test | Policy creation, validation, duplicate versions, version retrieval, authentication, and client isolation |
| `PolicyControllerTest` | Controller test | Request validation and controller response behavior |

## 1. Create policy: `POST /api/policies`

| Input | Partition | Example values | Expected result | Test |
|---|---|---|---|---|
| API key | Valid | Registered client's API key | 201 Created for a valid request | `createPolicyWithValidRequestReturnsCreated` |
| API key | Missing | No `X-API-Key` header | 401 Unauthorized | `createPolicyWithoutApiKeyReturnsUnauthorized` |
| `policyId` | Valid identifier | `policy-valid` | 201 Created | `createPolicyWithValidRequestReturnsCreated` |
| `policyId` | Blank | Whitespace only | 400 Bad Request | `createPolicyWithBlankPolicyIdReturnsBadRequest` |
| `policyId` | Invalid characters | `policy with spaces` | 400 Bad Request | `createPolicyWithInvalidPolicyIdCharactersReturnsBadRequest` |
| `policyId` | Maximum permitted length | Exactly 100 characters | 201 Created | `createPolicyWithPolicyIdOfExactly100CharactersReturnsCreated` |
| `policyId` | Exceeds maximum length | 101 characters | 400 Bad Request | `createPolicyWithPolicyIdLongerThan100CharactersReturnsBadRequest` |
| `version` | Valid lower boundary | 1 | 201 Created | `createPolicyWithValidRequestReturnsCreated` |
| `version` | Below minimum | 0 | 400 Bad Request | `createPolicyWithVersionZeroReturnsBadRequest` |
| Required Boolean fields | Missing field | `shareAlike` omitted | 400 Bad Request | `createPolicyWithMissingRequiredFieldReturnsBadRequest` |
| Policy combination | Valid combination | `derivatives=true`, `shareAlike=false` | 201 Created | `createPolicyWithValidRequestReturnsCreated` |
| Policy combination | Invalid combination | `derivatives=false`, `shareAlike=true` | 400 Bad Request | `createPolicyWithInvalidShareAlikeCombinationReturnsBadRequest` |
| Policy version | New version | Same policy ID, different version | 201 Created | `createDifferentVersionsOfSamePolicyReturnsCreated` |
| Policy version | Duplicate | Same client, policy ID, and version | 409 Conflict | `createDuplicatePolicyVersionReturnsConflict` |

The `policyId` field must be nonblank, contain only letters, digits, periods,
underscores, or hyphens, and have a maximum length of 100 characters.
The version must be at least 1. All six Boolean permission fields are required.
A policy requiring share-alike must also allow derivatives.

## 2. Retrieve policy versions: `GET /api/policies/{policyId}/versions`

| Input | Partition | Example values | Expected result | Test |
|---|---|---|---|---|
| Policy ID | Existing policy with multiple versions | Versions 1, 2, and 3 | 200 OK; versions ordered ascending | `findPolicyVersionsReturnsVersionsInAscendingOrder` |
| Policy ID | Unknown policy | `policy-does-not-exist` | 404 Not Found | `findPolicyVersionsForUnknownPolicyReturnsNotFound` |
| API key | Valid key for another client | A different registered client | 404 Not Found for a policy owned by the first client | `anotherClientCannotReadPolicyVersions` |

Policy-version queries are scoped to the authenticated client. A policy owned
by another client must not be exposed.

## 3. Retrieve a specific version:
`GET /api/policies/{policyId}/versions/{version}`

| Input | Partition | Example values | Expected result | Test |
|---|---|---|---|---|
| Policy ID and version | Existing version | `policy-specific-version`, version 2 | 200 OK with the requested version | `findSpecificPolicyVersionReturnsMatchingVersion` |
| Version | Valid but nonexistent version | Existing policy, version 2 not created | 404 Not Found | `findUnknownPolicyVersionReturnsNotFound` |
| Version | Below minimum | 0 | 404 Not Found | `findPolicyVersionWithZeroVersionReturnsNotFound` |
| Client ownership | Policy belongs to another client | Another client's policy, version 1 | 404 Not Found | `anotherClientCannotReadSpecificPolicyVersion` |

## 4. Existing controller-level coverage

`PolicyControllerTest` provides additional tests for:

- A valid policy creation request.
- A missing required field.
- An invalid share-alike combination.
- A nonpositive version in the retrieval path.
- A policy ID at exactly 100 characters.
- A policy ID longer than 100 characters.


## 5. Unit partitions: `PolicyServiceImpl`

Test class: `PolicyServiceImplTest`

| Input or condition | Partition | Expected result | Test |
|---|---|---|---|
| Policy creation | Valid policy | Policy is saved with the requesting client's ID | `createPolicyWithValidPolicySavesIt` |
| Policy permissions | `shareAlike=true`, `derivatives=false` | `BadRequestException`, status 400 | `createPolicyWithShareAlikeAndNoDerivativesThrowsBadRequest` |
| Policy version | Duplicate client, policy ID, and version | `ConflictException`, status 409; no save | `createPolicyWithDuplicateVersionThrowsConflict` |
| Specific version lookup | Version exists | Requested policy version is returned | `findPolicyVersionReturnsRequestedVersion` |
| Specific version lookup | Version does not exist | `NotFoundException`, status 404 | `findPolicyVersionWhenMissingThrowsNotFound` |
| All versions lookup | Multiple versions exist | Versions are returned in ascending order | `findPolicyVersionsReturnsVersionsInAscendingOrder` |
| All versions lookup | No versions exist | `NotFoundException`, status 404 | `findPolicyVersionsWhenNoneExistThrowsNotFound` |
| Version preservation | A new version is created | The previous version remains readable with its original permissions | `creatingVersion2KeepsVersion1Readable` |

## 6. Unit partitions: `PolicyRulesImpl`

Test class: `PolicyRulesImplTest`

| Input or condition | Partition | Expected result | Test |
|---|---|---|---|
| Commercial use | Permission allowed | Use is allowed with no blocking field | `checkAllowsUseWhenPolicyPermitsIt` |
| Redistribution | Permission allowed | Use is allowed with no blocking field | `checkAllowsUseWhenPolicyPermitsIt` |
| Derivative use | Permission allowed | Use is allowed with no blocking field | `checkAllowsUseWhenPolicyPermitsIt` |
| AI training | Permission allowed | Use is allowed with no blocking field | `checkAllowsUseWhenPolicyPermitsIt` |
| Restricted use | Permission denied | Use is denied and the corresponding permission field is reported | `checkBlocksUseWhenPolicyForbidsIt` |
| Internal use | All four permissions denied | Internal use is still allowed | `checkAlwaysAllowsInternalUse` |
| Attribution obligation | Attribution required | Attribution obligation includes the source asset and policy reference | `obligationsAddsAttributionWhenRequired` |
| Share-alike obligation | Share-alike required | Share-alike obligation includes the source asset and policy reference | `obligationsAddsShareAlikeWhenRequired` |
| Obligations | Neither obligation required | Empty list is returned | `obligationsReturnsEmptyListWhenNoneAreRequired` |
| Merge obligations | Duplicate obligation for the same source and type | Duplicate is removed; distinct sources remain | `mergeObligationsRemovesDuplicatesButKeepsDifferentSources` |
| Merge obligations | Multiple sources, versions, and types | Results are sorted by asset ID, version, then obligation type | `mergeObligationsSortsByAssetVersionAndType` |

## 7. Unit partitions: `PolicyLookupImpl`

Test class: `PolicyLookupImplTest`

| Input or condition | Partition | Expected result | Test |
|---|---|---|---|
| Policy reference | Policy version exists for the client | A `PolicyView` with the requested reference and permission values is returned | `findPolicyWhenPresentReturnsPolicyView` |
| Policy reference | Policy version does not exist | `Optional.empty()` is returned | `findPolicyWhenMissingReturnsEmpty` |
| Client ownership | Requested policy is not available to the specified client | `Optional.empty()` is returned | `findPolicyForDifferentClientReturnsEmpty` |

`PolicyLookupImpl` delegates to a repository lookup scoped by client ID,
policy ID, and version. A missing or inaccessible policy is represented
as an empty optional rather than a `NotFoundException`.

These tests complement `PolicyApiTest`; they do not replace HTTP-level
testing of authentication, service behavior, persistence, and client isolation.