#!/usr/bin/env python3
"""Evaluate frozen holdout or saved development snapshots; never modifies labels."""
import argparse
import collections
import json
import math
from pathlib import Path
import re
import urllib.request
from evaluate_collections import score_rows, audit_accepted

ROOT = Path(__file__).resolve().parents[1]
PATHS = {
    "account.account_holder_name": "accountHolderName", "account.institution_name": "institutionName",
    "account.account_type": "accountType", "account.currency_code": "currencyCode",
    "statement_period.start_date": "startDate", "statement_period.end_date": "endDate",
    "beginning_balance": "beginningBalance", "ending_balance": "endingBalance",
    "employer.name": "employerName", "employer.address": "employerAddress",
    "employee_name": "employeeName", "pay_period.start_date": "startDate",
    "pay_period.end_date": "endDate", "pay_period.pay_date": "payDate",
    "pay_period.pay_frequency": "payFrequency", "pay_period.gross_earnings": "grossEarnings",
    "pay_period.gross_earnings_ytd": "grossEarningsYtd", "pay_period.net_pay": "netPay",
}

def leaves(node, prefix=""):
    if isinstance(node, dict):
        for k, v in node.items():
            yield from leaves(v, f"{prefix}.{k}" if prefix else k)
    else:
        yield prefix, node

def exact(a, b):
    if a is None or b is None:
        return False
    if isinstance(a, (int, float)) and isinstance(b, (int, float)):
        from decimal import Decimal
        return Decimal(str(a)) == Decimal(str(b))
    return type(a) is type(b) and a == b

def wilson(correct, n):
    if not n:
        return None
    z = 1.96
    p = correct/n
    center = (p + z*z/(2*n))/(1+z*z/n)
    width = z*math.sqrt(p*(1-p)/n+z*z/(4*n*n))/(1+z*z/n)
    return [round(max(0, center-width), 4), round(min(1, center+width), 4)]

def calibration(rows):
    # Each signal is a separate categorical observation, never a probability.
    grouped = collections.defaultdict(list)
    for r in rows:
        for signal, category in r["signals"].items():
            grouped[(signal, category)].append(r)
    bins = {}
    predictions = collections.defaultdict(list)
    for (signal, category), items in sorted(grouped.items()):
        key = f"{signal}/{category}"
        n = len(items)
        good = sum(r["correct"] for r in items)
        bins[key] = {"count": n, "correct": good, "observedAccuracy": good/n,
                     "wilson95": wilson(good, n)}
        if category == "UNKNOWN":
            continue
        for r in items:
            train = [t for t in items if t["document"] != r["document"]]
            if train:
                predictions[signal].append((sum(t["correct"] for t in train)/len(train), r["correct"]))
    return {"bins": bins, "leaveOneDocumentOut": {
        s: {"evaluated": len(p), "brier": sum((v-int(c))**2 for v,c in p)/len(p)}
        for s,p in predictions.items()},
        "limitations": "Descriptive labeled scalar outputs only. UNKNOWN is a separate category. "
        "Sparse bins and shared document sources limit generalization. No score changes or acceptance thresholds."}

def apply_calibration(rows, reference):
    bins=reference.get("calibration",{}).get("bins",{})
    predictions=collections.defaultdict(list)
    for row in rows:
        for signal,category in row["signals"].items():
            if category=="UNKNOWN":
                continue
            b=bins.get(f"{signal}/{category}")
            if b and b["count"]:
                predictions[signal].append((b["observedAccuracy"],row["correct"]))
    return {"method":"Development-bin empirical accuracy applied unchanged to holdout",
            "evaluated":{s:{"count":len(p),"brier":sum((v-int(c))**2 for v,c in p)/len(p)}
                         for s,p in predictions.items()},
            "limitations":"Unseen signal categories abstain. No model or decision policy is updated."}

def live(pdf, base):
    boundary = "phase16-evaluation-boundary"
    body = (f"--{boundary}\r\nContent-Disposition: form-data; name=\"file\"; filename=\"fixture.pdf\"\r\n"
            "Content-Type: application/pdf\r\n\r\n").encode() + pdf.read_bytes() + f"\r\n--{boundary}--\r\n".encode()
    req = urllib.request.Request(base+"/api/v1/documents/parse", data=body,
                                 headers={"Content-Type": "multipart/form-data; boundary="+boundary})
    try:
        with urllib.request.urlopen(req, timeout=750) as response:
            return response.status, json.load(response)
    except urllib.error.HTTPError as e:
        return e.code, json.load(e)

