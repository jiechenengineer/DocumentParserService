# Synthetic false-positive and abstention probes

The [frozen manifest](synthetic-probe-manifest.json) defined expectations before any parser calls. Sixteen authored PDFs vary employer/provider names, employee addresses, dates, current and YTD amounts, adjacent amounts, adjustments, missing values and conflicting values. The API received only PDFs. These are functional probes, not independent or representative documents.

The [results](synthetic-probe-results.json) contain 21 field comparisons. There were 16 correct extractions, one incorrect abstention, three correct abstentions and one incorrect acceptance. The ambiguous-employer probe returned the first unlabeled company heading despite the predeclared expectation to abstain when two company/address blocks are present. This is a potentially material employer association error. The historical-date probe withheld the explicitly labeled current pay date.

The false-positive rate on the four ambiguous field cases is 1/4. Incorrect acceptance is 1/17 accepted values. Precision is 16/17 and coverage is 17/21. Accuracy on the 17 fields with a unique expected value is 16/17. These small, authored cases are not estimates of production error rates. The employer ambiguity judgment is a test expectation, not an independently adjudicated real-document label.

No parser change was made. Preserve the failing fixture and seek authorization for a targeted investigation before any material parser changes.

Both observed failures reproduced on three further attempts. The [reproduction evidence](failure-reproduction.json) and [candidate diagnostics](synthetic-failure-evidence.json) are retained. The historical-date label was also treated as supported, causing a conflict with the current date. See [functional findings](functional-findings.md) for the bounded investigation.
