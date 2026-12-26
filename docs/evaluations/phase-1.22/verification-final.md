# Final verification

The full command was `mvn -B -Pevaluation verify` with Java 21.0.13.1 and Maven 3.10.2. It exited 0. Surefire ran 169 tests with 0 failures, 0 errors and 2 existing skips. Failsafe ran 1 test with 0 failures, 0 errors and 0 skips.

All 12 development documents completed and classified correctly. All three should-fail fixtures returned HTTP 422. The verified subset matched 40/40 paystub scalars and 49/49 bank transactions, with 14/14 deductions and 4/4 current-period reconciliations. The full pack includes four partial labels and scored 60/104 scalar fields.

The initial full run failed during live evaluation after the mounted jar was rebuilt in place. The successful rerun used a separate immutable jar copy. Both logs are retained in [logs](logs/). The two-instance lifecycle probe failed independently of the Maven suite.

All 27 manifest PDF/JSON fingerprints matched, including the 18 files in the verified subset. The 262 frozen source, fixture, dataset and historical files matched the Phase 1.21 checkout. The integrity command is `python3 -B scripts/phase122_integrity.py verify`. No Java production or test source was changed from Phase 1.21. See [baseline manifest](baseline-manifest.json) and [environment output](logs/environment.txt).

The final run was executed after the functional probes. The [earlier complete run](logs/pre-final-verify.txt) and [final run](logs/complete-verify.txt) both passed. Exact-match totals, classification totals, bank rows, deductions and should-fail outcomes were unchanged. Nine field statuses differed between the runs, across bank_02, bank_06, paystub_01 and paystub_02, and all still non-matching. The distribution changed from 34 MISSING / 9 UNSUPPORTED to 37 MISSING / 6 UNSUPPORTED. The cause of the status variation was not established. See [repeat-run comparison](repeat-run-comparison.json).
