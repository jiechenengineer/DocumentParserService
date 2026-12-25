# Phase 1.2 findings inspected before Phase 1.3 changes

Inputs reviewed: the generated Phase 1.2 field audit, all 15 retained diagnostic snapshots, the Phase 1.2 root-cause note, all 12 PDFs and labels, and the classifier, Docling adapter, model client, grounding, assessment, OCR, and controller paths. The 104-field denominator is unchanged. The report has 28 exact matches, 63 MISSING, 11 UNSUPPORTED, 2 UNREADABLE, 0 incorrect extracted values, 12/12 completed, and 3/3 should-fail rejected. Eight documents had unevaluated collections.

“Expected text present” below means the diagnostic audit found a literal expected-value match in Docling or image OCR; it is a lead, not proof of a valid semantic association. “No match” means no such literal source reading was present in the saved diagnostic elements. The final classification distinguishes source capture, candidate/association behavior, validation, and genuine unsupported cases.

## MISSING (63)

| Document / field | Expected | Source reading | Pipeline finding |
|---|---|---|---|
| bank_01 / `accountHolderName` | `Tracy Transaction` | Docling (Docling 2; image 0) | Candidate discovery/recovery failed after expected text was present; matching text alone is not semantic support. Names/organizations are not recoverable from an incidental mention; a valid label/layout relation is required. |
| bank_01 / `institutionName` | `TD Bank` | Docling (Docling 3; image 0) | Candidate discovery/recovery failed after expected text was present; matching text alone is not semantic support. Names/organizations are not recoverable from an incidental mention; a valid label/layout relation is required. |
| bank_01 / `beginningBalance` | `300.0` | Docling (Docling 2; image 0) | Candidate discovery/recovery failed after expected text was present; matching text alone is not semantic support. |
| bank_01 / `endingBalance` | `361.8` | Docling (Docling 2; image 0) | Candidate discovery/recovery failed after expected text was present; matching text alone is not semantic support. |
| bank_02 / `accountHolderName` | `Joe and Jane Smith` | Image OCR only (Docling 0; image 1) | Candidate discovery/recovery failed after expected text was present; matching text alone is not semantic support. Names/organizations are not recoverable from an incidental mention; a valid label/layout relation is required. |
| bank_02 / `institutionName` | `Hometown Bank` | Image OCR only (Docling 0; image 1) | Candidate discovery/recovery failed after expected text was present; matching text alone is not semantic support. Names/organizations are not recoverable from an incidental mention; a valid label/layout relation is required. |
| bank_02 / `accountType` | `checking` | Image OCR only (Docling 0; image 1) | Candidate discovery/recovery failed after expected text was present; matching text alone is not semantic support. |
| bank_02 / `startDate` | `2018-01-01` | No matching reading (Docling 0; image 0) | No candidate and no matching saved reading; source capture or genuine absence cannot be distinguished from this audit alone. |
| bank_02 / `endDate` | `2018-01-31` | Image OCR only (Docling 0; image 1) | Candidate discovery/recovery failed after expected text was present; matching text alone is not semantic support. |
| bank_02 / `beginningBalance` | `1000.0` | Image OCR only (Docling 0; image 1) | Candidate discovery/recovery failed after expected text was present; matching text alone is not semantic support. |
| bank_03 / `accountHolderName` | `Robert Garcia` | Docling (Docling 2; image 1) | Candidate discovery/recovery failed after expected text was present; matching text alone is not semantic support. Names/organizations are not recoverable from an incidental mention; a valid label/layout relation is required. |
| bank_03 / `institutionName` | `Pine Tree Federal Credit Union` | Docling (Docling 2; image 1) | Candidate discovery/recovery failed after expected text was present; matching text alone is not semantic support. Names/organizations are not recoverable from an incidental mention; a valid label/layout relation is required. |
| bank_03 / `currencyCode` | `USD` | Docling (Docling 1; image 0) | Candidate discovery/recovery failed after expected text was present; matching text alone is not semantic support. |
| bank_03 / `startDate` | `2006-10-02` | No matching reading (Docling 0; image 0) | No candidate and no matching saved reading; source capture or genuine absence cannot be distinguished from this audit alone. |
| bank_03 / `endDate` | `2006-11-02` | No matching reading (Docling 0; image 0) | No candidate and no matching saved reading; source capture or genuine absence cannot be distinguished from this audit alone. |
| bank_03 / `beginningBalance` | `1407.84` | Docling (Docling 1; image 1) | Candidate discovery/recovery failed after expected text was present; matching text alone is not semantic support. |
| bank_04 / `accountHolderName` | `Patricia Brown` | Docling (Docling 1; image 1) | Candidate discovery/recovery failed after expected text was present; matching text alone is not semantic support. Names/organizations are not recoverable from an incidental mention; a valid label/layout relation is required. |
| bank_04 / `institutionName` | `Atlantic Coast Savings` | Docling (Docling 2; image 2) | Candidate discovery/recovery failed after expected text was present; matching text alone is not semantic support. Names/organizations are not recoverable from an incidental mention; a valid label/layout relation is required. |
| bank_04 / `currencyCode` | `USD` | Docling (Docling 1; image 1) | Candidate discovery/recovery failed after expected text was present; matching text alone is not semantic support. |
| bank_04 / `startDate` | `2020-09-07` | No matching reading (Docling 0; image 0) | No candidate and no matching saved reading; source capture or genuine absence cannot be distinguished from this audit alone. |
| bank_04 / `endDate` | `2020-10-07` | No matching reading (Docling 0; image 0) | No candidate and no matching saved reading; source capture or genuine absence cannot be distinguished from this audit alone. |
| bank_05 / `accountHolderName` | `Patricia Williams` | Docling (Docling 1; image 1) | Candidate discovery/recovery failed after expected text was present; matching text alone is not semantic support. Names/organizations are not recoverable from an incidental mention; a valid label/layout relation is required. |
| bank_05 / `institutionName` | `Atlantic Coast Savings` | Docling (Docling 2; image 2) | Candidate discovery/recovery failed after expected text was present; matching text alone is not semantic support. Names/organizations are not recoverable from an incidental mention; a valid label/layout relation is required. |
| bank_05 / `currencyCode` | `USD` | Docling (Docling 2; image 0) | Candidate discovery/recovery failed after expected text was present; matching text alone is not semantic support. |
| bank_05 / `startDate` | `2004-03-17` | Docling (Docling 1; image 1) | Candidate discovery/recovery failed after expected text was present; matching text alone is not semantic support. |
| bank_05 / `endDate` | `2004-06-15` | Docling (Docling 1; image 0) | Candidate discovery/recovery failed after expected text was present; matching text alone is not semantic support. |
| bank_06 / `accountHolderName` | `Jane Johnson` | Docling (Docling 1; image 1) | Candidate discovery/recovery failed after expected text was present; matching text alone is not semantic support. Names/organizations are not recoverable from an incidental mention; a valid label/layout relation is required. |
| bank_06 / `institutionName` | `Atlantic Coast Savings` | Docling (Docling 2; image 2) | Candidate discovery/recovery failed after expected text was present; matching text alone is not semantic support. Names/organizations are not recoverable from an incidental mention; a valid label/layout relation is required. |
| bank_06 / `currencyCode` | `USD` | Docling (Docling 1; image 1) | Candidate discovery/recovery failed after expected text was present; matching text alone is not semantic support. |
| bank_06 / `startDate` | `2024-02-09` | Docling (Docling 2; image 2) | Candidate discovery/recovery failed after expected text was present; matching text alone is not semantic support. |
| bank_06 / `endDate` | `2024-03-09` | Docling (Docling 1; image 1) | Candidate discovery/recovery failed after expected text was present; matching text alone is not semantic support. |
| paystub_01 / `employerName` | `Now Corp Retail` | Image OCR only (Docling 0; image 1) | Candidate discovery/recovery failed after expected text was present; matching text alone is not semantic support. Names/organizations are not recoverable from an incidental mention; a valid label/layout relation is required. |
| paystub_01 / `employerAddress` | `5800 Windward Pkwy, Alpharetta, GA 30005` | No matching reading (Docling 0; image 0) | No candidate and no matching saved reading; source capture or genuine absence cannot be distinguished from this audit alone. |
| paystub_01 / `employeeName` | `Amis Smith` | Image OCR only (Docling 0; image 1) | Candidate discovery/recovery failed after expected text was present; matching text alone is not semantic support. Names/organizations are not recoverable from an incidental mention; a valid label/layout relation is required. |
| paystub_01 / `startDate` | `2015-03-30` | Image OCR only (Docling 0; image 1) | Candidate discovery/recovery failed after expected text was present; matching text alone is not semantic support. |
| paystub_01 / `grossEarnings` | `707.75` | Image OCR only (Docling 0; image 1) | Candidate discovery/recovery failed after expected text was present; matching text alone is not semantic support. |
| paystub_01 / `grossEarningsYtd` | `0.0` | Image OCR only (Docling 0; image 2) | Candidate discovery/recovery failed after expected text was present; matching text alone is not semantic support. |
| paystub_02 / `employerName` | `University of Florida` | Docling (Docling 1; image 1) | Candidate discovery/recovery failed after expected text was present; matching text alone is not semantic support. Names/organizations are not recoverable from an incidental mention; a valid label/layout relation is required. |
| paystub_02 / `employerAddress` | `Gainesville, Florida 32611` | Image OCR only (Docling 0; image 1) | Candidate discovery/recovery failed after expected text was present; matching text alone is not semantic support. |
| paystub_02 / `grossEarningsYtd` | `2491.2` | Docling (Docling 3; image 3) | Candidate discovery/recovery failed after expected text was present; matching text alone is not semantic support. |
| paystub_03 / `employerName` | `Coastal Health Partners` | Docling (Docling 1; image 1) | Candidate discovery/recovery failed after expected text was present; matching text alone is not semantic support. Names/organizations are not recoverable from an incidental mention; a valid label/layout relation is required. |
| paystub_03 / `employerAddress` | `12 Ocean Ave, Portland, ME 04102` | Image OCR only (Docling 0; image 1) | Candidate discovery/recovery failed after expected text was present; matching text alone is not semantic support. |
| paystub_03 / `startDate` | `2026-07-30` | Docling (Docling 1; image 1) | Candidate discovery/recovery failed after expected text was present; matching text alone is not semantic support. |
| paystub_03 / `endDate` | `2026-08-28` | Docling (Docling 1; image 1) | Candidate discovery/recovery failed after expected text was present; matching text alone is not semantic support. |
| paystub_03 / `payDate` | `2026-09-02` | Image OCR only (Docling 0; image 1) | Candidate discovery/recovery failed after expected text was present; matching text alone is not semantic support. |
| paystub_03 / `payFrequency` | `monthly` | Image OCR only (Docling 0; image 1) | Candidate discovery/recovery failed after expected text was present; matching text alone is not semantic support. |
| paystub_04 / `employerName` | `Acme Corp` | Docling (Docling 1; image 1) | Candidate discovery/recovery failed after expected text was present; matching text alone is not semantic support. Names/organizations are not recoverable from an incidental mention; a valid label/layout relation is required. |
| paystub_04 / `employerAddress` | `123 Main St, Portland, ME 04101` | Image OCR only (Docling 0; image 1) | Candidate discovery/recovery failed after expected text was present; matching text alone is not semantic support. |
| paystub_04 / `startDate` | `2026-03-26` | Image OCR only (Docling 0; image 1) | Candidate discovery/recovery failed after expected text was present; matching text alone is not semantic support. |
| paystub_04 / `endDate` | `2026-04-01` | Image OCR only (Docling 0; image 1) | Candidate discovery/recovery failed after expected text was present; matching text alone is not semantic support. |
| paystub_04 / `payDate` | `2026-04-06` | Image OCR only (Docling 0; image 1) | Candidate discovery/recovery failed after expected text was present; matching text alone is not semantic support. |
| paystub_04 / `payFrequency` | `weekly` | Image OCR only (Docling 0; image 1) | Candidate discovery/recovery failed after expected text was present; matching text alone is not semantic support. |
| paystub_04 / `netPay` | `1324.62` | Docling (Docling 1; image 1) | Candidate discovery/recovery failed after expected text was present; matching text alone is not semantic support. |
| paystub_05 / `employerName` | `Acme Corp` | Docling (Docling 2; image 2) | Candidate discovery/recovery failed after expected text was present; matching text alone is not semantic support. Names/organizations are not recoverable from an incidental mention; a valid label/layout relation is required. |
| paystub_05 / `employerAddress` | `123 Main St, Portland, ME 04101` | Docling (Docling 2; image 2) | Candidate discovery/recovery failed after expected text was present; matching text alone is not semantic support. |
| paystub_05 / `startDate` | `2026-05-31` | Docling (Docling 1; image 0) | Candidate discovery/recovery failed after expected text was present; matching text alone is not semantic support. |
| paystub_05 / `endDate` | `2026-06-14` | Docling (Docling 1; image 0) | Candidate discovery/recovery failed after expected text was present; matching text alone is not semantic support. |
| paystub_05 / `payDate` | `2026-06-19` | Docling (Docling 2; image 1) | Candidate discovery/recovery failed after expected text was present; matching text alone is not semantic support. |
| paystub_05 / `netPay` | `2428.69` | Docling (Docling 2; image 2) | Candidate discovery/recovery failed after expected text was present; matching text alone is not semantic support. |
| paystub_06 / `employerName` | `Northeast Grocers Inc` | Docling (Docling 1; image 1) | Candidate discovery/recovery failed after expected text was present; matching text alone is not semantic support. Names/organizations are not recoverable from an incidental mention; a valid label/layout relation is required. |
| paystub_06 / `employerAddress` | `48 Harbor Rd, Bangor, ME 04401` | Docling (Docling 1; image 1) | Candidate discovery/recovery failed after expected text was present; matching text alone is not semantic support. |
| paystub_06 / `startDate` | `2026-07-02` | Docling (Docling 1; image 1) | Candidate discovery/recovery failed after expected text was present; matching text alone is not semantic support. |
| paystub_06 / `endDate` | `2026-07-15` | Docling (Docling 1; image 1) | Candidate discovery/recovery failed after expected text was present; matching text alone is not semantic support. |

