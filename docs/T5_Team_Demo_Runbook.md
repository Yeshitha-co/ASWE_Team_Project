# LicenseGraph T5 team demo: runbook

**Purpose:** a rehearsable sequence for the five members. Commands below use PowerShell and should be run from the repository root. The same Java commands work on macOS/Linux terminals; the build check's `Test-Path` command is PowerShell-specific. The deployed service URL is `https://licensegraph-3ap32tan3a-ue.a.run.app` and the client JAR is `client/target/licensegraph-gate-client-2.0.0-t4-shaded.jar`.

## Before the meeting
- All five members attend and know their speaking order.
- Riley confirms the Cloud Run service is healthy and shares the URL.
- Yeshitha confirms the shaded JAR exists. If it must be rebuilt: `mvn -f client/pom.xml clean package`.
- Use the canonical `client/demo/manifest.json` for laptop 1. It is the sample manifest with the expected derivation schema. For laptop 2, use the corrected `manifest-team-laptop2.json` supplied with this guide (copy it into `client/demo/` or use its absolute path).
- Keep `manifest-policy-A-v2.json` available for the policy replacement step.
- Each member runs commands on their own machine where possible. Never show or paste API keys.
- `load` should not be repeated on an instance after the same versions have already been loaded; duplicate policy/asset versions can conflict. Use fresh instance names for rehearsal.

## 0. Build check (Yeshitha / before screen share)
```powershell
mvn -f client/pom.xml clean package
Test-Path .\client\target\licensegraph-gate-client-2.0.0-t4-shaded.jar
```
Expected: build succeeds and `Test-Path` prints `True`. `Test-Path` is PowerShell-specific; on macOS/Linux use `test -f client/target/licensegraph-gate-client-2.0.0-t4-shaded.jar && echo True`. If Maven is not in PATH, use IntelliJ's Maven panel to run `clean` then `package`.

## 1. Riley: introduction (about 30 seconds)
Riley opens with 3-4 slides: what LicenseGraph does; architecture (two client laptops -> Cloud Run -> Cloud SQL); how per-instance API keys distinguish clients and how cross-client access should return `404 ASSET_NOT_FOUND`; and the live demo flow. Then introduce each step before it runs.

Suggested wording: “The client is talking to our deployed LicenseGraph service. Each registered client gets its own API key, and the service scopes records to that client.”

## 2. Yeshitha: laptop 1, load data and show release gate
Run on laptop 1, using the repository's canonical manifest:
```powershell
java -jar client/target/licensegraph-gate-client-2.0.0-t4-shaded.jar register --instance laptop-1 --service-url "https://licensegraph-3ap32tan3a-ue.a.run.app"
java -jar client/target/licensegraph-gate-client-2.0.0-t4-shaded.jar load --instance laptop-1 client/demo/manifest.json
java -jar client/target/licensegraph-gate-client-2.0.0-t4-shaded.jar gate --instance laptop-1 --asset Load-Model-B:1 --use internal
java -jar client/target/licensegraph-gate-client-2.0.0-t4-shaded.jar gate --instance laptop-1 --asset Load-Model-C:1 --use redistribution
java -jar client/target/licensegraph-gate-client-2.0.0-t4-shaded.jar gate --instance laptop-1 --asset Load-Model-C:1 --use commercial
```
Expected:
- Registration succeeds and saves credentials locally.
- Manifest load registers 3 policies, 3 assets, and 2 derivations (8 metadata records).
- Model-B internal use: expected `ALLOW`.
- Model-C redistribution: expected `DENY`, because `load-license-C` sets `redistribution=false`.
- Model-C commercial: run this before impact analysis so the decision is recorded. The expected impact scenario is that replacing policy A v1 with v2 affects 3 assets and the stored Model-C commercial decision changes from DENY to ALLOW in the impact prediction. The redistribution DENY should remain unchanged because policy C still prohibits redistribution. Confirm these expected results during rehearsal against the deployed service.

## 3. Abhi: laptop 2, independent client and isolation
Run on a second physical machine if possible. Use the corrected `manifest-team-laptop2.json` supplied with this package (copy to `client/demo/manifest-team-laptop2.json`, or pass its full path):
```powershell
java -jar client/target/licensegraph-gate-client-2.0.0-t4-shaded.jar register --instance laptop-2 --service-url "https://licensegraph-3ap32tan3a-ue.a.run.app"
java -jar client/target/licensegraph-gate-client-2.0.0-t4-shaded.jar load --instance laptop-2 client/demo/manifest-team-laptop2.json
java -jar client/target/licensegraph-gate-client-2.0.0-t4-shaded.jar gate --instance laptop-2 --asset Laptop2-Model-Y:1 --use internal
java -jar client/target/licensegraph-gate-client-2.0.0-t4-shaded.jar gate --instance laptop-2 --asset Load-Model-C:1 --use internal
```
Expected: laptop-2 can use its own asset. Requesting `Load-Model-C:1` with laptop-2 credentials should return `404 ASSET_NOT_FOUND` if the service scopes assets to the registering client.

**Screen setup:** only two screens are driven: Yeshitha drives laptop 1; Abhi drives laptop 2. Keep both terminals visible, ideally with laptop 2 shown via remote desktop beside laptop 1. Run a `gate` command on each laptop within the same few seconds to demonstrate simultaneous use. Do not have other members take over the screen.

## 4. Progga: compliance report/history (Yeshitha runs the command)
Progga narrates while Yeshitha runs this on laptop 1:
```powershell
java -jar client/target/licensegraph-gate-client-2.0.0-t4-shaded.jar report --instance laptop-1 --asset Load-Model-C:1 --include-history true
```
Expected: show the report and the history/lineage/decision fields actually returned. Run the gate commands first so decisions exist.

## 5. Srishti: policy replacement impact (Yeshitha runs the commands)
Srishti narrates while Yeshitha runs this on laptop 1, after the original manifest and all three gate decisions:
```powershell
java -jar client/target/licensegraph-gate-client-2.0.0-t4-shaded.jar load --instance laptop-1 client/demo/manifest-policy-A-v2.json
java -jar client/target/licensegraph-gate-client-2.0.0-t4-shaded.jar impact --instance laptop-1 --policy load-license-A:1 --current-version 2
```
Expected: 3 affected assets (Dataset-A, Model-B, Model-C). The stored Model-C commercial decision should be reported as changing from DENY to ALLOW in the impact prediction; the redistribution DENY remains unchanged because `load-license-C` still prohibits redistribution. This depends on the commercial gate having run before impact. Confirm in a full cloud rehearsal.

Optional asset-withdrawal test (only if rehearsed; run after the policy replacement scenario because it changes decision validity):
```powershell
java -jar client/target/licensegraph-gate-client-2.0.0-t4-shaded.jar impact --instance laptop-1 --asset Load-Model-C:1
```
Expected: 1 affected asset (Model C); both Model-C decisions become no-longer-valid. Verify this on the deployed service before presenting.

## 6. Riley: wrap-up and mentor handoff
Riley closes and introduces the independent mentor run. The mentor should be given the client JAR (or repository/build instructions), service URL, and canonical `client/demo/manifest.json`.

## Release hygiene
- Commit the manifests and both guides to `main`, including replacing or updating the stale `docs/mentor-drive.md` in the repository.
- Tag the exact commit shown in the demo, e.g. `v2.1.0-t5`, after confirming the agreed version/tag name.
- If possible, attach the shaded JAR to the GitHub release so the mentor does not need Maven.
- Do one full cloud rehearsal with fresh instance names.
- Record the demo date/time in the submission. Never expose credentials or local properties files.
