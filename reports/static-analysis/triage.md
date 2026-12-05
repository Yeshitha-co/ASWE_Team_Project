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

## To fix by the owning module

| Rule | Where | Owner | Why it matters |
|---|---|---|---|
| PreserveStackTrace | `decision/UseDecisionController.java:188` | D | The enum parse error is dropped. Keep it with `initCause(ex)`. |
| MissingSerialVersionUID (6) | `common/exception/*Exception.java` | E | Exceptions are `Serializable`. Without an explicit `serialVersionUID`, any change to the class breaks deserialization. |
| UncommentedEmptyConstructor (2) | `lineage/DerivationEdge.java:81`, `lineage/EdgeConflict.java:36` | C | The JPA no-arg constructors need a comment saying they exist only for Hibernate. |
| LooseCoupling | `lineage/DerivationServiceImpl.java:184` | C | Declare `Deque<AssetRef>` (or `List`) rather than `LinkedList`. |
| MissingStaticMethodInNonInstantiatableClass | `lineage/LineageResponses.java:15` | C | A false positive: the class only groups nested records. Suppress it on the class with a comment. |
| UseUtilityClass | `LicenseGraphApplication.java:13` | E | A false positive: Spring Boot needs the application class to be instantiable. Suppress it on the class with a comment. |
| UncommentedEmptyConstructor | `asset/Asset.java:65` | B | Fixed. |

### Found by the PostgreSQL integration tests, not by PMD

| Problem | Where | Owner | Details |
|---|---|---|---|
| `policyId` longer than 100 characters returns 500 `INTERNAL_ERROR` on PostgreSQL | `policy/CreatePolicyRequest.java` | A | The column is `varchar(100)`, but the request only checks the pattern, not the length. Add `@Size(max = 100)` so the client gets 400 `VALIDATION_ERROR`. |

## Rules turned off

| Rule | Hits | Reason |
|---|---|---|
| AvoidLiteralsInIfCondition (errorprone) | 11 | The literals are the API rules themselves (`version < 1`, a cycle of length 1). Naming `1` as a constant would make the checks harder to read. |
| AvoidFieldNameMatchingMethodName (errorprone) | 3 | `code()` and `details()` in `ApiException` and `ErrorCode` are record-style accessors for fields of the same name, the same convention Java records use. |
| GuardLogStatement (quickstart) | 1 | SLF4J `{}` placeholders already defer message formatting, and the one call logs at error level, which is always on. |

## After

[`after/`](after/) is the run with the triaged ruleset after the Module B fix. The `AssetService` bug is gone, and the 12 remaining issues are the "to fix by the owning module" rows above. The report will be regenerated once those fixes are merged.
