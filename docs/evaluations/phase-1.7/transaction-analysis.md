# Transaction failure analysis

The Phase 1.6 synthetic holdout reported 0/8 exact transactions. The saved output
contains two exact rows on page 2 of hold_bank_a. The original scorer paired the
first missing rows with later rows sharing the description and consumed them.
Exact multiset matching yields 2/8. The historical 0/8 result is preserved.

| Document | Expected rows | Exact rows in saved output | Explanation |
| --- | ---: | ---: | --- |
| hold_bank_a | 4 | 2 | Page 1 has OCR date and amount at the same vertical position but no Docling table cells. Page 2 has a recognized table. The OCR fallback was disabled once any table was recognized. |
| hold_bank_b | 2 | 0 | OCR contains aligned date, description and debit values. There are no Docling table cells. The old text fallback requires a date at the start of a line and two amounts. |
| hold_bank_c | 2 | 0 | Same observed structure as bank_b. The date follows the description and the amount is a separate OCR element. |

The [row trace](phase16-transaction-trace.json) records source IDs, page, bounding
boxes, original expected rows, available exact outputs and categories. Six rows
were never offered to field validation. Two were accepted by the original extractor
and incorrectly scored by the original matcher. No evidence in these snapshots
establishes an OCR transcription error. The page 1 omission is a discovery and
pagination issue. The two evaluator findings are not extraction failures.

The old synthetic holdout is now a regression set. Its original labels, PDFs,
results and snapshots are preserved. It cannot serve as an untouched final holdout
for the new extractor. The new discovery tests use separately authored examples.

## Layout comparison

The development fixtures mostly use Docling tables or OCR lines containing a date,
description, amount and running balance. The regression examples include separated
OCR segments, one debit column, a different column order and a multipage statement.
The saved OCR has high reported confidence and readable values. A missing table
structure and fallback conditions explain the observed omissions more directly
than OCR quality. The sample is too small to estimate effects by institution,
currency or date convention.
