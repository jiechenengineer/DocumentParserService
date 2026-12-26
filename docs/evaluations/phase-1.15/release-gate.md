# Phase 1.15 release gate

**Production decision: NO-GO.** Independent evidence and security sign-off
requirements are not satisfied.

| Gate | Status | Evidence |
| --- | --- | --- |
| Frozen Java baseline | **PASS** | Java source/test diff from commit `0670b8cd5e17142f44ecd447e3674b831edf3dd9` to current HEAD is empty; fresh check exit 0. See [execution](execution.md) and [verification record](verification-run-20261225T223142Z.md). |
| Regression suite | **PASS (Phase 1.14 historical)** | 157 Java tests (2 skipped), 3 live API tests, development evaluation, 3/3 should-fail, Python/shell/diff checks passed in Phase 1.14. Phase 1.15 did not rerun unchanged successful suites. See [Phase 1.14 verification](../phase-1.14/verification-run-20261225T221114Z.md). |
| Independent corpus | **BLOCKED** | No eligible authorized real-world bank corpus or provenance/label review records. See [corpus manifest](independent-corpus-manifest.json). |
| Independent precision/recall/F1/completeness | **UNMEASURED** | Blind evaluation not run; metric values and denominators are null. See [evaluation record](independent-bank-evaluation.json). |
| `bank_01` reconciliation | **BLOCKED** | The six-versus-seven count scope is unresolved. Collection remains `INCOMPLETE`. See [reconciliation](bank-01-reconciliation.md). |
| `bank_02` reconciliation | **BLOCKED** | No independent footer/count/totals; footer OCR confidence 21.08%. Collection remains `UNKNOWN`. See [reconciliation](bank-02-reconciliation.md). |
| Collection completeness | **UNKNOWN for independent verification** | Development audit remains 4/6 complete. `bank_03`–`bank_06` have synthetic `COMPLETE` statuses only. See [collection audit](collections-after.json). |
| Security reviewer assignment | **BLOCKED** | Current ownership state `UNASSIGNED`; no authorized reviewer available. See [security review](security-review.md). |
| Security findings and sign-off | **NOT STARTED** | Review not performed; findings are unknown, not zero. See [security findings](security-findings.json). |

## Independent metric results

| Metric | Threshold | Result |
| --- | ---: | --- |
| Transaction precision | ≥99% | **UNMEASURED** |
| Transaction recall | ≥95% | **UNMEASURED** |
| F1 | ≥97% | **UNMEASURED** |
| Collection completeness | ≥95% | **UNMEASURED** |
| Incorrect accepted scalar values | 0 | **UNMEASURED** |
| Duplicate transactions | 0 | **UNMEASURED** |

Synthetic development metrics are excluded from this table and cannot close
the independent validation gate.

## Required external actions

1. A data owner must provide an authorized, independently labeled and reviewed
   corpus meeting coverage requirements, with provenance and permitted-use
   documentation.
2. An independent statement reviewer must resolve `bank_01` count scope and
   verify `bank_02` footer totals against authorized source copies.
3. The project sponsor must assign an authorized independent security reviewer
   and obtain documented review, remediation evidence, and sign-off.

No mandatory release gate is waived. Production remains **NO-GO**.
