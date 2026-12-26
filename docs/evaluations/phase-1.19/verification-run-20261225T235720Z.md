# Verification run — 2026-12-25 23:52:31–23:57:20 UTC

- Checkout: frozen parser commit `0670b8cd5e17142f44ecd447e3674b831edf3dd9` (disposable detached worktree)
- Java/Maven runtime: Java 21
- Command: `mvn -B -Pevaluation verify`
- Exit code: `0`
- Maven result: `BUILD SUCCESS`
- Surefire: 157 tests, 0 failures, 0 errors, 2 skipped
- Failsafe evaluation: 1 test, 0 failures, 0 errors, 0 skipped
- ReviewLifecycle targeted repetitions: 5/5 passed (each command/log preserved separately)
- Evaluation: eight documents completed; bank transactions 49/49; paystub scalars 20/40; deductions 13/14; parser reconciliations 1/4; should-fail fixtures 3/3 rejected.

The previous Phase 1.18 `ReviewLifecycleTest` failure remains in the historical record and is analyzed in this phase. A fresh pass is not represented as proof that the intermittent failure is fixed.

Full command output: [`logs/full-maven-verify-reproduction.log`](logs/full-maven-verify-reproduction.log). The copied Phase 1.18 failure output is [`logs/phase118-full-verify-review-failure.log`](logs/phase118-full-verify-review-failure.log).
