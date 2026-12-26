# Phase 1.24 execution

The working checkout is `DocumentParserService-phase-1.24` on branch
`phase-1.24-closure`. The effective Phase 1.23 baseline includes uncommitted
files, fingerprinted in [baseline-manifest.json](baseline-manifest.json).
The historical checkout was not reset or edited.

## Local verification environment

Java 21, Maven, PostgreSQL 17, Docker, the Docling image
`ghcr.io/docling-project/docling-serve:v1.0.0`, and native Ollama with
`qwen2.5:1.5b` were used. The local stack uses ports 18087 and 18088 for
the API replicas, 15424 for PostgreSQL, 15001 for Docling, and 11434 for
Ollama. A separate container uses port 18090 for deployment smoke checks.
The isolated JVM stack uses the project's macOS Vision helper. The final
container evaluation uses Tesseract, matching the Phase 1.23 live build.
Execute document evaluations sequentially to avoid overloading the shared
Docling instance.

## Reproduce locally

Run from the isolated checkout. These commands assume the required tools,
Maven dependencies, model and images are available. The disposable database
is local test data. Choose unused ports before starting.

```bash
export JAVA_HOME=/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home
export PATH="$JAVA_HOME/bin:$PATH"
java -version
mvn -version
mkdir -p target/phase124-processes
swiftc scripts/verify-ocr.swift -o target/verify-ocr
export PARSER_OCR_EXECUTABLE="$PWD/target/verify-ocr"
mvn -B -o -Dmaven.repo.local=/private/tmp/phase1-m2 package
cp target/document-parser-1.0.0.jar target/phase124-app.jar

export PGBIN=/opt/homebrew/opt/postgresql@17/bin
"$PGBIN/initdb" -D "$PWD/target/phase124-pg/data" -U "$USER"
"$PGBIN/pg_ctl" -D "$PWD/target/phase124-pg/data" \
  -l "$PWD/target/phase124-processes/postgres.log" -o '-p 15424 -k /private/tmp' -w start
"$PGBIN/createdb" -h localhost -p 15424 -U "$USER" document_parser
"$PGBIN/pg_ctl" -D "$PWD/target/phase124-pg/data" -w stop

docker run -d --name phase124-docling -p 127.0.0.1:15001:5001 \
  ghcr.io/docling-project/docling-serve:v1.0.0
ollama list
bash scripts/phase124_local_stack.sh
```

In another terminal, after the stack is ready

```bash
export JAVA_HOME=/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home
export PATH="$JAVA_HOME/bin:$PATH"
export PARSER_BASE_URL=http://127.0.0.1:18090
export PARSER_DIAGNOSTICS_DIR="$PWD/target/phase124-store"
export PARSER_OCR_EXECUTABLE="$PWD/target/verify-ocr"
export PYTHONDONTWRITEBYTECODE=1
mvn -B -o -Dmaven.repo.local=/private/tmp/phase1-m2 -Pevaluation verify
python3 scripts/phase124_reference_score.py
python3 scripts/phase124_concurrency.py --store "$PARSER_DIAGNOSTICS_DIR" \
  --output docs/evaluations/phase-1.24/review-concurrency-results.json --trials 1000
mvn -B -o -Dmaven.repo.local=/private/tmp/phase1-m2 -Pintegration verify
python3 scripts/phase124_operations.py
python3 scripts/phase123_payslips.py --output docs/evaluations/phase-1.24/supplementary-results.json
python3 scripts/phase123_probes.py --set negative --output docs/evaluations/phase-1.24/negative-results.json
python3 scripts/phase123_probes.py --set layout --output docs/evaluations/phase-1.24/layout-results.json
bash -n scripts/phase124_local_stack.sh scripts/phase124_verify_remaining.sh
git diff --check
```

Use a fresh output directory or archive existing reports before rerunning.
The reference scorer reads `target/evaluation-diagnostics` from the evaluation.
The binary rollback test additionally requires the exact Phase 1.23 JAR at
`target/phase124-baseline.jar`; its SHA-256 is checked by the script. The
previous binary was copied from the historical build without changing that
checkout. Run it with the pinned Java 21 environment.

Stop the local stack with Ctrl+C. Remove only the disposable Docling container
with `docker stop phase124-docling && docker rm phase124-docling`. The stack
script stops its own PostgreSQL and Java processes on exit. Retain the reports
and any required local data before cleaning the disposable target directory.

## Evidence

See [release gate](release-gate.md), [accuracy comparison](accuracy-comparison.json),
[defect analysis](defect-regression-analysis.md), [bank evidence](bank-independent-validation.md),
[security approval](security-approval.md), and [deployment runbook](deployment-rollback-runbook.md).
The verification logs retain initial failed and interrupted attempts separately
from the final comparable run.

## Final results

The final reproducible report is [verification-run-20261226T063241Z.md](verification-run-20261226T063241Z.md).
It records the concrete command, evidence log, and exit code for each final
check. The principal outcomes were:

- Java 21 offline test run: 187 tests, 0 failures, 0 errors, 0 skipped.
- Docker-backed live integration: 3 tests, 0 failures, 0 errors, 0 skipped.
- Development evaluation: 12/12 completed and correctly classified; 3/3
  should-fail fixtures rejected; 60/104 scalar exact matches; 0 incorrect
  accepted scalar values.
- Verified starter-pack subset replay: 49/49 bank transactions, 14/14
  deductions, and 4/4 paystub current-period reconciliations matched.
- Supplementary exposed payslip set: 47/89 correct, 39 withheld, 3 processing
  failures; no incorrect accepted value.
- Concurrency rehearsal: 1,000 trials, zero failures or double/stale accepts.
- Operational and binary rollback rehearsals passed. Their local scope does
  not establish production capacity or deployment readiness.

The invoking shell currently defaults to Java 25; the passing Maven executions
were run with the explicitly activated Java 21 environment recorded in the
verification report and `environment-final.log`. Do not rerun without setting
`JAVA_HOME` as shown above. Independent bank validation and authorized security
review were unavailable, so production remains NO-GO.
