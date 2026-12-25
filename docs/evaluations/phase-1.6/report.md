# Phase 1.6 results

## Outcome

The final rebuilt API passed the offline and live suites. Development recall and collection
results remained at the Phase 1.5 baseline. The synthetic holdout exposed substantial
collection omissions. These results do not establish production readiness or a guarantee
for unseen documents.

## Evaluation

| Metric | Phase 1.5 baseline | Phase 1.6 development | Synthetic holdout |
| --- | --- | --- | --- |
| Completed | 12/12 | 12/12 | 6/6 |
| Correct classification | 12/12 | 12/12 | 6/6 |
| Exact scalar recall | 39/104 (37.50%) | 39/104 (37.50%) | 33/37 (89.19%) |
| Scalar precision on labeled outputs | 39/39 | 39/39 | 33/33 |
| Incorrect labeled scalar outputs | 0 | 0 | 0 |
| Transaction exact rows | 62/67 | 62/67 | 0/8 |
| Earnings exact rows | 6/7 | 6/7 | 1/3 |
| Deductions exact rows, original reference | 23/24 | 23/24 | 1/3 |
| Employer contributions exact rows, original reference | 4/5 | 4/5 | No labeled rows |
| Verified complete collections | 2 | 2 | 0 |
| Should-fail rejected | 3/3 | 3/3 | Not part of holdout |

The development run emitted one scalar without a label and the holdout emitted six.
These are unscored and cannot be counted as correct. The two ambiguous holdout name
fields were not emitted. All development documents continue to require human review.
The original scalar denominator remains 104.

The Phase 1.5 visually reviewed collection reference is reported separately. It gives
26/28 deductions and 4/4 explicitly employer-paid contributions for this run. The
accepted-value audit found no mismatches or unpaired rows against that reference.
The original reference has four unpaired rows requiring review. The two references
have different category definitions and denominators. Neither was changed here.

| Collection | Development field accuracy, reviewed reference | Holdout row precision | Holdout field accuracy |
| --- | --- | --- | --- |
| Transactions | 93.66% | 0/2 | 18.75% |
| Earnings | 85.71% | 1/1 | 33.33% |
| Deductions | 95.24% | 1/3 | 77.78% |
| Employer contributions | 100% | No labeled rows | No labeled rows |

Row accuracy is exact rows divided by expected rows. Row precision is exact rows divided
by predicted rows. Description matching uses lowercase punctuation normalization.
Amounts and dates are compared exactly under the existing collection evaluator.
A row can fail exact matching because a value is absent. The accepted-value audit
records disagreements and unpaired rows separately. It does not establish the correctness
of unpaired values. The reviewed development run retained source references for all
356 populated collection values. Completeness was COMPLETE for 2 documents,
INCOMPLETE for 1 and UNKNOWN for 9. All 6 holdout collections were UNKNOWN.

### Holdout design

The six frozen synthetic PDFs cover three fictional banks and three payroll layouts.
Two are rasterized scans and two contain multiple pages. The set includes repeated
transaction descriptions, alternate column arrangements and conflicting names.
The generator and labels were frozen before the run. No extraction or scoring changes
were selected from holdout outcomes. The fixtures are author-generated and relatively
simple. An independently collected, representative real-world holdout remains necessary.
The poor transaction row result shows that successful scalar extraction does not establish
collection coverage.

## Confidence findings

The development labeled outputs contain 39 correct values and no incorrect values.
The Wilson 95% interval for this observed precision is 91.03%–100%.
All 39 have grounding 100 and provenance present. The 17 verified numeric OCR outputs
were correct. Field trust scores are UNKNOWN for all 39. These observations cannot
establish a useful confidence ranking or calibrate a numeric field trust score.

