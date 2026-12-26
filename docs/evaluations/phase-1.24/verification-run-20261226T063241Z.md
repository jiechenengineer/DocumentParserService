# Phase 1.24 verification run

Run window: 2026-12-25 21:51–22:12 PST (2026-12-26 05:51–06:12 UTC), with
final evidence and working-tree checks captured at 2026-12-26T06:28:41Z. This
report was finalized at 2026-12-26T06:32:41Z. Machine: macOS 15.7.3,
aarch64. Git `HEAD`: `0670b8cd5e17142f44ecd447e3674b831edf3dd9`.

## Environment

`environment-final.log` records Java 21.0.13.1, Maven 3.10.2 running on Java
21.0.13.1, and the frozen Git head. Docker-backed runs used the built Phase
1.24 image with Java 21.0.6, Docling `v1.0.0`, Tesseract 5.3.4, and Ollama
`qwen2.5:1.5b`. Maven commands were run after activating the JDK 21 `JAVA_HOME`
shown in [execution](execution.md). A later final-shell spot check found the
interactive shell defaulted back to Java 25; no tests in this report used that
runtime. Re-activate Java 21 before reproducing checks.

## Executed checks

| Check | Exact command / method | Result | Evidence |
| --- | --- | --- | --- |
| Offline Java suite | `mvn -B -o -Dmaven.repo.local=/private/tmp/phase1-m2 clean test` with Java 21 and the compiled OCR helper configured | PASS, 187 tests, 0 failures, 0 errors, 0 skipped; exit 0 | [offline-tests.log](offline-tests.log), [offline-tests.exit](offline-tests.exit) |
| Package build | `mvn -B -o -Dmaven.repo.local=/private/tmp/phase1-m2 package` with Java 21 | PASS; exit 0 | [package-final.log](package-final.log), [package-final.exit](package-final.exit) |
| Live API integration | `mvn -B -o -Dmaven.repo.local=/private/tmp/phase1-m2 -Pintegration verify` against Docker services | PASS, 3 tests, 0 failures, 0 errors, 0 skipped; exit 0 | [live-integration.log](live-integration.log), [live-integration.exit](live-integration.exit) |
| Container build and startup | `docker build` and `docker run` for `document-parser-phase124:verification`; health checked | PASS; exits 0 | [container-build.log](container-build.log), [container-start.log](container-start.log), [container-smoke.json](container-smoke.json) |
| Development evaluation | `mvn -B -o -Dmaven.repo.local=/private/tmp/phase1-m2 -Pevaluation verify` on final container runtime | PASS, 12/12 completed, 12/12 classified, 3/3 should-fail rejected; exit 0 | [container-full-evaluation.log](container-full-evaluation.log), [container-full-evaluation.exit](container-full-evaluation.exit), [development-evaluation-report.json](development-evaluation-report.json) |
| Reference subset replay | `python3 scripts/phase124_reference_score.py` | PASS; 49/49 bank transactions, 14/14 deductions, 4/4 reconciliations; exit 0 | [reference-score.log](reference-score.log), [reference-replay-results.json](reference-replay-results.json) |
| Supplementary payslip replay | `python3 scripts/phase123_payslips.py` against the final Tesseract-backed API | PASS; 47 correct, 39 withheld, 3 processing failures out of 89; 0 incorrect accepted; exit 0 | [supplementary-tesseract.log](supplementary-tesseract.log), [supplementary-tesseract-results.json](supplementary-tesseract-results.json) |
| Negative probes | `python3 scripts/phase123_probes.py --set negative` against final API | PASS; 17 correct, 4 correct abstentions; 0 incorrect accepted; exit 0 | [negative-tesseract.log](negative-tesseract.log), [negative-tesseract-results.json](negative-tesseract-results.json) |
| Layout probes | `python3 scripts/phase123_probes.py --set layout` against final API | PASS; 39 correct, 3 withheld; exit 0 | [layout-tesseract.log](layout-tesseract.log), [layout-tesseract-results.json](layout-tesseract-results.json) |
| Concurrent review transitions | `python3 scripts/phase124_concurrency.py --store ... --trials 1000` across two API replicas with PostgreSQL row-lock coordination | PASS; 1,000/1,000, zero failures, double accepts, stale accepts, or inconsistent states; exit 0 | [concurrency-java21-rerun.log](concurrency-java21-rerun.log), [review-concurrency-results.json](review-concurrency-results.json) |
| Operations rehearsal | `python3 scripts/phase124_operations.py` | PASS; legacy import/replay, conflict, rollback, retry, persistence and restart scenarios; exit 0 | [operations-final.log](operations-final.log), [operations-results.json](operations-results.json) |
| Binary rollback rehearsal | `python3 scripts/phase124_rollback.py` using SHA-checked Phase 1.23 JAR | PASS; old binary read/replay/write and forward read behaved as recorded; exit 0 | [binary-rollback-final.log](binary-rollback-final.log), [binary-rollback-results.json](binary-rollback-results.json) |
| Runtime smoke | Bank 04 and paystub 03 parsed by final container, plus health/build metadata and review persistence endpoints | PASS; exit 0 | [container-smoke.log](container-smoke.log), [container-smoke.json](container-smoke.json) |
| Compose release configuration | `docker compose -f compose.yml -f compose.release.yml config -q` | PASS; exit 0 | [compose-release-config.exit](compose-release-config.exit) |
| Shell syntax | `bash -n scripts/phase124_local_stack.sh scripts/phase124_verify_remaining.sh` | PASS; exit 0 | Final run below |
| Diff whitespace | `git diff --check` | PASS; exit 0 | Final run below |
| Phase 1.24 JSON artifacts | Python `json.loads` over every `docs/evaluations/phase-1.24/*.json` | PASS; all parsed | Final run below |

