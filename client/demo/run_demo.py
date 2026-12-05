
import json
import re
import subprocess
import sys
from datetime import datetime
from pathlib import Path

PROJECT_ROOT = Path(__file__).resolve().parents[2]
JAR = (
        PROJECT_ROOT
        / "client"
        / "target"
        / "licensegraph-gate-client-2.0.0-t4-shaded.jar"
)
MANIFEST = Path(__file__).resolve().parent / "manifest.json"

SERVICE_URL = "https://licensegraph-3ap32tan3a-ue.a.run.app"


def run_step(title, args, expected_exit=0, expected_decision=None):
    print(f"\n{'=' * 60}\n{title}\n{'=' * 60}", flush=True)

    result = subprocess.run(
        ["java", "-jar", str(JAR), *args],
        cwd=PROJECT_ROOT,
        capture_output=True,
        text=True,
        check=False,
    )

    # Display captured output so the demo remains easy to inspect.
    if result.stdout:
        print(result.stdout, end="" if result.stdout.endswith("\n") else "\n")
    if result.stderr:
        print(result.stderr, file=sys.stderr, end="" if result.stderr.endswith("\n") else "\n")

    if result.returncode != expected_exit:
        raise RuntimeError(
            f"{title}: expected exit code {expected_exit}, "
            f"got {result.returncode}"
        )

    if expected_decision is not None:
        decisions = re.findall(
            r"(?m)^Decision:\s*(GO|NO-GO)\s*$",
            result.stdout,
        )

        if len(decisions) != 1:
            raise RuntimeError(
                f"{title}: expected exactly one Decision line, "
                f"found {len(decisions)}"
            )

        actual_decision = decisions[0]

        if actual_decision != expected_decision:
            raise RuntimeError(
                f"{title}: expected decision {expected_decision}, "
                f"got {actual_decision}"
            )

        print(f"PASS: decision is {actual_decision}", flush=True)

    print(f"PASS: exit code is {result.returncode}", flush=True)
    return result


def verify_report_json(result):
    # The report command should print a JSON object. Extract the object
    # so harmless surrounding output does not prevent parsing.
    start = result.stdout.find("{")
    end = result.stdout.rfind("}")

    if start == -1 or end == -1 or end < start:
        raise RuntimeError(
            "Compliance report: output did not contain a JSON object"
        )

    try:
        report = json.loads(result.stdout[start:end + 1])
    except json.JSONDecodeError as exc:
        raise RuntimeError(
            f"Compliance report: invalid JSON output: {exc}"
        ) from exc

    if not isinstance(report, dict) or not report:
        raise RuntimeError(
            "Compliance report: expected a non-empty JSON object"
        )

    print("PASS: compliance report contains valid, non-empty JSON", flush=True)


def main():
    if SERVICE_URL == "REPLACE_WITH_RILEY_PUBLIC_URL":
        sys.exit("Please set SERVICE_URL to Riley's deployed URL first.")

    if not JAR.is_file():
        sys.exit(
            f"Client JAR not found: {JAR}\n"
            "Build the client using the IntelliJ Maven panel "
            "and the client/pom.xml package lifecycle."
        )

    if not MANIFEST.is_file():
        sys.exit(f"Demo manifest not found: {MANIFEST}")

    instance = "t4-demo-" + datetime.now().strftime("%Y%m%d-%H%M%S")

    print("LicenseGraph T4 Client Demo")
    print(f"Service URL: {SERVICE_URL}")
    print(f"Client instance: {instance}")
    print(f"Manifest: {MANIFEST}")

    # 1. Register the client and save its API key.
    run_step(
        "1. Register demo client",
        [
            "register",
            "--instance", instance,
            "--service-url", SERVICE_URL,
        ],
    )

    # 2. Load policies, assets, and derivation relationships.
    run_step(
        "2. Load demo manifest",
        ["load", "--instance", instance, str(MANIFEST)],
    )

    # 3. Verify commercial use of Model-B is explicitly GO.
    run_step(
        "3. GO scenario: commercial use of Model-B",
        [
            "gate",
            "--instance", instance,
            "--asset", "Load-Model-B:1",
            "--use", "commercial",
        ],
        expected_exit=0,
        expected_decision="GO",
    )

    # 4. Verify redistribution of Model-C is explicitly NO-GO.
    # NO-GO is a valid policy result, not a command failure.
    run_step(
        "4. NO-GO scenario: redistribution of Model-C",
        [
            "gate",
            "--instance", instance,
            "--asset", "Load-Model-C:1",
            "--use", "redistribution",
        ],
        expected_exit=0,
        expected_decision="NO-GO",
    )

    # 5. Verify that the compliance report returns valid JSON.
    report_result = run_step(
        "5. Compliance report for Model-C",
        [
            "report",
            "--instance", instance,
            "--asset", "Load-Model-C:1",
        ],
    )
    verify_report_json(report_result)

    print("\nALL DEMO CHECKS PASSED.")
    print(f"Client instance: {instance}")


if __name__ == "__main__":
    try:
        main()
    except (RuntimeError, OSError) as exc:
        sys.exit(f"\nDEMO FAILED: {exc}")
