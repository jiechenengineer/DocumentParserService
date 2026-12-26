# ReviewLifecycleTest investigation

## Observed failure and reproduction

The historical failure in Phase 1.18 was `ReviewLifecycleTest.approvalAndRejectionCanBeReopenedWithoutChangingMachineResult` at line 68: expected `REJECTED`, actual `IN_PROGRESS`. Phase 1.13 and 1.14 recorded passes; Phase 1.18 recorded one failure. Phase 1.19 ran the test five times and in the full suite; all six runs passed. Phase 1.20 did not modify or rerun the test. No specific event timestamp or review JSON file from the failing test was retained, so the actual event order that produced the one failure cannot now be reconstructed.

## Persistence and retrieval path

The test uses one `ReviewController`, one `DiagnosticStore` in a JUnit `@TempDir`, and sequential transitions: `START` revision 0, `APPROVE` revision 1, `REOPEN` revision 2, `START` revision 3, `REJECT` revision 4. It expects the fifth persisted lifecycle state to be returned by `review()` as `REJECTED`, then checks that the immutable machine response still contains employee `Alex Reed`.

Each append creates a random `decisionId`, stores `revision + 1`, lifecycle kind, review state, `Instant.now()` timestamp and request, serializes to a temporary file, then atomically moves that file to `<decisionId>.json`. Retrieval enumerates all JSON files with `Files.list`, reads each, sorts by the timestamp **string**, then uses random `decisionId` as a tie-breaker. `state(history)` returns the last sorted event's state. Revision checks use `history.size()`; the transition switch validates lifecycle order against `state(history)`.

## Assessment

- **Confirmed ordering weakness:** readback order is not based on the monotonically assigned revision. It depends on a textual timestamp comparator and random UUID tie-breaker.
- **Timestamp precision:** `Instant.toString()` can emit fractional seconds with varying precision. Lexicographic string ordering is not guaranteed to equal instant ordering for such representations. If the revision-3 `START` is sorted after revision-4 `REJECT`, the observed `IN_PROGRESS` follows directly. This is a plausible implementation-level mechanism, but the failed run’s timestamps were not preserved, so it is not proven as the trigger for that run.
- **Random identifiers:** random UUID order is nondeterministic and can determine ordering when timestamp strings compare equal. No UUID evidence from the failed run remains.
- **Persistence:** writes use temp files and atomic move. There is no evidence of a partially written event. Separate event files are retrieved from an unordered filesystem listing and then sorted.
- **Concurrency:** the failing test itself is sequential. Controller transition methods are `synchronized` on one controller instance. The separate concurrency test checks same-revision calls on one instance. No race was demonstrated. Per-instance synchronization would not by itself serialize multiple application instances, but that is not needed to explain this sequential test failure.
- **State rules:** the state machine allows `REOPENED -> START -> IN_PROGRESS -> REJECT -> REJECTED`. The test sequence is valid if history is read in revision order.

Conclusion: one intermittent review-state readback failure is confirmed. Timestamp/UUID ordering is a credible defect mechanism; a race condition is not confirmed. This affects review lifecycle state, not extraction correctness. Proposed regression: construct persisted events with deliberately equal timestamps, mixed fractional timestamp precision, and out-of-order file enumeration; assert final state follows revision order and machine response stays unchanged. No source or test change was made.