## UNSUPPORTED (11)

| Document / field | Expected | Source reading | Pipeline finding |
|---|---|---|---|
| bank_01 / `startDate` | `2018-10-14` | Docling (Docling 1; image 0) | Candidate validation/association rejected: INVALID_FIELD_VALUE_FORMAT, NO_LAYOUT_LABEL, VALUE_NOT_IN_SOURCE. |
| bank_01 / `endDate` | `2018-11-15` | Docling (Docling 3; image 0) | Candidate validation/association rejected: INVALID_FIELD_VALUE_FORMAT, NO_EXPLICIT_LABEL, NO_LAYOUT_LABEL. |
| bank_02 / `endingBalance` | `848.99` | Image OCR only (Docling 0; image 1) | Candidate validation/association rejected: VALUE_NOT_IN_SOURCE. |
| paystub_01 / `netPay` | `532.76` | Image OCR only (Docling 0; image 1) | Candidate validation/association rejected: LOCAL_OCR_NOT_INDEPENDENT. |
| paystub_02 / `employeeName` | `John Deer` | Docling (Docling 1; image 1) | Candidate validation/association rejected: INVALID_FIELD_VALUE_FORMAT, VALUE_NOT_IN_SOURCE. Names/organizations are not recoverable from an incidental mention; a valid label/layout relation is required. |
| paystub_02 / `startDate` | `2004-07-02` | Docling (Docling 1; image 1) | Candidate validation/association rejected: VALUE_NOT_IN_SOURCE. |
| paystub_02 / `endDate` | `2004-07-15` | Docling (Docling 1; image 1) | Candidate validation/association rejected: VALUE_NOT_IN_SOURCE. |
| paystub_02 / `netPay` | `678.81` | Docling (Docling 3; image 3) | Candidate validation/association rejected: VALUE_NOT_IN_SOURCE. |
| paystub_03 / `netPay` | `4289.55` | Docling (Docling 1; image 1) | Candidate validation/association rejected: AMBIGUOUS_NUMERIC_COLUMNS. |
| paystub_05 / `payFrequency` | `semi-monthly` | Docling (Docling 1; image 0) | Candidate validation/association rejected: INVALID_FIELD_VALUE_FORMAT. |
| paystub_05 / `grossEarningsYtd` | `36109.92` | Docling (Docling 2; image 2) | Candidate validation/association rejected: CONFLICTING_SUPPORTED_CANDIDATES. |

