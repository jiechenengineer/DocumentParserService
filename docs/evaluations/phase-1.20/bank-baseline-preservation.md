# Bank baseline preservation

The frozen replay preserved the Phase 1.19 bank result: `bank_03`–`bank_06` matched all **49/49** verified transaction rows. No reference transaction was excluded. The existing one-to-one matcher canonicalizes ISO date, description case/whitespace, signed cents derived from the predicted debit/credit direction, and direction. It separately checks amount magnitude and direction; matching is multiset-based, so duplicates cannot consume multiple expected rows.

| Document | Reference rows | Matched | Missing | Extra | Duplicate |
| --- | ---: | ---: | ---: | ---: | ---: |
| bank_03 | 18 | 18 | 0 | 0 | 0 |
| bank_04 | 10 | 10 | 0 | 0 | 0 |
| bank_05 | 12 | 12 | 0 | 0 | 0 |
| bank_06 | 9 | 9 | 0 | 0 | 0 |
| **Total** | **49** | **49** | **0** | **0** | **0** |

The current frozen replay report also records zero incorrect scalar values across the full eight-document reference set. This is development-exposed synthetic reference evidence, not independent external bank validation and not production accuracy. No bank parser behavior or matching rule was changed.
