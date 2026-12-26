# Bank evidence and independent validation

**BLOCKED** for independent multi-institution validation. No authorized, independently labeled external corpus or reviewer sign-off was supplied. Precision, recall, F1, and completeness on real-world statements are unmeasured. Starter-pack results are development-exposed reference evidence.

## Source inspection

[Source evidence](bank-source-evidence.json) records original PDF hashes, visually transcribed totals and the limitations of this check. The rendered pages were inspected without using parser output as ground truth.

- bank_01: Six non-fee debit rows total $148.20. The separately itemized $1.50 fee brings debits to $149.70. The summary says six checks and other debits. The arithmetic $300.00 + $211.50 − $149.70 = $361.80 agrees with the ending balance. Whether the summary count excludes the fee is not independently confirmed. Retain INCOMPLETE.
- bank_02: $1,000.00 + $1,475.13 − $1,626.14 = $848.99. The visible footer reads $848.99. This manual reading provides a cross-check but lacks independent reviewer confirmation and does not change the parser's low-confidence footer evidence. Retain UNKNOWN.

These are authored starter-pack documents. Source inspection is not independent real-world validation or authorization to change completeness policy.
