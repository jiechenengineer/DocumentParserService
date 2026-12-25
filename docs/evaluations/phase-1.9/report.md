# Phase 1.9 focused release validation

**Release decision: NO-GO.** The focused `bank_01` row recovery is implemented
and covered by regressions. `bank_02` remains unverified because its closing
statement boundary was not reliably captured by OCR. Independent real-bank
validation is still unavailable. The security review was not performed, and no
review owner is assigned.

## `bank_01` missing transactions

The saved Phase 1.8 run extracted 6 of the 10 labeled rows. The source pages
showed all four missed entries. The failures were row-discovery and field
association failures, not page-boundary or duplicate-suppression failures.

| Missing entry | Source evidence | Phase 1.8 failure | Phase 1.9 handling |
| --- | --- | --- | --- |
| Check #101, 2018-10-25, debit 17.75 | Page 1, `#/local_ocr/1/19`, `101 10/25 17.75` | Separate `Serial / Date / Amount` section was outside the transaction table, so no check record was proposed. | Parsed as Check #101 and retained the OCR row as evidence. |
| Check #102, 2018-10-25, debit 9.45 | Page 1, `#/local_ocr/1/20`, `102 10/25 9.45` | Same row-discovery failure. | Parsed as Check #102 and retained the OCR row as evidence. |
| Check #103, 2018-11-06, debit 18.00 | Page 1, `#/local_ocr/1/21`, `103 11/6 18.00` | Same row-discovery failure. | Resolved the year using the explicit statement period and retained the raw date text. |
| Fee Assessed By Non-TD Bank, 2018-11-07, debit 1.50 | Page 2, label `#/local_ocr/2/10`, `Fee Assessed`; amount and continuation `#/local_ocr/2/11`, `By Non-TD Bank 1.50`; date row `#/tables/1/data/table_cells/15` | OCR split the label and amount over separate lines. The amount fragment had no date, so association failed. | Associated the explicit fee label and amount with the immediately preceding same-page dated withdrawal. Both source strings are retained in evidence. |

The page continuation itself was present, so boundary detection did not cause
these four misses. The three check rows were excluded because they use a
different table shape. The fee line was rejected before a complete candidate
could be validated. No duplicate suppression was involved.

There is a separate completeness ambiguity. The statement summary says
`6 Checks and Other Debits` totaling `$149.70`. The seven labeled debit rows
sum to `$149.70`. The amount reconciles, while the count differs by one. The
implementation does not change this count policy or label seven transactions
as six. Even after all 10 rows are recovered, the collection must remain
unverified until this discrepancy is independently resolved.

## `bank_02` completeness evidence

The source is a one-page statement with an explicit January 1 to January 31
period, an opening balance of `$1,000.00`, eight transaction rows, and an
ending balance of `$848.99`. The eight extracted transaction rows include
running balances that reconcile through the final transaction to `$848.99`.
Their net movement also matches the opening-to-ending change.

The OCR snapshot did not reliably capture the final `Ending Balance` row. Its
footer date was read as `1/21/18` at 63% confidence, and the label as
`Ending RBalance` at 21% confidence. The `$848.99` on the final transaction
row is not independent evidence of the statement ending row. No explicit
transaction count or credit/debit totals were found. The service therefore
continues to return `UNKNOWN` for collection completeness. The count of eight
extracted rows alone is insufficient to verify completeness.

The final Phase 1.9 run still reports `bank_02` as UNKNOWN. The exact 8/8
transaction match and completeness evidence are in the [development result](development-results.json)
and [collection audit](collections-after.json).

## Verification and regression status

The new regressions cover each of the three check rows, the split fee, an
unrelated row rejected as a check, a same-row OCR date substitution matched to
structured evidence, and an eight-row collection with no independent summary
remaining unverified. Phase 1.8 current-period versus YTD regression tests are
included in the focused test run.

The final Phase 1.9 image processed all 12 development documents. Classification
was 12/12. Exact transaction matching improved from 63/67 in Phase 1.8 to 67/67
with zero false positives,
zero missed rows and zero duplicates. All four `bank_01` rows were recovered.
The six bank collections had 4 verified complete, 1 incomplete and 1 unknown.
All 12 documents remained routed to human review.

| Document | Exact rows | Collection result | Diagnostic |
| --- | ---: | --- | --- |
| bank_01 | 10/10 | INCOMPLETE | Summary has 6 debits, source rows have 7. Debit total matches at 149.70. |
| bank_02 | 8/8 | UNKNOWN | Ending balance row OCR is unreliable. No count or debit/credit summary totals. |
| bank_03 | 18/18 | COMPLETE | Independent count and amount totals match. |
| bank_04 | 10/10 | COMPLETE | Independent count and amount totals match. |
| bank_05 | 12/12 | COMPLETE | Independent count and amount totals match. |
| bank_06 | 9/9 | COMPLETE | Independent count and amount totals match. |

Aggregate transaction precision, recall and F1 are each 100% on these synthetic
development fixtures. Four of six collections verify complete, 66.67%, below
the 95% target. The proposed real-world thresholds require independent data,
so these development results do not satisfy that gate.

All 3 should-fail documents were rejected with HTTP 422: blank page, non-financial
letter, and blurred paystub. Scalar extraction produced 38/104 exact labeled
fields, with 0 incorrect emitted values. The Phase 1.8 payroll YTD regressions
remain in the passing test suite.

The full offline suite passed 157 tests with 0 failures, 0 errors and 2 skipped
on Java 21. The 3 live API integration tests passed. The Phase 1.8 Python
evaluation test and all 7 Phase 1.7 metric tests passed. The final live
development evaluation passed for all 12 fixtures and rejected all 3 should-fail
fixtures.

The [development results](development-results.json) and [collection audit](collections-after.json)
preserve the final measurements.

## Independent real-world corpus

No independently reviewed, anonymized real bank corpus is present in this
workspace. The public `bank_01` and `bank_02` sample pages are development
fixtures and are not treated as real-world evaluation data. Do not report their
results as bank deployment performance. The existing [corpus manifest and
evaluation workflow](../phase-1.8/real-bank-data.md) remains ready for a
separate reviewed set, but no such set has been acquired or labeled here.

Required result slices remain transaction precision, recall, F1, collection
completeness, and false-positive rate per institution. Keep the reviewed corpus
out of development and regression fixtures.

## Security release blocker

The security assessment was not performed. The review owner is **unassigned**.
Production remains blocked until an authorized security reviewer is named and
provides completion evidence. No security findings or absence of findings are
claimed by this report.

## Release gate summary

| Gate | Target | Phase 1.9 status |
| --- | --- | --- |
| `bank_01` four missing rows | 4 recovered, no false positives | 10/10 exact rows. Collection remains INCOMPLETE due 6 versus 7 debit count conflict |
| `bank_02` completeness | Supported by independent source evidence | Remains `UNKNOWN` |
| Development classification | 100% | 12/12 (100%) |
| Transaction precision | ≥99% | 67/67 (100%) on development set |
| Transaction recall | ≥95% | 67/67 (100%) on development set |
| Transaction F1 | ≥97% | 100% on development set |
| Verified collection completeness | ≥95% | 4/6 (66.67%) |
| Incorrect accepted payroll scalar values | 0 | 0/38 incorrect development values. Phase 1.8 replay retained |
| Should-fail fixtures | 100% rejected | 3/3 returned HTTP 422 |
| Independent real-world validation | Completed | Not available |
| Security review | Completed, 0 unresolved critical/high findings | Not performed; owner unassigned |

