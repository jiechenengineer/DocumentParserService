# Deployment and rollback runbook

## Status and prerequisites

Production is NO-GO. The local image and disposable environment were exercised as recorded in the [execution report](execution.md). A production deployment, capacity certification, disaster recovery exercise on production infrastructure, and independent approval have not occurred.

Use an approved release image identified by digest, a separately managed PostgreSQL database and shared diagnostic storage. All API replicas must use the same database and diagnostic store. Preserve the prior image reference and a consistent database and diagnostic-store backup before a change. Record the release owner, image digest, configuration, backup identifiers and rollback decision in the change record. Obtain the mandatory release approvals before deploying.

## Build and local validation

From the Phase 1.24 checkout, with Java 21 and Docker available

```bash
java -version
mvn -version
export PARSER_BASE_URL=http://127.0.0.1:8080
export PARSER_DIAGNOSTICS_DIR="$PWD/diagnostics"
mvn -B -Pevaluation verify
docker build --build-arg APP_VERSION=phase-1.24 \
  --build-arg GIT_COMMIT="$(git rev-parse HEAD)" -t document-parser-phase124:verification .
docker image inspect document-parser-phase124:verification --format '{{.Id}}'
```

The evaluation requires a running API, Docling and Ollama. Set `PARSER_BASE_URL` and `PARSER_DIAGNOSTICS_DIR` to the same stack and shared store. The local verification procedure is in [execution.md](execution.md). The Compose base file can start local dependencies. The default macOS override uses host Ollama. Do not use a worktree tag as a production release identifier.

## Controlled rollout

Use the environment's approved deployment configuration and preloaded image. The following is the local Compose form for an already provisioned stack. Supply the actual approved digest and database password through the environment.

```bash
export PARSER_IMAGE='your-registry/document-parser@sha256:approved-digest'
docker compose -f compose.yml -f compose.release.yml config --quiet
docker image inspect "$PARSER_IMAGE" >/dev/null
docker compose -f compose.yml -f compose.release.yml up -d --no-build --no-deps --force-recreate api
docker compose -f compose.yml -f compose.release.yml ps
curl -fsS http://127.0.0.1:8080/actuator/health
curl -fsS -F 'file=@starter-pack/pdf/bank_04.pdf' \
  http://127.0.0.1:8080/api/v1/documents/parse
```

The health endpoint confirms process health only. Confirm the smoke response has the expected document type, a new document ID, expected build metadata and a persisted review record. Verify the running deployment points at the intended database and storage. Check a known paystub and a should-fail fixture as well. Do not enable acceptance based on a successful HTTP response alone. Stop rollout on unexpected output or unavailable dependencies.

## Monitoring and recovery

Log events named `document_processing` contain status, elapsed milliseconds and process-local cumulative completed, rejected and unavailable counts. Aggregate them across replicas and alert on rising unavailable/rejected rates and latency relative to the approved service objectives. These counters reset at restart. Monitor database availability, storage capacity, dependency health, and review failures separately. Avoid copying document content into operational reports.

For an outage, pause incoming work, preserve logs and check dependencies and the last deployment. After recovery, retry a disposable request and confirm the review state is durable. The local rehearsal exercised transaction rollback on a controlled write failure, retry, database restart and application restart. It did not test a production failover or recovery time objective.

## Rollback

1. Pause incoming writes and capture the current image and database state.
2. Select the previously approved image digest, check that it is available locally, and confirm it is compatible with the current database and stored diagnostics.
3. Recreate only the API with the previous image.

```bash
export PARSER_IMAGE='your-registry/document-parser@sha256:previous-approved-digest'
docker image inspect "$PARSER_IMAGE" >/dev/null
docker compose -f compose.yml -f compose.release.yml up -d --no-build --no-deps --force-recreate api
curl -fsS http://127.0.0.1:8080/actuator/health
```

4. Verify a saved review, idempotent replay and a fresh parse before resuming writes. The local binary rollback rehearsal checked the previous build reading and updating a review created by the new build, and the new build reading that update.
5. If storage restoration is necessary, restore the consistent backup into an isolated environment first. Reconcile writes after the backup before replacing live data. Retain the incident record and verify recovery against the deployment's own recovery objectives.

For a local stop, use `docker compose stop`. Avoid removing volumes during rollback.
