# LicenseGraph T5 mentor drive guide

This guide is for an independent mentor-driven run. Give the mentor the shaded client JAR (or repository/build instructions), the service URL, and the canonical sample manifest. The mentor should type and run the commands themselves. The team sequence is in [T5_Team_Demo_Runbook.md](T5_Team_Demo_Runbook.md).

## Service and client
- Service URL: `https://licensegraph-3ap32tan3a-ue.a.run.app`
- JAR path from repository root: `client/target/licensegraph-gate-client-2.0.0-t4-shaded.jar`
- Java 17 required.
- Build if needed: `mvn -f client/pom.xml clean package`
- Use the repository's canonical `client/demo/manifest.json`. Do not use the old `manifest-team-laptop1.json` path in this guide. If the mentor is given the manifest outside the repository, adjust the path.
- Commands are shown in PowerShell. The Java commands also work in macOS/Linux terminals; only the `Test-Path` check is PowerShell-specific. On macOS/Linux, use `test -f client/target/licensegraph-gate-client-2.0.0-t4-shaded.jar && echo True`.

## Mentor's independent run
Run from the repository root. Use a fresh instance name to avoid conflicts with records from an earlier rehearsal.
```powershell
java -jar client/target/licensegraph-gate-client-2.0.0-t4-shaded.jar register --instance mentor-demo --service-url "https://licensegraph-3ap32tan3a-ue.a.run.app"
java -jar client/target/licensegraph-gate-client-2.0.0-t4-shaded.jar load --instance mentor-demo client/demo/manifest.json
java -jar client/target/licensegraph-gate-client-2.0.0-t4-shaded.jar gate --instance mentor-demo --asset Load-Model-B:1 --use internal
java -jar client/target/licensegraph-gate-client-2.0.0-t4-shaded.jar gate --instance mentor-demo --asset Load-Model-C:1 --use redistribution
java -jar client/target/licensegraph-gate-client-2.0.0-t4-shaded.jar gate --instance mentor-demo --asset Load-Model-C:1 --use commercial
java -jar client/target/licensegraph-gate-client-2.0.0-t4-shaded.jar report --instance mentor-demo --asset Load-Model-C:1 --include-history true
```

## Expected interpretation
- Registration saves the mentor's credentials locally.
- Manifest load registers 3 policies, 3 assets, and 2 derivations.
- Model-B internal use is expected to be `ALLOW`.
- Model-C redistribution is expected to be `DENY` because `load-license-C` sets `redistribution=false`.
- The Model-C commercial gate must run before impact analysis so the decision is available for impact comparison.
- The report should show the history/lineage/decision data the service returns. Run the gate commands before the report.

## Optional mentor-driven policy impact test
Only run after the basic scenario, and only if impact is included in the agreed demo. The commercial gate above must have run first.
```powershell
java -jar client/target/licensegraph-gate-client-2.0.0-t4-shaded.jar load --instance mentor-demo client/demo/manifest-policy-A-v2.json
java -jar client/target/licensegraph-gate-client-2.0.0-t4-shaded.jar impact --instance mentor-demo --policy load-license-A:1 --current-version 2
```
Expected: 3 affected assets (Dataset-A, Model-B, Model-C). The stored Model-C commercial decision is expected to change from DENY to ALLOW in the impact prediction. The redistribution DENY remains unchanged because policy C still prohibits redistribution. Verify this in a full cloud rehearsal before the mentor run.

## Isolation check with a second mentor instance
Register a second independent instance but do not load the manifest into it:
```powershell
java -jar client/target/licensegraph-gate-client-2.0.0-t4-shaded.jar register --instance mentor-demo-2 --service-url "https://licensegraph-3ap32tan3a-ue.a.run.app"
java -jar client/target/licensegraph-gate-client-2.0.0-t4-shaded.jar gate --instance mentor-demo-2 --asset Load-Model-C:1 --use internal
```
Expected: `404 ASSET_NOT_FOUND` if the service isolates assets by client identity.

## Troubleshooting
- Credentials/configuration not found: check the instance name and confirm registration succeeded.
- Duplicate-version conflict while loading: use a fresh instance name; do not repeatedly load the same manifest into an already seeded instance.
- `404 ASSET_NOT_FOUND` on `mentor-demo`: confirm the manifest was loaded using that same instance name.
- Service connection failure: verify the service URL and cloud deployment.
- Never share API keys or local properties files.
