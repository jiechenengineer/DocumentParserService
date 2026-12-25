# Phase 1.11 execution and external-dependency closure

**Release decision: NO-GO.** This phase adds reproducible verification
instructions and captures this machine's fresh environment results. It makes
no extraction changes.

## External work items

| Item | Owner | State | Evidence required to close |
| --- | --- | --- | --- |
| Assign authorized security reviewer | Project sponsor | **OWNER_NOT_ASSIGNED** | Named reviewer, role/team, authority and assignment date |
| Complete security assessment | Authorized security reviewer | **REVIEW_NOT_STARTED** | Scope, completion date, findings/severity, remediation and retest evidence, explicit sign-off, zero unresolved critical/high findings |
| Obtain independent bank corpus | Project sponsor / data owner | **DATA_NOT_AVAILABLE** | Separately labeled and independently reviewed multi-institution set; retain the Phase 1.8 corpus criteria |
| Restore Java 21 verification environment | Engineering | **BLOCKED** | Java 21 installed and `java -version` plus `mvn -version` identify Java 21 |
| Restore Docker integration access | Engineering / infrastructure | **BLOCKED** | Docker engine reachable by current user and Compose services healthy |
| Rerun Java/live/evaluation suites | Engineering | **BLOCKED** | Timestamped report from `scripts/verify-phase111.sh` with 157 Java tests, three live API tests, and development evaluation results |

Security workflow states are intentionally distinct: `OWNER_NOT_ASSIGNED`,
`OWNER_ASSIGNED_REVIEW_PENDING`, `REVIEW_COMPLETE_FINDINGS_OPEN`,
`REMEDIATION_VERIFIED`, and `SECURITY_SIGNOFF_APPROVED`. The current state is
`OWNER_NOT_ASSIGNED`. No person is inferred from repository authorship.

## Reproducible environment and verification

The repository pins the expected JDK major version in `.java-version`; Maven
also compiles against Java release 21. Install a Java 21 JDK and select it
before running Maven. The integration and development-evaluation profiles
require an accessible Docker Compose engine plus the repository's Docling,
Ollama and API services. Exact local setup and commands are in the Phase 1.11
README section.

The evidence runner is `scripts/verify-phase111.sh`. It writes a timestamped
Markdown result and command logs under ignored `target/phase-1.11/`. It records
UTC timestamp, Java/Maven versions, Docker engine access, dependency
resolution/compilation, offline tests, live API tests, development evaluation,
and the Python evaluation checks. It marks Java or Docker dependent checks
blocked when prerequisites are missing. It does not start containers, assign a
security reviewer, perform a security assessment, or change collection status.

### Fresh execution: 2026-12-25T21:12:46Z

| Check | Result | Detail |
| --- | --- | --- |
| Installed Java | **BLOCKED** | OpenJDK 25.0.5.1; required version is 21 |
| Maven | Observed | Maven 3.10.2 running on Java 25.0.5.1 |
| Docker engine | **BLOCKED** | Permission denied on the OrbStack Docker socket |
| Dependency resolution and compile | **BLOCKED / skipped** | Verification runner does not compile under the wrong JDK |
| Offline Java suite | **BLOCKED / skipped** | Requires Java 21; no new Java test result claimed |
| Live API suite | **BLOCKED / skipped** | Docker engine unavailable |
| Development evaluation | **BLOCKED / skipped** | Docker engine unavailable |
| Phase 1.8 evaluation Python test | **PASS** | 1 test |
| Phase 1.7 metrics Python tests | **PASS** | 7 tests |

The per-command output is in the local ignored artifact
`target/phase-1.11/verification-20261225T211246Z.md`. No Java test, live API,
or development evaluation result is inferred from Phase 1.9's historical
results.

## Preserved release invariants

- `bank_01` remains `INCOMPLETE` until the debit-count conflict is resolved by
  source evidence.
- `bank_02` remains `UNKNOWN` until reliable independent completeness evidence
  exists.
- No corpus was created or relabeled to satisfy the independent-evaluation
  requirement.
- No extraction behavior was changed.

The complete production decision remains **NO-GO** until the external owner,
security, corpus and environment gates close and the required suites are rerun
successfully. See the [Phase 1.10 release gate](../phase-1.10/release-gate.md)
for metric targets and release criteria.