## UNREADABLE (2)

| Document / field | Expected | Source reading | Pipeline finding |
|---|---|---|---|
| paystub_02 / `grossEarnings` | `1245.6` | Docling (Docling 3; image 3) | Candidate found but independent labeled numeric verification was unresolved; deliberately left null. |
| paystub_06 / `netPay` | `2532.73` | Docling (Docling 1; image 1) | Candidate found but independent labeled numeric verification was unresolved; deliberately left null. |

## Six unresolved semantic associations

The evaluation’s six-field count means a candidate association was rejected and no exact expected value was mapped. It is narrower than the 13 fields that had any rejected candidate. Based on the final field diagnostics, the unresolved set is bank_01 `startDate`, bank_01 `endDate`, bank_02 `endingBalance`, paystub_02 `employeeName`, paystub_03 `netPay`, and paystub_05 `payFrequency`. Rejected candidate reasons are respectively invalid/ambiguous date spans, value not in cited source, invalid person-name candidates, ambiguous current/YTD columns, and invalid frequency candidates. No rejected candidate was silently accepted.

## The two UNREADABLE values

- `paystub_02.grossEarnings`: expected 1245.60; three source/image matches, but the independently labeled numeric reference was unresolved. It remains UNREADABLE rather than choosing a current/YTD cell.
- `paystub_06.netPay`: expected 2532.73; two conflicting candidates and no unambiguous independent labeled reference. It remains UNREADABLE.

