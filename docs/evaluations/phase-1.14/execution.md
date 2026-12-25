# Phase 1.14 execution report

## Frozen baseline

- Frozen parser commit: `0670b8cd5e17142f44ecd447e3674b831edf3dd9`
- Current HEAD at verification: `35f2e8abbd172868583f8d5a59722ace743b4fc9` (Phase 1.13 documentation commit)
- `git diff 0670b8cd5e17142f44ecd447e3674b831edf3dd9..HEAD -- src/main/java src/test/java`: empty
- Parser and validation Java files were not modified in Phase 1.14.
- Phase 1.13 records and logs were preserved. No synthetic fixture was used as independent evaluation evidence.

## Corpus availability and evaluation

The workspace inventory contained the git-ignored synthetic `starter-pack`,
three synthetic bank PDFs in `holdout/phase-1.6`, and the labeled payslip dataset
`datasets/payslips-layout-v1`. It contained no provenance/authorization record
or independently reviewed real-world bank corpus. The independent evaluation
was therefore **BLOCKED / NOT RUN**. No independent metric was measured or
inferred; see [`independent-bank-evaluation.json`](independent-bank-evaluation.json).

| Required metric | Threshold | Actual independent result |
| --- | ---: | --- |
| Transaction precision | ≥99% | Not measured |
| Transaction recall | ≥95% | Not measured |
| Transaction F1 | ≥97% | Not measured |
| Collection completeness | ≥95% | Not measured |
| Incorrect accepted scalar values | 0 | Not measured |
| Duplicate transactions | 0 | Not measured |

The Phase 1.14 development replay is reported separately below. Its 67/67 exact
transaction rows are synthetic regression evidence, not independent validation.

## Six-bank collection audit

The updated [`collections-after.json`](collections-after.json) preserves all
six decisions and row/count/amount audit fields. It also contains source element
IDs for the summary/boundary and transaction-discovery evidence. Those IDs map
to the runner's local, ignored `target/evaluation-diagnostics/bank_*.json`
snapshots; those snapshots retain document text and remain outside the checked-in
release artifacts.

| Bank | Extracted / labeled rows | Count and amount evidence | Status |
| --- | ---: | --- | --- |
| `bank_01` | 10/10 | Source text `#/texts/14` says “6 Checks and Other Debits”; `#/texts/15` is $149.70. Six non-fee debit rows sum to $148.20; separately labeled fee sources `#/local_ocr/2/10` and `#/local_ocr/2/11` add $1.50. Seven debit rows therefore sum to $149.70. | **INCOMPLETE** |
| `bank_02` | 8/8 | No independent transaction count or debit/credit summary totals. Footer OCR `#/local_ocr/1/24` reads “Ending RBalance” at 21.08% confidence. | **UNKNOWN** |
| `bank_03` | 18/18 | Expected/observed debit count 11/11; debit total $6,035.80/$6,035.80. Credit count and amount also reconcile in audit JSON. | **COMPLETE** |
| `bank_04` | 10/10 | Expected/observed debit count 8/8; debit total $4,619.35/$4,619.35. Credit count and amount also reconcile in audit JSON. | **COMPLETE** |
| `bank_05` | 12/12 | Expected/observed debit count 9/9; debit total $5,020.94/$5,020.94. Credit count and amount also reconcile in audit JSON. | **COMPLETE** |
| `bank_06` | 9/9 | Expected/observed debit count 4/4; debit total $2,490.03/$2,490.03. Credit count and amount also reconcile in audit JSON. | **COMPLETE** |

### `bank_01` discrepancy investigation

The parser returned all 10 labeled transaction rows: three credits and seven
debits, with no duplicate, false-positive, or missed row in the synthetic
ground-truth comparison. This does not resolve whether the statement's count
uses a category boundary that excludes the separately listed fee. The amount
does include the fee, while the source does not define the count scope. The
evidence points to a likely summary-count scope difference, but it cannot
distinguish that convention from a statement inconsistency or label-category
interpretation. No independent reviewer or source explanation was available;
retain **INCOMPLETE**.

### `bank_02` footer investigation

The eight development-labeled transaction rows are extracted, but their count
is not independently stated in the retained source. No summary debit/credit
totals were found. The 21.08% OCR footer is not reliable enough to verify an
ending balance or collection boundary. No independent footer transcription or
source document was supplied; retain **UNKNOWN**.

## Regression verification

The Phase 1.13 runner was rerun on Java 21. The timestamped report and full
per-command output/exit-code logs are preserved as
[`verification-run-20261225T221114Z.md`](verification-run-20261225T221114Z.md)
and [`logs/`](logs/).

Final post-documentation checks at 2026-12-25T22:22:04Z returned exit 0 for
`bash -n scripts/verify-phase111.sh`, `git diff --check`, JSON parsing of both
Phase 1.14 JSON artifacts, and the Phase 1.13 frozen-commit Java source diff.

After Phase 1.14 documentation was written, final repository checks at
2026-12-25T22:20:33Z returned exit 0 for `bash -n`, `git diff --check`, both
JSON validations, and the frozen Java-source diff check.

| Check | Status | Result |
| --- | --- | --- |
| Java 21 | **PASS** | OpenJDK 21.0.13.1 |
| Maven | **PASS** | 3.10.2 on Java 21.0.13.1 |
| Dependency resolution/test compile | **PASS** | Exit 0 |
| Java suite | **PASS** | 157 tests; 0 failures, 0 errors, 2 skipped |
| Live API integration | **PASS** | 3 tests; 0 failures, 0 errors, 0 skipped |
| Development evaluation | **PASS** | 12/12 documents completed and classified; evaluation test exit 0 |
| Should-fail fixtures | **PASS** | 3/3 rejected with HTTP 422; 0 accepted |
| Phase 1.8 Python check | **PASS** | 1 test |
| Phase 1.7 Python metric checks | **PASS** | 7 tests |
| Shell syntax | **PASS** | `bash -n scripts/verify-phase111.sh`, exit 0 |
| Git diff validation | **PASS** | `git diff --check`, exit 0 |

Development evaluation results: 38/104 exact scalar fields (36.54%), zero
incorrect emitted scalar values, 67/67 exact synthetic transaction rows, and
zero duplicate transaction rows. Collection states across all development
documents were `COMPLETE=4`, `INCOMPLETE=1`, and `UNKNOWN=7`. These metrics do
not satisfy the independent evaluation gate.

## Security review

**BLOCKED — `UNASSIGNED`.** No authorized independent reviewer or sponsor
assignment was available. No security review, findings, remediation, or sign-off
was performed or inferred. Details and required evidence are tracked in
[`security-review.md`](security-review.md).

## Overall outcome

Regression verification passed, but independent corpus evaluation and security
review remain unavailable. The six-bank development audit is four complete,
one incomplete, and one unknown. Production remains **NO-GO**.
