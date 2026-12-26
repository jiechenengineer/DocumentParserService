# Tests and coverage

## Run the checks

```bash
# Java 21 unit tests; no API, model, or Docling service required.
mvn -B test

# Three live smoke tests; requires the local stack.
mvn -B -Pintegration verify

# Full starter-pack development evaluation; requires the local stack.
mvn -B -Pevaluation verify
```

When no native OCR executable is configured, two image-dependent Java tests
are skipped by their existing environment condition. The container includes
Tesseract, which is exercised by the live processing path. Test skips are
reported; they are not counted as passes.

## Unit test areas

The 187 current Java unit cases cover:

| Area | Main test classes | Representative behavior |
| --- | --- | --- |
| Input and bounded requests | `DocumentControllerTest`, `SettingsTest` | PDF signature, malformed/encrypted files, page limits, capacity, dependency errors and both supported document types. |
| Provider integrations | `DoclingClientTest`, `ModelClientTest`, `RetryExecutorTest` | Docling text/table mapping, source failures, Ollama response/schema failures, timeouts and retry behavior. |
| Classification and grounding | `GroundingTest`, `GroundingExtendedTest`, `PhaseOneRegressionTest`, `PhaseOnePointOneTest`, `PhaseOnePointTwoTest` | Type/schema mismatch, fabricated or unrelated references, labels, candidates, table position, OCR mismatch, dates and semantic association. |
| Collections and reconciliation | `TransactionDiscoveryTest`, `CollectionContinuityTest`, `AssessmentTest`, `PhaseOnePointThreeTest`–`PhaseOnePointNineTest`, `PhaseOnePointTwentyFourTest` | Row association, page continuation, duplicate/boundary signals, balance movement, payroll totals and unresolved completeness. |
| Review lifecycle | `ReviewLifecycleTest`, `PhaseOnePointTwentyOneTest`, `PhaseOnePointTwentyThreeTest`, `PhaseOnePointTwentyFourTest` | Append-only decisions, revisions, idempotent replay, reopen behavior, transaction rollback and concurrency-related review invariants. |

## Live checks

`LocalStackIT` runs three HTTP checks against `PARSER_BASE_URL`: health, a
fictional bank statement, and a fictional paystub. `StarterPackEvaluationIT`
submits the 12 development PDFs and the three should-fail fixtures. It writes
`target/evaluation-report.json` before asserting completion and rejection
outcomes. Scalar matches, collection counts and decisions are diagnostic
metrics; this evaluation is not independent validation.

For actual results and environment details, see
[`docs/evaluations/phase-1.25/execution.md`](evaluations/phase-1.25/execution.md).
