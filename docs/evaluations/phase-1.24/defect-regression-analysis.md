# Defect and regression analysis

## Baseline

Phase 1.23 was copied into a separate checkout without modifying the historical worktree. The [baseline manifest](baseline-manifest.json) fingerprints the effective source tree, including uncommitted Phase 1.23 work. Its Git HEAD alone does not identify that baseline. The [implementation patch](implementation.patch) compares the new Java changes with the effective Phase 1.23 files.

## Date validation

Phase 1.23 withheld two previously correct starter-pack fields because a numeric date with two possible month/day interpretations was rejected. The affected documents are paystub_01 and paystub_02. The new rule requires a different explicitly associated date on the same page with an unambiguous numeric order. Conflicting orders, missing corroboration and evidence on another page still result in abstention. This is an inference about a document's notation and is not proof that every date on a page uses the same convention. The tests cover both orders and conflicting evidence.

## Supplementary payslips

The matcher now recognizes compact labels such as GrossPay, NetPayment and PaymentDate. It requires a bounded value and rejects multiple amounts. Monetary values still require independent OCR corroboration. No new employer-name heuristic or validation threshold was introduced. The supplementary set contains 30 previously exposed derived PDFs and 89 eligible fields. It is development evidence, and three documents have no eligible fields. See the [comparison](accuracy-comparison.json) for measured outcomes.

## Operational changes

Process-local aggregate processing counters and elapsed time are logged without document content. The release Compose override selects an explicitly supplied local image. The local verification scripts exercise review migration, restart, binary compatibility, write rollback and retry. These checks do not establish production capacity or independent approval.

## Limitations

The financial fixtures and supplementary set have been used in development. Independent bank and payslip accuracy remain unmeasured. Bank collection statuses are retained until independently supported. No claims are made about correctness of unlabelled fields.

## Additional observed fixture defects

The first OCR-enabled full replay failed on paystub_04 State Tax YTD. Docling
omitted the YTD table cell, but local OCR supplied separate label, current
and YTD cells on the same row. The new enrichment requires unique explicit
Current/YTD headers, matching row label and current amount, and aligned
high-confidence OCR cells. Conflicts or missing headers remain withheld.
The targeted fixture recovered 779.35 with its original OCR source ID.

A subsequent replay withheld paystub_04's pay period dates because OCR grouped
the two dates in one cell beside a separate Pay Period label. The matcher now
supports that explicit, aligned pair. Cross-page and unrelated cells remain
unsupported. The evaluation test records all regression violations before
asserting, preserving the existing acceptance rules and the 104-field denominator.

## Numeric OCR cell boundaries

The paystub_05 scan merges a gross-pay YTD number and the next column label
into one OCR observation. The verifier now takes the leading numeric token
only when that observation overlaps the exact Docling numeric cell at the
same position and a character-width estimate remains within the cell. It
still compares the recovered token independently and abstains on mismatch.
The fixture recovers 36109.92. A wrong value in the same cell is retained as
a mismatch and cannot be verified.
