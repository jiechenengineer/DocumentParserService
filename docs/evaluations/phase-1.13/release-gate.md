# Phase 1.13 release gate

**Decision: NO-GO.** The frozen Phase 1.12 regression verification passed,
but independent bank validation and authorized security review/sign-off are
unavailable. The definition of done is not met.

## Gate matrix

| Gate | Requirement | Current status | Evidence |
| --- | --- | --- | --- |
| Frozen baseline | Record commit, configuration, dependencies, and fixture identity | **PASS** | [`baseline-manifest.json`](baseline-manifest.json), [`fixture-manifest.json`](fixture-manifest.json), [`dependency-tree.txt`](dependency-tree.txt) |
| Regression verification | Java 21, 157-test suite, 3 live API tests, evaluation, 3/3 should-fail, Python checks, shell and diff checks | **PASS** | [Timestamped execution report](execution.md), [full verification run](verification-run-20261225T215440Z.md), [command logs](logs/) |
| `bank_01` completeness | Resolve 6-summary-debit versus 7 debit rows totaling $149.70 with source evidence | **BLOCKED — INCOMPLETE retained**; likely count-scope difference around the separately itemized $1.50 fee, but source scope is undefined | [`collections-after.json`](collections-after.json), [`execution.md`](execution.md) |
| `bank_02` completeness | Independent count or debit/credit totals; footer cannot be low-confidence | **BLOCKED — UNKNOWN retained**; footer OCR is 21.08% confidence | [`collections-after.json`](collections-after.json), [`execution.md`](execution.md) |
| Other development banks | Evidence-backed completeness decisions for `bank_03`–`bank_06` | **PASS — 4/4 COMPLETE** | [`collections-after.json`](collections-after.json) |
| Independent blind corpus | At least 100 documents, 5 institutions, 30 statements, 500 reviewed transactions; meet each metric threshold | **BLOCKED — NOT RUN** | [`independent-bank-evaluation.json`](independent-bank-evaluation.json) |
| Security owner | Authorized named reviewer and assignment date | **BLOCKED — UNASSIGNED** | [`security-review.md`](security-review.md) |
| Security assessment and sign-off | Findings, severity, remediation/retest, explicit authorized approval | **BLOCKED — NOT PERFORMED** | [`security-review.md`](security-review.md) |

## Independent metric status

| Metric | Threshold | Independent result |
| --- | ---: | --- |
| Transaction precision | ≥99% | Not measured |
| Transaction recall | ≥95% | Not measured |
| Transaction F1 | ≥97% | Not measured |
| Collection completeness | ≥95% | Not measured |
| Incorrect accepted scalar values | 0 | Not measured |
| Duplicate transactions | 0 | Not measured |

The development fixtures yielded 67/67 exact transaction rows and 4/6
complete bank collections. Those synthetic results are recorded separately in
[`execution.md`](execution.md); they do not satisfy independent validation.

## Security state

Current state is `UNASSIGNED`. The allowed transitions are `UNASSIGNED`,
`ASSIGNED_REVIEW_PENDING`, `REVIEW_COMPLETED_FINDINGS_OPEN`,
`REMEDIATION_VERIFIED`, and `SIGNOFF_APPROVED`. No reviewer was inferred, and no
assessment or sign-off is claimed. Required areas and evidence fields are in
[`security-review.md`](security-review.md).

## Decision

Production may be reconsidered only after the corpus reaches coverage targets,
blind evaluation meets every threshold, all six collection decisions are
supported, security findings are resolved or formally accepted by authorized
personnel, and documented security sign-off exists. Until then, production is
**NO-GO**. Keep `bank_01` **INCOMPLETE** and `bank_02` **UNKNOWN**.
