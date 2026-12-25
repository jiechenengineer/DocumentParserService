# Phase 1.5 evaluation report

The final rebuilt API completed all 12 development documents. All 3 should-fail fixtures returned HTTP 422. All development decisions remain `HUMAN_REVIEW`. The run uses the same Ollama model and scoring weights as Phase 1.4.

## Scalar results

| Measure | Phase 1.4 | Phase 1.5 |
|---|---:|---:|
| Exact fields | 39/104 | 39/104 |
| Exact accuracy / recall | 37.50% | 37.50% |
| Precision of accepted labeled fields | 100% | 100% |
| Incorrect accepted values | 0 | 0 |
| EXTRACTED / MISSING / UNSUPPORTED | 39 / 52 / 13 | 39 / 53 / 12 |

All 39 Phase 1.4 exact fields remained exact, including the 30 from Phase 1.3. The scalar denominator remains 104. Status transitions are in [run-summary.json](run-summary.json).

## Collection results

The original Phase 1.4 reference is preserved. These are the comparable results using that reference and the same description normalization. Repeated descriptions are paired by date and amount when available. Amount magnitude and direction are scored separately.

| Collection | Phase 1.4 exact | Phase 1.5 exact | Phase 1.5 field accuracy |
|---|---:|---:|---:|
| Transactions | 19/67 | 62/67 | 93.66% |
| Earnings | 2/7 | 6/7 | 85.71% |
| Deductions | 11/24 | 23/24 | 95.83% |
| Employer contributions | 0/5 | 4/5 | 80.00% |

The visually reviewed reference also includes four deductions on paystub_01, the visible State Tax YTD on paystub_04, and the printed Medicare Tax label on paystub_05. The general benefits section on paystub_05 does not explicitly identify an employer payer, so Group Term Life is recorded separately as unclassified. This reference has 28 deductions and 4 explicitly employer-paid rows. Its results follow.

| Collection | Exact rows | Field accuracy | Description-matched row coverage | Duplicate rate |
|---|---:|---:|---:|---:|
| Transactions | 62/67 | 93.66% | 94.03% | 0.00% |
| Earnings | 6/7 | 85.71% | 85.71% | 0.00% |
| Deductions | 26/28 | 95.24% | 96.43% | 0.00% |
| Employer contributions | 4/4 | 100.00% | 100.00% | 0.00% |

Transaction direction matched 63/67 reference rows. Payroll category accuracy was 37/37 matched rows. The output contained 356 populated collection values, all with source references. The accepted-value audit found zero mismatches on paired rows and zero unpaired output rows against the reviewed reference. Missing fields and rows remain omissions. These measurements apply to the development fixtures and do not establish a guarantee on unseen documents.

## Per-document results

| Document | Scalar exact | Transaction / earnings / deduction / employer exact | Completeness | Reconciliation |
|---|---:|---|---|---|
| bank_01 | 1 | T 6/10 | UNKNOWN | UNKNOWN |
| bank_02 | 0 | T 8/8 | UNKNOWN | UNKNOWN |
| bank_03 | 3 | T 18/18 | UNKNOWN | UNKNOWN |
| bank_04 | 3 | T 9/10 | INCOMPLETE | UNKNOWN |
| bank_05 | 3 | T 12/12 | COMPLETE | transactionMovementReconciliation |
| bank_06 | 5 | T 9/9 | COMPLETE | transactionMovementReconciliation |
| paystub_01 | 2 | E 2/2, D 3/4 | UNKNOWN | UNKNOWN |
| paystub_02 | 2 | E 0/1, D 10/10, C 4/4 | UNKNOWN | UNKNOWN |
| paystub_03 | 5 | E 1/1, D 4/4 | UNKNOWN | earningsToGross, deductionsToReportedTotal |
| paystub_04 | 3 | E 1/1, D 3/4 | UNKNOWN | earningsToGross, deductionsToReportedTotal |
| paystub_05 | 6 | E 1/1, D 4/4 | UNKNOWN | earningsToGross |
| paystub_06 | 6 | E 1/1, D 2/2 | UNKNOWN | payrollGrossLessDeductionsEqualsNet, earningsToGross, deductionsToReportedTotal |

## Root causes and changes

