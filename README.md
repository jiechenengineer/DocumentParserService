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
| `OLLAMA_MODEL` | `qwen2.5:1.5b` | Installed model name |
| `OLLAMA_URL` | `http://localhost:11434` for the JAR | Ollama server base URL |
| `OLLAMA_TIMEOUT_SECONDS` | 600 | Ollama connection and read timeout |
| `DOCLING_URL` | `http://localhost:5001` for the JAR | Docling server base URL |

Compose sets the service URLs itself. The default macOS override uses the host address, and the base file uses the `ollama` and `docling` service names. After editing `.env`, recreate the API with `docker compose up -d --force-recreate api`. Pull a newly selected model before sending requests.

```sh
docker compose logs -f api docling
ollama list
curl http://127.0.0.1:11434/api/tags
lsof -nP -iTCP:8080 -sTCP:LISTEN
```

- `OLLAMA_UNAVAILABLE` indicates a connection failure. Confirm Ollama is running and the API is using the intended URL.
- `OLLAMA_TIMEOUT` indicates a read timeout. Check CPU and GPU availability, the model size and the configured timeout.
- `OLLAMA_HTTP_404` may indicate a missing model. Check `ollama list` and pull the configured model.
- `OLLAMA_EXTRACTION_FAILED` can indicate an invalid or incomplete model response.
- `DOCLING_NO_SOURCE_ELEMENTS` means conversion returned no usable text or table elements.
- `CAPACITY_EXCEEDED` indicates the bounded request capacity is full.

Log4j2 records request paths, caller locations and exception details. HTTP error logs can contain full provider response bodies and document data. Restrict access to logs and set an appropriate retention policy.

## Design

1. The controller checks the PDF signature, loads it with PDFBox and checks the page limit. Semaphores bound active requests and waiting requests.
2. `DoclingClient` sends the PDF to Docling and maps text and table cells into source elements with IDs and page numbers.
3. `ModelClient` sends those elements to Ollama's `/api/chat` endpoint. It requests JSON using a schema and limits output to 1024 tokens.
4. `Grounding` checks that proposed values occur in the cited element and parses ISO dates and monetary values.
5. `Assessment` computes a preliminary grounding measure and checks bank balance arithmetic when all totals are present. Other signals remain unknown, so the action is `HUMAN_REVIEW`.

Bank fields cover account holder, institution, account type, currency, period and balances. Pay stub fields cover employer, employee, pay period, gross and net pay. These fields identify the document subject and period and support basic income reconciliation.

The default model was selected for local CPU and GPU practicality. Its quality on the development pack is poor, as shown below. Native Ollama and Docling receive document content locally in the documented setup. Changing service URLs can change where data is sent.

## Tests and evaluation

See the [test case inventory](docs/test-cases.md) for individual cases and coverage gaps.

### Offline tests

```sh
mvn test
```

No running services are required. Reports are in `target/surefire-reports/`.

| Test class | Cases | Coverage |
| --- | ---: | --- |
| GroundingTest | 3 | Normalization, unsupported and missing values |
| GroundingExtendedTest | 6 | Dates, evidence, conflicts, nulls and references |
| AssessmentTest | 5 | Bank reconciliation, missing values, pay stubs and signal weights |
| DoclingClientTest | 7 | Text, tables, encoded JSON, HTTP and conversion failures |
| ModelClientTest | 5 | Chat format, HTTP errors, timeout and invalid output |
| DocumentControllerTest | 9 | Input validation, both types, mismatch, failures and concurrency |
| SettingsTest | 2 | Invalid concurrency and weights |
| PhaseOneRegressionTest | 11 | Source references, semantic association, classification and labeled recovery |

### Live smoke tests

Start the stack first. These tests generate fictional PDFs in memory and call the running service.

```sh
mvn -Pintegration verify
```

The profile runs health, bank statement and pay stub checks. Reports are in `target/failsafe-reports/`. Set `PARSER_BASE_URL` to change the default `http://127.0.0.1:8080`.

### Development evaluation

```sh
mvn -Pevaluation verify
cat target/evaluation-report.json
```

This profile submits the starter pack PDFs to the running local stack. It combines pages in label order and converts the three should-fail images to PDF. It compares mapped, non-null scalar labels using case and whitespace normalization and a 0.01 numeric tolerance. Unmapped fields and collections are excluded. A failed HTTP request contributes missing fields to the end-to-end accuracy denominator.

The report counts completed documents, field statuses, correct and missing fields, missing evidence references, decisions and HTTP errors. It includes document IDs and outcomes without extracted field values. Evidence reference presence alone does not prove source support. A should-fail document counts as accepted only when the response explicitly says `ACCEPT`. HTTP errors are reported separately. The test fails if any development document fails to complete or any should-fail document is accepted. It records the report before asserting, so a failing run still leaves the report for inspection. Accuracy is reported for review and has no passing threshold yet.

The starter pack is development data. Held-out evaluation is **PENDING**. No calibrated trust score or independent source support metric has been established.

### Phase 1 grounding and classification results

The original baseline is in [docs/evaluation-results.json](docs/evaluation-results.json). The Phase 1 report is in [docs/phase1-evaluation.json](docs/phase1-evaluation.json), with per-document classification and field outcomes. The first Phase 1 attempt without explicit-label recovery is in [docs/phase1-first-evaluation.json](docs/phase1-first-evaluation.json).

| Metric | Original | Phase 1 |
| --- | ---: | ---: |
| Documents loaded | 12 | 12 |
| Completed | 11 | 10 |
| Correct scalar fields | 2 / 104 | 17 / 104 |
| Field accuracy | 1.92% | 16.35% |
| EXTRACTED | 8 | 24 |
| MISSING | 21 | 56 |
| NO_RESPONSE_FIELD | 33 | 16 |
| UNSUPPORTED | 42 | 8 |
| Correct classifications recorded | Not recorded | 10 / 12 |
| Documents with unevaluated collections | 8 | 8 |

The Phase 1 evaluation failed its completion assertion. Bank 02 and pay stub 01 had insufficient OCR text for classification. Pay stub 06 now classified as PAYSTUB. All ten returned types matched their labels. Seven extracted scalar values were incorrect, including institution names on bank 03–06, employer name and net pay on pay stub 02, and employee name on pay stub 03. These require further field association work. The original report did not retain detected types per document, so exact classification changes cannot be calculated.

