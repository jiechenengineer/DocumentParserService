# Review lifecycle concurrency

The Phase 1.22 run recorded 4 double acceptances in 10 trials. A separate reproduction with two processes sharing the legacy file directory produced 29 double acceptances in 30 trials. The latter used a client barrier and did not control the server critical section. See [reproduction](baseline-replica-reproduction.json).

## Contract and cause

A new acceptance is successful only after the shared database commits both the next revision and its event. Receiving a request or constructing a response does not constitute acceptance. A different submission at an old revision receives 409. Repeating the same submission and request returns the original event with 200. Reusing its key for a different request conflicts.

The original file history check and append were separate operations. Each process could observe the same revision and independently acknowledge a write. JVM-local coordination cannot serialize separate processes.

## Implementation

JdbcReviewRepository uses PostgreSQL READ COMMITTED transactions. It creates the document head if needed, locks it with SELECT FOR UPDATE, reads the ordered event history, checks the expected revision, inserts the event and conditionally advances the head. The transaction commits before the controller returns. An exception rolls back both writes. The primary key on document and revision prevents duplicate revisions, and the unique document/submission key prevents duplicate submissions. A per-document legacy import occurs under the same lock when the head is first created. Schema creation is serialized in PostgreSQL.

The database and diagnostic snapshot directory must be shared by all application instances. Legacy files are imported once and are not kept in sync with later database events. A database outage prevents review transitions. Existing snapshots and original files remain outside the database and require consistent shared storage.

## Evidence

[Trial results](review-concurrency-results.json) record 1,000 controlled trials using two separate Java application processes and PostgreSQL 17. Each trial held the head row lock until two database waiters were observed, then released it. Arrival order was seeded and varied. All trials had one 201, one 409, a 200 replay, a 409 stale request, and one event matching the head. There were zero double acceptances, stale acceptances or inconsistent heads. [Recovery results](review-recovery-results.json) cover rollback, retry, different revisions, database restart and two application restarts.

This is a regression test, not a proof for every failure mode. The SQL locking and constraints provide the serialization argument. The run did not test database failover or distributed filesystem failures.
