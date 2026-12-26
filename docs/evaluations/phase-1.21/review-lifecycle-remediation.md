# Review lifecycle ordering

The historical failure returned IN_PROGRESS after a rejection. History was sorted by timestamp strings and random IDs. The precise trigger for the historical run remains unconfirmed because its event files were not retained.

History now orders numbered events by revision and validates that the sequence is contiguous. Legacy events without revisions form a prefix ordered by parsed timestamps and a stable ID fallback. Conflicting numbered revisions produce a conflict response. Existing submission replay and lifecycle transition rules remain in place.

Regression cases cover reversed storage order, equal timestamps, older timestamps on newer revisions, legacy records, duplicate revisions, replay and the rejected state. Existing concurrent update and lifecycle tests also run. Synchronization remains scoped to one controller instance. Multi-instance coordination remains outside this change.
