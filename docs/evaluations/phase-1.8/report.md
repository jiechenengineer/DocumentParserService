# Phase 1.8 data integrity report

**Release decision — NO-GO.** Representative bank statements with independently
reviewed labels are unavailable. The security assessment has not been performed.
The release thresholds cannot be established from the development fixtures.

## Changes

Payroll amounts now require an explicit association with the requested pay
period. YTD headers with currency suffixes are recognized. A nearby label cannot
establish a current amount by itself. The three historical failures are recorded
in [scalar root causes](scalar-root-causes.md) and covered by regression tests.

Collection assessment reconciles OCR fragments against extracted rows before
counting unresolved candidates. Matching requires the date, amount and description
or a corroborated check reference. Known summaries are recorded separately.
Source evidence can establish a missing date or balance sign when the same row
and an explicit statement period support it. The original table and OCR references
remain in diagnostics. Invalid dates are excluded, and partial rows remain marked
for review.

`trustAssessment.dataIntegrity` separates extraction status from verification.
Financial values require supported evidence, OCR agreement and applicable
reconciliation before verification. Collections require independent counts and
amounts with no unresolved candidates or balance conflicts. Missing evidence
leaves the result unverified. Human review remains the decision for these requests.

## Collection investigation

The Phase 1.7 assessments all returned INCOMPLETE. Several counted a second OCR
view of an already extracted table row as an unresolved transaction. The saved
development evidence was replayed before the live evaluation.

| Document | Original exact rows | Original evidence problem | Phase 1.8 replay |
| --- | ---: | --- | --- |
| bank_01 | 6/10 | Four missing rows, one false row and no reliable summary coverage | INCOMPLETE |
| bank_02 | 8/8 | OCR fragments duplicated extracted rows, with no reliable closing summary | UNKNOWN |
| bank_03 | 18/18 | Four balance conflicts caused by signs lost in table cells, and duplicate OCR fragments | COMPLETE |
| bank_04 | 9/10 | A date lost its month, and the source contained the full date. One partial row and duplicate OCR fragments blocked verification | COMPLETE |
| bank_05 | 12/12 | Counts and totals matched, but duplicate OCR fragments blocked verification | COMPLETE |
| bank_06 | 9/9 | Counts and totals matched, but duplicate OCR fragments blocked verification | COMPLETE |

`bank_01` still requires missing row recovery and reliable coverage evidence.
`bank_02` has no dependable independent summary count and amount. Its complete
row matches alone cannot establish collection completeness. The replay is a
diagnostic of saved source evidence. Live results may differ with OCR or model output.

The [before audit](collections-before.json) and [after audit](collections-after.json)
record counts, coverage, duplicate rates, conflicts and discovery reasons.

## Real bank validation

The [manifest and evaluation workflow](real-bank-data.md) is ready for a reviewed
corpus. No real bank documents have been acquired or scored. Precision, recall,
F1 and completeness for real bank statements remain unmeasured. Institution and
account type reports require the missing data. The payroll holdout was used to
investigate the three failures and cannot be reused as an independent holdout.

## Payroll replay

The saved 126 document payroll run contains 182 labeled gross and net amount
fields. The original results had 5 correct, 3 incorrect and 174 missing values.
Rechecking saved proposals and OCR assessments produced 4 correct, 0 incorrect
and 178 missing values. One previously correct value was also withheld. This is
an offline regression replay and does not measure new model behavior. See
[payroll replay](payroll-replay.json) and [the three failures](scalar-root-causes.md).

## Release gates

| Gate | Target | Result |
| --- | --- | --- |
| Real bank transaction precision | ≥99% | Unmeasured |
| Real bank transaction recall | ≥95% | Unmeasured |
| Real bank transaction F1 | ≥97% | Unmeasured |
| Verified collection completeness | ≥95% | See live development results below |
| Incorrect payroll scalar values | 0 | See regression results below |
| Development precision | No unexplained regression | See live development results below |
| Should-fail fixtures | 3/3 rejected | See test results below |
| Security assessment | Completed, no unresolved critical or high findings | Not performed |

## Verification

