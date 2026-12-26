# Phase 1.19 root-cause report

## Ranked findings

| Severity | Finding | Status | Confidence | Code change required? | Next action |
| --- | --- | --- | --- | --- | --- |
| High release blocker | No independent real-world bank validation or independent security sign-off | Confirmed from existing release gate | High | No parser change; external work | Obtain separately sourced, reviewed corpus and authorized security sign-off. |
| Medium | Paystub parser returns null for 20/40 verified scalar values | Confirmed; all 20 are omission/abstention, not wrong non-null values | High | Likely extraction/association code change | Separately authorize remediation; first preserve this audit as baseline. |
| Medium | `ReviewLifecycleTest` failed once with `REJECTED` expected and `IN_PROGRESS` actual | Confirmed one historical failure; not reproduced in Phase 1.19 | High for failure, medium-low for mechanism | Review workflow code likely if confirmed | Add diagnostic capture and deterministic ordering regression in a separate phase. |
| Low/Medium | State-tax YTD amount omitted on paystub_04 | Confirmed | High | Likely table association/capture change | Investigate source element/table cell discovery without changing this baseline. |
| Low | Parser reconciliation is only 1/4 despite source arithmetic passing 4/4 | Confirmed explanation: three parser net-pay values are null | High | Scalar extraction changes likely | Keep the distinction between source arithmetic and parser verification. |
| Informational | Bank 49/49 exact transaction result | Confirmed on the four synthetic fixtures only | High within dataset | None implied | Preserve as regression evidence; do not treat as independent validation. |

## Paystub scalar root causes

All 20 mismatches are actual `null`, with 14 `MISSING` and 6 `UNSUPPORTED`. There are no accepted but incorrect scalar values. The exact-match comparator is typed exact equality against the source-verified labels; because each mismatch is null, no date/currency/format normalization or numeric tolerance could make it equivalent. The labels are verified for these eight reference documents, so the observed differences are not currently classified as label ambiguity.

Main patterns:

- Employer names were visible in the employer block but had no accepted candidate on all four paystubs. Addresses were absent as candidates on paystub_03/04 and rejected for missing layout association on paystub_05/06.
- Paystub_04 period dates, pay date and frequency were visible in the page OCR/source but no candidate survived Docling/source-element discovery.
- Net pay was visible in all four PDFs but missing or unsupported in the mapped scalar output. paystub_03/04 had irrelevant/disclaimer candidates rejected while the labeled table value existed in the page; paystub_05 returned no candidate.
- paystub_05 gross YTD 36,109.92 was visibly labeled. A second candidate 17.43 from the separate “Loan Amt Paid” cell was treated as a conflicting supported candidate, indicating a row/column association defect.
- paystub_03 pay date had an available OCR label/value but date proposals were rejected as invalid format; its monthly frequency was not proposed.
- paystub_06 dates were visible in source text `#/texts/37`, but the scalar date fields returned no candidates.

These are extraction/association abstentions rather than unsafe wrong-value acceptance. No normalization policy change is indicated by the observed values.

## Deduction and reconciliation causes

The only unmatched deduction component is paystub_04 State Tax YTD: expected 779.35, actual null. Description/category and current amount 59.95 match; the row was neither omitted nor duplicated. Source page visibly has both current and YTD values, while the frozen diagnostics' source elements omitted the YTD cell.

All four source statements independently reconcile current-period arithmetic. The frozen parser's reconciliation passed only paystub_06 because the parser returned net pay for that document. For paystub_03/04/05, parser reconciliation is not established because net pay was null; this is not evidence of a failed arithmetic identity. paystub_05 has no printed YTD net value, so YTD reconciliation is not evaluable from the label.

## Evaluation methodology assessment

The scalar exact-match denominator is all 40 paystub scalars, ten from each verified paystub. No scalar was excluded. The deduction comparison is one-to-one by category, then exact current and YTD amounts; all 14 categories and current amounts matched, 13 YTD values matched. The bank comparator pairs all 49 rows one-to-one with normalized description and signed amount/direction; no row exclusions were found. No evidence of an evaluation matching defect was found in these checks.

One limitation is semantic scope: paystub scalar metrics cover ten document-level scalar fields. They do not score itemized earnings as an independent ground-truth collection. The paystub deduction audit does score all 14 labeled deduction rows. This limitation does not alter the reported scalar denominator.