The final development scalar distribution is 60 EXTRACTED, 34 MISSING, 1
UNREADABLE, and 9 UNSUPPORTED across 104 labeled scalar fields. Exact match is
60/104 (57.69%); accepted incorrect values are zero. Four of six bank
collections are COMPLETE, one is INCOMPLETE, and one is UNKNOWN; all six
paystub collections are UNKNOWN. All 12 documents still route to HUMAN_REVIEW.
The supplementary payslip set is previously exposed validation data, not an
independent sample. These metrics do not imply acceptance or production
readiness.

## Explicitly unavailable evidence

| Gate | Result | Reason |
| --- | --- | --- |
| Independent multi-institution bank validation | BLOCKED | No independently sourced/labeled corpus supplied; the 49 rows are synthetic development-exposed starter-pack data from one fictional institution. |
| Authorized security assessment and approval | BLOCKED | No authorized reviewer or documented approval supplied. No assessment or sign-off was performed. |
| Production deployment readiness | BLOCKED | Only local container and rollback rehearsals were run; production infrastructure, operational ownership, and deployment approval are not evidenced. |

Therefore the release decision is NO-GO regardless of the passing local
engineering checks.

## Final workspace checks

At 2026-12-26T06:32:41Z, the commands were:

```text
git diff --check
  exit 0
bash -n scripts/phase124_local_stack.sh scripts/phase124_verify_remaining.sh
  exit 0
python3: parse all docs/evaluations/phase-1.24/*.json with json.loads
  exit 0; JSON_VALID files=31
```

The final repeated checks at 2026-12-26T06:34:19Z are captured in
[final-workspace-checks.log](final-workspace-checks.log), with individual exit
files for Git whitespace, shell syntax, and JSON parsing. All three returned 0.
The temporary Phase 1.24 API and Docling containers were stopped at
2026-12-26T06:35Z after evidence capture; the local stack script was stopped
with Ctrl+C and its trap shut down the PostgreSQL and native API processes.

The worktree contains Phase 1.24 implementation and historical evaluation
artifacts. The effective Phase 1.23 baseline is fingerprinted in
[baseline-manifest.json](baseline-manifest.json). The separate Phase 1.23
checkout was preserved and verified unchanged by
[historical-checkout-integrity.json](historical-checkout-integrity.json).
