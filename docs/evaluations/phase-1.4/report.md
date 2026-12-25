# Phase 1.4 evaluation report

## Run and outcome

The final run rebuilt and recreated the API image, then ran `mvn -Pevaluation verify` against all 12 development documents and all 3 should-fail fixtures. All 12 development documents completed and matched their expected document type. All three should-fail fixtures returned HTTP 422: blank page (`NO_USABLE_SOURCE_ELEMENTS`), non-financial letter (`DOCUMENT_TYPE_UNDETERMINED`), and blurred paystub (`DOCUMENT_TYPE_UNDETERMINED`). Every development document remains `HUMAN_REVIEW`.

## Scalar comparison

The denominator remains the original 104 scalar labels.

| Measure | Phase 1.3 baseline | Phase 1.4 |
| --- | ---: | ---: |
| Exact scalar fields | 30/104 | 39/104 |
| Exact accuracy | 28.85% | 37.50% |
| Incorrect accepted scalar values | 0 | 0 |
| EXTRACTED | 30 | 39 |
| MISSING | 53 | 52 |
| UNSUPPORTED | 12 | 13 |
| UNREADABLE | 9 | 0 |
| Classification | 12/12 | 12/12 |
| Should-fail rejected | 3/3 | 3/3 |

All 30 previously exact fields stayed exact. Exact matches increased in paystub_02 (+1), paystub_03 (+2), paystub_04 (+2), paystub_05 (+1), and paystub_06 (+3). Nine prior UNREADABLE values transitioned to EXTRACTED after independent OCR corroboration. Five fields moved from MISSING to UNSUPPORTED and four moved from UNSUPPORTED to MISSING as candidate availability and rejection reasons changed; none were accepted as values. There are no scalar false positives.

The final status transitions by field are: `UNREADABLE→EXTRACTED` 9; `MISSING→UNSUPPORTED` 5; `MISSING→MISSING` 48; `EXTRACTED→EXTRACTED` 30; `UNSUPPORTED→UNSUPPORTED` 8; `UNSUPPORTED→MISSING` 4. No previously exact extraction regressed.

## Seven OCR regressions

The seven additional UNREADABLE fields were not caused by orientation or a preprocessing regression. All seven pages were processed with the existing 200 DPI PDF render and Tesseract `--psm 3`; page rotation was 0 and the source cells and OCR readings were legible. Docling retained table cell IDs and coordinates. The verifier reduced page OCR to line text, then required a label reference from that line. When the line contained a label plus Current and YTD values, `EvidenceSupport.recoverAll` did not return a field-specific reference, and `NumericVerifier` rejected the value with `NO_LABELED_REFERENCE`/`OCR_UNCERTAIN`.

Phase 1.4 retains word-level OCR confidence and coordinates. It corroborates a proposal only when a high-confidence numeric OCR word overlaps the already grounded Docling cell and agrees exactly with the proposed number. The confidence floor is 85. No digits are repaired.

| Document / field | Docling source text | Independent OCR reading (confidence) | Phase 1.4 result |
| --- | --- | --- | --- |
| paystub_03.grossEarnings | `5168.78` | `5168.78` (96.6–96.9) | EXTRACTED, 5168.78 |
| paystub_03.grossEarningsYtd | `41350.24` | `41350.24` (90.1–91.6) | EXTRACTED, 41350.24 |
| paystub_04.grossEarnings | `1671.75` | `1671.75` (95.8–96.4) | EXTRACTED, 1671.75 |
| paystub_04.grossEarningsYtd | `21732.75` | `21732.75` (90.5–92.1) | EXTRACTED, 21732.75 |
| paystub_05.grossEarnings | `$ 3282.72` | `3282.72` (94.2–96.7) | EXTRACTED, 3282.72 |
| paystub_06.grossEarnings | `2735.73` | `2735.73` (96.3–96.6) | EXTRACTED, 2735.73 |
| paystub_06.grossEarningsYtd | `38300.22` | `38300.22` (89.8–91.5) | EXTRACTED, 38300.22 |

Representative trace: paystub_03 gross maps from Docling table cell `#/tables/0/data/table_cells/11` (`5168.78`) associated with the `Gross Pay` row. The independent OCR token `5168.78` overlaps that cell, reads 96.9 confidence on the matching line, and the mapped output is `EXTRACTED 5168.78` with `SPATIAL_CELL_CORROBORATION`. The same diagnostic snapshot retains the source text, page, OCR TSV, confidence, candidate decisions, and mapped value.

The validator also rejected the OCR disagreement in paystub_02: Docling proposed `8678.81`, while the rendered page OCR read `$678.81`. That proposal was not accepted. The paystub_05 YTD field remains UNSUPPORTED because `36109.92` and `17.43` are both readable but are competing field candidates; the system preserves that ambiguity.

