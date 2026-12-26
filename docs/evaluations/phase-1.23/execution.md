# Phase 1.23 execution

The isolated checkout is `DocumentParserService-phase-1.23` on branch `phase-1.23-remediation`. Its Git HEAD is `0670b8cd5e17142f44ecd447e3674b831edf3dd9`. Phase 1.21 and 1.22 changes in the source checkout were uncommitted, so there are no distinct implementation or evaluation commit IDs. The effective copied baseline is identified by [file hashes](baseline-manifest.json). The original Phase 1.22 checkout was left in place. No commit, push or deployment was performed.

## Sequence

1. Preserve the effective baseline and historical records. Verify the original starter-pack fingerprints and the supplementary source dataset.
2. Reproduce the legacy two-process race, then implement transactional PostgreSQL review history and test two separate application processes.
3. Analyze the 30 supplementary PDFs and 89 eligible fields before changing extraction. Retain source annotations and diagnostic uncertainty.
4. Improve explicit date and employer association, run focused tests and replay the preserved synthetic negative and layout probes.
5. Run the full supplementary replay and Java 21 Maven verification. Retain logs and outputs in this directory.

## Reproduction

Activate Java 21 and verify Maven uses it.

```sh
export JAVA_HOME=/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home
export PATH="$JAVA_HOME/bin:$PATH"
java -version
mvn -version
python3 scripts/phase123_integrity.py
git diff --check
```

Start the local Docling, Ollama and PostgreSQL services and the application as described in the README. For live tests, point the following variables at the running API and its shared diagnostic directory.

```sh
export PARSER_BASE_URL=http://127.0.0.1:8080
export PARSER_DIAGNOSTICS_DIR=/absolute/path/to/shared/diagnostics
mvn -B -Pevaluation verify
```

The supplementary and probe replay scripts currently target the isolated test API on port 18084. Run them against a disposable local instance with the matching diagnostics path in `scripts/phase123_payslips.py`. The concurrency script requires two separate local application processes, the same PostgreSQL database and shared diagnostic directory. Its default endpoints are ports 18082 and 18083, and its database port is 15423. Use a disposable database and directory only.

```sh
python3 scripts/phase123_concurrency.py --store target/phase123-review-store \
  --output /tmp/review-concurrency-results.json --trials 1000
export PARSER_BASE_URL=http://127.0.0.1:8080
python3 scripts/phase123_payslips.py --output target/payslip-replay-new.json
python3 scripts/phase123_probes.py --set negative --output target/negative-replay-new.json
python3 scripts/phase123_probes.py --set layout --output target/layout-replay-new.json
```

The replay scripts require a new output path. Set PARSER_BASE_URL and PARSER_DIAGNOSTICS_DIR to the instance and its shared diagnostic directory. The recovery script restarts the disposable local database and application processes and must not be run against a shared environment.

## Material changes

- `JdbcReviewRepository.java`, `ReviewRepository.java`, `ReviewHistory.java`, `ReviewController.java` introduce database-serialized review transitions and legacy import.
- `EvidenceSupport.java`, `Grounding.java` improve labeled date association and employer ambiguity handling.
- `pom.xml`, `application.yml`, Compose files and `.env.example` configure PostgreSQL. A reachable database is now required for review operations.
- `PhaseOnePointTwentyThreeTest.java`, `PhaseOnePointTwentyOneTest.java`, `PhaseOnePointSixTest.java`, `ReviewLifecycleTest.java`, `TestReviewRepository.java`, and `StarterPackEvaluationIT.java` cover the changed behavior and replay preserved probes.
- `README.md`, new `scripts/phase123_*.py`, frozen PDF copies under `datasets/`, and this phase's reports document the work.

## Environment and deviations

The run used Homebrew Java 21.0.13.1, Maven 3.10.2, PostgreSQL 17, and the existing Docling/Ollama services with `qwen2.5:1.5b`. The sandboxed Maven attempt could not write the default Maven cache. A subsequent attempt encountered duplicate generated class files and another stopped when the test JVM aborted during instrumentation. The successful runtime used a temporary Maven cache and an authorized execution environment. The initial logs are retained. The supplementary corpus was already exposed in Phase 1.22 and is development evidence. Independent bank data and formal security sign-off remain unavailable.

## Two-process reproduction

Use a disposable PostgreSQL 17 database and a new local diagnostic directory.
Set the connection variables to that database. The test script uses Homebrew
libpq at the path in `scripts/phase123_concurrency.py`. Adjust the library path
for another installation. The database user must be able to observe its own
sessions. Run from the project root with Java 21 active.

```sh
mvn -B -DskipTests package
export REVIEW_JDBC_URL=jdbc:postgresql://localhost:15423/document_parser
export REVIEW_JDBC_USER=your_disposable_db_user
export REVIEW_JDBC_PASSWORD=your_disposable_db_password
export PARSER_DIAGNOSTICS_DIR="$PWD/target/phase123-review-store"
mkdir -p "$PARSER_DIAGNOSTICS_DIR"
java -jar target/document-parser-1.0.0.jar --server.port=18082 > target/review-a.log 2>&1 &
pid_a=$!
java -jar target/document-parser-1.0.0.jar --server.port=18083 > target/review-b.log 2>&1 &
pid_b=$!
```

After both processes start, run the following in the same shell. Replace the
DSN user with the disposable database user.

```sh
python3 scripts/phase123_concurrency.py --store "$PARSER_DIAGNOSTICS_DIR" \
  --dsn "host=localhost port=15423 dbname=document_parser user=$REVIEW_JDBC_USER" \
  --output target/review-trials-new.json --trials 1000
kill "$pid_a" "$pid_b"
```

The restart and rollback script is tied to the disposable Homebrew database
and process paths used in this run. Inspect those paths before running it.

## Baseline and change evidence

The source branch was `phase-1.22-validation`, with modified Java files and
untracked historical reports and scripts. Its last three commits were
`0670b8c`, `40fa89a` and `1191ca9`. The isolated branch retains those
uncommitted changes as its starting point. [Original checkout integrity](original-checkout-integrity.json)
checks all 342 recorded source and historical file hashes. The [input integrity
report](integrity-results.json) covers 360 historical, source-data and fixture
checks.

The review change replaces the file-based check-then-append with a database
transaction. Its side effect is a PostgreSQL dependency for review operations
and a one-time import of legacy histories. The real two-process test and
rollback/restart checks are described in [review concurrency](review-concurrency-analysis.md).

The evidence changes address missed date formats, split period columns and
ambiguous employer headings. More conservative heading association can withhold
a value when evidence conflicts. Repeated identical headings are deduplicated
for identity comparison. Focused tests and the final live evaluation cover
these cases. The first full run exposed a repeated-heading regression and was
retained before the final successful run.

The final live build's class files match the Maven-built application. Review
classes also match the build used for the controlled concurrency run. See
[live build integrity](live-build-integrity.json).

## Final verification environment

The first successful full run was followed by an audit of accepted but unscored
dates. That audit exposed ambiguous numeric date interpretation. A strict
date-order regression was added and the final build was verified again.

During a concurrent attempt, the previously running Docling container exited
with code 139. The exact cause of its exit was not established. Its resulting
503 responses are retained under `evidence/interrupted-environment/` and are
excluded from the final measurements. The final run uses a separate local
Docling container and sequential document replays. The final API uses the same
model, qwen2.5:1.5b. No application behavior was changed to bypass the
environment failure.
