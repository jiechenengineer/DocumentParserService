# Phase 1.18 verification run

Timestamp: 2026-12-25T23:40:47Z UTC.

## Commands and outcomes

- `git rev-parse HEAD` in frozen eval worktree: `0670b8cd5e17142f44ecd447e3674b831edf3dd9` (PASS).
- `java -version` with Java 21 `JAVA_HOME`: 21.0.13.1 (PASS).
- `mvn -version` with same `JAVA_HOME`: Maven 3.10.2, Java 21.0.13.1 (PASS).
- Docker Engine/Compose, model inventory, and frozen API health checks: PASS; complete output in `logs/runtime-readiness-commands.log`.
- SHA-256 check for all selected PDF and JSON sources: PASS; see `dataset-manifest.json`.
- `mvn -B -Pevaluation verify`: exit 1, 157 tests, one `ReviewLifecycleTest` failure, two skips; full output in `logs/phase117-maven-evaluation-full-verify.log`.
- `mvn -B -Pevaluation test-compile failsafe:integration-test failsafe:verify`: exit 0; `StarterPackEvaluationIT` ran once, 0 failures/errors/skips, elapsed 279.5s; full output in `logs/phase117-failsafe-evaluation.log`.

The first full-verify attempt failed earlier because the temporary worktree lacked a local image fixture required by a unit-test file-presence assertion. The source image was copied unchanged for that assertion; it was not submitted in the eight-document evaluation.
