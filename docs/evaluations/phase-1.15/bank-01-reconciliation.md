# `bank_01` reconciliation

**Gate status: BLOCKED. Collection status remains `INCOMPLETE`.** No new
independent interpretation or authorized source evidence was available in
Phase 1.15.

## Evidence retained from the synthetic fixture audit

- Summary text source `#/texts/14`: “6 Checks and Other Debits.”
- Summary amount source `#/texts/15`: `$149.70`.
- Seven debit rows are present in the development labels and parser output.
- Six non-fee debit rows total `$148.20`.
- The separately itemized `$1.50` fee is supported by OCR sources
  `#/local_ocr/2/10` (“Fee Assessed”) and `#/local_ocr/2/11`
  (“By Non-TD Bank 1.50”). Including it makes the seven-row debit total
  `$149.70`.
- Synthetic row evaluation: 10/10 rows, no duplicate or false-positive row.

## Finding

The fee makes the amount match while the count remains six versus seven. This
is consistent with the summary counting six checks/other debits and treating
the fee separately, but the available statement does not define whether the
fee is included in the count. There is no independent statement owner,
reviewer, or authoritative convention available to distinguish summary scope,
statement inconsistency, or ground-truth category interpretation.

No transaction was discarded and no extraction behavior changed. The row
match does not verify the collection boundary. Keep `INCOMPLETE` until an
independent reviewer with authorized source access resolves the count scope and
confirms the transaction labels and totals.