The evaluation counts 3 should-fail HTTP errors and zero automatic acceptances. All completed documents still require review. The report checks evidence reference presence independently, not semantic correctness. Model and OCR results may vary. The evaluation uses the same local model and scalar scoring rules as the baseline.

Phase 1 adds an independent indicator-based classifier, checks the selected schema against every proposal, and constrains Ollama references to IDs supplied by Docling. Grounding checks the cited element and its label, including a limited same-page, same-table adjacent-label case. Original element text and page are retained. When a field is omitted by the model, a deterministic recovery step can use an unambiguous explicitly labeled value. It never replaces a rejected model proposal. These checks remain conservative and cannot resolve all layouts.

The offline suite passed 48 tests, including 11 Phase 1 regression cases. The 3 live integration tests passed. The regression tests include representative OCR excerpts for pay stub 01, 05 and 06. The development evaluation still exits nonzero because two documents did not complete.

## Phase 1.1 evidence and OCR verification

The service requires an explicit field label and a matching value in the same element or a compatible layout position. It rejects prose fragments, unsupported value formats and conflicting supported candidates. Table coordinates and available bounding boxes are retained with Docling elements. Consecutive text elements without geometry are a conservative fallback.

Monetary values are checked against an independent local PDF text layer or rendered-page OCR reading. The primary parser remains Docling and extraction remains Ollama. A disagreement, ambiguous reference or unavailable verifier returns `UNREADABLE` with a null mapped value and an `ocrAssessment` containing the raw candidate, normalized candidate, page, source ID and indicators. The service never edits a digit to make it agree. All completed documents continue to require human review under the existing scoring policy.

The Docker image installs local Tesseract for rendered-page verification. For a native Java run, install Tesseract with English language data and ensure `tesseract` is on PATH. Alternatively, macOS can use the included local Vision helper.

```sh
mkdir -p target
swiftc scripts/verify-ocr.swift -o target/verify-ocr
export PARSER_OCR_EXECUTABLE="$PWD/target/verify-ocr"
mvn test
```

The helper reads only a local rendered page. The optional image regression runs when `PARSER_OCR_EXECUTABLE` is set. It checks the supplied pay stub image against a deliberately incorrect Docling reading. Without a working independent OCR executable, image-only numeric candidates require review. Independent OCR can also be wrong, and complex layouts may remain unverified.

### Diagnostic snapshots

Each parse response contains a document ID. The service writes a JSON snapshot to `PARSER_DIAGNOSTICS_DIR`, which defaults to `./diagnostics`. Compose bind-mounts the local `diagnostics/` directory to `/app/diagnostics`. Snapshots include source elements, classification, model proposals, candidate values and evidence, label associations, rejection reasons, OCR checks and final mapped fields. Failed processing records unevaluated fields and the available evidence.

Snapshots contain sensitive document text. Restrict filesystem and volume access, set retention and deletion policies, and keep them out of source control. A failure to persist a snapshot returns `DIAGNOSTIC_PERSISTENCE_FAILED`.

The evaluation copies accessible snapshots into `target/evaluation-diagnostics/`. Set `PARSER_DIAGNOSTICS_DIR` for the evaluator to the same `diagnostics/` directory mounted into the API container. The report marks diagnostics as partial when files are inaccessible.

```sh
export PARSER_BASE_URL=http://127.0.0.1:8080
export PARSER_DIAGNOSTICS_DIR="$PWD/diagnostics"
mvn -Pevaluation verify
cat target/evaluation-report.json
```

The report retains the original 104-field denominator and baseline comparison metric. It also reports strict exact matches, incorrect extracted values, classification failures, numeric OCR uncertainty and semantic-association failures. The candidate metric counts fields with a rejected alternative, including fields where another candidate succeeds. Final semantic failures count fields left without an exact value after semantic rejection. OCR failures count fields returned as unreadable by the numeric check. The categories can overlap. Should-fail HTTP outcomes are listed individually. The evaluation can exit nonzero when documents do not complete, while still writing its report and snapshots.

### Phase 1.1 evaluation results

The [report](docs/evaluations/phase-1.1/report.json) retains the final run summary. Diagnostic snapshots include supplied development document text and are local-only under ignored paths. The run used the existing `qwen2.5:1.5b` Ollama model, Docling and the macOS local Vision verifier.

| Metric | Phase 1 | Phase 1.1 |
| --- | ---: | ---: |
| Documents submitted | 12 | 12 |
| Completed | 10 | 10 |
| Exact matches | Not recorded | 10 / 104 |
| Baseline field accuracy | 16.35% | 9.62% |
| Incorrect extracted values | 7 | 0 |
| EXTRACTED | 24 | 10 |
| MISSING | 56 | 55 |
| NO_RESPONSE_FIELD | 16 | 16 |
| UNSUPPORTED | 8 | 20 |
| UNREADABLE | Not available | 3 |

The stricter checks reduced measured recall. No incorrect extracted values were observed in this run. All ten completed documents received `HUMAN_REVIEW`; the evaluation does not establish automatic acceptance safety. The evaluation exited nonzero because the existing completion assertion expected 12 completed documents. The denominator remains 104.

The report recorded two classification failures, three numeric OCR uncertainty failures and 21 fields with at least one semantic rejection or conflict. These diagnostic categories can overlap field statuses. The three numeric failures lacked a labeled independent reading. No digit mismatch was confirmed in those three fields. The dedicated image regression separately verified rejection of the `8678.81` reading for the `678.81` source.

Bank 02 and pay stub 01 changed from the original completed responses to undetermined classification. Their saved Docling elements contained mostly isolated digits and symbols, with 14 and 15 elements respectively. Independent inspection of the original images found the titles “Sample Bank Statement” and “Earnings Statement”. The classifier uses the Docling source, which lacked those indicators. It continues to abstain when that evidence is absent.

All three should-fail fixtures returned HTTP 422. The blank page returned `NO_USABLE_SOURCE_ELEMENTS` and the letter and blurred pay stub returned `DOCUMENT_TYPE_UNDETERMINED`. None received `ACCEPT`.

The final offline suite passed 60 tests, including the native image regression. The live integration suite passed three tests. Eight documents still have unevaluated collections. Held-out evaluation remains pending.