- **Transaction dates and rows.** Month-first and day-first dates lacked a grounded statement year. The parser now uses explicit statement periods, handles check-number grids, and preserves transaction order. A missing check description can be recovered only from a unique OCR row with matching date and amount and an explicit check-number header. Wrapped OCR descriptions retain continuation evidence. Two repeated descriptions are paired by date and amount during scoring.
- **Direction.** Generic amount columns lacked a reliable sign. Direction now uses explicit columns, signs, description cues, a matching OCR row under an explicit section heading, or a reconciled running balance. Conflicting or insufficient evidence remains unresolved.
- **Payroll columns and categories.** Side-by-side tables and merged cells caused a salary label to be attached to benefit amounts. Section headers now delimit each category and current/YTD columns. Explicit employer-paid benefits are separate from deductions and earnings. General benefits information is not assigned a payer. Totals are excluded from line items. A unique OCR label reading can replace a one-character Docling label disagreement when both amounts agree; both readings are retained in diagnostics. No amount is corrected.
- **Coverage and reconciliation.** Independent statement counts and totals are compared with extracted rows. Missing records yield `INCOMPLETE`; unresolved running balances or insufficient evidence yield `UNKNOWN`. Payroll sums are compared with independently labeled summaries where available.

The [pre-change audit](pre-change-collection-audit.md) and [field audit](phase-1.4-field-audit.json) retain expected and actual values, source references, row and column information, candidate OCR lines and recoverability notes. OCR text matches in that audit are candidates for review and do not establish spatial association. The original Phase 1.4 snapshots used for the audit were selected from the retained diagnostic executions and reproduce its 19/67, 2/7, 11/24 and 0/5 row results.

## Completeness and reconciliation

Bank_05 and bank_06 reached `COMPLETE` after independent credit/debit counts and totals matched. Their balance equations passed with deltas of 0.00. Bank_04 is `INCOMPLETE` because the dated transaction row could not be fully recovered and the debit count and total do not reconcile. Bank_03 has matching counts and totals but four running balance conflicts, so it remains `UNKNOWN`. Bank_01 and bank_02 lack sufficient independent count and total evidence. All six payroll collections remain `UNKNOWN`.

Transaction movement passed for 2/6 bank statements and remained unknown for 4/6. Payroll gross less reported deductions equaled net for paystub_06; 5/6 remained unknown. Earnings-to-gross passed for 4/6, and deductions-to-reported-total passed for 3/6. Employer contribution totals remained unknown for all six. The legacy scalar balance/net rule remains unknown for all 12 because its required scalar inputs were unavailable. Arithmetic passes do not establish full collection coverage.

## Remaining limitations

- Bank_01 has 4 missing transaction rows. Bank_04 has one date that the parser did not recover from the OCR row. The coverage check excludes that undated debit and reports the resulting count and amount shortfall.
- Paystub_01 is missing a low-confidence Social Security deduction. Paystub_02 has no extracted earnings row. Paystub_04 State Tax lacks the YTD amount in the mapped row despite a visible source value.
- General benefits information on paystub_05 does not identify the payer. It is excluded from the reviewed employer denominator and remains visible in the original-reference comparison.
- Payroll section completeness and employer totals are not independently established. Held-out evaluation remains pending. The service continues to require human review.
- Collection processing now requests page OCR for both document types. This adds local processing time and diagnostic storage, especially for long documents.

## Verification and files

- Offline Maven suite and live integration suite passed with 119 offline tests, 2 existing skips, and 3 live tests. The evaluation test passed with all 12 development fixtures and 3 rejections.
- Implementation changes are in `CollectionExtractor.java`, `Assessment.java`, `DocumentController.java` and `Domain.java`. Tests are in `PhaseOnePointFourTest.java` and `PhaseOnePointFiveTest.java`.
- Evaluation scripts are `evaluate_collections.py`, `audit_collections.py` and `report_phase15.py`. The README contains the rebuild and evaluation commands.
- [Scalar results](scalar-evaluation.json), [collection results](collection-accuracy.json), [original-reference comparison](collection-accuracy-phase14-reference.json), [reviewed reference](collection-ground-truth.json) and [per-document summary](run-summary.json) are retained here. Raw request diagnostics remain in the local ignored `target/evaluation-diagnostics/` directory.