def score(records, reference=None):
    docs, observations, collections_out = [], [], collections.defaultdict(list)
    labeled = correct = emitted = false = 0
    unlabeled_emitted = ambiguous_emitted = 0
    completeness = collections.Counter()
    candidate_audit = collections.defaultdict(list)
    accepted_collection_audit = collections.Counter()
    for doc, status, response, diagnostic in records:
        expected = doc["scalars"]
        extracted = response.get("extractedDocument", {})
        d = {"id": doc["id"], "httpStatus": status, "classificationCorrect": response.get("documentType")==doc["type"]}
        c = e = f = 0
        statuses = collections.Counter()
        for name, value in expected.items():
            field = extracted.get(name, {})
            actual = field.get("value")
            ok = exact(value, actual)
            diag = diagnostic.get("fields", {}).get(name, {})
            for candidate in diag.get("candidates", []):
                matches = exact(value, candidate.get("normalizedValue"))
                supported = candidate.get("semanticResult") == "SUPPORTED"
                entry = {"document":doc["id"],"field":name,
                         "semantic":candidate.get("semanticResult","UNKNOWN"),
                         "rejectionReason":candidate.get("rejectionReason"),
                         "ocr":(candidate.get("ocr") or {}).get("verification","UNKNOWN"),
                         "finalStatus":field.get("status","NO_RESPONSE_FIELD")}
                if supported and not matches:
                    candidate_audit["supportedButValueIncorrect"].append(entry)
                if matches and candidate.get("rejectionReason"):
                    candidate_audit["correctValueCandidateRejected"].append(entry)
            c += ok
            e += actual is not None
            f += actual is not None and not ok
            statuses[field.get("status", "NO_RESPONSE_FIELD")] += 1
            if actual is None:
                continue
            diag = diagnostic.get("fields", {}).get(name, {})
            candidates = diag.get("candidates", [])
            evidence = field.get("evidence") or {}
            matching = [x for x in candidates if x.get("sourceId")==evidence.get("sourceId")
                        and exact(x.get("normalizedValue"),actual)]
            selected = next((x for x in matching if x.get("semanticResult")=="SUPPORTED"
                             and not x.get("rejectionReason")),None)
            semantic = selected.get("semanticResult","UNKNOWN") if selected else "UNKNOWN"
            ocr = (field.get("ocrAssessment") or {}).get("verification", "UNKNOWN")
            trust = field.get("trustScore")
            observations.append({"document": doc["id"], "correct": ok, "signals": {
                "ocr": ocr, "semantic": semantic,
                "provenance": "PRESENT" if evidence.get("sourceId") and evidence.get("quote") else "UNKNOWN",
                "grounding": str(field.get("grounding", "UNKNOWN")),
                "fieldTrust": "UNKNOWN" if trust is None else str(trust)}})
        unlabelled = [name for name,field in extracted.items() if isinstance(field,dict)
                      and field.get("value") is not None and name not in expected]
        unlabeled_emitted += len(unlabelled)
        ambiguous_name = "accountHolderName" if doc["type"]=="BANK_STATEMENT" else "employeeName"
        if doc.get("ambiguous") and ambiguous_name in unlabelled:
            ambiguous_emitted += 1
        completeness[(diagnostic.get("collectionAssessment") or {}).get("status", "UNKNOWN")] += 1
        d.update({"labeled": len(expected), "correct": c, "emitted": e, "incorrect": f, "statuses": statuses,
                  "collectionStatus": (diagnostic.get("collectionAssessment") or {}).get("status", "UNKNOWN")})
        for kind, api, truth in [("transaction","transactions","transactions"),
                                 ("earning","otherEarnings","otherEarnings"),
                                 ("deduction","deductions","deductions"),
                                 ("contribution","employerContributions","employerContributions")]:
            targets = []
            for row in doc.get(truth, []):
                targets.append({**row, "transaction_date": row.get("transactionDate"),
                                "transaction_type": row.get("direction")})
            actual = extracted.get(api, [])
            if targets or actual:
                row_kind = "transaction" if kind=="transaction" else "item"
                result = score_rows(targets, actual, row_kind)
                collections_out[kind].append(result)
                accepted_collection_audit.update(f["result"] for f in audit_accepted(targets, actual, row_kind))
        docs.append(d)
        labeled += len(expected); correct += c; emitted += e; false += f
    categories = {}
    for kind, scores in collections_out.items():
        expected_rows = sum(x["expectedRows"] for x in scores)
        predicted = sum(x["predictedRows"] for x in scores)
        exact_rows = sum(x["exactRows"] for x in scores)
        categories[kind] = {"expectedRows": expected_rows, "predictedRows": predicted,
            "exactRows": exact_rows, "rowAccuracy": exact_rows/expected_rows if expected_rows else None,
            "rowPrecision": exact_rows/predicted if predicted else None,
            "fieldAccuracy": sum(sum(x["exactFieldMatches"].values()) for x in scores) /
                sum(sum(x["fieldComparisons"].values()) for x in scores) if expected_rows else None,
            "duplicateRows": sum(x["duplicateRows"] for x in scores)}
    calibrated=calibration(observations) if reference is None else apply_calibration(observations,reference)
    return {"documents": docs, "scalar": {"labeled": labeled, "correct": correct, "emittedOnLabeled": emitted,
            "incorrect": false, "unlabeledEmitted": unlabeled_emitted,
            "ambiguousEmitted": ambiguous_emitted, "precision": correct/emitted if emitted else None,
            "recall": correct/labeled if labeled else None}, "collections": categories,
            "collectionCompleteness": dict(completeness),
            "collectionAcceptedAudit": dict(accepted_collection_audit), "candidateAudit": {
                k:{"count":len(v),"examples":v} for k,v in candidate_audit.items()},
            "calibration": calibrated}