## Limits and scope cuts

- Only PDF input is supported. A request represents one logical document.
- Label association is limited to explicit labels and adjacent elements. Complex tables and layouts can still produce incorrect associations.
- Transactions, deductions, other earnings and employer contributions are not extracted. Empty lists do not establish collection completeness.
- Bank reconciliation uses printed totals when all four values are present. Pay stub reconciliation is not implemented.
- Most trust signals remain unknown. The preliminary score and coverage are placeholders. All completed assessments require review.
- Dates support ISO and common US numeric formats. Ambiguous dates, currencies and layouts need more work.
- There is no chunking, full deadline propagation, retry policy, dependency readiness check or durable job storage.
- The evaluation does not measure collection accuracy, independently verified unsupported values, score calibration or held-out performance.
- No eligibility or document authenticity decision is made. The service has no review UI or production authentication.

## Path to production

1. Improve extraction and field association using a larger annotated development set. Preserve table rows and assess collection completeness.
2. Implement the full deterministic validation, trust signals and acceptance gates in Codex.md. Evaluate false acceptance and review rates on a separate held-out set before enabling automatic acceptance.
3. Add page-aware chunking, deadline propagation, bounded retries and dependency readiness. Measure latency and resource use by document size.
4. Add authenticated access, encryption, retention controls and audit events. Review log content and remove raw provider bodies from production logs.
5. Move long-running work to durable queues and isolated workers with object storage and a result store. Scale workers from measured throughput and peak demand. Ten million documents per year averages about 0.32 documents per second before peaks and retries.
6. Monitor errors, latency, queue depth, extraction quality and review outcomes. Test recovery and capacity before rollout.

## Phase 1.2 evidence-driven extraction

The final run report is retained in [docs/evaluations/phase-1.2/report.json](docs/evaluations/phase-1.2/report.json). Diagnostic snapshots and the generated field audit contain source document text and are kept locally under ignored paths (`diagnostics/`, `target/evaluation-diagnostics/`, and `target/field-audit.json`). Regenerate the audit with `python3 scripts/analyze-evaluation.py target`. The concise investigation is in [docs/phase-1.2-root-cause.md](docs/phase-1.2-root-cause.md).

| Metric | Phase 1.1 | Phase 1.2 |
| --- | ---: | ---: |
| Evaluated documents | 12 | 12 |
| Completed | 10 | 12 |
| Exact correct fields | 10 / 104 | 28 / 104 |
| Exact accuracy | 9.62% | 26.92% |
| Incorrect extracted values | 0 | 0 |
| EXTRACTED | 10 | 28 |
| MISSING | 55 | 63 |
| UNSUPPORTED | 20 | 11 |
| UNREADABLE | 3 | 2 |
| Classification failures | 2 | 0 |
| Fields with rejected semantic candidates | 21 | 13 |
| Final semantic association failures | Not separately reported | 6 |
| OCR-related unreadable fields | 3 | 2 |
| Should-fail accepted | 0 / 3 | 0 / 3 |

Semantic candidate counts include fields where one proposal was rejected while another produced the correct value. Final semantic association failures count fields where rejected associations left no exact ground truth value. The two unresolved numeric fields are marked UNREADABLE.

The final offline suite passed 91 tests and the live integration suite passed 3 tests. The Docker API image built successfully and contains Tesseract 5.3.4. The evaluation passed its completion and should-fail assertions. Exact false positives were 0 and exact false negatives were 76.

| Document | Detected type | Exact fields | Field status counts |
| --- | --- | ---: | --- |
| bank_01 | BANK_STATEMENT | 1/7 | 1 EXTRACTED, 4 MISSING, 2 UNSUPPORTED |
| bank_02 | BANK_STATEMENT | 0/7 | 6 MISSING, 1 UNSUPPORTED |
| bank_03 | BANK_STATEMENT | 2/8 | 2 EXTRACTED, 6 MISSING |
| bank_04 | BANK_STATEMENT | 3/8 | 3 EXTRACTED, 5 MISSING |
| bank_05 | BANK_STATEMENT | 3/8 | 3 EXTRACTED, 5 MISSING |
| bank_06 | BANK_STATEMENT | 3/8 | 3 EXTRACTED, 5 MISSING |
| paystub_01 | PAYSTUB | 2/9 | 2 EXTRACTED, 6 MISSING, 1 UNSUPPORTED |
| paystub_02 | PAYSTUB | 1/9 | 1 EXTRACTED, 3 MISSING, 4 UNSUPPORTED, 1 UNREADABLE |
| paystub_03 | PAYSTUB | 3/10 | 3 EXTRACTED, 6 MISSING, 1 UNSUPPORTED |
| paystub_04 | PAYSTUB | 3/10 | 3 EXTRACTED, 7 MISSING |
| paystub_05 | PAYSTUB | 2/10 | 2 EXTRACTED, 6 MISSING, 2 UNSUPPORTED |
| paystub_06 | PAYSTUB | 5/10 | 5 EXTRACTED, 4 MISSING, 1 UNREADABLE |

All 12 documents remain routed to HUMAN_REVIEW. The image fallback classified bank_02 and paystub_01 from title plus account or earnings structure. It abstains if that evidence is absent. The two unresolved numeric fields remain UNREADABLE because independent OCR did not return one unambiguous labeled value. Eight documents still have unevaluated transaction or deduction collections. Held-out results remain pending.

## Phase 1.3 collection and runtime diagnostics

Structured Docling table cells are now retained as bank transaction rows and paystub earnings, deduction, and employer contribution rows. Each populated record field carries its source ID, page, and original cell text. Bank transaction direction comes from debit/credit columns, explicit signs, or a description with a clear debit/credit term. Ambiguous dates, directions, and malformed amounts remain unresolved. Repeated table headers and duplicate rows are handled conservatively.

Collection output is separate from scalar scoring. The response includes row counts and a collection assessment. A status of `ROWS_EXTRACTED_COMPLETENESS_UNKNOWN` means the recognized rows were extracted with source references; it does not mean all document rows were found. `INCOMPLETE` signals unresolved table rows. The trust assessment keeps collection completeness UNKNOWN and mandatory, so collection output does not qualify the document for automatic acceptance.

