# Mentor drive guide

The public service URL is `https://licensegraph-3ap32tan3a-ue.a.run.app`. The revision running on December 3 serves the T2 API. Impact analysis and the compliance report are in the repository and in the Postman collection. They return 404 from that revision until the service is redeployed from a commit that contains them.

The mentor does not need a Google account to call the API. GCP project access is optional and separate.

## Call the service

1. Open the public URL from [deploy.md](deploy.md). A browser GET of the site root returns 401 JSON. That is the API-key filter, and it means the process is up.
2. Register a new instance. This is the only route that does not need a key:

The public service URL is `https://licensegraph-3ap32tan3a-ue.a.run.app`.

```bash
export SERVICE_URL=https://licensegraph-3ap32tan3a-ue.a.run.app
curl -sS -X POST "$SERVICE_URL/api/clients"
```

The response contains `clientId` and `apiKey`. Save `apiKey`. It is not shown again. Do not send it to the team chat if the session is recorded.

3. Send `X-API-Key: <apiKey>` on every later request. A wrong key is `401 INVALID_API_KEY`. Another client's data is `404`, not `403`.

The same calls are in [the Postman collection](postman/LicenseGraph.postman_collection.json). Import it, set `serviceUrl`, run `Register client`, and the test script stores `apiKey` for the other requests.

## Client program

The client lives on Yeshitha's branch `t4/module-a-client` until that pull request is merged. After it is on `main`:

```bash
mvn -f client/pom.xml -B package -DskipTests
java -jar client/target/licensegraph-gate-client-2.0.0-t4-shaded.jar \
  register --instance mentor --service-url "$SERVICE_URL"
java -jar client/target/licensegraph-gate-client-2.0.0-t4-shaded.jar \
  load --instance mentor client/demo/manifest.json
java -jar client/target/licensegraph-gate-client-2.0.0-t4-shaded.jar \
  gate --instance mentor --asset model-C:1 --use commercial
```

Each `--instance` name gets its own key file under `~/.licensegraph-gate/`. Two laptops register two instances. They do not share keys or records.

`impact` and the compliance `report` command are not in that client build yet. Use Postman for `POST /api/impact-analyses` and `GET /api/assets/{assetId}/versions/{version}/compliance-report`. Those routes are in the server repository. The December 3 Cloud Run revision does not serve them yet.

## Optional GCP access

If the mentor wants to see the project, a teammate with owner rights grants `roles/run.viewer` and `roles/cloudsql.viewer` on `PROJECT_ID`. Do not grant editor, secret accessor, or a downloaded service-account key. The mentor does not need that access to register a client or run the demo.
