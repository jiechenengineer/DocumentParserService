# Employer ambiguity

The Phase 1.22 authored ambiguous-employer probe returned the first unlabeled company heading despite two organization/address blocks. The recorded candidate was Example Manufacturing LLC, sourced from the heading and its OCR counterpart. The fixture did not establish which organization was the actual employer or payroll provider. The prior heading heuristic accepted the first block as employer evidence. See the preserved [candidate diagnostics](../phase-1.22/synthetic-failure-evidence.json).

Employer-specific labels now distinguish employer of record and legal employer from generic company names. Correspondence and generic company labels do not establish employer identity. The heading fallback rejects competing unlabelled company/address blocks and excludes explicitly identified other roles. It does not infer employer identity from prominence. Ambiguous candidates are withheld for review.

Focused tests in PhaseOnePointTwentyThreeTest cover role labels, competing blocks and correspondence. PhaseOnePointTwentyOneTest retains the valid heading case and now expects abstention for conflicting headings. The preserved authored PDF probes are replayed in [negative-probe-results.json](negative-probe-results.json). See the verification report for the aggregate and limitations.

The heading fallback remains a heuristic. A single unlabelled organization block may still be a payroll provider. Explicit employer labels provide stronger evidence; an independently reviewed real-world corpus is needed to quantify this risk.

The source is [ambiguous_employer.pdf](../phase-1.22/evidence/ambiguous_employer.pdf). It contains Example Manufacturing LLC at 12 Main Street and Other Company LLC at 98 Elm Street, plus employee Jordan Taylor. Neither company is identified as the actual employer or payroll provider. The historical diagnostic assigned the first heading and its OCR copy the same supported association. It did not record numeric candidate confidence or a ranking score. A duplicate OCR reading is not independent employer-identity evidence.

## Repeated headings

The first full Phase 1.23 run failed on paystub_05. Its source repeats the same company and postal address in the statement and check sections. The ambiguity rule treated the second occurrence as a different organization. The final rule compares normalized heading text before testing for a competing identity. A distinct company/address block still causes abstention. The focused repeated-heading test and the full evaluation cover this regression. The original failed run is retained in [first-full-verify.log](first-full-verify.log).

## Numeric date ambiguity discovered during final validation

A separate audit of unscored accepted fields in the prior replay found nine
numeric dates outside the 89 eligible labels. Eight conflict with the date order
inferred from other unambiguous dates in the same source. For example,
02/05/2022 appears with 15/05/2022 and 13/05/2022. The prior parser silently
interpreted it as February 5. These are inferred discrepancies, not independently
reviewed ground truth. See [unscored date audit](unscored-date-audit.json).

The final parser withholds slash dates when both components are at most 12
and differ. Unambiguous dates and dates with equal components remain supported.
This deliberately sacrifices some recall until locale evidence can be established.
Focused tests cover ambiguous and unambiguous examples. The audit is separate
from the original 89-field denominator.

The final negative replay produced 17 correct values and four correct
abstentions across 21 comparisons. No incorrect acceptance was observed in
the authored set. All three previously withheld valid employer or address
cases were recovered. The ambiguous-employer case remained unsupported.