## Collection ground truth and accuracy

The reference is separate from `starter-pack/labels/`. It includes manually transcribed transaction rows for bank_01 and bank_02, existing authored transaction references for bank_03 through bank_06, manually transcribed paystub earnings and contribution rows, and the available deduction references. Payroll references are explicitly partial where the fixture labels do not establish all line items. The evaluator uses one-to-one matching by normalized exact description, compares transaction amount magnitude separately from direction, and does not use evidence presence as a correctness proxy.

| Collection | Expected rows | Exact rows | Exact row accuracy | Field accuracy | Predicted rows | Duplicate output rows |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| Bank transactions | 67 | 19 | 28.36% | 64.93% | 55 | 1 |
| Earnings | 7 | 2 | 28.57% | 28.57% | 5 | 0 |
| Deductions | 24 | 11 | 45.83% | 45.83% | 11 | 0 |
| Employer contributions | 5 | 0 | 0.00% | 0.00% | 1 | 0 |

Bank transaction field matches were 22/67 dates, 52/67 descriptions, 52/67 amounts, and 48/67 directions. Every populated collection field in the evaluated output had source evidence: 235/235. Evidence provenance establishes where a value came from, not that the value is correct.

Per-document transaction exact matches were bank_01 0/10 (6 rows predicted), bank_02 6/8 (8 predicted), bank_03 0/18 (18 predicted), bank_04 0/10 (6 predicted), bank_05 6/12 (8 predicted), and bank_06 7/9 (9 predicted). Bank_02 used the OCR text-line fallback; the remaining errors include date interpretation and row description mismatches. Bank_03 returned all labeled rows but every date differed from reference. Paystub_05/06 produced no expected earnings or deduction rows. The scorer normalizes case and punctuation, but performs no fuzzy description matching. The scorer normalizes case and punctuation, but performs no fuzzy description matching. One duplicate transaction signature was found.

## Reconciliation and completeness

Final collection statuses were `INCOMPLETE` for 5 documents and `UNKNOWN` for 7; none reached `COMPLETE`. The assessment now reports transaction movement and payroll gross-minus-deductions checks separately. All 6 bank transaction checks and all 6 payroll checks remain UNKNOWN because collection completeness and/or required inputs are not independently established. The existing scalar balance reconciliation was UNKNOWN for all 12 documents in this run. No UNKNOWN check is treated as PASS, and all documents remain human-review only.

The API emits `COMPLETE`, `INCOMPLETE`, or `UNKNOWN` for collection completeness and a separate extraction status. Parsed rows alone do not prove completeness. Reconciliation diagnostics retain known signed transaction totals or known deduction sums but do not correct values or promote an incomplete collection.

## Remaining semantic failures and limits

The scalar evaluator reports 12 semantic association failures (up from 8 in Phase 1.3) and 18 fields with at least one rejected candidate. The failures are `bank_02.beginningBalance`, `bank_02.endingBalance`, `paystub_01.employerName`, `paystub_01.employeeName`, `paystub_02.employerName`, `paystub_02.employerAddress`, `paystub_02.employeeName`, `paystub_02.endDate`, `paystub_02.netPay`, `paystub_04.employerName`, `paystub_05.grossEarningsYtd`, and `paystub_05.netPay`. They remain missing or unsupported rather than becoming incorrect extracted values. Main causes are OCR-corrupted labels/values, missing explicit layout relationships, and conflicting candidates.

Collection accuracy remains below production quality. The extractor still misses rows and dates, has limited rotated/OCR table reconstruction, and does not establish multi-page completeness. Paystub side-by-side sections and merged description/amount cells remain difficult. Ground truth for payroll rows is partial, so these reported payroll denominators cover only explicitly referenced rows. Held-out evaluation remains pending. Do not use these results for automatic document acceptance.

## Tests and artifacts

- Offline Maven suite: 108 tests, 0 failures, 0 errors, 2 existing skips.
- Live integration suite: 3 tests, 0 failures.
- Development evaluation: 12/12 completed, 0 incorrect extracted scalar values.
- Should-fail evaluation: 3/3 rejected with HTTP 422.
- Development diagnostics: 12 persisted snapshots; the three should-fail diagnostics are retained locally under `target/evaluation-diagnostics/`.

Machine-readable scalar results are in [scalar-evaluation.json](scalar-evaluation.json), with per-field status transitions in [scalar-status-transitions.json](scalar-status-transitions.json). Collection ground truth and metrics are in [collection-ground-truth.json](collection-ground-truth.json) and [collection-accuracy.json](collection-accuracy.json). Raw per-request OCR and source snapshots remain under the ignored local `target/evaluation-diagnostics/` directory. Re-run collection scoring with `python3 scripts/evaluate_collections.py` after the live evaluation.
