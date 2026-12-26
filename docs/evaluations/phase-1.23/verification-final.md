# Final verification

The final Java 21 run passed `mvn -B -Pevaluation verify`. The local run used
Maven offline with `-o -Dmaven.repo.local=/private/tmp/phase1-m2`. Java was
21.0.13.1 and Maven was 3.10.2.

| Check | Result | Evidence |
| --- | --- | --- |
| Java unit suite | PASS, 177 reported, 175 passed, 2 existing skips | [full log](complete-verify.log) |
| Evaluation integration | PASS, 2/2 | [full log](complete-verify.log) |
| Live API integration | PASS, 3/3 | [live log](live-integration.log) |
| Development documents | PASS, 12/12 completed, 12/12 classified | [evaluation](development-evaluation-report.json) |
| Should-fail fixtures | PASS, 3/3 rejected with HTTP 422 | [evaluation](development-evaluation-report.json) |
| Starter-pack paystub subset | PASS, 40/40 scalars, 14/14 deductions, 4/4 reconciliations | [replay scoring](reference-replay-results.json) |
| Synthetic bank subset | PASS, 49/49 transactions, no missing, extra or duplicate rows | [replay scoring](reference-replay-results.json) |
| Review concurrency | PASS, 1,000 trials, zero double or stale acceptances or inconsistent heads | [trials](review-concurrency-results.json) |
| Review recovery | PASS, rollback, replay, concurrent revisions and restarts | [recovery](review-recovery-results.json) |
| Supplementary payslips | PASS against the predeclared 18/89 eligible-field target, 29/89 correct | [field results](supplementary-payslip-after.json) |
| Negative probes | PASS, 17 correct values, 4 correct abstentions, zero incorrect acceptances | [probe results](negative-probe-results.json) |
| Layout probes | 39 correct, 3 withheld on rotation | [probe results](layout-probe-results.json) |
| Historical and input hashes | PASS, 360/360 checks | [integrity](integrity-results.json) |
| Original checkout | PASS, 342/342 file hashes unchanged | [original integrity](original-checkout-integrity.json) |
| Diff whitespace | PASS | `git diff --check` |

The complete starter-pack scalar count is 58/104 versus 60/104 in Phase 1.22.
The final strict date-order rule withheld two previously correct but ambiguous
numeric dates in paystub_01 and paystub_02. Both are outside the 40-field
verified subset. The 104-field denominator is unchanged. There were no incorrect
accepted values in the scored fields. This does not establish correctness for
all unscored fields or unseen documents.

The [unscored date audit](unscored-date-audit.json) records eight inferred
date-order discrepancies in the prior run. The final replay retained three
unscored dates with source evidence and withheld the ambiguous numeric dates.
No independent adjudication of unscored fields is available.

Initial build failures and the failed first full run remain in the logs.
The interrupted concurrent environment run is retained separately and excluded
from final measurements. The final document checks ran sequentially.

Independent bank validation and formal security sign-off remain BLOCKED.
