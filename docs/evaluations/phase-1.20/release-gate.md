# Phase 1.20 release gate

| Gate | Result | Evidence |
| --- | --- | --- |
| Frozen parser commit | PASS | Detached isolated worktree resolves to `0670b8cd5e17142f44ecd447e3674b831edf3dd9`. |
| Java 21 / Maven Java 21 | PASS | Java 21.0.13.1; Maven 3.10.2 reports Java 21.0.13.1. |
| Java production/test diff empty | PASS | Frozen worktree has no tracked changes; no Java file modified. |
| Eight verified PDF/JSON fingerprints | PASS | All source PDFs and labels match `ground-truth-manifest.json` hashes. |
| Phase 1.13–1.19 historical records preserved | PASS | No previous phase artifact was edited. |
| Frozen Java unit suite in first full command | PASS | 157 tests, 0 failures/errors, 2 skipped. Full verify then errored in Failsafe because the disposable worktree was missing `starter-pack/should_fail/blank_page.png`. |
| Frozen Failsafe evaluation | PASS | After staging unchanged source should-fail fixtures, `failsafe:integration-test failsafe:verify` passed 1/1. Full report: 8/8 completed/classified; should-fail 3/3 rejected. |
| Paystub scalar replay | FAIL / gap analysis | 34/72 exact fields overall; 20/40 paystub scalars; 0 incorrect extracted values. All 20 mismatches are null. |
| Paystub deduction replay | PARTIAL | 13/14 deduction rows exact; State Tax YTD 779.35 missing while OCR source evidence exists. |
| Source paystub arithmetic | PASS | 4/4 source-current-period reconciliations. |
| Parser reconciliation | PARTIAL | 1/4 established; three net-pay fields unavailable. |
| Bank reference baseline | PASS on development subset | 49/49 exact; not independent external validation. |
| Independent bank validation | BLOCKED | No independent external bank corpus. |
| Independent security sign-off | BLOCKED | No authorized reviewer/sign-off evidence. |
| Production | **NO-GO** | External validation and security sign-off remain open; paystub omissions remain. |

The initial `mvn -B -Pevaluation verify` exit 1 was an evaluation-worktree fixture-staging error, not a test assertion or parser failure. The rerun executed the Failsafe goal directly after the missing original image was copied unchanged. This phase does not claim that a second full `verify` run passed.
