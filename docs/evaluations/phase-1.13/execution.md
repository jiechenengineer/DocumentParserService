# Phase 1.13 execution report

**Verification window (UTC):** 2026-12-25T21:54:40Z–2026-12-25T22:01:55Z
**Frozen parser commit:** `0670b8cd5e17142f44ecd447e3674b831edf3dd9`
**Decision:** **NO-GO**. Regression verification passed. Independent bank data
and authorized security sign-off remain unavailable.

## Frozen baseline

The parser, validation rules, and test sources were unchanged at the frozen
commit. Phase 1.13 changes are documentation, audit manifests, and verification
reporting only. The Phase 1.12 evaluation report, collection audit, and runner
report were preserved under `../phase-1.12/`.

- [`baseline-manifest.json`](baseline-manifest.json) records commit, runtime
  versions, and configuration/evidence file hashes.
- [`fixture-manifest.json`](fixture-manifest.json) fingerprints the 45 local
  `starter-pack` files; the source fixture directory is git-ignored and has no
  separate semantic version. Its manifest digest is
  `07c90aba4c0e17c4e08bc5bc62e39e6cc61cd3afa8c4f24ded25b828e1bb5827`.
- [`dependency-tree.txt`](dependency-tree.txt) contains the resolved Maven
  dependency graph.
- [`verification-run-20261225T215440Z.md`](verification-run-20261225T215440Z.md)
  preserves the timestamped runner report. Full per-command output is in
  [`logs/`](logs/).

The direct runtime/configuration versions are Java 21, Maven 3.10.2, Spring
Boot 3.4.5, PDFBox 3.0.4, Docling Serve `v1.0.0`, and model default
`qwen2.5:1.5b`. Compose declares Ollama image `0.6.8`; the live configuration
used the host Ollama provider. Secret values from `.env` were not recorded.

## Environment

| Item | Result |
| --- | --- |
| OS | macOS 15.7.3, aarch64 |
| Java | **PASS** — OpenJDK 21.0.13.1 |
| Maven | **PASS** — Maven 3.10.2 on Java 21.0.13.1 |
| Docker | **PASS** — Docker/OrbStack server 29.8.2; daemon reachable in authorized elevated execution context |
| Docker Compose | **PASS** — v5.5.0; API and Docling services running |
| Maven dependency resolution and test compilation | **PASS**, exit 0 |

## Verification results

| Check | Command | Status | Result |
| --- | --- | --- | --- |
| Java runtime | `java -version` | **PASS** | exit 0; 21.0.13.1 |
| Maven runtime | `mvn -version` | **PASS** | exit 0; Maven 3.10.2 on Java 21.0.13.1 |
| Docker daemon | `docker info` | **PASS** | exit 0 |
| Compose services | `docker compose ps` | **PASS** | exit 0; API and Docling running |
| Dependency resolution and compile | `mvn -B -DskipTests test-compile` | **PASS** | exit 0 |
| Java suite | `mvn -B -o test` | **PASS** | exit 0; 157 tests, 0 failures, 0 errors, 2 skipped |
| Live API tests | `mvn -B -Pintegration verify` | **PASS** | exit 0; 3 tests, 0 failures, 0 errors, 0 skipped |
| Development evaluation | `mvn -B -Pevaluation verify` | **PASS** | exit 0; 1 evaluation test, 0 failures; 12/12 docs completed and correctly classified |
| Should-fail fixtures | Included in development evaluation | **PASS** | 3/3 rejected with HTTP 422; 0 accepted |
| Python evaluation check | `python3 scripts/test_phase18_evaluation.py` | **PASS** | exit 0; 1 test |
| Python metrics checks | `python3 scripts/test_phase17_metrics.py` | **PASS** | exit 0; 7 tests |
| Shell syntax | `bash -n scripts/verify-phase111.sh` | **PASS** | exit 0 |
| Diff whitespace | `git diff --check` | **PASS** | exit 0 |

The full logs and runner report record command outputs and exit codes. No
environment-blocked checks are counted as test failures. Two skipped Java
tests are reported as skipped, not passed.

