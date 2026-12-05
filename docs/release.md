# Release tags

Do not create either tag until the reviewed Module E pull request is merged to `main`, GitHub Actions is green on that commit, and the Cloud Run URL in [deploy.md](deploy.md) has been checked with `curl`.

## v2.0.0-t4

Due before December 7, 2026, 11:59 PM ET. The tag points at the tested commit on `main`, and it must be newer than `v1.0.0-t2`.

1. Confirm `git status` is clean and `HEAD` is the merge commit on `main`.
2. Confirm the Actions run for that commit uploaded `licensegraph-ci-reports`, PMD ran, and JaCoCo's 80% check passed.
3. Copy those artifacts into `reports/ci/` using [reports/ci/README.md](../reports/ci/README.md), commit that evidence, and merge it.
4. Tag the evidence commit:

```bash
git checkout main
git pull
git tag -a v2.0.0-t4 -m "LicenseGraph T4 release"
git push origin v2.0.0-t4
```

Pushing the tag needs an explicit decision. Do not force-move the tag after it is published. If the release commit is wrong, cut a new tag.

## T5

The demo tag is separate, for example `v2.1.0-t5`, and it is created after the December 11 demo on the files that were actually shown. It is not part of the December 7 tag.
