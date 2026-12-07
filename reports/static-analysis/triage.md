# PMD triage

**Tool:** PMD 7 through `maven-pmd-plugin` 3.26.0.
**Ruleset:** [`config/pmd/ruleset.xml`](../../config/pmd/ruleset.xml), which is PMD's `quickstart` ruleset plus the `errorprone` category.
**How to run:** `mvn pmd:pmd` writes `target/pmd.xml` and `target/reports/pmd.html`, and `mvn pmd:check` fails on any violation. Run PMD on JDK 17, the version CI uses. On newer JDKs, PMD cannot read the JDK class files and reports less.

The first run, kept in [`before/`](before/), found **30 issues** in `src/main/java`. Each one is classified below.

## Real bugs

| Rule | Where | What was wrong | Fix |
|---|---|---|---|
| PreserveStackTrace | `asset/AssetService.java` (insert catch) | Every `DataIntegrityViolationException` was reported as 409 `DUPLICATE_ASSET_VERSION`, and the cause was dropped. On PostgreSQL, metadata containing a NUL character fails the insert, so the client was told "Asset version already exists" for an asset that was never stored. Reproduced against PostgreSQL 17. | Only the `uk_assets_client_asset_version` violation maps to 409, with the cause kept. Other failures are rethrown as a logged 500. NUL in metadata gets 400 `VALIDATION_ERROR`. Tests: `AssetServiceTest.otherIntegrityFailureIsRethrownNotReportedAsDuplicate`, `AssetRepositoryTest.sameAssetVersionTwiceForOneClientViolatesUniqueConstraint`, and the NUL case in `invalidRequestGives400ValidationError`. |
| PreserveStackTrace | `asset/AssetService.java` (type parsing) | The parse error was dropped. | Kept as the cause. |

## Fixed by the owning module

These were not bugs in behaviour, but each one was fixed so that `mvn verify` could fail on any PMD finding.

| Rule | Where | Owner | Fix | Fixed in |
|---|---|---|---|---|
| PreserveStackTrace | `decision/UseDecisionController.java:188` | D | The enum parse error is kept with `initCause(ex)`. | PR #21 (`e5c6d58`) |
| MissingSerialVersionUID (6) | `common/exception/*Exception.java` | E | Each exception declares `serialVersionUID`. | PR #21 (`5a89ef7`) |
| UncommentedEmptyConstructor (2) | `lineage/DerivationEdge.java`, `lineage/EdgeConflict.java` | C | The JPA constructors say they exist only for Hibernate. | PR #21 (`e5c6d58`) |
| LooseCoupling | `lineage/DerivationServiceImpl.java` | C | The variable is a `Deque`. | PR #21 (`e5c6d58`) |
| MissingStaticMethodInNonInstantiatableClass | `lineage/LineageResponses.java` | C | The class now has a static `label` method, so the rule no longer applies. | PR #21 (`e5c6d58`) |
| UseUtilityClass | `LicenseGraphApplication.java` | E | A false positive: Spring Boot needs the class to be instantiable. Suppressed on the class. | PR #21 (`5a89ef7`) |
| UncommentedEmptyConstructor | `asset/Asset.java` | B | The JPA constructor has a comment. | PR #16 |

Riley made the C, D and E fixes in the CI pull request, because the new CI job fails on any finding.

### Found by the PostgreSQL integration tests, not by PMD

| Problem | Where | Owner | Fix |
|---|---|---|---|
| `policyId` longer than 100 characters returned 500 `INTERNAL_ERROR` on PostgreSQL | `policy/CreatePolicyRequest.java` | A | `@Size(max = 100)` gives 400 `VALIDATION_ERROR`. Fixed in PR #17. |

## Rules turned off

| Rule | Hits | Reason |
|---|---|---|
| AvoidLiteralsInIfCondition (errorprone) | 11 | The literals are the API rules themselves (`version < 1`, a cycle of length 1). Naming `1` as a constant would make the checks harder to read. |
| AvoidFieldNameMatchingMethodName (errorprone) | 3 | `code()` and `details()` in `ApiException` and `ErrorCode` are record-style accessors for fields of the same name, the same convention Java records use. |
| GuardLogStatement (quickstart) | 1 | SLF4J `{}` placeholders already defer message formatting, and the one call logs at error level, which is always on. |

## After

[`after/`](after/) is the final run, on `main` with every fix merged: **0 findings**. `mvn verify` now runs `pmd:check` and fails on any new finding, in CI and locally.
