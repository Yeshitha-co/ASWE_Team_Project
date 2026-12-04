# Deploy LicenseGraph on GCP

Module E tasks E10 and E11. The service runs on Cloud Run. PostgreSQL is Cloud SQL. The container listens on the `PORT` value Cloud Run injects. The `postgres` profile reads `DB_URL`, `DB_USER`, and `DB_PASSWORD`. Those values are never committed.

Application authentication stays on. Cloud Run is public so a client can call `POST /api/clients` without a Google login. Every other route still requires `X-API-Key`.

This file is the procedure. The URL below was checked with live Cloud Run requests.

**Public service URL:** https://licensegraph-3ap32tan3a-ue.a.run.app

Verified on December 3, 2026 from Cloud Run, not from localhost. `POST /api/clients` returned 201. A request with no key returned 401 `MISSING_API_KEY`. A wrong key returned 401 `INVALID_API_KEY`. A second registered client received 404 `POLICY_NOT_FOUND` for the first client's `license-A`. After Cloud Run revision `licensegraph-00003-qr4` replaced the process, that policy was still 200 with `commercialUse` false, so the row is in Cloud SQL.

The revision serving on December 3, 2026 was built before Operations 5 and 6 were merged. It serves the T2 API: clients, policies, assets, derivations, and use decisions. Both operations are on `main` at `d2902e6` (pull requests 18 and 19). They are not in that running image until the next redeploy of this service. Redeploy keeps the same URL and the same Cloud SQL database.

The same service also answers at `https://licensegraph-783926679675.us-east1.run.app`.

Project `licensegraph-aswe-2026` is billed only to education account `011C5A-9C9CD0-5F85BD`. Cloud SQL `licensegraph-pg` is PostgreSQL 17, Enterprise edition, `db-f1-micro`, zonal, 10 GB SSD, storage auto-increase off, public IP on, authorized networks empty. The `postgres` administrator password and the `licensegraph` application password are different. Only the application password is mounted on Cloud Run, as secret `licensegraph-db-password`. The administrator password is secret `licensegraph-db-admin-password` and is not an environment variable. Cloud Run service `licensegraph` in `us-east1` has minimum instances 0 and maximum instances 2. A budget named "LicenseGraph 10 USD" alerts the billing admins at 50%, 90%, and 100% of $10 for this project only.

The JDBC shape comes from Google's Cloud Run Java guidance: [Connect from Cloud Run](https://cloud.google.com/sql/docs/postgres/connect-run) and the [Cloud SQL JDBC Socket Factory](https://github.com/GoogleCloudPlatform/cloud-sql-jdbc-socket-factory/blob/main/docs/jdbc.md). Java uses `com.google.cloud.sql:postgres-socket-factory` 1.31.0. The driver on the classpath is PostgreSQL JDBC 42.7.5, which has no `unixSocketPath` property. Do not put a Unix-socket path in `DB_URL`.

A local URL does not use the connector:

```text
jdbc:postgresql://localhost:5432/licensegraph
```

## Before you create anything

These commands create billable resources and change IAM. Do not run them until the account owner approves the project and the spend.

Expected cost while the resources stay up:

- Cloud SQL `db-f1-micro` is billed for as long as the instance is runnable, including when Cloud Run is idle. This is the main cost.
- Cloud Run charges for request CPU. The free tier often covers a class demo. Minimum instances stay at zero.
- Cloud Build and Artifact Registry add a small charge for the image.
- A private-IP-only instance also needs a VPC and, for Cloud Run, Direct VPC egress or a Serverless VPC Access connector. That is an extra network charge. The connector cannot create that path by itself.

Checked on December 3, 2026 as `yt2900@columbia.edu`. The deployment above is the one that was approved. Do not point this service at another billing account or another project.

Use only this account for LicenseGraph:

| Field | Value |
| --- | --- |
| Name | Billing Account for Education |
| Id | `011C5A-9C9CD0-5F85BD` |
| Open | yes |
| Organization | `columbia.edu` |
| Role of `yt2900@columbia.edu` | `roles/billing.admin` |
| Projects linked for LicenseGraph | `licensegraph-aswe-2026` only |

`gcloud billing accounts describe` does not return the remaining coupon balance. The dollar amount is visible in the Cloud Billing console for this account. Do not guess it.

Do not use `01155A-0DDFBD-D7045F` ("My Billing Account", closed), `014ABB-6CC705-69C31E` (`ecbm4040-ta`), or `0131B2-B61DBD-77BD18` (`research-267223`). Do not deploy into `backgammon-game1`, `ecbm4040-ta`, `research-267223`, or `vivid-case-482100-m2`.

After approval, create `licensegraph-aswe-2026` in `us-east1` and link only the education account:

