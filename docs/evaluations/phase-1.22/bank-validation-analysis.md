# Bank validation

Independent external validation is **BLOCKED**. No independently sourced and labeled bank corpus was supplied. Existing public samples have incomplete labels, and the verified bank references are synthetic and development-exposed.

The fresh starter-pack replay matched 49/49 rows across bank_03 through bank_06, with zero missing, extra or duplicate rows. The balance roll-forward matched in all four documents. [Reference replay](reference-replay-results.json) records per-document counts. Rows were matched as multisets using date, whitespace/case-normalized description, amount in cents and debit/credit direction. Account association is only assessed at document level. Opening balance plus credits minus debits was compared with closing balance.

This result covers the existing bank-statement contract and fixture formats only. Checking, savings, card, pending, reversal, multi-institution and other real-world format coverage have not been established by this replay. No independent precision, recall, F1 or reconciliation estimate is available.
