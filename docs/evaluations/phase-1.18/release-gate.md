# Phase 1.18 release gate

**Production decision: NO-GO**  
**Reference evaluation:** executed on frozen parser and eight verified starter-pack labels  
**As of:** 2026-12-25T23:40:47Z

## Phase gate evidence

- Frozen commit, Java 21, Maven runtime, Docker, model, and eight dataset fingerprints: PASS.
- Phase 1.17 Failsafe evaluation test: PASS (1 test; zero failures/errors/skips).
- Full `mvn -Pevaluation verify`: FAIL due one offline unit test failure after setup was corrected (`ReviewLifecycleTest.approvalAndRejectionCanBeReopenedWithoutChangingMachineResult`, expected `REJECTED`, actual `IN_PROGRESS`).
- Independent external bank validation: NOT PROVIDED.
- Independent security review/sign-off: NOT PROVIDED.

## Reference dataset results

Bank statement transaction precision/recall/F1 were each 49/49 (100%) with 0 missing, 0 extra, and 0 duplicate rows. Date, description, amount magnitude, debit/credit direction, and balance accuracy were 100% on the stated denominators. The 4 bank collections were marked `COMPLETE`.

Paystub scalar exact match was 20/40 (50%). Gross pay was 4/4, gross plus YTD earnings scalars were 7/8, net pay was 1/4, deduction rows were 13/14 exact, and current deduction reconciliation passed 1/4. The four paystub collection statuses remained `UNKNOWN`.

These are measurements on eight development references only. They are not production accuracy and do not meet the independent corpus or security sign-off gates.
