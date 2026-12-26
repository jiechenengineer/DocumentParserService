# Review lifecycle functional stress tests

The [single-instance run](review-stress-results.json) passed. It used a client barrier for 12 competing same-revision submissions and 12 repeated submissions with one idempotency key. The first case returned one 201 and eleven 409 responses; the second returned one 201 and eleven 200 responses. Both ended at revision 1. Sequential reject/reopen/start/approve transitions, out-of-order timestamps, duplicate revision detection, a legacy prefix, and a failed persistence path followed by retry were exercised.

An initial persistence retry test failed due to host/container shared-directory visibility. The [first run](review-stress-first-run.json) is retained. The rerun waited for the application to observe removal of the temporary obstruction before retrying.

The [two-instance run](review-replica-results.json) failed. Four of ten paired requests both returned 201 for the same starting revision. Each pair was released by a client barrier against two local instances sharing a mounted directory. This demonstrates a consistency failure in the tested configuration. The instances each serialize calls within their own controller, and this does not establish cross-instance serialization. The test does not prove the behavior of every deployment filesystem or every possible interleaving.

The revision ordering check detects conflicting stored revisions on read when both are visible. It does not prevent both writes from being acknowledged. No parser or lifecycle implementation changes were made. Multi-instance deployment remains unverified and blocked pending an authorized correction and retest.
