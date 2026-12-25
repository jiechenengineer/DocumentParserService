# Phase 1.7 evaluation and release report

**Decision: NO-GO.** Representative independently labeled bank statements and the
required security review are unavailable. The supplementary payroll corpus cannot
establish transaction performance on real bank statements. No production approval
is implied by passing regression tests.

## Scope and evidence

The baseline is commit `ced10fd422535be6db54c216b898e2f06d59d53e`.
The original synthetic holdout is now a regression set. Its saved historical output
and original labels remain unchanged. See [transaction analysis](transaction-analysis.md)
and [row trace](phase16-transaction-trace.json). The historical scorer consumed
later exact matches while matching partial rows. Exact multiset matching recovers
two existing exact rows from the saved output. This is a scoring correction, not
an improvement in extraction. Six rows were absent from the original output.

## Implementation

OCR row discovery uses geometry and column anchors, carries a header across adjacent
pages, distinguishes amount and balance columns, and rejects ambiguous dates,
amounts and directions. It preserves source references and does not suppress
identical transactions at different positions merely because their values match.
The existing table extraction path remains in place. Discovery requires a usable
header for the new OCR path; layouts without one, rows split across pages and
separate account collections are not fully supported. Diagnostics record row
decisions and boundaries. Unresolved candidates prevent verified completeness.

Collection assessment and financial reconciliation remain separate from row
extraction. A row can be correct while its collection remains incomplete. A
reconciliation discrepancy is a diagnostic and never changes extracted amounts.
The API retains the original flat transaction list. Collection membership and
cross-page continuation need further work for complex statements.

Review lifecycle events and field corrections are stored separately from machine
results. Review revisions and submission identifiers detect conflicting or repeated
submissions within one API process. The file store is not a distributed lock.
Retries use bounded exponential backoff and jitter for recognized transient processing
failures, and stage outcomes are persisted in the diagnostic snapshot. Interrupted
unfinished stages can run again; stage checkpointing and multiworker recovery are
not established.

## Evaluation method

`scripts/evaluate_phase17.py` matches exact transaction tuples as multisets before
diagnostic partial matches. The tuple uses date, normalized description, amount
magnitude and direction. Precision and recall use all predicted and expected rows,
respectively. F1 uses the combined counts. Document mean recall is also reported.
An absent collection assessment never counts as verified complete. Boundary page
span is measured only when labeled pages are available. Wilson intervals are shown
for row precision and recall; small samples do not establish generalization.