The API response’s `processingMetadata` now includes `buildVersion`, `gitCommit`, a unique `executionId`, and `executionStartedAt`. The diagnostic snapshot for each request is persisted before the response returns `COMPLETED`. There is no result cache. For a locally built image, pass an identifiable revision into Compose before rebuilding:

```sh
export GIT_COMMIT="$(git rev-parse --short HEAD)-phase1.3"
docker compose build api
docker compose up -d --no-deps --force-recreate api
curl -i http://127.0.0.1:8080/actuator/health
```

The Phase 1.2 pre-change field-by-field findings are in [docs/phase-1.3-phase-1.2-audit.md](docs/phase-1.3-phase-1.2-audit.md). The final Phase 1.3 evaluation report is retained in [docs/evaluations/phase-1.3/report.json](docs/evaluations/phase-1.3/report.json). Collection row evaluation has no labeled collection ground truth in the starter pack; scalar accuracy continues to use the original 104-field denominator.

| Metric | Phase 1.2 | Phase 1.3 |
| --- | ---: | ---: |
| Exact scalar fields | 28 / 104 | 30 / 104 |
| Exact scalar accuracy | 26.92% | 28.85% |
| Incorrect extracted values | 0 | 0 |
| MISSING | 63 | 53 |
| UNSUPPORTED | 11 | 12 |
| UNREADABLE | 2 | 9 |
| Unresolved semantic associations | 6 | 8 |
| Completed documents | 12 / 12 | 12 / 12 |
| Should-fail fixtures rejected | 3 / 3 | 3 / 3 |

The extra pay-period recovery gained two exact fields and removed ten MISSING statuses, while seven more numeric fields became UNREADABLE under the container’s independent OCR check. The service preserved zero incorrect scalar extractions. The remaining unreadable fields are `paystub_02.grossEarnings`, `paystub_03.grossEarnings`, `paystub_03.grossEarningsYtd`, `paystub_04.grossEarnings`, `paystub_04.grossEarningsYtd`, `paystub_05.grossEarnings`, `paystub_06.grossEarnings`, `paystub_06.grossEarningsYtd`, and `paystub_06.netPay`. They remain null for review because the verifier could not establish one unambiguous labeled reading. The Phase 1.2 and 1.3 exact-match results use the same denominator and policy, but OCR outcomes can vary with the local OCR runtime.

The evaluator extracted 47 bank transactions, 7 paystub earnings rows, 16 deductions, and 2 employer contribution rows. All 230 non-null collection values have source evidence. Six documents produced rows whose completeness remains UNKNOWN, three were marked INCOMPLETE, and three had no recognized collection table. These counts measure row output, not completeness or row-level accuracy. All 12 documents still route to HUMAN_REVIEW.

The final offline suite passed 97 tests with the OCR helper enabled. The 3 live integration tests passed. The development evaluation completed all 12 documents and rejected all 3 should-fail fixtures. The report records 0 incorrect extracted scalar values, 9 OCR-related unreadable fields, 8 unresolved semantic association failures, and 16 fields with at least one rejected semantic candidate.

## Phase 1.4: OCR, collections, and reconciliation

After changing Phase 1.4 code, run the workflow from the project root in this order:

```sh
# 1. Run all offline tests
mvn test

# 2. Run the live LocalStack integration suite
mvn -Pintegration verify

# 3. Rebuild and recreate the API container so it cannot serve stale classes
export GIT_COMMIT="$(git rev-parse --short HEAD)-phase1.4"
docker compose build api
docker compose up -d --no-deps --force-recreate api
docker compose ps
curl -i http://127.0.0.1:8080/actuator/health

# 4. Run all 12 development fixtures and the 3 should-fail fixtures
mvn -Pevaluation verify

# 5. Inspect the reports and per-document snapshots
cat target/evaluation-report.json
python3 scripts/evaluate_collections.py --ground-truth docs/evaluations/phase-1.4/collection-ground-truth.json --output target/phase-1.4-collection-accuracy.json
ls -lh target/evaluation-diagnostics/
docker compose logs --tail=100 api docling
```

The development evaluator requires the Compose API and Docling services to be up, plus the configured Ollama model available to the API. Keep the evaluation denominator at 104 scalar labels. The persisted run summary is `target/evaluation-report.json`; each request’s raw OCR, source elements, candidates, evidence, and mapped fields are saved under `target/evaluation-diagnostics/` by the local test setup. Those generated diagnostics are ignored by git.

The separate collection ground truth and its exact row/field comparison are in [collection-ground-truth.json](docs/evaluations/phase-1.4/collection-ground-truth.json) and [collection-accuracy.json](docs/evaluations/phase-1.4/collection-accuracy.json). The collection reference leaves categories visibly partial when fixture labels do not establish every line item. Do not interpret a partial reference as proof that unlisted output rows are wrong or that a collection is complete. Existing scalar labels under `starter-pack/labels/` were not edited.

Phase 1.4 adds word-level OCR confidence and page-space boxes. A numeric value can use this check only when it already has a valid semantic association to a Docling table cell; the OCR token must overlap that cell and read the same normalized number with confidence at least 85. This corroboration does not fix OCR digits. Conflicts and low-confidence readings remain unresolved. For generic bank `Amount` columns, direction is inferred only from an explicit sign or unambiguous description text; unknown direction stays unsupported. Yearless transaction dates can be resolved only inside an explicitly grounded statement period.

Collection completeness and transaction/payroll reconciliation remain HUMAN_REVIEW gates. Missing row coverage or unverified totals remain UNKNOWN or INCOMPLETE; successful parsing does not establish completeness. See the Phase 1.4 report for current measurements and remaining limits.

The final Phase 1.4 run completed 12/12 development documents with 12/12 correct classifications and rejected all 3 should-fail fixtures. Exact scalar accuracy increased from 30/104 (28.85%) to 39/104 (37.50%) with 0 incorrect extracted scalar values. Field statuses are 39 EXTRACTED, 52 MISSING, 13 UNSUPPORTED, and 0 UNREADABLE. All nine prior UNREADABLE fields became EXTRACTED using independent OCR corroboration. All 30 previously exact fields remained exact. Collection accuracy remains limited: 19/67 transaction rows, 2/7 earnings rows, 11/24 deductions, and 0/5 employer contributions matched exactly. All 235 populated collection field values retained source evidence. No collection was verified COMPLETE; all transaction and payroll reconciliation checks remained UNKNOWN. The offline suite passed 108 tests with 2 existing skips; the live integration suite passed 3 tests. The detailed findings and remaining semantic failures are in [the Phase 1.4 report](docs/evaluations/phase-1.4/report.md).