The live run used the final `phase-1.8` Docker image and processed all 12
development documents. It classified all 12 correctly and returned HTTP 200 for
each. All 12 were routed to human review. The 3 should-fail fixtures were
rejected with HTTP 422: blank source elements, a non-financial letter, and a
blurred paystub. None was accepted.

### Development results

| Metric | Phase 1.7 baseline | Phase 1.8 live | Phase 1.8 target |
| --- | ---: | ---: | ---: |
| Bank transaction precision | 62/64 (96.88%) | 63/63 (100%) | Real-world ≥99% |
| Bank transaction recall | 62/67 (92.54%) | 63/67 (94.03%) | Real-world ≥95% |
| Bank transaction F1 | 94.66% | 96.92% | Real-world ≥97% |
| Duplicate transactions | 0 reported | 0 | 0 |
| Collections verified complete | 0/6 | 4/6 (66.67%) | ≥95% |
| Scalar labeled exact matches | — | 38/104 (36.54%) | No incorrect accepted values |
| Scalar precision on emitted values | — | 38/38 (100%) | No incorrect accepted values |
| Document classification | 12/12 | 12/12 | 12/12 |
| Should-fail fixtures rejected | 3/3 | 3/3 | 3/3 |

Transaction precision and recall use exact date, description, amount and
direction matching. The development transaction precision improved from the
Phase 1.7 baseline. Recall remains 0.97 percentage points below the proposed
95% threshold. These synthetic documents do not establish real-bank performance.
Scalar accuracy covers the existing 104 labeled development fields. All 38
emitted values matched their labels. The three
payroll errors came from a separate 126-document holdout and are reported in
the payroll replay section below.

The 4 complete collections are bank_03, bank_04, bank_05 and bank_06. `bank_01`
has four missed transactions. `bank_02` has all 8 rows, but the source lacks
reliable independent summary coverage, so its collection status stays UNKNOWN.
The live run removed the false positive previously recorded for bank_01 and
recovered the missing date in bank_04. Bank_03's signed amount checks and all
three other complete collections had no balance discrepancies or duplicate
rows.

### Results by document type and synthetic institution

| Development document group | Documents | Transactions | Precision | Recall | F1 | Verified collections |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| Bank statements | 6 | 63/67 | 100% | 94.03% | 96.92% | 4/6 |
| Paystubs | 6 | Not applicable | Not applicable | Not applicable | Not applicable | Not applicable |

| Labeled synthetic institution | Documents | Transactions | Precision | Recall | F1 | Verified collections |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| TD Bank | 1 | 6/10 | 100% | 60% | 75% | 0/1 |
| Hometown Bank | 1 | 8/8 | 100% | 100% | 100% | 0/1 |
| Pine Tree Federal Credit Union | 1 | 18/18 | 100% | 100% | 100% | 1/1 |
| Atlantic Coast Savings | 3 | 31/31 | 100% | 100% | 100% | 3/3 |

Every development bank label identifies a checking account, so the available
account type breakdown contains checking statements only. These institution
names and documents belong to the synthetic development set. They do not count
as real bank validation.

### Test results

The final offline Maven run passed 152 tests with 0 failures, 0 errors and 2
skipped. The live integration run passed 4 tests with 0 failures, 0 errors and
0 skipped. The development evaluation processed all 12 fixtures, and the
integration report records all 3 should-fail fixtures rejected. The Phase 1.8
Python evaluation test and all 7 existing Phase 1.7 metric tests passed.

The [development result JSON](development-results.json), [collection audit](collections-after.json),
[baseline collection audit](collections-before.json), and
[payroll replay](payroll-replay.json) preserve the measured details.

## Remaining release gates

Phase 1.8 is not approved for production. Real-bank transaction quality is
unmeasured because there is no acquired, anonymized and independently reviewed
multi-institution corpus. The manifest format and evaluation command are ready,
but a populated manifest and external ground-truth review are still required.
The security assessment was not performed. That gate remains open. The
development completeness result is 66.67%, below the 95% target, and synthetic
transaction recall is 94.03%, below the proposed 95% target.
