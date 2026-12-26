# Final verification

The final command was `mvn -B -Pevaluation verify` with Java 21.0.13.1 and Maven 3.10.2. The local API was rebuilt from the worktree and used the existing local Docling and Ollama services. The command exited 0 and reported BUILD SUCCESS at 2026-12-26 01:22:27 UTC.

| Check | Result |
| --- | --- |
| Surefire | 169 tests, 0 failures, 0 errors, 2 existing skips |
| Failsafe | 1 test, 0 failures, 0 errors, 0 skips |
| Live documents | 12/12 completed and classified |
| Should-fail | 3/3 rejected with HTTP 422 |
| Original paystub omissions | 20/20 exact matches with source references |
| State Tax YTD | 779.35 recovered on paystub_04 |
| Verified bank transactions | 49/49 matched, 0 missing, extra or duplicate |
| Ground truth | All 18 PDF and JSON fingerprints match the manifest |
| Historical artifacts | Phase 1.13–1.20 and reference audit copies match main byte for byte |

The full pack includes four partial labels. Its scalar result is 60/104. The eight verified references score 54/72, compared with 34/72 in Phase 1.20. Paystub scalars improved from 20/40 to 40/40. No incorrect extracted scalar was reported. The bank transaction comparison uses one-to-one matching by date, normalized description, signed cents and direction.

The pre-edit frozen baseline passed with 157 tests and two skips, followed by one passing Failsafe test. An intermediate full run failed two existing numeric association tests. The association logic was corrected and the focused tests passed. An intermediate focused run also exposed an outdated expectation for conflicting OCR readings. The test now distinguishes table evidence from OCR-only enrichment. Logs of these runs are retained in `logs/`.

The final full output is `logs/complete-verify.txt`. The focused final run passed 54 tests with one existing skip. The baseline output is `logs/baseline-verify.txt`. The complete evaluation report and separate subset metrics are in `full-evaluation-report.json` and `evaluation-summary.json`.