def main():
    p=argparse.ArgumentParser()
    p.add_argument("--holdout", action="store_true")
    p.add_argument("--original-reference", action="store_true", help="Use the preserved Phase 1.4 collection reference")
    p.add_argument("--execute-holdout", action="store_true", help="Explicitly run frozen holdout against the API")
    p.add_argument("--calibration-reference", type=Path, help="Frozen development calibration report for holdout")
    p.add_argument("--base", default="http://127.0.0.1:8080")
    p.add_argument("--diagnostics", type=Path, default=ROOT/"diagnostics")
    p.add_argument("--saved", type=Path, help="Read per-document saved diagnostics instead of calling API")
    p.add_argument("--output", type=Path, required=True)
    a=p.parse_args()
    if a.holdout and not a.saved and (not a.execute_holdout or not a.calibration_reference):
        p.error("Pass --execute-holdout and --calibration-reference to run the frozen holdout")
    hold=ROOT/"holdout/phase-1.6"
    if a.holdout:
        docs=json.loads((hold/"labels.json").read_text())
    else:
        docs=[]
        truth_path="phase-1.4" if a.original_reference else "phase-1.5"
        collection_truth=json.loads((ROOT/f"docs/evaluations/{truth_path}/collection-ground-truth.json").read_text())["documents"]
        for path in sorted((ROOT/"starter-pack/labels").glob("*.json")):
            data=json.loads(path.read_text())
            scalars={PATHS[k]: v for k,v in leaves(data["fields"]) if k in PATHS and v is not None}
            doc={"id":data["id"], "type":data["doc_type"].upper(), "scalars":scalars}
            truth=collection_truth.get(data["id"],{})
            doc.update({"transactions":[{"transactionDate":r.get("transaction_date"),"description":r.get("description"),
                "amount":r.get("amount"),"direction":r.get("transaction_type")} for r in truth.get("transactions",[])],
                "otherEarnings":truth.get("earnings",[]),"deductions":truth.get("deductions",[]),
                "employerContributions":truth.get("employerContributions",[])})
            docs.append(doc)
    records=[]
    for doc in docs:
        if a.saved:
            diagnostic=json.loads((a.saved/(doc["id"]+".json")).read_text())
            status=diagnostic.get("httpStatus", 0); response=diagnostic.get("response", {})
        else:
            if not a.holdout:
                p.error("Use --saved for development; the original integration evaluation constructs PDFs from fixtures")
            status,response=live(hold/"pdf"/(doc["id"]+".pdf"), a.base)
            did=response.get("documentId")
            path=a.diagnostics/(did+".json") if did else None
            diagnostic=json.loads(path.read_text()) if path and path.exists() else {}
            out=ROOT/"target/phase-1.6-holdout"; out.mkdir(parents=True, exist_ok=True)
            (out/(doc["id"]+".json")).write_text(json.dumps(diagnostic or {"httpStatus":status,"response":response}))
        records.append((doc,status,response,diagnostic))
    a.output.parent.mkdir(parents=True,exist_ok=True)
    ref_path=a.calibration_reference
    if a.holdout and ref_path is None:
        ref_path=ROOT/"docs/evaluations/phase-1.6/development-calibration.json"
    reference=json.loads(ref_path.read_text()) if ref_path and ref_path.exists() else ({} if a.holdout else None)
    a.output.write_text(json.dumps(score(records,reference),indent=2)+"\n")

if __name__=="__main__":
    main()