The signal-bin analysis uses leave-one-document-out development estimates and applies
the frozen development bins to holdout outputs. Measured bins have Brier score 0 on
the labeled accepted outputs in both sets. This is a consequence of the all-correct
observed sample and limited signal variation. UNKNOWN bins abstain from prediction.
The analysis does not establish calibration on incorrect outputs or rejected values.

Two development candidate entries had semantic support and a value differing from
the scalar reference, for paystub_02 netPay and paystub_05 grossEarningsYtd.
Both final fields were UNSUPPORTED. Candidate support and OCR verification alone
therefore do not establish correctness. Rejected candidates can also match the reference
value without adequate evidence. See the candidate audit in the development report.

## Architecture and review

The extraction pipeline and model remain unchanged. The new collection boundary check
flags potentially unrepresented table rows and adjacent-page continuations. It can prevent
a COMPLETE result. It does not invent or automatically extract headerless rows.
Collection completeness now reports ASSESSED for known COMPLETE or INCOMPLETE outcomes,
and UNKNOWN when completeness is unestablished. Its configured weight remains zero.
Automatic acceptance remains disabled.

The API retains the original PDF and machine snapshot for completed executions.
Review endpoints expose the source, page rendering, element coordinates, candidates,
validation results and separate reviewer decisions. Corrections and conflict resolutions
require a reason. Decisions record caller-supplied reviewer identity and a server timestamp.
A simulated review of a synthetic document returned HTTP 201, rendered its first page
as PNG and left the machine response unchanged. The review record remained
`machineVerified=false`.

The optional idempotency key coordinates attempts in one API process. Completed results
are replayed, concurrent duplicate requests return 409, and failed attempts can be retried
with a new execution ID. Checking or retrying a job after restart recovers a persisted
completion or marks the prior attempt interrupted. Results are persisted before a
successful response is returned.

## Verification

- Maven offline suite reported 129 tests, 127 passed and 2 skipped.
- Live integration suite passed 3 tests.
- Development evaluation passed its integration test, processing 12 development documents
  and rejecting all 3 should-fail fixtures.
- Python calibration tests passed 3 tests.
- Operational coverage includes concurrent job submission, retry history, interrupted
  and persisted-result recovery, local persistence failure, bounded processing,
  model timeout and parser failure tests. Restart recovery was exercised by reconstructing
  the job store in tests, not by killing a live container mid-request.
- The live review demonstration succeeded against the rebuilt API.

## Changed files

- `Assessment.java` and `CollectionExtractor.java` report completeness and boundary evidence.
- `CollectionContinuity.java` detects potential unrepresented table rows.
- `DocumentController.java`, `DiagnosticStore.java` and `JobStore.java` persist results,
  originals and execution history.
- `ReviewController.java` provides review and source endpoints.
- `CollectionContinuityTest.java` and `PhaseOnePointSixTest.java` cover the new behavior.
- `HoldoutFixtureGenerator.java`, `holdout/phase-1.6/` and the evaluation and calibration
  scripts provide the frozen fixtures and reproducible scoring.
- `README.md` and this evaluation directory document operation and results.

## Limitations and production blockers

The holdout is synthetic and small. Collection recall on it is poor. Headerless
continuations are flagged for review and are not recovered automatically. Date ambiguity
still depends on the existing statement-period logic. Payroll completeness remains unknown
without independent section evidence. The accepted-value audit cannot resolve unpaired rows.

The local file store and in-process coordination support one API instance. There is no
database integration to test, distributed job coordination, reviewer UI, or validated
numeric confidence model. Real restart and persistence-failure exercises in a deployment
environment remain necessary. The review identity is caller supplied. The requested
security review was not performed, so security readiness is unestablished.

## Reproduction

Follow the Phase 1.6 commands in the README. The
[development calibration](development-calibration.json),
[original-reference comparison](development-original-reference.json) and
[holdout results](holdout-results.json) contain aggregate and per-document results.
Raw snapshots remain in the local diagnostic and target directories. Rescore saved holdout
outputs without calling the model. Live model output can vary between runs.
