# Deduction OCR enrichment

Phase 1.20 found the State Tax row in the table with a current amount of 59.95 and no YTD value. The page OCR contained the full line, including 779.35. The OCR path previously skipped deductions whenever the table had already produced any deduction rows.

The collection extractor now examines OCR deduction lines even when table rows exist. It matches an exact normalized description on the same page and requires a unique row. An existing current or YTD amount is never replaced with a conflicting OCR reading. An OCR-only value is withdrawn if a later reading conflicts. Ambiguous descriptions and unmatched rows are left unchanged. Newly filled components cite the OCR element while existing table evidence remains attached to the original fields. OCR lines must pass the existing confidence threshold.

The focused tests cover empty and partial lists, missing current and YTD values, duplicate observations, similar descriptions, conflicting readings and wrong pages. The live regression checks the State Tax current and YTD values against the unchanged label.
