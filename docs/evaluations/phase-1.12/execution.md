# Phase 1.12 execution report

**Run window (UTC):** 2026-12-25T21:33:43Z–2026-12-25T21:41:01Z

**Decision:** **NO-GO**. Required local verification passed. Independent bank
validation and security sign-off remain blocked by external dependencies.

## Environment

| Item | Observed |
| --- | --- |
| OS | macOS 15.7.3, aarch64 |
| Java | OpenJDK 21.0.13.1, Homebrew |
| Maven | 3.10.2, running on OpenJDK 21.0.13.1 |
| Docker client/engine | Docker 29.8.2, OrbStack server 29.8.2 |
| Docker Compose | v5.5.0 |
| Running Compose services | `api`, `docling`; local Ollama provider responded during the evaluation |
| Docker access context | `docker info` succeeded through the authorized elevated execution context; direct sandbox socket access had returned permission denied |

Java 21 was installed with Homebrew and selected for the full verification
command using:

```sh
export JAVA_HOME=/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home
export PATH="$JAVA_HOME/bin:$PATH"
```

Both `java -version` and `mvn -version` reported 21.0.13.1. Docker daemon and
Compose access succeeded in the elevated execution context. Environment
failures from the previous Phase 1.11 attempt were resolved for this run and
were not counted as test failures.

## Captured verification

The full Phase 1.11 runner completed at 2026-12-25T21:41:01Z. Its timestamped
report and per-command logs are in the ignored local directory
`target/phase-1.11/`:

`verification-20261225T213343Z.md`

| Check | Command | Result | Exit / detail |
| --- | --- | --- | --- |
| Runtime identity | `java -version` | **PASS** | 0; 21.0.13.1 |
| Maven runtime identity | `mvn -version` | **PASS** | 0; Maven 3.10.2 on Java 21.0.13.1 |
| Docker daemon | `docker info` | **PASS** | 0; OrbStack reachable |
| Compose state | `docker compose ps` | **PASS** | 0; API and Docling running |
| Dependency resolution/compile | `mvn -B -DskipTests test-compile` | **PASS** | 0 |
| Java suite | `mvn -B -o test` | **PASS** | 0; 157 tests, 0 failures, 0 errors, 2 skipped |
| Live API integration | `mvn -B -Pintegration verify` | **PASS** | 0; 3 tests, 0 failures, 0 errors, 0 skipped |
| Development evaluation | `mvn -B -Pevaluation verify` | **PASS** | 0; evaluation test completed in 397.6 s |
| Phase 1.8 evaluator | `python3 scripts/test_phase18_evaluation.py` | **PASS** | 0; 1 test |
| Phase 1.7 metrics | `python3 scripts/test_phase17_metrics.py` | **PASS** | 0; 7 tests |
| Should-fail suite | Included in evaluation | **PASS** | 3/3 rejected with HTTP 422; 0 accepted |

Development evaluation artifact `target/evaluation-report.json` recorded 12/12
development documents completed and 12/12 classifications correct. Exact
scalar results were 38/104 (36.54%) and incorrect extracted scalar values were
0. Transaction collection audit scored 67/67 exact rows over synthetic
fixtures; this is not independent validation. Full collection statuses are
captured in [`collections-after.json`](collections-after.json).

The final repository checks ran after the Phase 1.12 documentation and audit
artifact were written, at 2026-12-25T21:45:12Z:

```text
$ bash -n scripts/verify-phase111.sh
exit 0 (PASS)
$ git diff --check
exit 0 (PASS)
```

Both commands emitted no diagnostic output; their exit codes are recorded
above. The runner's individual command outputs and exit codes remain in the
timestamped local Phase 1.11 evidence bundle referenced above.

## Collection status

| Fixture | Exact transaction rows | Status | Evidence conclusion |
| --- | ---: | --- | --- |
| `bank_01` | 10/10 | **INCOMPLETE** | 6 debit summary count conflicts with 7 debit rows; both debit totals are $149.70. Do not discard a row or override the summary. |
| `bank_02` | 8/8 | **UNKNOWN** | No independent count/totals. Low-confidence footer is insufficient. |
| `bank_03` | 18/18 | **COMPLETE** | Reconciled counts and amounts agree. |
| `bank_04` | 10/10 | **COMPLETE** | Reconciled counts and amounts agree. |
| `bank_05` | 12/12 | **COMPLETE** | Reconciled counts and amounts agree. |
| `bank_06` | 9/9 | **COMPLETE** | Reconciled counts and amounts agree. |

## External release gates

### Independent real-world corpus

**BLOCKED / NOT AVAILABLE.** The workspace has no independently reviewed
real-world bank corpus. Real-world metrics, both aggregate and by institution,
are unsupported and not reported. Synthetic fixtures remain development
evidence only.

### Security review

**BLOCKED / UNASSIGNED.** The project sponsor has not recorded an authorized
reviewer. Current state is `UNASSIGNED`; `ASSIGNED_REVIEW_PENDING`,
`REVIEW_COMPLETED_FINDINGS_OPEN`, `REMEDIATION_VERIFIED`, and
`SIGNOFF_APPROVED` have not been reached. No security assessment or sign-off is
claimed.

## Conclusion

Java and Docker environment blockers are closed for this execution, and all
required local test checks passed. Production remains **NO-GO** because
independent bank validation and security ownership/review/sign-off are absent,
and development collection completeness is still 4/6 (66.67%), below the 95%
target. Preserve `bank_01` as `INCOMPLETE` and `bank_02` as `UNKNOWN`.