## Phase 1.5 collection evaluation

Run these commands from the project directory after changing extraction code. The local Docling and Ollama services and the configured model must be available.

```sh
mvn test
docker compose up -d docling ollama
docker compose run --rm ollama-model
export GIT_COMMIT="$(git rev-parse --short HEAD)-phase1.5"
docker compose build api
docker compose up -d --no-deps --force-recreate api
docker compose ps
curl -i http://127.0.0.1:8080/actuator/health
mvn -Pintegration verify
mvn -Pevaluation verify
python3 scripts/evaluate_collections.py
python3 scripts/report_phase15.py
```

The evaluator requires all 12 development snapshots. The collection report uses the [Phase 1.5 visual reference](docs/evaluations/phase-1.5/collection-ground-truth.json). To compare against the unchanged Phase 1.4 reference, run `python3 scripts/evaluate_collections.py --ground-truth docs/evaluations/phase-1.4/collection-ground-truth.json --output docs/evaluations/phase-1.5/collection-accuracy-phase14-reference.json`.

Collection row completeness in the score report means the fraction of reference descriptions paired exactly after punctuation and case normalization. The API's `COMPLETE` status requires independent bank summary counts and amounts to agree. Payroll completeness remains unverified without independent coverage evidence. The value audit flags unpaired rows for review and records mismatches on paired rows. Source evidence alone does not prove correctness.

The [Phase 1.5 report](docs/evaluations/phase-1.5/report.md) describes results and limitations. Stop the local stack with `docker compose stop`. Use `docker compose down` to remove containers while retaining the model volume.

The final run retained 39/104 exact scalar fields with zero incorrect accepted values on the fixtures. The original reference scored 62/67 transactions, 6/7 earnings, 23/24 deductions and 4/5 employer contributions. The reviewed reference scored 26/28 deductions and 4/4 explicitly employer-paid rows. All 356 populated collection values retained evidence. Two bank collections were verified complete. The offline suite passed 119 tests with 2 skips, and the live suite passed 3 tests. All 12 development documents completed and all 3 should-fail fixtures were rejected.

To reproduce the Phase 1.4 field audit when the original local diagnostic executions are retained, run the following command. The snapshot manifest identifies the executions used for the saved audit.

```sh
python3 scripts/audit_collections.py --diagnostics diagnostics --snapshot-manifest docs/evaluations/phase-1.5/phase-1.4-snapshot-ids.json --ground-truth docs/evaluations/phase-1.4/collection-ground-truth.json --output target/phase-1.4-field-audit.json
```

## Phase 1.6 — Review and evaluation

The machine extraction remains immutable. Review decisions are stored separately and never change
the machine's trust assessment or turn a reviewed document into a machine-verified document.
The API uses local persisted files for this development workflow. Existing results created before
Phase 1.6 do not have retained originals.

### Build and start

From this directory, with Java 21, Maven, Docker and Docker Compose installed

```sh
mvn test
# Start Ollama in a separate terminal if it is not already running.
ollama serve
# In this terminal, once Ollama is running
ollama pull qwen2.5:1.5b
docker compose up -d docling
APP_VERSION=phase-1.6 GIT_COMMIT="$(git rev-parse --short HEAD)-worktree" docker compose build api
docker compose up -d --no-deps --force-recreate api
docker compose ps
curl -fsS http://127.0.0.1:8080/actuator/health
```

The checked-in Compose override uses the host Ollama service. Run `ollama serve` only
if it is not already running, and use another terminal for the remaining commands.
For the container Ollama setup, bypass the host override with
`docker compose -f compose.yml --profile container-ollama up -d --build`.
After any source or dependency change, rebuild and recreate the API as above. Check
`processingMetadata.buildVersion`, `gitCommit` and `executionId` in each parse response.
To stop the local stack, run `docker compose down`. This leaves the named model volume intact.

### Review a result

```sh
KEY="$(uuidgen | tr '[:upper:]' '[:lower:]')"
curl -sS -H "Idempotency-Key: $KEY" -F "file=@starter-pack/pdf/bank_04.pdf" \
  http://127.0.0.1:8080/api/v1/documents/parse
curl -sS "http://127.0.0.1:8080/api/v1/jobs/$KEY"
# Set ID to documentId from the parse response.
ID="REPLACE_WITH_DOCUMENT_ID"
curl -sS "http://127.0.0.1:8080/api/v1/documents/$ID/review"
curl -o original.pdf "http://127.0.0.1:8080/api/v1/documents/$ID/review/original"
curl -o page-1.png "http://127.0.0.1:8080/api/v1/documents/$ID/review/pages/1"
curl -sS -H 'Content-Type: application/json' -H 'If-Match: 0' \
  -H "Idempotency-Key: $(uuidgen)" -d \
  '{"decision":"CORRECT","path":"institutionName","value":"Example Bank","reason":"Read the institution label on page 1","reviewer":"reviewer-1"}' \
  "http://127.0.0.1:8080/api/v1/documents/$ID/review"
```

The example correction is illustrative. Use the actual source value and document ID.
The review response includes source elements with page and box coordinates, field candidates
and rejection reasons, collection assessment, validations, machine decision and review history.
The original PDF and page endpoints show the retained source. Field paths use slash-separated
API names and row indexes, such as `transactions/0/amount`. Supported decisions are
`ACCEPT`, `CORRECT`, `MISSING`, `UNSUPPORTED`, `UNREADABLE`, `RESOLVE_CONFLICT`
(with a scalar `candidateIndex` and reason), and `CONFIRM_COLLECTION_COMPLETE`
(with a collection path such as `transactions`). Corrections require a reason.
Reviewer names are supplied by the caller. Decisions are append-only records in the local store.

An optional UUID idempotency key replays a completed response for identical input and type.
Concurrent submissions with the same key return 409 while processing. Reuse with different
input returns 409. Failed attempts can be retried using the same key and receive a new execution
ID. The job history retains each attempt. On restart, a persisted completed result can be recovered;
an unfinished attempt is marked interrupted when the job is checked or retried. Requests without a key
are independent executions. This coordination is intended for one API instance.