## Eleven UNSUPPORTED values

Both paystub_01.netPay and paystub_02.employeeName had proposed candidates that failed independent-source/format checks. The remaining unsupported fields are enumerated above. Unsupported is correct for ambiguous or invalid proposals; it is not evidence that the expected value is absent. In particular, paystub_03.netPay is blocked by ambiguous numeric columns and bank_02.endingBalance by proposals whose text is not in their cited source.

## Root-cause grouping for all 63 MISSING values

The table above lists all 63 fields. Cases with a literal match in saved Docling/OCR elements are candidate discovery or conservative association gaps. Cases with no literal match are source-capture gaps or information unavailable in the retained reading; this evidence does not justify recovering them. Unlabeled person/institution names, inferred USD, dates without a year, and current-versus-YTD values remain unresolved unless their source relation is explicit. The Phase 1.2 audit does not support claiming all missing values are recoverable.

## Extraction and trust behavior

The Phase 1.2 API mapped only scalar fields. `Assessment` constructed empty transaction, earnings, deduction, and contribution lists, so eight collections were unevaluated. The only assessed trust signal was evidence grounding; the other mandatory signals remained UNKNOWN, but the response reported 100% applicable weight coverage. This is a coverage-reporting defect. All responses still routed to HUMAN_REVIEW and acceptanceEligible was false.

## Runtime and persistence

The controller creates a fresh UUID per request, runs Docling/model/assessment for each request, atomically persists a diagnostic snapshot before returning the response, and has no result cache. Therefore stale extraction was not found in the code path. However, processingMetadata did not expose build version/commit or an execution timestamp, and a running container could outlive a rebuilt image. Runtime identity was not independently recorded in Phase 1.2 response artifacts.