The supplementary [Payslips corpus](../../../datasets/payslips-layout-v1/README.md)
contains anonymized text and word boxes from a pinned upstream revision. The
renderer produces approximate PDFs. The original images, bank transactions,
template identifiers and a local second review are unavailable. Customer groups
are separated across splits. Only unambiguous mapped scalar labels are scored.
It cannot establish scan accuracy or transaction generalization. No real bank
holdout was obtained. A potential bank corpus requires a separate license and
independent labels before use. The [Kled bank statements catalog](https://www.kled.ai/datasets/bank-statements)
describes one licensed source. No data from that catalog was obtained or evaluated.

The supplementary validation split completed all 30 requests. Classification was
27/30, with three undetermined outcomes. It matched 6/89 labeled scalar fields
(6.74%) with no incorrect populated labeled values. The remaining 83 were missing
or unavailable after failed processing. All documents stay in the denominator.
See [validation results](payslips-validation-results.json) and
[run metadata](payslips-validation-run.json). The final split is evaluated without
changing the implementation based on its results.
The supplementary development split contains 455 pages and was not run. The
development metrics in this report refer to the original 12 fixtures.

The frozen supplementary holdout completed 126 requests. It classified 104/126
as paystubs and returned 22 undetermined outcomes. It matched 13/352 labeled
scalar fields (3.69%). Of 16 populated labeled values, 3 were incorrect and
336 labels were missing. Precision was 81.25%, recall 3.69% and F1 7.07%.
The incorrect values were two gross earnings fields and one net pay field.
All 104 completed responses requested human review. No bank transaction metrics
can be calculated from this corpus. These failures have not been used to tune
the implementation. See [holdout results](payslips-holdout-results.json),
[field breakdown](payslips-holdout-fields.json) and
[run metadata](payslips-holdout-run.json).

Confidence reports use observed evidence signals and leave-one-document-out
empirical bins. They include reliability diagrams, Brier and expected calibration
error where peers exist, and candidate threshold measurements. They do not establish
probabilistic calibration or change acceptance policy. Sparse bins abstain.

## Reproduction

See the Phase 1.7 commands in [README](../../../README.md). Reports use all labeled
documents, including failures. Raw snapshots remain in the local output directories.
Final holdout evaluation must use a frozen implementation and must not drive tuning.

## Development results

The 12-document run completed and classified all documents correctly. Scalar
accuracy was 39/104 (37.5%) with no incorrect populated labeled fields. All 12
responses requested human review. The three previous should-fail fixtures were
rejected by the Maven evaluation suite.

| Metric | Phase 1.6 | Phase 1.7 |
| --- | ---: | ---: |
| Transaction exact recall | 62/67 (92.54%) | 62/67 (92.54%) |
| Transaction precision | 62/63 (98.41%) | 62/64 (96.88%) |
| Transaction F1 | 95.38% | 94.66% |
| Collection discovery | 6/6 | 6/6 |
| Verified complete collections | 2/6 | 0/6 |
| Classification | 12/12 | 12/12 |

The Phase 1.6 counts above use the same exact multiset scorer. In `bank_01`,
an OCR row containing `n/14` and a balance was emitted as a credit. Four expected
rows were absent. In `bank_04`, a table row was emitted with a null date, so it
did not match the labeled transaction. All six bank collections remain incomplete.
These failures need correction before the precision and completeness gates can pass.
See [development results](development-results.json) for per-document counts.

The `bank_01` false positive cites OCR element `#/local_ocr/2/15` with text
`10/25 233.05 n/14 361.80`. Its description is not a reliable transaction
description and the amount association is not established. The `bank_04` row
uses table cells on page 1 but has a null date. Reject incomplete rows and
ambiguous financial associations before emitting transactions. Review the
existing table and OCR paths together when addressing these failures.

## Synthetic regression results

The six former holdout documents classified correctly. Scalar accuracy remained
33/37 (89.19%) with zero incorrect labeled values. All eight transaction rows
matched, with zero extra or duplicate rows. Precision, recall and F1 were 100%
on this small regression set. The 95% Wilson interval for precision and recall
is 67.56–100%. Collection discovery and labeled page span were correct for 3/3
bank documents. None of the three collections was verified complete. These
fixtures were used to diagnose the original failure and cannot demonstrate
independent real world performance. See [saved results](synthetic-regression-results.json).

## Payroll collections

Payroll rows are scored separately from bank transactions using exact multisets
of normalized description, amount and year to date amount. Development matched
6/7 earnings, 26/28 deductions and 4/4 employer contributions. The synthetic
regression matched 1/3 earnings and 1/3 deductions. Two extra deduction rows were
reported there. These results do not establish collection completeness.
Unclassified benefits are outside these labeled categories and need review.

## Collection assessment

| Document | Coverage | Balance checks | Balance conflicts | Unresolved rows | Final status |
| --- | --- | ---: | ---: | ---: | --- |
| bank_01 | UNKNOWN | 0 | 0 | 0 | INCOMPLETE |
| bank_02 | UNKNOWN | 0 | 0 | 0 | INCOMPLETE |
| bank_03 | COMPLETE | 12 | 4 | 0 | INCOMPLETE |
| bank_04 | INCOMPLETE | 10 | 0 | 1 | INCOMPLETE |
| bank_05 | COMPLETE | 0 | 0 | 0 | INCOMPLETE |
| bank_06 | COMPLETE | 0 | 0 | 0 | INCOMPLETE |

Coverage alone does not establish completeness. In particular, no reliable
reconciliation was available for several statements. This conservative result
needs labeled boundaries and reliable totals to establish completeness in practice.

Development operational measurements were collected while supplementary evaluation
requests were also running. Median latency was 28.7 seconds and p95 was 51.6 seconds.
No retries were recorded in these 12 snapshots. Human correction rate and cost
per document were not measured.

## Release comparison

| Metric | Phase 1.6 | Phase 1.7 |
| --- | ---: | ---: |
| Scalar accuracy, synthetic regression | 89.19% | 89.19% |
| Incorrect labeled scalar values, original synthetic fixtures | 0 | 0 |
| Incorrect labeled scalar values, supplementary holdout | N/A | 3 |
| Transaction accuracy, development | 92.54% | 92.54% |
| Transaction accuracy, synthetic regression | 0% historical, 25% rescored | 100% |
| Transaction precision, real bank statements | N/A | Not measured |
| Transaction recall, real bank statements | N/A | Not measured |
| Transaction F1, real bank statements | N/A | Not measured |
| Collection discovery, synthetic regression | 1/3 | 3/3 |
| Verified completeness, synthetic regression | 0/3 | 0/3 |
| Classification, development and synthetic regression | 18/18 | 18/18 |
| Review persistence | Implemented | Single-process tests passed |
| Confidence calibration | Implemented | Evaluated on observed candidates |
| Retry reliability | Implemented | Bounded retry tests passed |
| Security review | Not performed | Not performed |
| Offline tests | 127 passed, 2 skipped | 142 passed, 2 skipped |
| Live integration tests | 3 passed | 3 passed |
| Should-fail fixtures | 3/3 rejected | 3/3 rejected |

The precision and completeness targets fail on development data. Before another
release attempt, resolve the false transaction associations, establish reliable
collection boundaries and obtain independently reviewed bank labels and totals.
Then evaluate on a new untouched representative holdout. Verify crash recovery,
multiworker behavior and review persistence in the deployment environment.
The mandatory security review remains outstanding.

