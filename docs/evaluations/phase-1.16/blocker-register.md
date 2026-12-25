# Phase 1.16 blocker register

| ID | Gate | Status | Exact missing dependency | Required external action | Evidence |
| --- | --- | --- | --- | --- | --- |
| B1 | Independent bank corpus | **BLOCKED** | Authorized real-world corpus, source provenance, permitted evaluation use, independent labels/review, non-overlap evidence, hashes, institution distribution | Data owner/project sponsor supplies and authorizes a qualifying corpus: 100+ documents, 5+ institutions, 30+ statements, 500+ transactions | [Corpus manifest](independent-corpus-manifest.json) |
| B2 | Blind evaluation | **UNMEASURED** | Eligible corpus and independent ground truth | After B1 closes, freeze labels and run a blind evaluation without tuning on holdout | [Evaluation record](independent-bank-evaluation.json) |
| B3 | `bank_01` | **INCOMPLETE** | Authoritative interpretation of whether the separately listed $1.50 fee belongs in “6 Checks and Other Debits” | Authorized statement owner/independent reviewer confirms count convention and all seven debit rows/totals | [Reconciliation](bank-01-reconciliation.md) |
| B4 | `bank_02` | **UNKNOWN** | Authorized higher-quality statement/footer transcription and independent count/totals | Data owner supplies an authorized readable statement; independent reviewer transcribes footer and verifies count and debit/credit totals | [Reconciliation](bank-02-reconciliation.md) |
| B5 | Collection completeness | **INCOMPLETE** | Independent completeness evidence for the two unresolved collections; no independent corpus for any of the six | Supply evidence under B1 and independently verify each of six boundaries/counts/totals | [Collections audit](collections-after.json) |
| B6 | Security reviewer | **BLOCKED / UNASSIGNED** | Authorized qualified independent reviewer and explicit acceptance | Project sponsor assigns reviewer and records qualifications/independence and acceptance | [Security review](security-review.md) |
| B7 | Security assessment/sign-off | **NOT STARTED** | Reviewer, approved scope, dated findings, remediation/retest evidence, written decision | Independent reviewer conducts scope, reports findings, and provides written sign-off | [Security findings](security-findings.json) |

No blocker was closed in Phase 1.16. Do not count synthetic results, unavailable
collections, unassigned ownership, or null metrics as PASS.