### Test and evaluate

```sh
mvn test
python3 scripts/test_phase16_calibration.py
mvn -Pintegration verify
mvn -Pevaluation verify
python3 scripts/evaluate_phase16.py --saved target/evaluation-diagnostics \
  --output docs/evaluations/phase-1.6/development-calibration.json
python3 scripts/evaluate_phase16.py --saved target/evaluation-diagnostics --original-reference \
  --output docs/evaluations/phase-1.6/development-original-reference.json
# Explicitly run the frozen synthetic holdout after development calibration.
python3 scripts/evaluate_phase16.py --holdout --execute-holdout --calibration-reference docs/evaluations/phase-1.6/development-calibration.json \
  --output docs/evaluations/phase-1.6/holdout-results.json
```

The live profiles require the rebuilt API, Docling and Ollama. Set `PARSER_BASE_URL` for
Maven live tests, or pass `--base` to the holdout script. The script expects the API diagnostic
directory to be mounted locally at `diagnostics`; use `--diagnostics` for another path.
Raw diagnostic snapshots stay local. To rescore a saved holdout without calling the model,
use `--holdout --saved target/phase-1.6-holdout`. The six synthetic holdout PDFs and labels
are frozen under `holdout/phase-1.6`. The generator refuses to overwrite existing labels.
They provide layout and scan coverage, but do not establish performance on real unseen institutions.
No holdout results are used to tune extraction or scoring.

Scalar precision uses populated labeled fields and recall uses all labeled fields. Unlabeled
outputs are reported separately. Collection row matching uses normalized descriptions and exact
amount/date/direction checks as applicable. Row accuracy, row precision, field accuracy and
completeness status are reported separately. Calibration bins describe observed correctness
with Wilson intervals. Development estimates use leave-one-document-out observations;
holdout estimates use the frozen development bins. UNKNOWN remains its own category and
does not establish measured confidence. Provenance and grounding are not correctness
probabilities. No confidence threshold enables automatic acceptance.

See [the Phase 1.6 report](docs/evaluations/phase-1.6/report.md) for results and limitations.

## Phase 1.7 evaluation and review

Build and recreate the API after changing source. The local Compose override uses
the host Ollama instance.

    APP_VERSION=phase-1.7 GIT_COMMIT=YOUR_COMMIT_OR_WORKTREE docker compose build api
    docker compose up -d --no-deps --force-recreate api
    curl -fsS http://127.0.0.1:8080/actuator/health

Run the existing suites and development evaluation:

    mvn test
    mvn -Pintegration verify
    mvn -Pevaluation verify
    python3 scripts/test_phase17_metrics.py
    python3 scripts/evaluate_phase17.py --set development --snapshots target/evaluation-diagnostics --output docs/evaluations/phase-1.7/development-results.json
    python3 scripts/confidence_phase17.py --set development --snapshots target/evaluation-diagnostics --output docs/evaluations/phase-1.7/confidence-development.json
    python3 scripts/diagnose_phase17.py

Run the frozen synthetic regression set against the API:

    python3 scripts/run_phase17.py --set synthetic-regression --output target/phase-1.7-synthetic-run

The Payslips corpus contains anonymized text and word coordinates. The renderer
creates approximate PDFs for supplementary evaluation. It does not provide bank
transactions or original page images. See the dataset README for provenance and
split limitations.

    python3 scripts/render_payslips_phase17.py --split validation
    python3 scripts/run_phase17.py --set payslips-validation --output target/phase-1.7-payslips-validation
    python3 scripts/render_payslips_phase17.py --split holdout --allow-final
    python3 scripts/run_phase17.py --set payslips-holdout --allow-final --output target/phase-1.7-payslips-holdout

Run the final split after freezing the code and evaluation rules. The runner saves
each response under its output directory. Use --resume with the same directory
to finish missing documents with the same request identifiers. The runner includes
all documents, including failed requests. Keep final results separate from development.
For a field breakdown of a completed supplementary split:

    python3 scripts/field_breakdown_phase17.py \
      --labels target/phase-1.7-payslips/validation/labels.json \
      --snapshots target/phase-1.7-payslips-validation/snapshots \
      --output target/phase-1.7-payslips-validation/fields.json

### Review lifecycle

GET /api/v1/documents/{id}/review returns the current reviewState, reviewRevision,
machine evidence and reviewHistory. Each POST to /review or /review/lifecycle
requires an Idempotency-Key UUID and an If-Match header containing the revision.
A repeated identical submission returns its original record. A stale revision
returns 409. Refresh the review before submitting a new decision.

For example, start a review with revision 0:

    curl -X POST -H 'Content-Type: application/json' \
      -H 'If-Match: 0' -H 'Idempotency-Key: REPLACE_WITH_UUID' \
      -d '{"action":"START","reviewer":"reviewer-1"}' \
      http://127.0.0.1:8080/api/v1/documents/REPLACE_WITH_DOCUMENT_ID/review/lifecycle

Post field decisions to /review with the same headers and the current revision.
Use APPROVE, CORRECT or REJECT on /review/lifecycle to close a review.
Use REOPEN with a reason to reopen a closed review. Corrections and lifecycle
events remain separate from the machine result. The local store coordinates
review revisions within one API process.

The retry settings are parser.retry-attempts, parser.retry-initial-ms and
parser.retry-cap-ms. Attempt outcomes and elapsed times are stored with the
document diagnostic snapshot. Interrupted jobs recover a persisted result or
become INTERRUPTED when checked. Unfinished stages currently run again on retry.

See [Phase 1.7 results](docs/evaluations/phase-1.7/report.md) for measured
results and outstanding release gates.

## Phase 1.8 data integrity

The response includes `trustAssessment.dataIntegrity` with financial field
extraction and verification states and a separate collection verification state.
Verification requires source support and applicable reconciliation. OCR agreement
alone does not verify a financial value. Review remains required.

Run the local regression and development checks after rebuilding the API.

