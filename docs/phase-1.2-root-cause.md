# Phase 1.2 investigation

The source of the investigation is the retained [Phase 1.1 report](evaluations/phase-1.1/report.json) and its diagnostic snapshots. The 21 semantic counts measure fields with rejected candidates, including fields that can also have a valid candidate. They are not 21 independent wrong extractions.

| Document and field | Observed cause |
| --- | --- |
| bank_01 accountType | Checking appears in the statement title and a decorated heading. Model candidates include unrelated header text. |
| bank_03 accountHolderName | Robert Garcia appears in a separate address block without an explicit holder label. |
| bank_03 accountType | Checking is embedded in an Account Type clause with a currency suffix. |
| bank_04 accountHolderName | Patricia Brown is an unlabelled address-block line. |
| bank_04 accountType | The account type is one clause in a merged statement-details element. |
| bank_05 accountHolderName | The name and address were merged into one element. |
| bank_05 accountType | Checking is followed by a currency qualifier. |
| bank_06 accountHolderName | Jane Johnson is an unlabelled address-block line. |
| bank_06 accountType | The account type is embedded in a multi-label element. |
| paystub_02 employerName | University of Florida follows a misread Company Namez label and shares a header with Net Pay. |
| paystub_02 payDate | Check Date and its value appear in a multi-column header. |
| paystub_02 netPay | Conflicting 8678.81 and 678.81 readings. The image shows 678.81. |
| paystub_03 payDate | Pay-period and date content were merged into a table cell. |
| paystub_03 employeeName | Employee name and address share a cell. |
| paystub_03 netPay | The numeric cell is separate from its row label and column header. |
| paystub_04 employeeName | Employee name and address share a cell. |
| paystub_04 netPay | The numeric cell requires row and column association. |
| paystub_05 employerAddress | The address appears below an employer header without an explicit address label. |
| paystub_05 payDate | A date label is embedded in a merged pay-period line. |
| paystub_05 employeeName | A labelled proposal succeeds while other candidates contain merged address or tax text. |
| paystub_06 payFrequency | The value follows a label without punctuation. |

The three OCR uncertainty results were paystub_02 grossEarnings and paystub_06 grossEarnings and netPay. The independent text-only reader could not establish a labelled value. The page images contain current and YTD columns, so reading order alone cannot safely distinguish them.

Bank 02 and pay stub 01 had readable titles and supporting account or earnings structures in the images. Docling returned mostly isolated digits and symbols. Their images were sideways inside PDFs with zero page rotation. The local OCR path now detects vertical text and records the orientation and original page coordinate mapping. Image classification requires a title in the header area plus independent structural indicators.
