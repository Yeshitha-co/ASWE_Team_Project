import subprocess
import sys
from datetime import datetime
from pathlib import Path

PROJECT_ROOT = Path(__file__).resolve().parents[2]
JAR = PROJECT_ROOT / "client" / "target" / "licensegraph-gate-client-2.0.0-t4-shaded.jar"
MANIFEST = Path(__file__).resolve().parent / "manifest.json"

# Replace this with Riley's deployed service URL before running.
SERVICE_URL = "https://licensegraph-3ap32tan3a-ue.a.run.app"

def run_step(title, args, expected_exit=0):
    print(f"\n{'=' * 60}\n{title}\n{'=' * 60}", flush=True)

    result = subprocess.run(
        ["java", "-jar", str(JAR), *args],
        cwd=PROJECT_ROOT,
        check=False,
    )

    if result.returncode != expected_exit:
        raise RuntimeError(
            f"{title}: expected exit code {expected_exit}, "
            f"got {result.returncode}"
        )

    print(f"Exit code verified: {result.returncode}", flush=True)


def main():
    if SERVICE_URL == "REPLACE_WITH_RILEY_PUBLIC_URL":
        sys.exit("Please set SERVICE_URL to Riley's deployed URL first.")

    if not JAR.is_file():
        sys.exit(
            "Client JAR not found. Build it with: "
            "mvn -f client/pom.xml clean package"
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
            "register", "--instance", instance,
            "--service-url", SERVICE_URL,
        ],
    )

    # 2. Load policies, assets, and derivation relationships.
    run_step(
        "2. Load demo manifest",
        ["load", "--instance", instance, str(MANIFEST)],
    )

    # 3. Expected GO: Model-B's policy allows commercial use.
    run_step(
        "3. GO scenario: commercial use of Model-B",
        [
            "gate", "--instance", instance,
            "--asset", "Load-Model-B:1",
            "--use", "commercial",
        ],
        expected_exit=0,
    )

    # 4. Expected NO-GO: Model-C's policy denies redistribution.
    run_step(
        "4. NO-GO scenario: redistribution of Model-C",
        [
            "gate", "--instance", instance,
            "--asset", "Load-Model-C:1",
            "--use", "redistribution",
        ],
        expected_exit=0,
    )

    # 5. Run the existing client report command.
    run_step(
        "5. Report for Model-C",
        [
            "report", "--instance", instance,
            "--asset", "Load-Model-C:1",
        ],
    )

    print("\nDemo command sequence completed successfully.")
    print(f"Client instance: {instance}")


if __name__ == "__main__":
    try:
        main()
    except (RuntimeError, OSError) as exc:
        sys.exit(f"\nDEMO FAILED: {exc}")