```sh
APP_VERSION=phase-1.8 GIT_COMMIT=YOUR_COMMIT_OR_WORKTREE docker compose build api
APP_VERSION=phase-1.8 GIT_COMMIT=YOUR_COMMIT_OR_WORKTREE docker compose up -d --no-deps --force-recreate api
mvn test
mvn -Pintegration verify
mvn -Pevaluation verify
python3 scripts/test_phase18_evaluation.py
python3 scripts/audit_phase18_collections.py --snapshots target/evaluation-diagnostics \
  --output docs/evaluations/phase-1.8/collections-after.json
```

The [Phase 1.8 report](docs/evaluations/phase-1.8/report.md) records the results
and remaining release gates. See [real bank evaluation](docs/evaluations/phase-1.8/real-bank-data.md)
for the reviewed manifest format and evaluation commands. A real bank corpus
has not yet been obtained.

## Phase 1.9 focused release validation

The bank transaction extractor now covers numbered check rows in a separate
`Serial / Date / Amount` section and fee descriptions split over adjacent OCR
lines. Run the regression suite and rebuild before evaluating documents.

```sh
mvn -o -Dmaven.repo.local=/private/tmp/document-parser-maven-repository \
  -Dtest=PhaseOnePointEightTest,PhaseOnePointNineTest,PhaseOnePointFourTest,TransactionDiscoveryTest,CollectionContinuityTest test
APP_VERSION=phase-1.9 GIT_COMMIT=YOUR_COMMIT_OR_WORKTREE docker compose build api
APP_VERSION=phase-1.9 GIT_COMMIT=YOUR_COMMIT_OR_WORKTREE docker compose up -d --no-deps --force-recreate api
# Run with JDK 21
mvn test
mvn -Pintegration verify
mvn -Pevaluation verify
python3 scripts/audit_phase18_collections.py --snapshots target/evaluation-diagnostics \
  --output docs/evaluations/phase-1.9/collections-after.json
python3 scripts/evaluate_phase17.py --set development --snapshots target/evaluation-diagnostics \
  --output docs/evaluations/phase-1.9/development-results.json
mvn -Pintegration verify
```

`bank_02` stays unverified if the statement ending balance or another
independent completeness signal cannot be read reliably. `bank_01` still has a
statement summary count discrepancy, even when its row-level entries match.
The [Phase 1.9 report](docs/evaluations/phase-1.9/report.md) records both
findings. Real-world validation requires a separate reviewed corpus. The
security review has not been performed and its owner remains unassigned.

## Phase 1.10 production evidence and release governance

The Phase 1.10 gate is documented in
[`docs/evaluations/phase-1.10/release-gate.md`](docs/evaluations/phase-1.10/release-gate.md).
It preserves `bank_01` as `INCOMPLETE` and `bank_02` as `UNKNOWN`; do not relax
completeness checks to make release metrics pass. Phase 1.9's 67/67 synthetic
transaction score is not independent bank validation.

Run the required checks from the project root:

```sh
# Offline Java regressions, including Phase 1.9 cases
mvn test

# Live API checks against the running app, Docling and Ollama
mvn -Pintegration verify

# Full 12-document development evaluation and three should-fail fixtures
mvn -Pevaluation verify

# Existing evaluation metric regressions
python3 scripts/test_phase18_evaluation.py
python3 scripts/test_phase17_metrics.py
```

The integration profile has three API tests (`health`, `bankStatement`,
`paystub`). The evaluation profile has one distinct evaluation test. The
Phase 1.8 report's count of four is not evidence that an API test was removed:
the checked-in API test class and integration profile have remained at three
tests since the initial commit. Keep the suite results separate in release
reports.

Current release decision: **NO-GO**. Phase 1.9 measured four of six development
collections complete (66.67%, below the 95% target). `bank_01` has a source
summary/debit-row count conflict, and `bank_02` lacks independent completeness
evidence. No qualifying independently reviewed real-bank corpus is present.
The security review is not complete and has no named owner. A project sponsor
must name an authorized reviewer; the review record must include scope, dates,
findings and severity, remediation and retest evidence, and explicit sign-off.
No security clearance is implied by this report.

## Phase 1.11 reproducible verification

The required Java major version is pinned as `21` in [`.java-version`](.java-version)
and in the Maven compiler configuration. Install a Java 21 JDK (for example,
Temurin 21), select it, and confirm both Java and Maven use it before testing:

```sh
# macOS with a Java 21 JDK installed
export JAVA_HOME=$(/usr/libexec/java_home -v 21)
export PATH="$JAVA_HOME/bin:$PATH"
java -version
mvn -version
```

The live profiles need Docker Desktop or OrbStack with a working Docker
Engine socket, Docker Compose v2, and enough disk/RAM for Docling and the
configured Ollama model. Verify access, start the local stack, and check
service state:

```sh
docker info
docker compose version
docker compose up -d
docker compose ps
curl -fsS http://127.0.0.1:8080/actuator/health
```

Then run the complete reproducible check. The script writes a UTC timestamped
Markdown report and individual command logs under ignored
`target/phase-1.11/`:

```sh
scripts/verify-phase111.sh
```

The runner records Java and Maven versions, Docker access, dependency
resolution and compilation, the offline Java suite, the three live API tests,
the 12-document development evaluation and its three should-fail fixtures,
and both Python evaluation checks. It reports Java/Docker dependent steps as
blocked when prerequisites are unavailable. It does not start services or
change extraction outcomes. For manual runs, the same Maven commands are:

```sh
mvn -B -DskipTests test-compile
mvn -B -o test
mvn -B -Pintegration verify
mvn -B -Pevaluation verify
python3 scripts/test_phase18_evaluation.py
python3 scripts/test_phase17_metrics.py
```

Security ownership has separate governance states: `OWNER_NOT_ASSIGNED`,
`OWNER_ASSIGNED_REVIEW_PENDING`, `REVIEW_COMPLETE_FINDINGS_OPEN`,
`REMEDIATION_VERIFIED`, and `SECURITY_SIGNOFF_APPROVED`. The current state is
`OWNER_NOT_ASSIGNED`. Only the project sponsor can name an authorized reviewer;
the review and final sign-off belong to that reviewer.

The [Phase 1.11 execution record](docs/evaluations/phase-1.11/execution.md)
captures this machine's run at `2026-12-25T21:12:46Z`: Java 25 was installed,
Docker socket access was denied, Java/live/evaluation checks were blocked, and
the two Python checks passed. It preserves `bank_01` as `INCOMPLETE` and
`bank_02` as `UNKNOWN`. Production remains **NO-GO**.

