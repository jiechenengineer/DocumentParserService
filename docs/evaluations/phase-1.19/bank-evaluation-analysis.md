# Bank evaluation analysis

## Result

The frozen run matched all 49 labeled transaction rows across the four verified synthetic bank statements: 49 true positives, zero missing, zero extra, zero duplicate. Precision, recall, and F1 are each 49/49 = 100% on this dataset. These results preserve the Phase 1.18 result and are not independent or production performance evidence.

| Document | Expected / predicted | Exact rows | Date | Description | Amount magnitude | Debit/credit | Balance |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| bank_03 | 18 / 18 | 18 | 18/18 | 18/18 | 18/18 | 18/18 | 2/2 summary balances; 16 row roll-forwards pass |
| bank_04 | 10 / 10 | 10 | 10/10 | 10/10 | 10/10 | 10/10 | 2/2 summary balances; 10 row roll-forwards pass |
| bank_05 | 12 / 12 | 12 | 12/12 | 12/12 | 12/12 | 12/12 | 2/2 summary balances; row balances not present |
| bank_06 | 9 / 9 | 9 | 9/9 | 9/9 | 9/9 | 9/9 | 2/2 summary balances; row balances not present |
| **Total** | **49 / 49** | **49** | **49/49** | **49/49** | **49/49** | **49/49** | **8/8 summary balances exact** |

## Matching method and denominators

Each expected transaction was paired one-to-one with a predicted transaction using a canonical tuple of ISO date, description normalized for case and whitespace, amount in cents with sign derived from the separate predicted debit/credit direction, and direction. Matching was one-to-one/multiset based, so a repeated predicted row could not satisfy two expected rows. Amount magnitude was also measured separately from direction. Expected rows were not filtered out. The four document row counts sum to all 49 reference transactions. Beginning/ending balance values were compared exactly; row-by-row roll-forward checks were only possible where the statement contained per-row balances.

All four statements' opening balance plus signed transactions reconcile to the printed closing balance. For bank_03: 7 credits / 11 debits, credits 7,793.02, debits 6,035.80, opening 1,407.84 and closing 3,165.06; 16 available running-balance checks pass. bank_04: 2 credits / 8 debits, credits 1,919.20, debits 4,619.35, opening 4,594.13 and closing 1,893.98; 10 checks pass. bank_05: 3 credits / 9 debits, credits 3,540.84, debits 5,020.94, opening 3,570.73 and closing 2,090.63. bank_06: 5 credits / 4 debits, credits 7,800.51, debits 2,490.03, opening 2,322.71 and closing 7,633.19. The latter two sources do not expose per-row running balances, so only summary roll-forward is claimed.

## Limitations

The evaluated banks are four synthetic, development-exposed starter-pack fixtures whose labels were visually checked against their PDFs. The audit had no independent reviewer sign-off. This is a small reference subset, not an independently sourced multi-institution corpus. The 49/49 score must not be generalized to real-world bank statements or production accuracy.
