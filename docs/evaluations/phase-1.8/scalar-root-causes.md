# Payroll scalar errors

The Phase 1.7 supplementary holdout and its original scores remain frozen. The
three failures below are now regression cases. The tests use independently
constructed table layouts. These cases cannot serve as an untouched holdout
for the new implementation.

| Document and field | Ground truth | Extracted | Evidence and failure |
| --- | ---: | ---: | --- |
| holdout-0020 netPay | 6,281.00 | 234,225.00 | Page 1, `#/tables/1/data/table_cells/12` contains `234,225.00`. The nearby `Net Pay` label at cell 32 belongs to the year-to-date column. The current value appears in the upstream annotation and the merged cell 10. A vertical layout match bypassed the column check. |
| holdout-0068 grossEarnings | 0.00 | 15,760.10 | Page 1, `#/tables/0/data/table_cells/2` contains `15760.10` beside `Gross Earnings`. Cell 0 says `YTD ($)`. The current zero is labeled in the source annotation and was absent from the parsed table. The header matcher missed the currency suffix and accepted the only parsed amount as current. |
| holdout-0072 grossEarnings | 0.00 | 15,760.10 | Page 1, `#/tables/0/data/table_cells/2` contains `15760.10` beside `Gross Earnings`. Cell 0 says `YTD ($)`. The source annotation labels the current zero. The same header interpretation error occurred in a related customer layout. |

The prior diagnostics marked semantic association supported and local image OCR
verified the number in the cited cell. OCR corroborated transcription of the
wrong column. It did not establish that the amount represented the requested
pay period. The current value cannot be recovered from an unrelated zero cell.

The column rules now recognize currency suffixes and require a row or explicit
inline association for payroll amounts. A lone YTD column cannot supply a current
value. `PhaseOnePointEightTest` covers a YTD only table, a vertically adjacent
label, separate current and YTD columns and an inline YTD prefix. Missing
evidence remains unsupported or missing for review.

Replaying the three original saved source element lists through the new
grounding rule returned UNSUPPORTED for all three proposed values, even with
matching OCR text supplied to the numeric check. This replay establishes
rejection of the known errors. A new independent holdout is needed to estimate
the error rate on unseen documents.
