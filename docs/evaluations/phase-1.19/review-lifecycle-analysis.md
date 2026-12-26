# Review lifecycle failure analysis

## Finding

The historical Phase 1.18 full Maven run failed in `ReviewLifecycleTest.approvalAndRejectionCanBeReopenedWithoutChangingMachineResult`, at `ReviewLifecycleTest.java:68`. The assertion expected `REJECTED`; `controller.review(id)` returned `IN_PROGRESS`. This is a behavioral failure in review-history state reconstruction, not a parser extraction assertion. The test then checks that the machine-produced employee value remains `Alex Reed`, but the failure occurred before that assertion.

The test writes lifecycle events in this order: `START` revision 0, `APPROVE` revision 1, `REOPEN` revision 2, `START` revision 3, `REJECT` revision 4. It expects the final readback state to be `REJECTED`. `ReviewController.readHistory` sorts saved events by the textual `timestamp`, then random `decisionId`; `state` uses the last event in that sorted list. This implementation makes chronological order depend on timestamp ordering. If equal or otherwise non-monotonic timestamp strings occur, the random tie-breaker can place the revision-3 `START` after the revision-4 `REJECT`, yielding `IN_PROGRESS`. This is a plausible mechanism consistent with the observed value, but the failure log does not preserve the event timestamps/IDs, so the specific trigger is **not confirmed**.

## Reproduction and history

- Historical Phase 1.13 run: test passed (3 tests, 0 failures).
- Historical Phase 1.14 run: test passed (3 tests, 0 failures).
- Historical Phase 1.18 full verification: this test failed once with the assertion above.
- Phase 1.19 targeted reruns: 5/5 passed. Full command output is in `logs/review-lifecycle-repeat-1.log` through `-5.log`.
- Phase 1.19 full `mvn -B -Pevaluation verify`: passed, including this test; see `logs/full-maven-verify-reproduction.log`.

The failure is therefore intermittent in the available evidence, not a deterministic reproduction. It did not reproduce on five targeted runs or the fresh full suite. Both the failing historical run and fresh Phase 1.19 runs used Java 21. No evidence points to a Java-version or Docker-dependent assertion in this test; it exercises local review-history persistence in the test's temporary directory. Environment causation is not supported.

## Root cause assessment

**Confirmed:** the expected final state is not reliably reconstructed in one observed run; the test reported `IN_PROGRESS` after the final `REJECT`. The state readback is driven by timestamp-string ordering and random decision-ID tie-breaking, rather than the revision number.

**Suspected, not confirmed:** event ordering instability, likely a timestamp tie/order condition. The logged failure lacks saved history timestamps and IDs, so this report does not claim the exact trigger.

**Impact:** review lifecycle state reporting and decision workflow. No parser extraction result is shown to be affected. The test explicitly protects the machine response from lifecycle changes, but that final assertion did not execute in the failing run.

**Disposition:** no code or test change was made. A separately authorized remediation should investigate deterministic ordering by revision and preserve a regression case that forces equal timestamps or timestamp-order inversion.

## Evidence files

- Full historical failure stack and Maven output: `logs/phase118-full-verify-review-failure.log`.
- Historical Phase 1.18 summary: `logs/phase118-verification-summary.md`.
- Fresh full verification: `logs/full-maven-verify-reproduction.log`.
- Five targeted runs: `logs/review-lifecycle-repeat-1.log` through `-5.log`.
