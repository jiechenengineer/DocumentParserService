# Phase 1.18 execution

**Report timestamp:** 2026-12-25T23:40:47Z UTC  
**Parser baseline:** `0670b8cd5e17142f44ecd447e3674b831edf3dd9`

**Evaluation command window:** 2026-12-25T23:28:55Z–2026-12-25T23:33:36Z.

## Outcome

The frozen environment was restored in an isolated detached worktree. Java 21 and Maven-on-Java-21 were verified; Docker/OrbStack and the required model were reachable through approval-scoped access; the eight selected PDF/JSON fingerprints matched. The Phase 1.17 Failsafe evaluation then ran against only those eight labels and passed its evaluation test.

The full `mvn -B -Pevaluation verify` command did not pass: after staging a missing offline test fixture copy, 157 unit tests ran with one failure (`ReviewLifecycleTest...`, expected `REJECTED`, got `IN_PROGRESS`) and two skips. To execute the requested evaluation without changing or skipping its test, I ran the configured Failsafe goal directly after `test-compile`; it passed one test with zero failures/errors/skips. Both full-verify logs and the Failsafe log are preserved.

## Results

- Eight of eight documents completed and classified correctly; all eight decisions were `HUMAN_REVIEW`.
- Scalar exact match: 34/72 (47.22%); zero incorrect extracted scalar values. Field statuses: 34 `EXTRACTED`, 34 `MISSING`, 4 `UNSUPPORTED`.
- Bank transactions: 49/49 exact rows; precision, recall, F1, dates, descriptions, amounts, debit/credit direction, and eight beginning/ending balances all 100%. Missing 0, extra 0, duplicates 0. All four bank collections were `COMPLETE`.
- Paystub scalar exact match: 20/40. Gross pay 4/4; gross/YTD earnings scalars 7/8; net pay 1/4. Deduction rows 13/14 exact and components 41/42 exact. Current deduction reconciliation passed 1/4. All four paystub collection statuses remained `UNKNOWN`.
- Should-fail inputs: 3/3 rejected with HTTP 422; none accepted.

See the machine-readable bank/paystub reports for denominators and exact matching rules. Bank transaction amount accuracy compares magnitude separately from the predicted debit/credit sign; all 49 row tuples matched after applying the separately predicted direction. No itemized payroll earnings rows were labeled, so earnings accuracy covers only gross current and YTD scalars.

## Limits

The eight documents are starter-pack development references, not independent external validation. Four incomplete labels were excluded. No independent human reviewer signed off on the source audit. No external bank corpus or security sign-off was established. Production remains NO-GO.
