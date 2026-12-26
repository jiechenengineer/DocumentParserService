# DocumentParserService

DocumentParserService is a Java 21 and Spring Boot prototype that extracts
structured information from one bank statement or paystub PDF per request. It
returns source evidence and a next action so an operator can review uncertain
results.

> **Prototype:** do not use this service to make eligibility, lending, fraud,
> or authenticity decisions. HTTP 200 means processing completed; it does not
> mean the values are approved. The current development corpus routes every
> document to `HUMAN_REVIEW`.

## What it does

- Converts PDF text and tables with Docling; uses local page OCR when enabled.
- Uses Ollama to propose scalar fields; deterministic Java code discovers and
  validates collection rows.
- Checks field proposals against source IDs, labels, page/layout evidence and
  numeric corroboration before returning values.
- Keeps ambiguous, conflicting or unreadable values null and reviewable.
- Extracts bank transactions and selected paystub earnings/deduction rows.
- Records review decisions separately from the original machine result.

Supported document types are `BANK_STATEMENT` and `PAYSTUB`. Input must be a
PDF, at most 100 pages and 20 MB with the default settings. The application
does not offer a review UI.

## Requirements

- Java 21 and Maven 3.9 or newer for the Java build and tests.
- Docker Desktop or OrbStack with a reachable Docker daemon for the simple
  full-stack run.
- About 1 GB for the default `qwen2.5:1.5b` Ollama model, plus the Docling and
  application images. The initial startup downloads these when not cached.

Check the Java selected by both tools:

```bash
java -version
mvn -version
```

Both must report Java 21. On Apple Silicon with Homebrew:

```bash
export JAVA_HOME=/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home
export PATH="$JAVA_HOME/bin:$PATH"
```

## Start on macOS

This setup runs Java and Ollama on the host and uses Docker for PostgreSQL and
Docling. It avoids the CPU-only Ollama container and uses the native Mac model
runtime.

1. Install and start Ollama and Tesseract, then pull the default model:

   ```bash
   brew install ollama tesseract
   brew services start ollama
   ollama pull qwen2.5:1.5b
   ```

2. Create a local database password file. `.env` is ignored by Git:

   ```bash
   printf 'REVIEW_DB_PASSWORD=%s\n' "$(openssl rand -hex 24)" > .env
   ```

3. Start PostgreSQL and Docling:

   ```bash
   docker compose up -d review-db docling
   docker compose ps
   ```

4. In a terminal that stays open while the API runs, configure the host
   dependencies, build, and start the application:

   ```bash
   set -a
   source .env
   set +a
   export DOCLING_URL=http://127.0.0.1:5001
   export OLLAMA_URL=http://127.0.0.1:11434
   export OLLAMA_MODEL=qwen2.5:1.5b
   export REVIEW_JDBC_PASSWORD="$REVIEW_DB_PASSWORD"
   export PARSER_OCR_EXECUTABLE=tesseract
   export SERVER_ADDRESS=127.0.0.1
   mvn -B package
   java -jar target/document-parser-1.0.0.jar
   ```

5. In another terminal, check health and submit a sample document as shown
   below. Stop the application with Ctrl+C, then stop its dependencies with
   `docker compose down`. Stopping containers preserves the database volume.

## Start the all-container stack

The base Compose file runs the API, PostgreSQL, Docling and Ollama containers.
This keeps the model runtime in the container stack; first startup downloads
the images and model. Java and Maven are not needed on the host for this option.

```bash
printf 'REVIEW_DB_PASSWORD=%s\n' "$(openssl rand -hex 24)" > .env
docker compose -f compose.yml up -d --build api
docker compose -f compose.yml ps
docker compose -f compose.yml logs -f api docling ollama
```

The API is on `127.0.0.1:8080`. The health endpoint does not verify the full
Docling and Ollama processing path; the sample parse requests below do. Stop with
`docker compose -f compose.yml down`. To also remove local review history and
the downloaded model, use `docker compose -f compose.yml down -v`. Keep `.env`
private.

## Try the API

Submit a bank statement or paystub. The optional `documentType` helps select
the expected schema but does not override contradictory document evidence.

```bash
curl -i -F 'file=@starter-pack/pdf/bank_04.pdf' \
  -F 'documentType=BANK_STATEMENT' \
  http://127.0.0.1:8080/api/v1/documents/parse

curl -i -F 'file=@starter-pack/pdf/paystub_04.pdf' \
  -F 'documentType=PAYSTUB' \
  http://127.0.0.1:8080/api/v1/documents/parse
```

A successful response contains `documentId`, `documentType`,
`extractedDocument`, `trustAssessment`, `decision` and `processingMetadata`.
Check each field's status and evidence. A null value with `MISSING`,
`UNSUPPORTED` or `UNREADABLE` was not verified.

```bash
curl -i -F 'file=@README.md' http://127.0.0.1:8080/api/v1/documents/parse
curl -fsS http://127.0.0.1:8080/openapi.yaml
```

The first example should return HTTP 415. More response and review examples
are in [API examples](docs/api-examples.md); the contract is
[`openapi.yaml`](src/main/resources/static/openapi.yaml).

## Build and test

Run from this checkout with Java 21:

```bash
mvn -B test
```

