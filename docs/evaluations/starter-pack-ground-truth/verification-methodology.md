# Verification methodology

Audit timestamp: 2026-12-25T23:08:14Z (UTC).

## Inventory and pairing

The audit enumerated every `.pdf` below `starter-pack/pdf/` and every `.json` directly under `starter-pack/labels/`. Pairing used each label's `id` and `files` metadata, corresponding PDF basenames, and source-page naming. `bank_01` and `bank_03` each have two single-page PDFs for one statement. `bank_05.pdf` and `bank_05.png.pdf` have identical SHA-256 bytes and count as one canonical source plus one duplicate filename.

## Source inspection

Original PDFs were rendered to PNG for direct visual review. Each source page was inspected independently of parser output. The audit compared each label's represented account/employer identity, dates, balances/payroll scalars, and every listed transaction or deduction row against the original page. For bank labels, transaction date, description, amount sign, and debit/credit class were checked. For payroll labels, period/date/frequency, gross/YTD gross, net, and listed deduction current/YTD amounts were checked. Arithmetic checks were performed for statement balance roll-forward and payroll gross less current deductions equals net where full labeled rows exist.

No parser, parser API, parser-generated diagnostics, or parser output was used to decide whether a label was correct. A local OCR helper was attempted but did not load its input in this environment; therefore OCR output was not used as audit evidence. Visual source inspection is the evidence basis. This is a single-agent review; no independent human reviewer or second-pass sign-off is recorded.

## Classification rule

`VERIFIED_GROUND_TRUTH` means the values and applicable row collection represented in the JSON were visually checked against the source and the label is sufficiently complete for the represented document type. `UNVERIFIED` means the label's included values may match, but material visible content is omitted, so it cannot serve as a complete parsed-document reference. No label was classified `LABEL_REQUIRES_CORRECTION` unless a concrete incorrect value was observed; no concrete incorrect value was observed in this audit. No missing/orphan/invalid source was found.

## Matching rules for future evaluation

For transactions, exact match requires same normalized ISO date, description after whitespace/case normalization only, signed decimal amount to cents, and debit/credit type. Records are paired one-to-one; duplicate predictions count as extra transactions. Precision denominator is predicted transaction rows; recall denominator is labeled transaction rows; F1 is harmonic mean. A document exact match requires all applicable labeled scalars and all transaction rows to match, with no extra or duplicate rows. Scalar field accuracy uses only explicitly verified scalar labels, with nulls counted only if the schema explicitly labels null. Payroll deductions match by normalized deduction type and exact current/YTD amounts. This audit did not run parser evaluation, so no scores or denominators are reported.
