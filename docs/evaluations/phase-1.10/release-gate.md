# Phase 1.10 production evidence and release governance

**Decision: NO-GO.** This is the auditable release gate for the current
workspace state. It preserves the Phase 1.9 extraction baseline and does not
promote either unresolved collection to verified.

## Gate status

| Gate | Required evidence | Current status | Release effect |
| --- | --- | --- | --- |
| `bank_01` completeness | Resolve the source summary count discrepancy with independently reviewed evidence | **Blocked** — 10/10 known transactions extracted; source summary says 6 debits while 7 debit rows are present; collection remains `INCOMPLETE` | Blocks release |
| `bank_02` completeness | Reliable independent boundary/count/amount evidence | **Blocked** — 8/8 known rows extracted; no reliable independent completeness signal; collection remains `UNKNOWN` | Blocks release |
| Real-world bank corpus | Independently labeled multi-institution corpus and per-institution metrics | **Not available** — no qualifying corpus is present in the workspace | Blocks release |
| Security ownership | Named, authorized security-review owner and assigned date | **Unassigned** | Blocks release |
| Security assessment | Completed scope, findings, severity, remediation evidence and explicit sign-off | **Not performed** | Blocks release |
| Historical Java regression | 157 Java tests pass, including the six Phase 1.9 cases | See verification results below | Required |
| Live API regression | Three `LocalStackIT` tests pass | See verification results below | Required |
| Should-fail fixtures | All three rejected | Phase 1.9 result: 3/3 rejected | Required |

## Current evidence and metrics

Phase 1.9 development evidence remains the latest complete development
evaluation: 12/12 classifications, 67/67 exact transaction rows, zero
duplicates, and zero false-positive rows. Four of six evaluated collections
were `COMPLETE` (66.67%), below the 95% production target. `bank_01` remains
`INCOMPLETE`; `bank_02` remains `UNKNOWN`. These outcomes are retained as-is.

The observed 67/67 row score is over synthetic development fixtures. It is not
an estimate of performance on independently sourced bank documents. The
independent corpus target is at least 100 real documents from five or more
institutions, with at least 30 transaction-containing statements and 500
independently labeled transactions. The set must include multiple layouts,
account types, transaction representations, running balances, summary evidence,
and incomplete or ambiguous examples. Collection boundaries and labels need
independent review. Keep this corpus outside development and regression sets;
report precision, recall, F1, completeness, and false-positive rates by
institution as well as in aggregate.

## Security ownership and completion record

No owner is assigned in the repository or prior phase evidence. Do not infer an
owner from commit authorship or assign one by guess. A project sponsor must
complete this record before assessment starts:

| Required record | Value |
| --- | --- |
| Named security-review owner | **TBD by project sponsor** |
| Owner role/team and authority | **TBD** |
| Review start and completion dates | **TBD** |
| Scope | Upload limits and validation; temporary/permanent storage and deletion; access control and authorization; PII in logs and diagnostics; PDF/parser dependencies and hostile files; service-to-service credentials; prompt injection and untrusted document text; dependency and container configuration; backup and recovery |
| Findings with severity and affected component | **Not assessed** |
| Remediation references and retest evidence | **Not assessed** |
| Critical/high findings unresolved | **Unknown; cannot claim zero** |
| Explicit reviewer sign-off and date | **Absent** |

This section is a governance record, not a completed security assessment. Release
remains blocked until the named reviewer performs the assessment, records every
finding and severity, attaches remediation/retest evidence, and signs off with
zero unresolved critical or high findings.

## Integration-test count investigation

The Phase 1.8 report states four live integration tests; the Phase 1.9 report
states three. The checked-in `integration` Maven profile includes only
`LocalStackIT.java`, and that class has exactly three `@Test` methods:
`health`, `bankStatement`, and `paystub`. Git history shows the class and Maven
profile originated in the initial commit and were not removed or edited in
Phases 1.8 or 1.9. The current Failsafe XML report confirms three tests.

The Phase 1.8 repository does contain a separate `StarterPackEvaluationIT`
with one test, but it is selected by the separate `evaluation` profile, not the
`integration` profile. The Phase 1.8 report does not include a historical
Failsafe XML report that proves whether its “4” combined those one evaluation
test and the three API smoke tests. Therefore the count change is **not an
omitted `LocalStackIT` test**; the phase reports used a different or ambiguous
counting boundary. Going forward, report the suites separately: 3 live API
tests and 1 development-evaluation test.

## Verification record

The Python evaluation checks passed in this session. The Java suite could not
be verified here: the default Maven repository failed to open its parent-POM
lock, and retrying with the documented offline cache compiled under installed
Java 25 (the project specifies Java 21) but Surefire terminated with an
`Abort trap` while running `DocumentControllerTest`. No Java 21 runtime is
installed. The live API and development profiles were not rerun because the
Docker daemon is inaccessible in this environment (`permission denied` on the
OrbStack socket). Historical Phase 1.9 green results remain recorded there,
but are not a fresh Phase 1.10 run.

| Check | Command | Result | Evidence |
| --- | --- | --- | --- |
| Offline Java suite | `mvn -B -o test` | **Blocked/skipped** — Java 21 required; installed Java is 25.0.5.1 | [Phase 1.11 run record](../phase-1.11/execution.md) |
| Live API suite | `mvn -B -Pintegration verify` | **Blocked/skipped** — Docker engine socket access denied | [Phase 1.11 run record](../phase-1.11/execution.md) |
| Development evaluation | `mvn -B -Pevaluation verify` | **Blocked/skipped** — Docker engine socket access denied | [Phase 1.11 run record](../phase-1.11/execution.md) |
| Phase 1.8 and Phase 1.7 evaluator checks | `python3 scripts/test_phase18_evaluation.py` and `python3 scripts/test_phase17_metrics.py` | **Passed**, 1 + 7 tests | [Phase 1.11 run record](../phase-1.11/execution.md) |

The timestamped command output for this environment is generated at
`target/phase-1.11/verification-20261225T211246Z.md` (ignored local evidence).
It records the version and environment failures that blocked the full run.

## Release decision

**NO-GO.** The current evidence misses the 95% verified collection
completeness target (4/6 = 66.67%), does not include independent real-world
bank evaluation, has no assigned security owner or completed review, and has
two unresolved collection evidence gates. Development transaction precision
and recall do not close those blockers. Reconsider only after the missing
evidence is independently reviewed and this record is updated with dated,
reproducible results.