After all Phase 1.13 documents were written, final checks at
2026-12-25T22:06:01Z produced `bash -n` exit 0 and `git diff --check` exit 0.
A separate trailing-whitespace scan over the new untracked evidence files also
returned no matches. All four Phase 1.13 JSON artifacts parsed successfully.

## Development evaluation and collections

The frozen parser run produced 38/104 exact scalar fields (36.54%), zero
incorrect emitted scalar values, and 67/67 exact transaction rows across the
six synthetic bank fixtures. These synthetic results are not independent
real-world metrics. `target/evaluation-report.json` recorded 12/12 correct
classifications. Collection audit detail is in
[`collections-after.json`](collections-after.json).

| Bank fixture | Extracted rows / expected | Collection status | Evidence rationale |
| --- | ---: | --- | --- |
| `bank_01` | 10/10 | **INCOMPLETE** | Source summary says “6 Checks and Other Debits” and $149.70. Six non-fee debit rows sum $148.20; the separately labeled $1.50 fee brings the seven debit rows to $149.70. This points to a likely summary count-scope distinction, but the statement does not establish whether its count should include the fee. Retain the conflict. |
| `bank_02` | 8/8 | **UNKNOWN** | No independent transaction count or debit/credit totals. The ending footer OCR `Ending RBalance` is 21.08% confidence; it is not completeness evidence. |
| `bank_03` | 18/18 | **COMPLETE** | Transaction count and debit/credit amount reconciliation agree. |
| `bank_04` | 10/10 | **COMPLETE** | Transaction count and debit/credit amount reconciliation agree. |
| `bank_05` | 12/12 | **COMPLETE** | Transaction count and debit/credit amount reconciliation agree. |
| `bank_06` | 9/9 | **COMPLETE** | Transaction count and debit/credit amount reconciliation agree. |

Across bank transactions, development row precision/recall/F1 are 100% (67/67)
with zero duplicates. Verified completeness is 4/6 (66.67%), below 95%. No
status was changed during this phase.

### `bank_01` discrepancy classification

The parser extracted all 10 labeled rows (3 credits and 7 debits) with no
duplicate or false-positive transaction in the audit. The discrepancy is not
caused by a missed parser row. The source contains the summary text
`#/texts/14 = "6 Checks and Other Debits."` and amount `#/texts/15 = 149.70`.
The 7th debit is separately labeled `Fee Assessed` / `By Non-TD Bank 1.50`
in `#/local_ocr/2/10` and `#/local_ocr/2/11`. The six non-fee debits total
$148.20; all seven including that fee total $149.70. This is consistent with
the statement summary counting six checks/other debits while separately
itemizing a fee, but the source does not define the count scope. Available
evidence cannot distinguish a summary convention from a source inconsistency
or a ground-truth category interpretation. The gate remains `INCOMPLETE`.

### `bank_02` evidence review

All eight labeled transaction rows were extracted. No independent transaction
count or debit/credit summary total is present in the retained source evidence.
The footer reading `Ending RBalance` (`#/local_ocr/1/24`) has 21.08% OCR
confidence. Opening and running balances do not independently prove the
document boundary is complete. The gate remains `UNKNOWN`.

## Independent evaluation

**Status: BLOCKED / NOT RUN.** No qualifying independently sourced,
independently labeled and reviewed corpus is available. The exact null metrics
and coverage gap are recorded in
[`independent-bank-evaluation.json`](independent-bank-evaluation.json). No
synthetic fixture is counted toward independent coverage, and there are no
per-institution or real-world aggregate performance claims.

## Security review

**Status: `UNASSIGNED`.** See [`security-review.md`](security-review.md).
No authorized reviewer identity, review date, findings, remediation evidence,
or sign-off was supplied. No security assessment is claimed.

## Conclusion

The frozen parser regression baseline passed. The release definition of done
is not met: independent blind validation is unavailable, the security review
is unassigned, and verified development collection completeness remains 4/6.
Production remains **NO-GO**. Preserve `bank_01` as `INCOMPLETE` and `bank_02`
as `UNKNOWN` until new supporting evidence is reviewed.