```bash
gcloud projects create licensegraph-aswe-2026 --name="LicenseGraph ASWE"
gcloud config set project licensegraph-aswe-2026
gcloud billing projects link licensegraph-aswe-2026 \
  --billing-account=011C5A-9C9CD0-5F85BD
```

Linking that account is what pays for Cloud SQL. The commands below are the ones that were run. Passwords were generated in the shell and stored only in Secret Manager. They are not in Git. Strip trailing newlines before writing a secret: `openssl rand -base64 24 | tr -d '\n'`. A newline in `DB_PASSWORD` makes PostgreSQL reject the application user.

## 1. Select the project

Install the [Google Cloud CLI](https://cloud.google.com/sdk/docs/install), then:

```bash
gcloud auth login
gcloud auth application-default login
gcloud projects list
gcloud config set project PROJECT_ID
gcloud config get-value project
gcloud billing projects describe PROJECT_ID
```

Stop if this is not the billed project the team agreed to use.

## 2. Enable APIs

```bash
gcloud services enable \
  run.googleapis.com \
  sqladmin.googleapis.com \
  secretmanager.googleapis.com \
  artifactregistry.googleapis.com \
  cloudbuild.googleapis.com
```

The Java connector calls the Cloud SQL Admin API (`sqladmin.googleapis.com`).

## 3. Choose a network path

Use one of these. Do not mix them.

### A. Public IP and the Java connector

This is the path that works without a VPC. Cloud SQL gets a public IP. Leave authorized networks empty, so the internet cannot open port 5432. The connector reaches the instance through the Cloud SQL Admin API and that public address. Google's Java page says to skip `--add-cloudsql-instances`, because the connector does the connection itself.

Create the instance:

```bash
export REGION=us-east1
admin_pw="$(openssl rand -base64 24 | tr -d '\n')"
app_pw="$(openssl rand -base64 24 | tr -d '\n')"

gcloud sql instances create licensegraph-pg \
  --project=licensegraph-aswe-2026 \
  --database-version=POSTGRES_17 \
  --edition=enterprise \
  --tier=db-f1-micro \
  --region="$REGION" \
  --availability-type=zonal \
  --storage-size=10GB \
  --storage-type=SSD \
  --no-storage-auto-increase \
  --root-password="$admin_pw"

gcloud sql databases create licensegraph --instance=licensegraph-pg
gcloud sql users create licensegraph \
  --instance=licensegraph-pg \
  --password="$app_pw"
```

Do not pass `--authorized-networks`. The instance has a public IP and an empty authorized-network list, so the internet cannot open port 5432. The Java connector still connects. `--edition=enterprise` with `--tier=db-f1-micro` is the small shared-core shape. Do not switch to Enterprise Plus or a larger tier without a new approval.

Confirm the public IP exists and authorized networks are empty:

```bash
gcloud sql instances describe licensegraph-pg \
  --format='yaml(ipAddresses,settings.ipConfiguration)'
```

The Cloud Run URL for this path does not set `ipTypes`. The connector default is `PUBLIC,PRIVATE`.

### B. Private IP only

Use this only when the instance has no public IP. The connector does not create a route. Cloud Run must share the instance's VPC.

1. Enable `servicenetworking.googleapis.com` and allocate a private-services range for the VPC. Google's "Configure private IP" page is the source for that one-time network setup.
2. Create the instance with `--network=projects/PROJECT_ID/global/networks/NETWORK` and `--no-assign-ip`.
3. Deploy Cloud Run with Direct VPC egress onto that same network:

```bash
gcloud run deploy licensegraph \
  --source . \
  --region "$REGION" \
  --network=NETWORK \
  --subnet=SUBNET \
  --vpc-egress=private-ranges-only
```

4. Add `ipTypes=PRIVATE` to the JDBC URL below. Without that flag the connector looks for a public IP and the private-only instance will not connect. Without the VPC flags, Cloud Run has no path to the private address.

Do not deploy a private-only instance with the public-IP URL.

## 4. Store the password in Secret Manager

The password is the only database secret on Cloud Run. The JDBC URL names the instance and contains no password. `DB_USER` is not a secret. The administrator password is a second secret and is not mounted on the service.

```bash
printf '%s' "$app_pw" | gcloud secrets create licensegraph-db-password --data-file=-
printf '%s' "$admin_pw" | gcloud secrets create licensegraph-db-admin-password --data-file=-
unset app_pw admin_pw

export PROJECT_ID="$(gcloud config get-value project)"
export INSTANCE="${PROJECT_ID}:${REGION}:licensegraph-pg"
export DB_URL="jdbc:postgresql:///licensegraph?cloudSqlInstance=${INSTANCE}&socketFactory=com.google.cloud.sql.postgres.SocketFactory&cloudSqlRefreshStrategy=lazy"
```

For path B, append `&ipTypes=PRIVATE` to `DB_URL` before deploying.

`cloudSqlRefreshStrategy=lazy` is Google's serverless setting. It avoids a background refresh that would hold Cloud Run CPU.

Create a runtime service account and grant only the two roles this service needs. This is an IAM change. Review it before running it.

```bash
gcloud iam service-accounts create licensegraph-run \
  --display-name="LicenseGraph Cloud Run"

export RUN_SA="licensegraph-run@${PROJECT_ID}.iam.gserviceaccount.com"

gcloud projects add-iam-policy-binding "$PROJECT_ID" \
  --member="serviceAccount:${RUN_SA}" \
  --role="roles/cloudsql.client"

gcloud secrets add-iam-policy-binding licensegraph-db-password \
  --member="serviceAccount:${RUN_SA}" \
  --role="roles/secretmanager.secretAccessor"
```

`roles/cloudsql.client` lets the connector call the Cloud SQL Admin API. It does not grant Cloud Run admin. Do not download a key file for this account. Cloud Run uses the attached service account.

## 5. Build and deploy

From the repository root, on a commit that contains the `Dockerfile`:

```bash
gcloud run deploy licensegraph \
  --project=licensegraph-aswe-2026 \
  --source . \
  --region "$REGION" \
  --service-account "$RUN_SA" \
  --set-env-vars "^@^SPRING_PROFILES_ACTIVE=postgres@DB_USER=licensegraph@DB_URL=${DB_URL}" \
  --set-secrets DB_PASSWORD=licensegraph-db-password:latest \
  --allow-unauthenticated \
  --memory 512Mi \
  --timeout 60 \
  --min-instances 0 \
  --max-instances 2
```

Path B adds `--network`, `--subnet`, and `--vpc-egress=private-ranges-only` to that command, and the URL includes `ipTypes=PRIVATE`.

`--allow-unauthenticated` only disables the Cloud Run IAM check. It does not disable `X-API-Key`.

`--source .` builds the `Dockerfile` with Cloud Build. The runtime jar is `licensegraph-0.1.0-SNAPSHOT.jar`. Hibernate `ddl-auto: update` creates missing tables and keeps rows across a new revision.

Do not pass `--add-cloudsql-instances` for this Java connector. Google's Java instructions skip that flag. Adding it mounts a Unix socket this JDBC driver does not use.

Copy the URL:

```bash
gcloud run services describe licensegraph \
  --region "$REGION" \
  --format='value(status.url)'
```

Write it into the **Public service URL** line above and into the README only after the next section passes.

## 6. Verify the public URL

A local `localhost` response is not this check.

```bash
export SERVICE_URL="https://licensegraph-xxxxx.REGION.run.app"

curl -sS -D - -o /tmp/lg-client.json -X POST "$SERVICE_URL/api/clients"
```

Expect `201` and JSON with `clientId` and `apiKey`. Do not commit that body.

```bash
export API_KEY="$(python3 -c 'import json; print(json.load(open("/tmp/lg-client.json"))["apiKey"])')"

curl -sS -D - -o /dev/null -X POST "$SERVICE_URL/api/policies" \
  -H "Content-Type: application/json" \
  -H "X-API-Key: $API_KEY" \
  -d '{"policyId":"license-A","version":1,"commercialUse":false,"redistribution":true,"derivatives":false,"aiTraining":true,"attributionRequired":true,"shareAlike":false}'

curl -sS -D - "$SERVICE_URL/api/policies/license-A/versions/1" -H "X-API-Key: $API_KEY"
curl -sS -D - "$SERVICE_URL/api/policies/license-A/versions/1"
```

The keyed read is `200`. The read without a key is `401` and `MISSING_API_KEY`.

```bash
curl -sS -X POST "$SERVICE_URL/api/clients" -o /tmp/lg-client-b.json
export API_KEY_B="$(python3 -c 'import json; print(json.load(open("/tmp/lg-client-b.json"))["apiKey"])')"
curl -sS "$SERVICE_URL/api/policies/license-A/versions/1" -H "X-API-Key: $API_KEY_B"
```

Expect `404` and `POLICY_NOT_FOUND`.

Redeploy without deleting the database, then repeat the keyed read. It should still be `200`.

```bash
gcloud run services update licensegraph --region "$REGION" --update-env-vars REDEPLOY_CHECK=1
curl -sS -D - "$SERVICE_URL/api/policies/license-A/versions/1" -H "X-API-Key: $API_KEY"
```

Delete the two temp JSON files and `unset API_KEY API_KEY_B`.

## 7. Redeploy after code changes

```bash
gcloud run deploy licensegraph --source . --region "$REGION"
```

A later deploy keeps the service account, secrets, and environment variables already on the service. The command to repeat is the same `gcloud run deploy` in section 5. It builds a new revision and sends 100 percent of traffic there. Data stays in Cloud SQL.

The revision serving on December 3, 2026 is `licensegraph-00003-qr4`.

## Rollback

Cloud Run rollback changes the revision that receives traffic. It does not restore an older database.

```bash
gcloud run revisions list --service=licensegraph --region=us-east1
gcloud run services update-traffic licensegraph \
  --region=us-east1 \
  --to-revisions=REVISION_NAME=100
```

Replace `REVISION_NAME` with a revision from that list, for example `licensegraph-00002-49g`. Do not delete Cloud SQL to roll back the application.

## Billing

The budget `02820466-653d-4362-a614-1c2e6054bb60` ("LicenseGraph 10 USD") covers only project `licensegraph-aswe-2026`. Billing admins are emailed at 50, 90, and 100 percent of $10. Credits are included in the spend calculation unless the budget is edited.

```bash
gcloud billing budgets describe 02820466-653d-4362-a614-1c2e6054bb60 \
  --billing-account=011C5A-9C9CD0-5F85BD \
  --billing-project=licensegraph-aswe-2026
```

The console page is [the education billing account](https://console.cloud.google.com/billing/011C5A-9C9CD0-5F85BD). Cloud SQL is the charge that continues while the instance is runnable. Cloud Run with minimum instances 0 does not charge while it is idle.

## 8. Troubleshooting

| Symptom | What to check |
| --- | --- |
| Container failed to listen on PORT | `application.yml` sets `server.port` from `PORT`. The image entrypoint is the Spring Boot jar. |
| `socketFactory` class is missing | The image was built without `postgres-socket-factory` 1.31.0. Rebuild from this `Dockerfile`. |
| Password authentication failed | `DB_USER` is `licensegraph`. `DB_PASSWORD` is the secret, not an empty value. |
| Connection to localhost:5432 inside Cloud Run | `DB_URL` must be the connector URL, not the local URL. |
| Private IP timeout | Path B needs Direct VPC egress on the instance VPC and `ipTypes=PRIVATE`. |
| Public IP timeout | The instance must have a public IP. Authorized networks can stay empty. |
| 403 HTML from Google | Cloud Run IAM blocked the caller. The demo uses `--allow-unauthenticated`. |
| 401 JSON `MISSING_API_KEY` | The service is up. Register, then send `X-API-Key`. |
| Secret access denied | `licensegraph-run` needs `roles/secretmanager.secretAccessor` on `licensegraph-db-password`. |
| Cloud SQL permission denied | The same account needs `roles/cloudsql.client` on the project. |

Logs:

```bash
gcloud run services logs read licensegraph --region "$REGION" --limit 50
```

Do not copy a connection string or password from the logs into the repository.

## 9. Stop spending money after the demo

Delete the Cloud Run service first. Then delete the database if the demo data is no longer needed. Deleting the instance stops both the compute charge and the disk charge. Do not delete the education billing account, and do not change `backgammon-game1`, `ecbm4040-ta`, `research-267223`, or `vivid-case-482100-m2`.

```bash
gcloud run services delete licensegraph --region=us-east1 --project=licensegraph-aswe-2026

# Stops compute charges. Disk is still billed. Data remains.
gcloud sql instances patch licensegraph-pg \
  --project=licensegraph-aswe-2026 \
  --activation-policy=NEVER

# Deletes the database and its data.
gcloud sql instances delete licensegraph-pg --project=licensegraph-aswe-2026
```

To start a stopped instance again:

```bash
gcloud sql instances patch licensegraph-pg --activation-policy=ALWAYS
```

Delete the secret only after the instance is gone:

```bash
gcloud secrets delete licensegraph-db-password
```

## Local image check

This does not produce a public URL. Set the database password before Compose starts.

```bash
export DB_USER=licensegraph
export DB_PASSWORD=choose-a-password
docker compose up -d
docker build -t licensegraph:local .
docker run --rm -p 8080:8080 \
  -e PORT=8080 \
  -e SPRING_PROFILES_ACTIVE=postgres \
  -e DB_URL=jdbc:postgresql://host.docker.internal:5432/licensegraph \
  -e DB_USER \
  -e DB_PASSWORD \
  licensegraph:local
```

The local `DB_URL` has no `socketFactory`. `host.docker.internal` is how Docker Desktop on macOS reaches Postgres on the host. Use a local password, not the Cloud SQL password.

In another shell:

```bash
curl -sS -D - -X POST http://localhost:8080/api/clients
```

Expect `201`.
