# Phase 1.14 production release gate

**Decision: NO-GO.** The frozen Java baseline regression checks pass, but the
independent bank corpus and authorized security review are unavailable. The
blind-evaluation thresholds cannot be claimed met.

## Gate status

| Gate | Status | Evidence and reason |
| --- | --- | --- |
| Frozen parser baseline | **PASS** | Parser commit `0670b8cd5e17142f44ecd447e3674b831edf3dd9`; current HEAD `35f2e8abbd172868583f8d5a59722ace743b4fc9`; Java source/test diff is empty. See [execution report](execution.md). |
| Java 21 and dependency compile | **PASS** | OpenJDK 21.0.13.1, Maven 3.10.2; compile exit 0. See [timestamped verification](verification-run-20261225T221114Z.md) and [logs](logs/). |
| Java tests | **PASS** | 157 tests; 0 failures/errors, 2 skipped. |
| Live API integration | **PASS** | 3 tests; 0 failures/errors/skips. |
| Development evaluation | **PASS** | 12/12 completed and correctly classified; 3/3 should-fail rejected. This is synthetic regression evidence only. |
| Python checks | **PASS** | Phase 1.8: 1; Phase 1.7 metrics: 7. |
| Shell syntax / diff validation | **PASS** | `bash -n` and `git diff --check` exit 0. |
| Independent corpus coverage | **BLOCKED** | Workspace contains no authorized independently sourced and reviewed bank corpus. See [independent evaluation](independent-bank-evaluation.json). |
| Blind metrics | **BLOCKED** | No eligible corpus; precision, recall, F1, completeness, scalar errors, and duplicate metrics are null/not measured. |
| `bank_01` completeness | **BLOCKED** | 10/10 labeled rows extracted; summary count of six conflicts with seven debits including a separately itemized $1.50 fee. The statement does not define count scope. Keep collection status **INCOMPLETE**. See [collection audit](collections-after.json) and [execution analysis](execution.md). |
| `bank_02` completeness | **BLOCKED** | No independent count or debit/credit totals; ending footer OCR is 21.08% confidence. Keep collection status **UNKNOWN**. |
| `bank_03`–`bank_06` completeness | **PASS** | Four collections complete with count/amount evidence in [collection audit](collections-after.json). |
| Security owner | **BLOCKED** | No authorized reviewer assigned; state `UNASSIGNED`. See [security review record](security-review.md). |
| Security assessment/sign-off | **BLOCKED** | Not performed; no findings/remediation record or authorized sign-off. |

## Independent blind-evaluation targets

| Metric | Threshold | Actual |
| --- | ---: | --- |
| Transaction precision | ≥99% | **Not measured** |
| Transaction recall | ≥95% | **Not measured** |
| Transaction F1 | ≥97% | **Not measured** |
| Collection completeness | ≥95% | **Not measured** |
| Incorrect accepted scalar values | 0 | **Not measured** |
| Duplicate transactions | 0 | **Not measured** |

The 67/67 exact transaction result belongs to the synthetic development set and
is not a blind or independent result. No institution-level real-world metrics
are reported. Corpus coverage and limitations are explicit in
[`independent-bank-evaluation.json`](independent-bank-evaluation.json).

## Collection decisions

All six collection counts, totals, evidence references, and rationales are in
[`collections-after.json`](collections-after.json). `bank_01` remains
`INCOMPLETE`; `bank_02` remains `UNKNOWN`; `bank_03` through `bank_06` remain
`COMPLETE`. These two unresolved statuses are not overridden by extraction row
accuracy.

## Security decision

The only current ownership state is `UNASSIGNED`. The required states are
`UNASSIGNED`, `ASSIGNED_REVIEW_PENDING`, `REVIEW_COMPLETED_FINDINGS_OPEN`,
`REMEDIATION_VERIFIED`, and `SIGNOFF_APPROVED`. The security record has no
reviewer, findings, remediation, or approval evidence. No sign-off is claimed.

## Release decision

Production cannot be reconsidered until an authorized corpus is independently
labeled and reviewed, blind metrics meet every threshold, all collection
decisions have evidence, and an authorized security reviewer completes and
signs off the required assessment. Until then the release remains **NO-GO**.
