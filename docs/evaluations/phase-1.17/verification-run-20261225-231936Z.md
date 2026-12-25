# Verification run — Phase 1.17

Timestamp: 2026-12-25T23:19:36Z (UTC)

## Prerequisite results

| Check | Result | Evidence |
|---|---|---|
| Frozen checkout | FAIL | Required `0670b8cd5e17142f44ecd447e3674b831edf3dd9`; actual `c0f44ce712f6caaa1b5ad9fee2f58060d8405d33`. |
| Java 21 | FAIL | Active Java is 25.0.5.1. |
| Maven on Java 21 | FAIL | Maven 3.10.2 reports Java 25.0.5.1. |
| Docker access | FAIL | OrbStack socket denied. |
| Java source/test diff | PASS | No differences against the frozen commit. |
| Eight PDF/JSON fingerprints | PASS | All recorded hashes match. |

Evaluation stopped before execution because required environment prerequisites failed. No parser or evaluation command was run. Java 25 was not substituted for Java 21. Raw output is in `logs/prerequisite-checks.txt`; machine-readable results are in `evaluation-results.json`.
