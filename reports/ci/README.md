# CI reports for the tagged release

The files in this directory are the GitHub Actions artifact recorded in [SOURCE.md](SOURCE.md). They are not a laptop run. `pmd.html` was not in that artifact; `pmd.xml` is.

After Actions completes on the commit that will be tagged `v2.0.0-t4`:

1. Open the workflow run and download the `licensegraph-ci-reports` artifact.
2. Place these files here, keeping the tool names in the path:

```text
reports/ci/surefire-reports/
reports/ci/jacoco/
reports/ci/checkstyle-result.xml
reports/ci/checkstyle.html
reports/ci/pmd.xml
reports/ci/pmd.html
```

3. The artifact must contain `pmd.xml`. `mvn verify` runs PMD and fails under 80% branch coverage. Do not tag a run that skipped either gate.
4. Commit the reports in their own commit on `main` before the tag. The JaCoCo branch ratio in the committed report must be at least 80 percent. The gate in `pom.xml` is 0.80.