This compiles the application and runs offline unit tests. The Maven test
configuration uses headless AWT for PDF rendering. Two tests that need a
separately configured native OCR executable are skipped when
`PARSER_OCR_EXECUTABLE` is unset. The container image includes Tesseract and
the end-to-end evaluation exercises the running service's OCR behavior.

To run the three live API integration checks, start the stack first:

```bash
mvn -B -Pintegration verify
```

To run the full 12-document development evaluation (also starts the Maven
unit-test phase), keep the API, Docling and Ollama services running:

```bash
mvn -B -Pevaluation verify
cat target/evaluation-report.json
```

`PARSER_BASE_URL` can point Maven tests at another local API URL. The
evaluation report keeps the same 104-field denominator and includes
classification, field status, evidence-reference and should-fail outcomes.
See [test coverage and latest verification](docs/test-cases.md) and the
[Phase 1.25 execution record](docs/evaluations/phase-1.25/execution.md).

## Configuration

The application defaults are in
[`application.yml`](src/main/resources/application.yml). Compose settings can
be supplied in the ignored `.env` file.

| Setting | Default | Purpose |
| --- | --- | --- |
| `OLLAMA_MODEL` | `qwen2.5:1.5b` | Ollama model name; pull it before use. |
| `OLLAMA_URL` | `http://localhost:11434` in a direct Java run | Ollama server URL. Compose sets its own URL. |
| `OLLAMA_TIMEOUT_SECONDS` | `600` | Model request timeout. |
| `DOCLING_URL` | `http://localhost:5001` in a direct Java run | Docling service URL. |
| `PARSER_DIAGNOSTICS_DIR` | `./diagnostics` | Directory for source PDFs and detailed diagnostic snapshots. |
| `REVIEW_JDBC_URL` | `jdbc:postgresql://localhost:5432/document_parser` | PostgreSQL review history. |
| `REVIEW_JDBC_USER` | `document_parser` | Database user. |
| `REVIEW_JDBC_PASSWORD` | empty | Database password; set through local environment or `.env`. |

For an Ollama connection failure in the all-container setup, check
`docker compose -f compose.yml logs api ollama ollama-model` and confirm the
configured model name. In the macOS host setup, check the terminal running the
application and `ollama list`. For Docling failures, check the application
output and `docker compose logs docling`. A 503 means processing did not
produce a completed assessment; it is not a document decision.

## Architecture

The pipeline is `INGEST → EXTRACT → VALIDATE → DECIDE`. The Java controller
validates and bounds requests, Docling converts the PDF, classification selects
a schema, Ollama proposes fields, and deterministic Java checks validate
evidence and values before an assessment and next action are returned. Review
events are stored separately in PostgreSQL. The model cannot change the
grounding checks or the decision.

See [architecture and design decisions](docs/architecture.md) for the request
and review paths, boundaries and trade-offs.

## Current results and limitations

The Phase 1.25 verification completed 12/12 starter-pack documents and
classified 12/12 correctly. It matched 60/104 scalar values exactly (57.69%),
with zero incorrect accepted scalar values; all 12 returned `HUMAN_REVIEW`.
All 187 Java unit cases passed with OCR enabled, the 3 live API checks passed,
and both development-evaluation Failsafe checks passed. On the verified starter
subset, 49/49 bank transactions and 14/14 paystub deductions matched; these are
development-exposed fixtures, not independent real-world results. `bank_01`
remains `INCOMPLETE`; `bank_02` remains `UNKNOWN`. See the
[Phase 1.24 comparison](docs/evaluations/phase-1.24/accuracy-comparison.json)
and the Phase 1.25 [verification record](docs/evaluations/phase-1.25/execution.md)
for the actual denominators and status counts.

Known limits:

- The default small model misses many labeled fields; the 57.69% exact-match
  result is not production accuracy.
- Classification, OCR and semantic field associations are tuned to the
  available starter and regression fixtures. Layouts outside those fixtures
  may remain missing, ambiguous or unsupported.
- Collection rows can be extracted without proving collection completeness.
  Do not treat `UNKNOWN` or `INCOMPLETE` as complete.
- All completed development documents route to human review. There is no
  automatic acceptance workflow or review user interface.
- The sample stack has no user authentication or tenant isolation. Keep it on
  loopback and do not expose it to a shared network.
- Original PDFs and diagnostic snapshots are stored locally for review and
  contain sensitive document text. Restrict access, keep `diagnostics/` out of
  source control, and delete local records when no longer needed. Some
  dependency-error logs may contain provider response details.
- No independent bank corpus or independent security sign-off is included in
  this project-quality phase.

## Scope cuts

The prototype does not provide a review UI, applicant eligibility decision,
authenticity or fraud detection, non-PDF support, asynchronous batch jobs,
multi-tenant access controls, production deployment, high-availability
failover or independently calibrated real-world accuracy. The default model
and development fixtures are for demonstration and regression testing only.

## Project guide

- [`Codex.md`](Codex.md): authoritative requirements and implementation
  contract.
- [`docs/architecture.md`](docs/architecture.md): architecture and design
  decisions.
- [`docs/api-examples.md`](docs/api-examples.md): parsing and review requests.
- [`docs/test-cases.md`](docs/test-cases.md): test profiles and coverage.
- [`docs/evaluations/phase-1.24/`](docs/evaluations/phase-1.24/): frozen
  baseline and its evidence.
- [`docs/evaluations/phase-1.25/`](docs/evaluations/phase-1.25/): current
  submission-readiness work and test logs.
