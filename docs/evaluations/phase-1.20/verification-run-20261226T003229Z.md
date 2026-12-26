# Phase 1.20 verification run — 2026-12-26 00:32 UTC

## Prerequisite checks

- Frozen isolated worktree: `0670b8cd5e17142f44ecd447e3674b831edf3dd9` — PASS.
- Worktree tracked status empty — PASS.
- Java production/test diff — empty.
- Java: OpenJDK 21.0.13.1 — PASS.
- Maven 3.10.2 runtime: Java 21.0.13.1 — PASS.
- Ground-truth manifest fingerprints: all 18 listed PDF/JSON files match — PASS.
- Phase 1.13–1.19 artifacts — preserved.

Full command evidence is in `logs/baseline-checks.log`.

## Executions

| Command | Result | Details |
| --- | --- | --- |
| `mvn -B -Pevaluation verify` | FAIL (fixture staging) | Surefire: 157 tests, 0 failures/errors, 2 skipped. Failsafe errored while reading the first should-fail image because the unchanged `starter-pack/should_fail/blank_page.png` had not been staged in the disposable worktree. No parser assertion failed. Full log: `logs/frozen-evaluation-first-run.log`. |
| `mvn -B -Pevaluation failsafe:integration-test failsafe:verify` | PASS | After staging the three unchanged should-fail images, Failsafe ran 1 test, 0 failures/errors/skips; exit 0. Eight reference documents completed and were classified correctly; all three should-fail documents returned HTTP 422. Full log: `logs/frozen-failsafe-success.log`. |
| First direct Failsafe invocation | BLOCKED before test execution | Maven could not open a lock in the shared local repository. Retried with authorized repository access; the successful run above is preserved. |

The complete frozen replay report is `logs/frozen-evaluation-report.json`. Individual paystub diagnostics are retained as `logs/paystub_03.json` through `logs/paystub_06.json`; bank diagnostics are retained as `logs/bank_03.json` through `logs/bank_06.json`.

## Replay results

- 8/8 documents completed and classified correctly.
- Overall scalar exact match: 34/72 (47.22%).
- Paystub scalar exact match: 20/40.
- Incorrect accepted scalar values: 0.
- Bank transaction rows: 49/49, with zero missing, extra, or duplicate rows.
- Should-fail fixtures: 3/3 rejected (HTTP 422).
- Source current-period paystub arithmetic: 4/4 reconciles.
- Parser reconciliation: 1/4 established; three net-pay fields unavailable.

This run is supplementary diagnosis on synthetic, development-exposed documents. It does not establish independent validation or production accuracy.
