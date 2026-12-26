# Phase 1.17 release gate

**Decision: NO-GO**  
**Phase status: BLOCKED before parser evaluation**  
**As of:** 2026-12-25T23:19:36Z

## Gate results

| Gate | Status | Evidence |
|---|---|---|
| Exact frozen checkout | FAIL | Actual HEAD is `c0f44ce712f6caaa1b5ad9fee2f58060d8405d33`; required `0670b8cd5e17142f44ecd447e3674b831edf3dd9`. |
| Java 21 active | FAIL | Java 25.0.5.1 active. |
| Maven uses Java 21 | FAIL | Maven reports Java 25.0.5.1. |
| Docker access | FAIL | OrbStack socket permission denied. |
| No Java production/test diff | PASS | `git diff --quiet` against frozen commit exited 0. |
| Verified dataset fingerprints | PASS | All eight selected PDF/JSON pairs match recorded SHA-256. |
| Frozen-parser evaluation | BLOCKED | Not run because prerequisites failed. |
| Independent external bank validation | UNKNOWN / NOT PROVIDED | This is starter-pack development data, not an independent external corpus. |
| Security sign-off | UNKNOWN / NOT PROVIDED | This phase did not establish security approval. |

## Dataset scope

Eight source-checked labels: four bank statements (`bank_03`–`bank_06`) and four paystubs (`paystub_03`–`paystub_06`), including 49 verified bank transaction rows and 14 verified paystub deduction rows. The partial labels `bank_01`, `bank_02`, `paystub_01`, and `paystub_02` were excluded. No independent human reviewer sign-off is recorded. These fixtures have development-data exposure. No independent external corpus is present.

## Evaluation metrics

No bank or paystub metric was measured. Null metric values mean **unmeasured**, not zero or pass. Historical regression results are not fresh Phase 1.17 runs.

## Required next steps

Restore Java 21 and Docker access, check out exactly the frozen commit, revalidate fingerprints, then rerun the prescribed workflow. Production remains NO-GO until independent bank validation and security sign-off are satisfied.
