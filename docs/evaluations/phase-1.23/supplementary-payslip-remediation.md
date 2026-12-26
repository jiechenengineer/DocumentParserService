# Supplementary payslip remediation

The preserved set contains 30 derived PDFs with 89 eligible scalar comparisons,
not 89 documents. Phase 1.22 matched 6/89 (6.74%). The final Phase 1.23 run
matched 29/89 (32.58%), recovering 23 fields and retaining all six prior
matches. It withheld 57 fields and recorded three fields on a processing
failure. Three PDFs have no eligible labels and remain in the document count.
There were no incorrect accepted values among the 89 eligible comparisons.

The pre-implementation target was 18/89 with no incorrect accepted critical
values. The eligible-field result exceeds that target. It does not establish
correctness of all unlabelled output fields. The separate date audit found
ambiguous numeric dates in the earlier run. The final build withholds those
dates. Three unscored dates remained, with source evidence.

## Findings

The baseline matrix records 41 candidate-discovery outcomes, 14 normalization
outcomes, 12 semantic or format rejections, four column-association outcomes,
two OCR uncertainties, three processing outcomes and seven fields without
prior diagnostics, alongside six correct fields. These are observed pipeline
categories. They do not establish a definitive upstream OCR or layout cause
for every failure.

The existing evidence matcher now recognizes strictly parsed month-name dates
and unambiguous day-first dates. A split pay period needs an explicit label
and paired date columns. Historical labels do not compete as current pay
dates. Gross and net labels cover additional ordinary forms. Ambiguous numeric
date order is withheld. All accepted values still require source association.

[Field matrix](supplementary-payslip-root-causes.json) includes source
annotation spans, prior candidates, categories and final outcomes.
[Replay results](supplementary-payslip-after.json) contain all 30 documents.
The final field counts are start date 1/8, end date 7/18, pay date 13/19,
gross earnings 4/19 and net pay 4/25.

Customer-group and field breakdowns are in the matrix. Customer groups do not
establish layout identity. The upstream validation split was previously
exposed in Phase 1.22, and its PDFs are rendered derivatives of annotated
text and layout. It is development evidence. No untouched independent holdout
was evaluated. The remaining withheld fields need source-specific
adjudication before further recovery is justified.
