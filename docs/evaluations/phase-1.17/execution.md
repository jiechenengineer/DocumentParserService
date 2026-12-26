# Phase 1.17 execution

**Timestamp:** 2026-12-25T23:19:36Z (UTC)

## Outcome

Execution stopped at Step 1. The checkout is not the frozen parser commit, active Java/Maven use Java 25, and Docker access is denied. Java 25 was not substituted for Java 21; parser evaluation was not started.

## Checks completed

- Checkout: FAIL, expected `0670b8cd5e17142f44ecd447e3674b831edf3dd9`, actual `c0f44ce712f6caaa1b5ad9fee2f58060d8405d33`.
- Java 21: FAIL, active Java `25.0.5.1`.
- Maven on Java 21: FAIL, Maven `3.10.2` reports Java `25.0.5.1`.
- Docker: FAIL, permission denied on `/Users/j/.orbstack/run/docker.sock`.
- Java production/test diff against frozen commit: PASS, no differences.
- Eight selected PDF/JSON SHA-256 pairs: PASS, all match the source ground-truth manifest.

Raw output and exit codes are in `logs/prerequisite-checks.txt`. Selected fingerprints are in `dataset-manifest.json`.

## Evaluation status

No tests, API requests, or parser evaluation commands were run. Bank and paystub metrics are `NOT_RUN_BLOCKED` with null values. No historical Phase 1.13–1.16 artifact was changed.
