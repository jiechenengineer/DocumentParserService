# Real bank statement evaluation

No representative, independently reviewed bank statement corpus was available
in the workspace. The existing six bank fixtures are development examples and
cannot establish real world release metrics. No real bank precision, recall or
F1 has been measured.

The [Kled catalog](https://www.kled.ai/datasets/bank-statements) describes a
collection of native statements and offers a sample request. Access and label
review have not been arranged. [MoneyVis](https://diglib.eg.org/items/e5a24478-3ec5-4e33-bab1-e5b27b06c6bd)
describes anonymized transaction data for analysis. Transaction data alone does
not provide the statement page layouts needed for this evaluation.

## Prepare a reviewed manifest

Use authorized, anonymized statement PDFs and record the source and permission
in the provenance record. Keep original document versions and templates in one
split. Include multiple institutions, account types, layouts, multi-page histories,
running balances, summaries, incomplete statements and ambiguous examples.
Have two independent reviewers approve the labels. The runner checks the
recorded signoff and hashes. Review quality and source rights still require
human confirmation.

The following shows the manifest shape. Replace every example value with
reviewed metadata and labels before evaluation.

```json
{
  "version": "bank-corpus-v1",
  "documents": [{
    "id": "statement-001",
    "type": "BANK_STATEMENT",
    "split": "development",
    "institution": "institution-name",
    "accountType": "checking",
    "layout": "multi-page-table",
    "originalDocumentGroup": "original-001",
    "templateGroup": "template-001",
    "sourceKind": "REAL_ANONYMIZED",
    "provenance": "source and authorization reference",
    "reviewers": ["reviewer-one", "reviewer-two"],
    "labelReview": "APPROVED",
    "file": "statement-001.pdf",
    "sha256": "actual SHA-256 of the PDF",
    "scalars": {},
    "transactions": [{
      "transactionDate": "2026-01-05",
      "description": "Example payment",
      "amount": 12.50,
      "direction": "DEBIT",
      "page": 1,
      "row": 1
    }]
  }]
}
```

Use an empty transaction list only when reviewers confirm no labeled transactions
are present. Record uncertain rows and collection boundaries in the review
record. The current scorer measures page span and exact row matching. Row-level
boundary annotations and ambiguous cases also need manual review.

## Run locally

```sh
python3 scripts/evaluate_bank_phase18.py --manifest /path/to/manifest.json \
  --split development --output target/bank-development --execute
python3 scripts/evaluate_bank_phase18.py --manifest /path/to/manifest.json \
  --split validation --output target/bank-validation --execute
python3 scripts/evaluate_bank_phase18.py --manifest /path/to/manifest.json \
  --split holdout --output target/bank-holdout --execute --allow-final
```

Omit `--execute` to rescore a completed run. The runner records the manifest and
source hashes. Report precision, recall, F1 and completeness by institution,
account type and layout. Preserve the final split and use a new independent split
for changes motivated by its results.
