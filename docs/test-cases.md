# Test case inventory

Run `mvn test` for offline cases and `mvn -Pintegration verify` for live smoke tests. Run `mvn -Pevaluation verify` separately for the development evaluation. The live profiles require the local stack.

## AssessmentTest

| Case | Expected behavior |
| --- | --- |
| `bankReconcilesButStillRequiresReview` | Bank reconciles but still requires review |
| `inconsistentBankBalanceFails` | Inconsistent bank balance fails |
| `missingValuesRemainUnknown` | Missing values remain unknown |
| `paystubDoesNotInventDeductionsOrReconciliation` | Paystub does not invent deductions or reconciliation |
| `signalWeightsMatchConfiguration` | Signal weights match configuration |

## DoclingClientTest

| Case | Expected behavior |
| --- | --- |
| `convertsTextAndTableCells` | Converts text and table cells |
| `acceptsJsonContentEncodedAsString` | Accepts json content encoded as string |
| `httpFailureRetainsStatusAndCause` | Http failure retains status and cause |
| `transportFailureIsNotDocumentFailure` | Transport failure is not document failure |
| `unsuccessfulConversionAndEmptyElementsAreReported` | Unsuccessful conversion and empty elements are reported |
| `missingSourceElementsAreReported` | Missing source elements are reported |
| `invalidEncodedJsonIsReported` | Invalid encoded json is reported |

## DocumentControllerTest

| Case | Expected behavior |
| --- | --- |
| `rejectsNonPdfAndDoesNotCallDependencies` | Rejects non pdf and does not call dependencies |
| `rejectsMalformedPdf` | Rejects malformed pdf |
| `rejectsPageLimit` | Rejects page limit |
| `missingFileAndInvalidTypeAreBadRequests` | Missing file and invalid type are bad requests |
| `missingModelConfigurationReturns503` | Missing model configuration returns503 |
| `bothSupportedTypesReturnReview` | Both supported types return review |
| `typeMismatchRequiresReview` | Type mismatch requires review |
| `dependencyFailureReturnsCodeWithoutDecisionAndReleasesSlot` | Dependency failure returns code without decision and releases slot |
| `concurrentRequestIsBounded` | Concurrent request is bounded |

## GroundingExtendedTest

| Case | Expected behavior |
| --- | --- |
| `dateRetainsEvidenceAndOrigin` | Date retains evidence and origin |
| `stringIsExplicit` | String is explicit |
| `invalidDateIsUnsupported` | Invalid date is unsupported |
| `wrongSourceAndConflictingCandidatesAreUnsupported` | Wrong source and conflicting candidates are unsupported |
| `nullProposalAndUnrelatedFieldsDoNotProduceValues` | Null proposal and unrelated fields do not produce values |
| `missingReferenceAndBlankValueAreUnsupported` | Missing reference and blank value are unsupported |

## GroundingTest

| Case | Expected behavior |
| --- | --- |
| `normalizesPrintedAmount` | Normalizes printed amount |
| `rejectsUnprintedValue` | Rejects unprinted value |
| `missingIsNotZero` | Missing is not zero |

## ModelClientTest

| Case | Expected behavior |
| --- | --- |
| `parsesOllamaChatContent` | Parses ollama chat content |
| `httpErrorPreservesStatus` | Http error preserves status |
| `timeoutIsDistinguishedFromConnectionFailure` | Timeout is distinguished from connection failure |
| `invalidOrTruncatedResponseFails` | Invalid or truncated response fails |
| `missingMessageFails` | Missing message fails |

## SettingsTest

| Case | Expected behavior |
| --- | --- |
| `rejectsInvalidConcurrency` | Rejects invalid concurrency |
| `rejectsInvalidWeights` | Rejects invalid weights |

## LocalStackIT

| Case | Expected behavior |
| --- | --- |
| health | HTTP 200 and application health UP |
| bankStatement | Fictional PDF completes as BANK_STATEMENT with HUMAN_REVIEW |
| paystub | Fictional PDF completes as PAYSTUB with HUMAN_REVIEW |

## StarterPackEvaluationIT

The evaluation processes each labeled document and each should-fail image. It writes aggregate counts and document outcomes to `target/evaluation-report.json`. It fails when a labeled document does not complete or a should-fail document is accepted. Scalar accuracy is reported without a pass threshold. The recorded run failed because one document did not complete.

## Coverage gaps

No tests can establish acceptance, retry or rejection behavior that the application has yet to implement. Add tests for those decisions, field association, collection completeness, OCR quality, source support, deadline enforcement and held-out evaluation as those features are built.