## Phase 1.12 complete release verification

Phase 1.12 requires Java 21 and working Docker/OrbStack access before running
the suites. On macOS with Homebrew, install the pinned JDK and activate it for
the current shell:

```sh
brew install openjdk@21
export JAVA_HOME=/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home
export PATH="$JAVA_HOME/bin:$PATH"
java -version
mvn -version
```

Both version commands must report Java 21. Verify the Docker engine and Compose
access, then confirm the API and Docling services are running:

```sh
docker info
docker compose version
docker compose ps
```

Run the complete evidence-producing verification script:

```sh
scripts/verify-phase111.sh
```

It records each command and exit code, distinguishes blocked environment checks
from test failures, and writes a timestamped report and logs under
`target/phase-1.11/`. It runs dependency resolution/compilation, the offline
Java suite, three live API tests, the development evaluation, and both Python
checks. It also runs `bash -n` and `git diff --check`. Review the report rather
than treating a skipped or blocked check as passed.

The [Phase 1.12 release gate](docs/evaluations/phase-1.12/release-gate.md) and
[execution report](docs/evaluations/phase-1.12/execution.md) record the latest
results. This run passed 157 Java tests (2 skipped), all 3 live API tests, the
development evaluation including 3/3 should-fail rejections, and the two
Python checks (1 and 7 tests). Development collection audit details are in
[`collections-after.json`](docs/evaluations/phase-1.12/collections-after.json).

Independent real-world bank validation and security review remain external
gates. The development collection result is 4/6 complete; `bank_01` remains
`INCOMPLETE` and `bank_02` remains `UNKNOWN`. Production remains **NO-GO**.

## Phase 1.13 frozen baseline and independent gates

The Phase 1.13 baseline records parser commit
`0670b8cd5e17142f44ecd447e3674b831edf3dd9`, the starter-pack fixture SHA-256
manifest, resolved Maven dependency tree, and preserved Phase 1.12 evaluation
artifacts. See
[`docs/evaluations/phase-1.13/baseline-manifest.json`](docs/evaluations/phase-1.13/baseline-manifest.json).
No parser behavior or validation thresholds changed.

Run the Java 21 and Docker-backed regression workflow using the Phase 1.12
procedure above (`scripts/verify-phase111.sh`). The current run's timestamped
report records each command, output, and exit code; results are linked from the
[Phase 1.13 execution report](docs/evaluations/phase-1.13/execution.md).

Independent bank metrics are null in
[`independent-bank-evaluation.json`](docs/evaluations/phase-1.13/independent-bank-evaluation.json)
because no qualifying independently reviewed corpus is available. The
[security review record](docs/evaluations/phase-1.13/security-review.md)
remains `UNASSIGNED`; no review or sign-off is claimed. The six-bank
[collection audit](docs/evaluations/phase-1.13/collections-after.json)
preserves `bank_01` as `INCOMPLETE` and `bank_02` as `UNKNOWN`. Production
remains **NO-GO** until these evidence gates close.

## Phase 1.14 independent evidence and release readiness

The Phase 1.14 work keeps the Java parser baseline immutable at
`0670b8cd5e17142f44ecd447e3674b831edf3dd9`. No Java parser or validation files
were changed. To reproduce the Java 21, live API, development, should-fail,
Python, shell, and diff checks, follow the Java 21/Docker setup above and run:

```sh
scripts/verify-phase111.sh
```

The latest Phase 1.14 run, with command outputs and exit codes, is linked from
[`docs/evaluations/phase-1.14/execution.md`](docs/evaluations/phase-1.14/execution.md).
The [release gate](docs/evaluations/phase-1.14/release-gate.md) is **NO-GO**:
there is no independently sourced and reviewed real-world bank corpus, so
blind metrics are not measured; security ownership is `UNASSIGNED`; and
development completeness remains 4/6. See the
[independent evaluation record](docs/evaluations/phase-1.14/independent-bank-evaluation.json),
[six-bank audit](docs/evaluations/phase-1.14/collections-after.json), and
[security review record](docs/evaluations/phase-1.14/security-review.md).
`bank_01` remains `INCOMPLETE`, and `bank_02` remains `UNKNOWN`.

## Phase 1.15 external validation and security sign-off

The Java baseline is frozen at
`0670b8cd5e17142f44ecd447e3674b831edf3dd9`; no Java source or test files were
changed. The Phase 1.14 full verification remains the latest successful full
suite run. Phase 1.15 did not rerun unchanged suites; fresh JDK/Maven, frozen
source-diff, shell syntax, and git diff checks are recorded in the
[Phase 1.15 verification record](docs/evaluations/phase-1.15/verification-run-20261225T223142Z.md).

The [Phase 1.15 release gate](docs/evaluations/phase-1.15/release-gate.md) is
**NO-GO**. No authorized independent bank corpus or security reviewer was
available. Independent metrics are `UNMEASURED`; they are not replaced by the
synthetic development results. `bank_01` remains `INCOMPLETE`, and `bank_02`
remains `UNKNOWN`. The [execution report](docs/evaluations/phase-1.15/execution.md),
[corpus manifest](docs/evaluations/phase-1.15/independent-corpus-manifest.json),
[bank_01 reconciliation](docs/evaluations/phase-1.15/bank-01-reconciliation.md),
[bank_02 reconciliation](docs/evaluations/phase-1.15/bank-02-reconciliation.md),
and [security record](docs/evaluations/phase-1.15/security-review.md) document
the remaining external actions.

## Phase 1.16 blocker-driven release status

No new authorized corpus, bank source evidence, or independent security
reviewer was available. The frozen Java source/test diff remains empty; only
fresh environment and baseline checks were run. Full suite results from Phase
1.14 remain historical and were not rerun. The Phase 1.16
[execution report](docs/evaluations/phase-1.16/execution.md),
[blocker register](docs/evaluations/phase-1.16/blocker-register.md), and
[release gate](docs/evaluations/phase-1.16/release-gate.md) record the
unchanged blockers. Independent metrics remain `UNMEASURED`, `bank_01` remains
`INCOMPLETE`, `bank_02` remains `UNKNOWN`, security remains `UNASSIGNED`, and
production remains **NO-GO**.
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

