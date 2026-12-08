# Provenance

These reports are the `licensegraph-ci-reports` artifact from GitHub Actions.

- Run: https://github.com/Yeshitha-co/ASWE_Team_Project/actions/runs/47975499133
- Source commit: `8fe1af1e749406c44a1414eba087ba36fffbade9`
- Event: push to `main` after merging pull request 26
- Measured from the artifact: 377 tests, 0 failures, 0 errors, 0 skipped
- JaCoCo branches: 289 covered, 28 missed, 91.17%
- Checkstyle `checkstyle-result.xml`: 0 errors across 153 files
- PMD `pmd.xml`: 0 violations, plus one suppressed `UseUtilityClass` finding on `LicenseGraphApplication`
- PostgreSQL tests that ran: `AssetPersistenceRestartTest` (2), `PostgresSchemaIntegrationTest` (15), `PostgresRestartApiIntegrationTest` (2), none skipped

This commit adds those files. It is not the commit that produced them. The Actions artifact contains `pmd.xml` and does not contain `pmd.html`. `checkstyle.html` links to Maven site CSS that was not in the artifact.
