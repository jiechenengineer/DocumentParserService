# Review and processing reliability

## Review lifecycle

The review API stores lifecycle events and field decisions in separate files from
the original extraction snapshot. GET returns the current revision and history.
POST requires a submission UUID and the expected revision. Replaying an identical
submission returns the existing event; reusing the ID with different content or
submitting a stale revision returns a conflict. Closed reviews can be reopened.

`ReviewLifecycleTest` exercises correction, reconstruction of the controller and
store, approval, rejection, reopening, replay and concurrent submissions. The
existing `PhaseOnePointSixTest` exercises the retained original and review records.
Review corrections remain separate from the machine result. Reviewer identity is
recorded as supplied.
Coordination is limited to a single API process. Multi-instance writes and crash
recovery during review persistence need independent verification.

## Processing and retries

`RetryExecutorTest` checks transient retries, bounded attempts, jitter ranges,
permanent failure and exhaustion. Stage attempts include elapsed time and outcome.
Existing tests cover concurrent submission, persisted-result recovery and marking
interrupted work. Unfinished stages are restarted rather than resumed from a durable
stage checkpoint. Actual process termination, storage outages, database timeouts
and multiworker recovery have not been demonstrated by these tests. The local
file store is not a distributed job queue.

## Confidence

The confidence reports contain evidence signal reliability diagrams, threshold
measurements and leave-one-document-out Brier and calibration error estimates.
These estimates apply to observed candidates and can be sparse. They do not
measure all missed candidates, establish probability calibration on new layouts,
or authorize automatic acceptance. See the JSON and SVG files alongside this
report. Human review outcomes and cost per document require separate measurements.

For development transaction records, 64 observations gave a leave-one-document-out
Brier score of 0.0314 and ECE of 0.0555. The synthetic regression has eight records
and both estimates are zero. These small samples and binary evidence signals do
not establish calibration. The reports also show the thresholds and candidate
counts for each signal. Threshold recall is limited to observed candidates.
