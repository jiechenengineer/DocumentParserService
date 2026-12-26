# Phase 1.19 execution

## Scope and environment

This was an investigation only. The evaluation ran from the frozen parser commit `0670b8cd5e17142f44ecd447e3674b831edf3dd9` in a disposable detached worktree. Java 21 was selected explicitly and Maven ran on that Java runtime. The full command was `mvn -B -Pevaluation verify`, with the evaluation API on `http://127.0.0.1:8081`. The full output is preserved at `logs/full-maven-verify-reproduction.log`; a command/timestamp/exit summary is at `logs/full-maven-verify-command-record.md`.

The run started at `2026-12-25T23:52:31Z`, ended at `2026-12-25T23:57:20Z`, and exited 0. Surefire reported 157 tests, zero failures, zero errors, and two skipped. Failsafe reported the evaluation integration test 1/1 passed. The build result was `BUILD SUCCESS`.

`ReviewLifecycleTest.approvalAndRejectionCanBeReopenedWithoutChangingMachineResult` was then run five times individually; all five passed. This does not erase the one failure in the preserved Phase 1.18 record. Its exact assertion and analysis are in `review-lifecycle-analysis.md`; complete historical failure output is copied to `logs/phase118-full-verify-review-failure.log`.

## Evaluation results

The eight verified starter-pack reference pairs were evaluated: bank_03–bank_06 and paystub_03–paystub_06. All eight completed and were classified correctly. The bank results were 49/49 exact transactions, zero missing, extra, or duplicate rows. Paystub scalar exact match was 20/40 (50%); all 20 mismatches were null values, with no incorrect non-null scalar accepted. Deductions matched 13/14 rows and 41/42 amount components; the one miss was paystub_04 State Tax YTD 779.35. Source arithmetic reconciled on all four paystubs; parser reconciliation was established for one of four because three returned null net pay. Details and denominators are in the JSON analyses and `bank-evaluation-analysis.md`.

All eight documents resulted in `HUMAN_REVIEW`. The four bank collections were marked complete by the frozen system; all four payroll collections remained `UNKNOWN`. The three should-fail fixtures were rejected with HTTP 422: blank page (`NO_USABLE_SOURCE_ELEMENTS`), nonfinancial letter (`DOCUMENT_TYPE_UNDETERMINED`), and blurred paystub (`DOCUMENT_TYPE_UNDETERMINED`).

## Evidence and limitations

The labels are source-checked starter-pack reference labels, but the documents are synthetic development fixtures already exposed to development/evaluation. They do not constitute independent external validation. No independent security reviewer or sign-off is present. The bank score is limited to these four statements and 49 labeled rows. The paystub comparison is limited to the ten scalar fields per document and the 14 labeled deduction rows.

No Java, test, parser behavior, verified label, or historical Phase 1.13–1.18 artifact was changed. Phase 1.17's original BLOCKED record remains unchanged. Phase 1.18's failure record remains intact; a copy of its full log is included here for analysis.
