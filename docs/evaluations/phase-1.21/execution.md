# Phase 1.21 execution

## Baseline and workspace

The original main checkout was clean at `dc590ef5516e907bb67e8ccea9f20769c92eadd2`. The isolated branch `phase-1.21-remediation` began at the frozen parser commit `0670b8cd5e17142f44ecd447e3674b831edf3dd9`. Java production and test files at the original main commit matched the frozen commit before remediation. Historical Phase 1.13–1.20 documents and the reference audit were copied unchanged into the isolated worktree because the frozen commit predates them. Their contents were compared byte for byte with main.

The 18 manifest PDF and JSON fingerprints matched. The full frozen baseline verification passed on Java 21 with 157 tests, two skips and one passing Failsafe test. The original source fixtures and labels were preserved.

## Changes

- `DocumentController.java` routes high-confidence page OCR into paystub grounding. Source IDs and page coordinates remain available.
- `EvidenceSupport.java` recovers labeled dates and frequencies, associates employer headings with adjacent postal addresses, excludes explicitly labeled employee names, and constrains numeric associations by table labels and column headers. Split net-pay labels are supported with bounded matching.
- `CollectionExtractor.java` enriches unique matching deduction rows from OCR. Conflicting table values remain intact and conflicting OCR-only values become unsupported.
- `ReviewController.java` orders numbered events by revision and validates the sequence. Legacy records retain a stable timestamp ordering.
- `PhaseOnePointTwentyOneTest.java` adds focused positive and negative cases.
- `StarterPackEvaluationIT.java` asserts the 20 original fields and the State Tax current and YTD amounts against unchanged labels.

## Results

The final full Maven verification passed with 169 tests, two existing skips and one passing Failsafe test. All 20 original omissions were recovered correctly. The verified subset improved from 34/72 to 54/72 exact scalar fields. The bank subset retained 49/49 exact transactions. The three should-fail fixtures returned HTTP 422.

See `verification-final.md` for the command and counts, `paystub-remediation-results.json` for field evidence, and `evaluation-summary.json` for the separate denominators. The intermediate failures and final output are preserved under `logs/`.

## Remaining work

The reference fixtures have development exposure. Independent payroll and bank evaluation is still needed to assess generalization. Security sign-off remains unavailable. Production remains NO-GO. No commit, push or deployment was performed.
