# Phase 1.20 execution

## Baseline

The main checkout was at a later commit and Java 25, so investigation ran in a detached worktree at the immutable parser commit `0670b8cd5e17142f44ecd447e3674b831edf3dd9`. The worktree was clean for tracked files. Java 21.0.13.1 was explicitly selected; Maven 3.10.2 reported Java 21.0.13.1. The eight verified starter-pack PDF/JSON fingerprint pairs matched `docs/evaluations/starter-pack-ground-truth/ground-truth-manifest.json`. Phase 1.13–1.19 artifacts were left unchanged.

Only unchanged evaluation fixtures were copied into the ignored disposable worktree. No Java production/test source, parser behavior, reference label, or original PDF was edited.

## Frozen replay commands and outcomes

1. `mvn -B -Pevaluation verify` under Java 21: Surefire completed 157 tests with 0 failures, 0 errors, 2 skipped. Failsafe then errored at `StarterPackEvaluationIT.java:220` because `starter-pack/should_fail/blank_page.png` had not been copied into the disposable worktree. The eight labeled documents had already been processed and their diagnostics retained. This command exited 1 due fixture staging.
2. Copied the unchanged three should-fail images into the disposable worktree and ran `mvn -B -Pevaluation failsafe:integration-test failsafe:verify`: exit 0, 1 integration test passed, 0 failures/errors/skips. It reported eight completed and correctly classified documents and rejected all three should-fail inputs (HTTP 422).
3. A first invocation of the direct Failsafe command hit a Maven local-repository lock open error before tests. Retrying with authorized repository access succeeded. That was an environment access issue, not a test failure.

Raw logs and four per-paystub diagnostic snapshots are in `logs/`. The evaluation report is retained in `logs/frozen-evaluation-report.json`.

## Findings

The eight-document replay matched 34/72 scalar fields (47.22%) with zero incorrect extracted scalars. Paystub exact match was 20/40. All 20 misses were null, but their earliest loss differs: OCR/source augmentation gaps, missing label-based candidate generation, conservative layout association, table-wide header distance, a false numeric cell associated across a `Loan Amt Paid` label, and a separate OCR collection fallback gate for State Tax YTD.

All four source paystubs reconcile current-period arithmetic. The parser establishes reconciliation only on paystub_06 because the other three net-pay fields are null/unsupported. This is not an arithmetic failure.

## Independence and release

All four bank fixture outputs preserved 49/49 transaction matches. The data is synthetic and development-exposed. It is not independent validation. No security reviewer or sign-off evidence is available. Production remains NO-GO.

## Cleanup

The temporary `phase120eval` API container/network and detached worktree were removed after preserving the report and diagnostics under this phase directory. Pre-existing application and Docling containers were not stopped or changed.
