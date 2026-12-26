# Phase 1.25 execution and verification

## Checkout and scope

Phase 1.25 is an isolated copy at `DocumentParserService-phase-1.25` on branch
`phase-1.25-submission`, based on frozen Git commit
`0670b8cd5e17142f44ecd447e3674b831edf3dd9`. The Phase 1.24 directory was not
modified. Comparison against that directory shows Phase 1.25 changes README,
API/architecture/test documentation, the OpenAPI document, this report, Maven's
test JVM setting, and Java documentation comments on production classes,
methods, and important fields. No Java implementation behavior or Java test
source changed.

## Environment

- Host: macOS 15.7.3, Apple Silicon.
- Java/Maven: OpenJDK 21.0.13.1 and Maven 3.10.2.
- Docker: OrbStack 29.8.2.
- API image: built from this checkout, Java 21.
- Dependencies: Docling `v1.0.0`; Ollama `qwen2.5:1.5b` from native Ollama;
  Tesseract from the API image; PostgreSQL 17.
- The isolated test stack used ports 18090 (API), 15025 (Docling), 15425
  (PostgreSQL), and a bridge-only native Ollama listener on 192.168.139.3:11435.
  Existing API containers were not changed.

The first exact invocation of `mvn -B -Pevaluation verify` stopped before
compilation because Maven could not acquire a lock in the shared
`~/.m2/repository`. The successful profile run used the same Java 21 Maven
goal/profile with an isolated cache:

```bash
export JAVA_HOME=/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home
export PATH="$JAVA_HOME/bin:$PATH"
export PARSER_BASE_URL=http://127.0.0.1:18090
export PARSER_DIAGNOSTICS_DIR="$PWD/diagnostics"
mvn -B -Dmaven.repo.local=/private/tmp/phase1-m2 -Pevaluation verify
```

The local cache argument only avoids the observed shared-cache lock. The
profile, project build, unit tests and Failsafe evaluation are unchanged.

After the README and Java documentation review, Java 21 compilation was
rechecked with:

```bash
mvn -B -Dmaven.repo.local=/private/tmp/phase1-m2 -DskipTests compile
```

It completed with `BUILD SUCCESS`. Tests were not rerun for this follow-up
because the changes were documentation comments and README text only.

## Results

| Check | Actual result |
| --- | --- |
| Java 21 Maven evaluation profile | **PASS**, exit 0. 187 unit cases: 0 failures, 0 errors, 2 OCR-environment skips. Failsafe: 2 `StarterPackEvaluationIT` cases, 0 failures/errors/skips. |
| Java 21 unit suite with OCR enabled | **PASS**, exit 0. 187 cases, 0 failures, 0 errors, 0 skipped. The two existing OCR-gated tests used a temporary wrapper that invoked Tesseract in the isolated API container. |
| Java 21 live API profile | **PASS**, exit 0. 187 unit cases with OCR enabled plus 3 `LocalStackIT` HTTP checks, all with 0 failures/errors/skips. |
| Starter-pack processing | **PASS** as an evaluation run. 12/12 documents completed, 12/12 classified correctly, 3/3 should-fail fixtures returned HTTP 422, 0 were accepted, and no regression assertions failed. |
| Review workflow smoke | **PASS**. A synthetic fixture review read as `PENDING`; `START` and `REJECT` each returned 201; final revision was 2 and state `REJECTED`. Original PDF and rendered page endpoints returned PDF and PNG data. |
| Standalone JAR smoke | **PASS**. The packaged Phase 1.25 JAR started on port 18091, its health endpoint returned `UP`, and parsing `starter-pack/pdf/paystub_04.pdf` returned HTTP 200 with `PAYSTUB`, `COMPLETED`, and `HUMAN_REVIEW`. |
| Build/config documentation | **PASS**. POM XML parsed; OpenAPI YAML parsed with 7 paths and all 34 component references resolving; `git diff --check` passed. |

The end-to-end report is [development-evaluation-report.json](development-evaluation-report.json);
the compact metrics are in [results.json](results.json). Maven logs and exit
codes from these runs are under `logs/` in the local checkout. The review smoke
details are in [review-smoke.json](review-smoke.json).

### Development evaluation detail

- Labeled scalar denominator: 104.
- Exact matches: 60/104 (**57.69%**).
- Incorrect accepted scalar values: **0**.
- Field statuses: 60 `EXTRACTED`, 33 `MISSING`, 1 `UNREADABLE`, 10
  `UNSUPPORTED`.
- Decision: all 12 completed documents returned `HUMAN_REVIEW`.
- Collection statuses: 4 `COMPLETE`, 1 `INCOMPLETE`, 7 `UNKNOWN`; 67
  transaction rows, 27 deduction rows, 6 other earnings rows, and 4 employer
  contribution rows were emitted. These row totals are not completeness proof.
- All three should-fail fixtures were rejected: blank page and non-financial
  letter/paystub-like input returned HTTP 422.

Phase 1.24 reported the same 60/104 scalar exact matches and zero incorrect
accepted values. The status totals changed by one field: 33 `MISSING` and 10
`UNSUPPORTED` in this run, versus 34 and 9 in the recorded Phase 1.24 run.
Three individual status transitions were observed (`bank_01.startDate`,
`bank_01.beginningBalance`, `bank_03.accountHolderName`); exact match count and
classification count did not change. No parser behavior changed in Phase 1.25.
This difference is recorded as run-to-run extraction status variation rather
than treated as an accuracy improvement.

## Supported workflow

The Docker Compose startup, sample parse requests, API contract and review
examples are documented in the [README](../../../README.md),
[API examples](../../../docs/api-examples.md), and
[architecture guide](../../../docs/architecture.md). The verification used the
same containerized API and dependency types described there. The project does
not silently accept uncertain values; the current development evaluation
routes every completed document to human review.

## Limits

These fixtures are synthetic/development-exposed. The evaluation does not
measure performance on an independently sourced corpus. Scalar recall remains
limited, collection completeness is unknown for most documents, and `bank_01`
and `bank_02` retain their prior `INCOMPLETE` and `UNKNOWN` states. No
production accuracy, authentication, authenticity, fraud or eligibility claim
is made. The project is suitable for a prototype submission and demonstration,
not unattended financial decisions.
