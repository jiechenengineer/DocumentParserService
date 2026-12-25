# Phase 1.15 execution report

## Baseline and scope

- Frozen parser commit: `0670b8cd5e17142f44ecd447e3674b831edf3dd9`
- Current HEAD: `cfc536560010e326e2f73084f212ebed180403a5`
- Java source/test diff from frozen parser commit to HEAD: empty (exit 0)
- Java source/test working-tree diff: empty
- No Java source, Java test, parser behavior, validation threshold, or historical Phase 1.13/1.14 evidence was changed.

## Independent corpus search

**Status: BLOCKED.** The available workspace contains the synthetic git-ignored
`starter-pack`, three synthetic bank PDFs under `holdout/phase-1.6`, and
`datasets/payslips-layout-v1`, which is a payslip dataset rather than bank
statements. No corpus provenance, authorized permitted-use record, independent
labels/review, or real-world bank dataset was found. There is no eligible
corpus to hash or evaluate. The required acquisition dependency is an
authorized source providing 100+ documents, 5+ institutions, 30+ statements,
and 500+ independently reviewed transactions. See
[`independent-corpus-manifest.json`](independent-corpus-manifest.json).

## Independent evaluation

**Status: UNMEASURED.** Blind evaluation was not run because no eligible corpus
or ground truth is available. All metric values and denominators are null in
[`independent-bank-evaluation.json`](independent-bank-evaluation.json). No
synthetic development metric is counted as independent validation.

## Bank evidence

### `bank_01`

**Gate status: BLOCKED; collection remains `INCOMPLETE`.** The available
synthetic source says “6 Checks and Other Debits” (`#/texts/14`) and `$149.70`
(`#/texts/15`). The seven debit rows include six non-fee rows totaling
`$148.20` and a separately itemized `$1.50` fee (`#/local_ocr/2/10` and
`#/local_ocr/2/11`). The seven-row sum matches `$149.70`. This is consistent
with a summary convention that excludes the fee from its count, but no
independent statement interpretation or count convention is available. The
parser's synthetic labeled-row result does not resolve source semantics. See
[`bank-01-reconciliation.md`](bank-01-reconciliation.md).

### `bank_02`

**Gate status: BLOCKED; collection remains `UNKNOWN`.** The available
synthetic footer OCR `#/local_ocr/1/24` reads “Ending RBalance” at 21.08%
confidence. No independent footer transcription, statement transaction count,
or debit/credit summary totals are available. See
[`bank-02-reconciliation.md`](bank-02-reconciliation.md).

### All six collection statuses

[`collections-after.json`](collections-after.json) carries forward the Phase
1.14 development audit without changing a status. It records row counts,
coverage counts/totals where available, and source-element references. These
are synthetic development records, not independent validation. The historical
development audit is 4/6 complete; independent completeness is **UNMEASURED**.

| Bank | Carried-forward development status | Phase 1.15 independent verification |
| --- | --- | --- |
| `bank_01` | `INCOMPLETE` | **BLOCKED** — count convention unresolved |
| `bank_02` | `UNKNOWN` | **BLOCKED** — independent footer/count/totals unavailable |
| `bank_03` | `COMPLETE` | **UNKNOWN** — synthetic evidence only |
| `bank_04` | `COMPLETE` | **UNKNOWN** — synthetic evidence only |
| `bank_05` | `COMPLETE` | **UNKNOWN** — synthetic evidence only |
| `bank_06` | `COMPLETE` | **UNKNOWN** — synthetic evidence only |

## Security review

**Status: BLOCKED; ownership remains `UNASSIGNED`.** No authorized independent
reviewer identity, acceptance, review findings, remediation, or written
sign-off was available. `security-findings.json` uses null for unassessed
findings; that does not mean zero findings. See
[`security-review.md`](security-review.md).

## Regression and environment checks

Phase 1.15 did not rerun the full Java/API/development suites: Phase 1.14
passed them and no Java source, test, parser, validation, or runtime
configuration changed. This avoids repeating successful suites without a
meaningful change. The Phase 1.14 reports remain historical evidence, linked
from [`../phase-1.14/verification-run-20261225T221114Z.md`](../phase-1.14/verification-run-20261225T221114Z.md).

Fresh checks performed at `2026-12-25T22:31:42Z` are in
[`verification-run-20261225T223142Z.md`](verification-run-20261225T223142Z.md):
Java 21 and Maven runtime identification, frozen Java source diff, shell
syntax, and `git diff --check` all returned exit 0. Full outputs for those
commands are in [`logs/`](logs/). After Phase 1.15 documentation was written,
final `bash -n`, `git diff --check`, Phase 1.15 JSON parsing, and the frozen
Java source diff check again returned exit 0 at `2026-12-25T22:35:04Z`.

## Outcome

The Phase 1.14 parser regression evidence remains valid for the frozen code,
but the independent corpus and security review are unavailable. Production
remains **NO-GO**.
