# Phase 1.12 release gate

**Production decision: NO-GO.** Java 21, Docker access, and the existing
verification suites were restored and passed. The project still lacks an
independently reviewed real-world bank corpus and an assigned security reviewer
with completed assessment and sign-off. The collection gates remain evidence
based: `bank_01` is `INCOMPLETE`; `bank_02` is `UNKNOWN`.

## Verification results

| Check | Result | Evidence |
| --- | --- | --- |
| Java runtime | **PASS** — OpenJDK 21.0.13.1 | Timestamped run below |
| Maven runtime | **PASS** — Maven 3.10.2 reports Java 21.0.13.1 | Timestamped run below |
| Docker/OrbStack daemon | **PASS** — Docker 29.8.2, OrbStack, aarch64 | Timestamped run below; required elevated socket access in this tool environment |
| Compose services | **PASS** — API and Docling containers running | Timestamped run below |
| Dependency resolution and test compilation | **PASS**, exit 0 | `mvn -B -DskipTests test-compile` log |
| Offline Java suite | **PASS** — 157 run, 0 failures, 0 errors, 2 skipped | `mvn -B -o test` log |
| Live API integration | **PASS** — 3 run, 0 failures, 0 errors, 0 skipped | `mvn -B -Pintegration verify` log |
| Development evaluation | **PASS** — 1 evaluation test passed; 12/12 completed and classified; 3/3 should-fail rejected (HTTP 422) | `mvn -B -Pevaluation verify` log and `target/evaluation-report.json` |
| Phase 1.8 Python evaluation check | **PASS** — 1 test | Captured Python log |
| Phase 1.7 Python metrics checks | **PASS** — 7 tests | Captured Python log |
| `bash -n scripts/verify-phase111.sh` | **PASS**, exit 0 | Phase 1.12 execution report |
| `git diff --check` | **PASS**, exit 0 | Phase 1.12 execution report |

The Java run includes two pre-existing skipped tests; they are not failures.
The evaluation test passing means the development pack completed and the
should-fail assertions passed. It does not mean the production thresholds were
met.

## Development evaluation

The 12 synthetic development documents had 12/12 correct classifications and
38/104 exact scalar fields (36.54%), with zero incorrectly emitted scalar
values. The six bank fixtures produced 67/67 exact transaction rows, zero
duplicates, and zero false-positive rows. This is development-fixture evidence
only, not independent real-world bank performance. Across the 12 documents,
the evaluator reported collection states `COMPLETE=4`, `INCOMPLETE=1`,
`UNKNOWN=7`.

| Fixture | Transactions | Collection status | Completeness evidence |
| --- | ---: | --- | --- |
| `bank_01` | 10/10 exact rows | **INCOMPLETE** | Summary says 6 debits; 7 labeled debit rows total $149.70. Extracted debit count is 7 and total is $149.70. The count contradiction remains unresolved. |
| `bank_02` | 8/8 exact rows | **UNKNOWN** | No independent transaction count or debit/credit totals establish completeness. The low-confidence ending-balance footer is not used as proof. |
| `bank_03` | 18/18 exact rows | **COMPLETE** | Count and amount reconciliation agree. |
| `bank_04` | 10/10 exact rows | **COMPLETE** | Count and amount reconciliation agree. |
| `bank_05` | 12/12 exact rows | **COMPLETE** | Count and amount reconciliation agree. |
| `bank_06` | 9/9 exact rows | **COMPLETE** | Count and amount reconciliation agree. |

Detailed row scores, counts, totals, discrepancy findings, and discovery
integrity evidence are in [`collections-after.json`](collections-after.json).
The retained diagnostic snapshots were used by the audit; no collection was
reclassified to satisfy a target.

## Independent bank corpus

**Status: BLOCKED — corpus unavailable.** No independently sourced and
independently reviewed real-world bank corpus is present. Therefore aggregate
and institution-level real-world precision, recall, F1, duplicate rate,
completeness, and false-positive metrics are **not measured**. Synthetic
development results do not substitute for the Phase 1.12 target of 100+
documents, five or more institutions, at least 30 statements, and 500 labeled
transactions. This gate remains open.

## Security review and sign-off

| State | Current value |
| --- | --- |
| `UNASSIGNED` | **Current** — sponsor has not recorded an authorized named reviewer |
| `ASSIGNED_REVIEW_PENDING` | Not reached |
| `REVIEW_COMPLETED_FINDINGS_OPEN` | Not reached |
| `REMEDIATION_VERIFIED` | Not reached |
| `SIGNOFF_APPROVED` | Not reached |

No reviewer or sign-off is recorded. No security assessment is claimed. The
required review scope includes authentication, authorization, tenant
isolation, sensitive-data logging, upload validation, parser resource
exhaustion, dependency vulnerabilities, and data retention. The sponsor must
assign the reviewer; the authorized reviewer must document completion,
findings, remediation/retest evidence, and explicit sign-off. This gate remains
open.

## Remaining production blockers

1. No independent real-world corpus or institution-level evaluation metrics.
2. No assigned security reviewer, completed assessment, remediation evidence,
   or security sign-off.
3. Verified development collection completeness is 4/6 (66.67%), below the
   95% target; `bank_01` and `bank_02` remain unresolved.

All required local verification checks passed, but the definition of done is
not met. Keep the production decision **NO-GO** until these external evidence
gates are closed.
