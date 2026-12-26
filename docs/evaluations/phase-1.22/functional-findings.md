# Functional findings

## Ambiguous employer heading

**Observed**. The synthetic fixture contains two unlabeled company/address blocks. The predeclared expectation was to withhold employerName. The parser returned the first company as EXTRACTED in all three repetitions. The cited source is real, but its role is not uniquely established under the probe's expected interpretation. See [fixture](evidence/ambiguous_employer.pdf), [field evidence](synthetic-failure-evidence.json) and [repetitions](failure-reproduction.json).

**Cause**. The leading-heading fallback in `EvidenceSupport.employerHeading` can qualify the first name/address block while leaving a later unlabelled company block outside the eligible candidates. The final association therefore sees a unique supported candidate. This is confirmed for this fixture. Its interpretation is based on the predeclared synthetic expectation, without independent human adjudication.

**Proposed scope for authorization**. Investigate withholding the heading fallback when competing unlabelled company/address blocks cannot be distinguished. Add a regression using the preserved fixture and check fresh layouts before changing behavior.

## Historical date withheld

**Observed**. An explicit current pay date and a separate historical pay date produced UNSUPPORTED in all three repetitions. The expected current date was 2026-04-06. The [field diagnostic](synthetic-failure-evidence.json) marks both dates supported and records CONFLICTING_SUPPORTED_CANDIDATES.

**Cause**. The bounded-label recovery also recognizes the pay-date phrase inside the historical label. The conflict guard then withholds both candidates. This is a recall loss, with no incorrect accepted value in this probe.

**Proposed scope for authorization**. Distinguish historical qualifiers from current pay-date labels before considering a candidate. Preserve abstention when the source genuinely conflicts.

## Review revisions across instances

**Observed**. Two instances returned 201 for the same initial revision in 4/10 paired trials. Both instances later returned 409 on reads in those four trials. See [replica results](review-replica-results.json).

**Cause**. The controller's synchronized methods serialize calls within one instance. Each instance reads the history and appends a separately named event file. The read/check/append sequence is not atomic across the two instances in this tested deployment. Conflicting revisions are detected on read once both files are visible.

**Proposed scope for authorization**. Establish a shared atomic revision check and append operation, then test with deterministic multi-instance coordination and retry cases. The mounted-directory test also has visibility delays, so deployment-specific storage semantics need separate verification.

## Rotated page

The 90-degree synthetic image returned 422 DOCUMENT_TYPE_UNDETERMINED in all three repetitions. The other 13 variants returned the three expected fields. The test establishes a reproducible classification outcome for this page, not the exact OCR failure mechanism or a general rotation threshold. See [fixture](evidence/rotate90.pdf).

## Supplementary payslip replay

The 30 rendered documents produced 27 HTTP 200 responses and 3 HTTP 422 responses. Only 6 of 89 uniquely labeled mapped fields were extracted correctly. The remaining fields were withheld or unavailable after processing failure. The results are concentrated in gross and net pay, with no dates extracted. The source layout is a derivative of upstream annotations. The specific contributions of document classification, OCR, association and conversion need further investigation before attributing the shortfall to a single cause.

No production parser or test was changed in response to these findings.
