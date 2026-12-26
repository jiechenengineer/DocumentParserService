#!/usr/bin/env python3
"""Summarize completed Phase 1.22 evidence without running the parser."""
import json
import re
from collections import Counter
from phase122_evaluation import OUT,dump

def load(name):return json.loads((OUT/name).read_text())
def main():
    dev=load("development-evaluation-report.json")
    ref=load("reference-replay-results.json")
    neg=load("synthetic-probe-results.json")
    layout=load("layout-probe-results.json")
    payslip=load("payslip-validation-results.json")
    replica=load("review-replica-results.json")
    log=(OUT/"logs/complete-verify.txt").read_text()
    assert (OUT/"logs/complete-verify.exit").read_text().strip()=="0"
    assert "BUILD SUCCESS" in log
    docs=[d for d in dev["documentResults"] if d["id"] in {f"paystub_{i:02d}" for i in range(3,7)}]
    pay={"correct":sum(f["exactMatch"] for d in docs for f in d["fields"].values()),
         "eligible":sum(len(d["fields"]) for d in docs)}
    comparison={
      "scope":"Comparable development-exposed starter-pack references; independent metrics unavailable",
      "phase1.20":{"paystubScalar":{"correct":20,"eligible":40},"deductions":{"matched":13,"expected":14},
        "reconciliations":{"passed":1,"total":4},"bankTransactions":{"matched":49,"expected":49},
        "incorrectAcceptedScalars":0,"shouldFailRejected":{"rejected":3,"total":3},"independentBank":None},
      "phase1.21":{"paystubScalar":{"correct":40,"eligible":40},"deductions":{"matched":14,"expected":14},
        "reconciliations":{"passed":4,"total":4},"bankTransactions":{"matched":49,"expected":49},
        "incorrectAcceptedScalars":0,"shouldFailRejected":{"rejected":3,"total":3},"independentBank":None},
      "phase1.22":{"paystubScalar":pay,"deductions":{"matched":ref["deductionTotals"]["matched"],
          "expected":ref["deductionTotals"]["expected"]},
        "reconciliations":{"passed":sum(x["currentPeriodReconciles"] is True for x in ref["paystubs"]),"total":len(ref["paystubs"])},
        "bankTransactions":{"matched":ref["bankTotals"]["matched"],"expected":ref["bankTotals"]["expected"]},
        "incorrectAcceptedScalars":dev["incorrectExtractedValues"],
        "shouldFailRejected":{"rejected":dev["shouldFailDocuments"]-dev["shouldFailAccepted"],"total":dev["shouldFailDocuments"]},
        "independentBank":None},
      "regressions":["Synthetic ambiguous employer probe accepted a value",
        "Two-instance review test accepted duplicate revisions in "+str(replica["doubleAcceptances"])+" of "+str(len(replica["runs"]))+" trials"],
      "independentPaystub":None}
    dump(OUT/"regression-comparison.json",comparison)
    counts=Counter()
    for row in layout["results"]:
        for field in row["fields"].values():counts[field["outcome"]]+=1
    native=next(r for r in layout["results"] if r["id"]=="native")
    native_correct=sum(f["outcome"]=="CORRECT" for f in native["fields"].values())
    lines=["# OCR and layout robustness","",
      "A single authored synthetic paystub was evaluated in native form and as controlled variations. Raster variants were rendered using PDFBox at the listed DPI and embedded as JPEG images. Java image transforms applied rotation, shear, contrast reduction and JPEG quality changes. Native layout variants changed font size, row spacing, columns, borders, page size and page count.",
      "",f"Native accuracy was {native_correct}/{len(native['fields'])}. Across all variants the field outcomes were {dict(counts)}. Each variant has three expected scalar fields.",
      "","| Variant | HTTP | Correct | Incorrect | Abstained |","|---|---:|---:|---:|---:|"]
    for row in layout["results"]:
        c=Counter(f["outcome"] for f in row["fields"].values())
        lines.append(f"| {row['id']} | {row['httpStatus']} | {c['CORRECT']} | {c['INCORRECT']} | {c['ABSTAINED']} |")
    lines += ["","A non-200 response is recorded as abstention for this probe, and also shown separately as a processing outcome. A single source cannot establish a reliable failure threshold. The test does not isolate OCR errors from classification or field association errors. No genuine scan or independent OCR transcription was available. See [raw scored results](layout-probe-results.json)."]
    (OUT/"ocr-layout-robustness.md").write_text("\n".join(lines)+"\n")
    m=payslip["metrics"]
    (OUT/"paystub-generalization-analysis.md").write_text(f"""# Paystub generalization

Independent locked evaluation is **BLOCKED**. No previously unseen authorized corpus with independently prepared labels was supplied.

A supplementary replay used {payslip['documents']} derived PDFs from {payslip['customerGroups']} customer groups in the previously evaluated Payslips validation split. The upstream annotations are expert labels, but there was no local independent second review. These are rendered text layouts, not original scans. Employer and template identities are unavailable, so customer groups are not a verified employer or layout breakdown.

The mapped fields yielded {m['correct']}/{m['eligible']} correct, {m.get('incorrect',0)} incorrect accepted and {m.get('abstained',0)} withheld on completed requests and {m.get('processingFailed',0)} on failed requests. Accuracy was {m['accuracy']:.2%}, coverage {m['coverage']:.2%}, and precision {m['precision'] if m['precision'] is None else format(m['precision'],'.2%')}. The field-level Wilson interval is {m['accuracyWilson95']}. It ignores within-document and customer correlation.

[Per-document, field and customer-group results](payslip-validation-results.json) cover pay dates, period dates, gross and net where uniquely annotated. Unannotated or conflicting source spans are excluded by the existing conversion and cannot be scored as correct abstentions. Employer names and addresses, frequency, YTD, taxes, deductions and scanned-document accuracy were not measured on this corpus. The split was evaluated in Phase 1.7 and cannot establish fresh generalization or production accuracy.
""")
    (OUT/"verification-final.md").write_text("""# Final verification

The full command was `mvn -B -Pevaluation verify` with Java 21.0.13.1 and Maven 3.10.2. It exited 0. Surefire ran 169 tests with 0 failures, 0 errors and 2 existing skips. Failsafe ran 1 test with 0 failures, 0 errors and 0 skips.

All 12 development documents completed and classified correctly. All three should-fail fixtures returned HTTP 422. The verified subset matched 40/40 paystub scalars and 49/49 bank transactions, with 14/14 deductions and 4/4 current-period reconciliations. The full pack includes four partial labels and scored 60/104 scalar fields.

The initial full run failed during live evaluation after the mounted jar was rebuilt in place. The successful rerun used a separate immutable jar copy. Both logs are retained in [logs](logs/). The two-instance lifecycle probe failed independently of the Maven suite.

All 27 manifest PDF/JSON fingerprints matched, including the 18 files in the verified subset. The 262 frozen source, fixture, dataset and historical files matched the Phase 1.21 checkout. The integrity command is `python3 -B scripts/phase122_integrity.py verify`. No Java production or test source was changed from Phase 1.21. See [baseline manifest](baseline-manifest.json) and [environment output](logs/environment.txt).
""")
    (OUT/"production-readiness.md").write_text(f"""# Production readiness

**NO-GO**.

| Gate | Status |
|---|---|
| Baseline and historical integrity | PASS |
| Java 21 complete regression suite | PASS |
| Development reference comparison | PASS |
| Independent paystub generalization | BLOCKED |
| Independent bank validation | BLOCKED |
| Synthetic abstention probes | FAIL |
| Single-instance review lifecycle | PASS |
| Two-instance review consistency | FAIL |
| OCR and layout robustness | UNKNOWN |
| Independent security review and sign-off | BLOCKED |

The synthetic probe accepted an ambiguous employer heading, and two local instances acknowledged the same review revision in {replica['doubleAcceptances']}/{len(replica['runs'])} trials. The layout probes cover one authored document and cannot establish a general threshold. The supplementary Payslips replay is historically exposed and covers only a subset of fields.

Obtain an authorized, independently labeled locked paystub corpus and bank corpus. Investigate the preserved functional failures with explicit authorization before changing the parser or review implementation. Obtain the required independent review and sign-off. Reevaluate on fresh locked data after any material changes. No production approval is implied by the passing Maven suite.
""")
if __name__=="__main__":main()
