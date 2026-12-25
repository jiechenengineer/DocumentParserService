#!/usr/bin/env python3
"""Score saved results without changing labels or calling the extraction model."""
import argparse
from collections import Counter, defaultdict
from decimal import Decimal, InvalidOperation
import json
from pathlib import Path
from evaluate_collections import normalize, unwrap
from evaluate_phase16 import ROOT, PATHS, leaves, exact, wilson

def money(v):
    if v is None:
        return None
    try:
        return abs(Decimal(str(v))).normalize()
    except InvalidOperation:
        return None

def key(row, actual=False):
    get = lambda name: unwrap(row.get(name)) if actual else row.get(name)
    return (get("transactionDate"), normalize(get("description")), money(get("amount")),
            str(get("direction") or "").upper())

def ratio(a, b):
    return a / b if b else None

def f1(p, r):
    return None if p is None or r is None else (2*p*r/(p+r) if p+r else 0)

def tx_score(expected, actual):
    # Match complete records first as multisets. Identical legitimate rows retain multiplicity.
    truth, found = Counter(key(r) for r in expected), Counter(key(r, True) for r in actual)
    valid = lambda k: all(v is not None and v != "" for v in k)
    tp = sum(min(n, found[k]) for k, n in truth.items() if valid(k))
    fp, fn = len(actual)-tp, len(expected)-tp
    p, r = ratio(tp, len(actual)), ratio(tp, len(expected))
    duplicates = sum(max(0, n-max(1, truth[k])) for k,n in found.items())
    # Partial field matching is diagnostic only; ambiguity is left unmatched.
    remaining = list(actual)
    field_matches = Counter()
    for t in expected:
        k = key(t)
        same = [a for a in remaining if key(a, True) == k and valid(k)]
        if same:
            remaining.remove(same[0])
            field_matches.update(("date","description","amount","direction"))
    unmatched_truth = []
    matched_keys = truth & found
    for t in expected:
        k = key(t)
        if matched_keys[k] and valid(k):
            matched_keys[k] -= 1
        else:
            unmatched_truth.append(t)
    for t in unmatched_truth:
        k = key(t)
        candidates = [a for a in remaining if key(a, True)[0] == k[0]
                      and k[0] is not None and (key(a, True)[1] == k[1] or key(a, True)[2] == k[2])]
        if len(candidates) == 1:
            a = candidates[0]
            remaining.remove(a)
            for name,x,y in zip(("date","description","amount","direction"), k, key(a, True)):
                if x is not None and x != "" and x == y:
                    field_matches[name] += 1
    return {"expected":len(expected),"predicted":len(actual),"tp":tp,"fp":fp,"fn":fn,
            "precision":p,"recall":r,"f1":ratio(2*tp,2*tp+fp+fn),"exactMatchRate":r,
            "fieldAccuracy":ratio(sum(field_matches.values()),4*len(expected)),
            "duplicateCount":duplicates,"duplicateRate":ratio(duplicates,len(actual)),
            "falsePositiveRate":ratio(fp,len(actual))}

def payroll_score(expected, actual):
    # Compare complete rows as multisets, including optional year-to-date values.
    def signature(row, wrapped=False):
        get=lambda k: unwrap(row.get(k)) if wrapped else row.get(k)
        return (normalize(get("description")),
                None if get("amount") is None else Decimal(str(get("amount"))),
                None if get("yearToDateAmount") is None else Decimal(str(get("yearToDateAmount"))))
    truth=Counter(signature(r) for r in expected)
    found=Counter(signature(r,True) for r in actual)
    tp=sum(min(n,found[k]) for k,n in truth.items() if k[0] and k[1] is not None)
    fp,fn=len(actual)-tp,len(expected)-tp
    return {"expected":len(expected),"predicted":len(actual),"tp":tp,"fp":fp,"fn":fn,
            "precision":ratio(tp,len(actual)),"recall":ratio(tp,len(expected)),
            "f1":ratio(2*tp,2*tp+fp+fn)}

def evaluate(docs, snapshots, version):
    results, confusion = [], defaultdict(Counter)
    totals = Counter()
    payroll_totals=defaultdict(Counter)
    for d in docs:
        snapshot = snapshots.get(d["id"], {})
        response = snapshot.get("response", {})
        extracted = response.get("extractedDocument", {})
        expected_type, actual_type = d["type"], response.get("documentType", "UNDETERMINED")
        confusion[expected_type][actual_type] += 1
        totals["classificationCorrect"] += expected_type == actual_type
        scalars = d.get("scalars", {})
        correct = sum(exact(v, (extracted.get(k) or {}).get("value")) for k,v in scalars.items() if v is not None)
        n = sum(v is not None for v in scalars.values())
        emitted = sum((extracted.get(k) or {}).get("value") is not None for k,v in scalars.items() if v is not None)
        totals.update({"scalarExpected":n,"scalarCorrect":correct,"scalarEmitted":emitted,
                       "failed":snapshot.get("httpStatus") != 200})
        row={"id":d["id"],"expectedType":expected_type,"actualType":actual_type,
             "httpStatus":snapshot.get("httpStatus"),"scalar":{"expected":n,"correct":correct,
             "incorrect":emitted-correct,"missing":n-emitted}}
        totals["humanReview"] += (response.get("decision") or {}).get("action") == "HUMAN_REVIEW"
        metrics=snapshot.get("processingMetrics",{})
        attempts=snapshot.get("stageAttempts")
        if metrics:
            row["processing"]={"elapsedMs":metrics.get("elapsedMs"),
                "retried":any(a.get("outcome")=="RETRY" for a in attempts or []),
                "terminalFailure":snapshot.get("httpStatus")!=200}
        if "transactions" in d:
            tx=tx_score(d["transactions"], extracted.get("transactions", []))
            row["transactions"]=tx
            for k in ("expected","predicted","tp","fp","fn","duplicateCount"):
                totals["tx_"+k] += tx[k]
            if d["transactions"]:
                assessment=snapshot.get("collectionAssessment", {})
                discovered=bool(assessment.get("transactionDiscovery",{}).get("discovered")
                    or extracted.get("transactions") or any(t.get("kind") in
                    ("TRANSACTIONS","OCR_TEXT_TRANSACTIONS","CHECK_SUMMARY") for t in assessment.get("tables",[])))
                row["collectionDiscovered"]=discovered
                totals["collectionsExpected"] += 1
                totals["collectionsDiscovered"] += discovered
                complete=assessment.get("status")=="COMPLETE"
                totals["completeCollections"] += complete
                totals["incorrectCompleteCollections"] += complete and (tx["fn"]>0 or tx["fp"]>0)
                row["verifiedComplete"]=complete
                if d.get("collectionPages"):
                    expected_pages=set(d["collectionPages"])
                    found_pages={((r.get("transactionDate") or {}).get("evidence") or {}).get("page")
                        for r in extracted.get("transactions",[])}
                    found_pages.discard(None)
                    row["boundaryPageSpan"]={"expected":[min(expected_pages),max(expected_pages)],
                        "detected":[min(found_pages),max(found_pages)] if found_pages else None,
                        "correct":bool(found_pages) and min(found_pages)==min(expected_pages)
                                  and max(found_pages)==max(expected_pages)}
                    totals["boundaryEvaluated"] += 1
                    totals["boundaryCorrect"] += row["boundaryPageSpan"]["correct"]
            status=snapshot.get("collectionAssessment",{}).get("status","UNKNOWN")
            row["collectionStatus"]=status
        payroll_labels=d.get("payroll",{k:d[k] for k in ("otherEarnings","deductions","employerContributions") if k in d})
        for label,expected in payroll_labels.items():
            actual=extracted.get(label,[])
            score=payroll_score(expected,actual)
            row.setdefault("payroll",{})[label]=score
            payroll_totals[label].update({k:score[k] for k in ("expected","predicted","tp","fp","fn")})
        results.append(row)
    p=ratio(totals["tx_tp"],totals["tx_predicted"])
    r=ratio(totals["tx_tp"],totals["tx_expected"])
    sp=ratio(totals["scalarCorrect"],totals["scalarEmitted"])
    sr=ratio(totals["scalarCorrect"],totals["scalarExpected"])
    per_class={}
    for label in sorted(set(confusion) | {k for c in confusion.values() for k in c}):
        tp=confusion[label][label]
        predicted=sum(c[label] for c in confusion.values())
        expected=sum(confusion[label].values())
        cp,cr=ratio(tp,predicted),ratio(tp,expected)
        per_class[label]={"precision":cp,"recall":cr,"f1":f1(cp,cr),"support":expected}
    processing=[r["processing"] for r in results if "processing" in r]
    latencies=sorted(p["elapsedMs"] for p in processing if p["elapsedMs"] is not None)
    retried=[p for p in processing if p["retried"]]
    groups={}
    for label in sorted({d["type"] for d in docs}):
        rows=[r for r in results if r["expectedType"]==label]
        tx=[r["transactions"] for r in rows if "transactions" in r]
        tp=sum(t["tp"] for t in tx); fp=sum(t["fp"] for t in tx); fn=sum(t["fn"] for t in tx)
        groups[label]={"documents":len(rows),"classificationAccuracy":ratio(sum(r["actualType"]==label for r in rows),len(rows)),
            "transactionPrecision":ratio(tp,tp+fp),"transactionRecall":ratio(tp,tp+fn),
            "transactionF1":ratio(2*tp,2*tp+fp+fn)}
    payroll={}
    for label,c in payroll_totals.items():
        payroll[label]={**dict(c),"precision":ratio(c["tp"],c["predicted"]),
            "recall":ratio(c["tp"],c["expected"]),"f1":ratio(2*c["tp"],2*c["tp"]+c["fp"]+c["fn"])}
    layouts={}
    for scanned in (False,True):
        ids={d["id"] for d in docs if d.get("scanned") is scanned}
        if not ids: continue
        rows=[r for r in results if r["id"] in ids]
        tx=[r["transactions"] for r in rows if "transactions" in r]
        tp=sum(t["tp"] for t in tx); fp=sum(t["fp"] for t in tx); fn=sum(t["fn"] for t in tx)
        layouts["scanned" if scanned else "digital"]={"documents":len(rows),
            "transactionPrecision":ratio(tp,tp+fp),"transactionRecall":ratio(tp,tp+fn),
            "transactionF1":ratio(2*tp,2*tp+fp+fn)}
    return {"datasetVersion":version,"documents":len(docs),"counts":dict(totals),
            "scalar":{"exactMatchAccuracy":sr,"precision":sp,"recall":sr,"f1":f1(sp,sr),
                      "unsupportedValueRejectionRate":None,
                      "incorrect":totals["scalarEmitted"]-totals["scalarCorrect"],
                      "missing":totals["scalarExpected"]-totals["scalarEmitted"]},
            "transactions":{"precision":p,"recall":r,"f1":ratio(2*totals["tx_tp"],2*totals["tx_tp"]+totals["tx_fp"]+totals["tx_fn"]),
                "precisionWilson95":wilson(totals["tx_tp"],totals["tx_predicted"]),
                "recallWilson95":wilson(totals["tx_tp"],totals["tx_expected"]),
                "verifiedCompletenessRate":ratio(totals["completeCollections"],totals["collectionsExpected"]),
                "boundaryPageSpanAccuracy":ratio(totals["boundaryCorrect"],totals["boundaryEvaluated"]),
                "collectionDiscoveryRecall":ratio(totals["collectionsDiscovered"],totals["collectionsExpected"]),
                "meanDocumentRecall":(sum(x["transactions"]["recall"] for x in results
                    if x.get("transactions",{}).get("recall") is not None)/totals["collectionsExpected"]
                    if totals["collectionsExpected"] else None)},
            "classification":{"accuracy":ratio(totals["classificationCorrect"],len(docs)),
                              "confusionMatrix":dict(confusion),"perClass":per_class},
            "byDocumentType":groups,
            "byLayout":layouts,"payrollCollections":payroll,
            "operations":{"measuredDocuments":len(processing),
                "humanReviewRate":ratio(totals["humanReview"],len(docs)),
                "humanCorrectionRate":None,
                "retryRate":ratio(sum(p["retried"] for p in processing),len(processing)),
                "retrySuccessRate":ratio(sum(not p["terminalFailure"] for p in retried),len(retried)),
                "failureRate":ratio(sum(p["terminalFailure"] for p in processing),len(processing)),
                "medianLatencyMs":latencies[len(latencies)//2] if latencies else None,
                "p95LatencyMs":latencies[min(len(latencies)-1, (95*len(latencies)+99)//100-1)] if latencies else None,
                "costPerDocument":None},
            "perDocument":results,
            "matching":"Exact date, normalized description, amount magnitude and direction, with multiset counts. "
                       "Partial matches are diagnostic and require a unique date plus description or amount."}

def main():
    p=argparse.ArgumentParser()
    p.add_argument("--set",choices=["development","phase16-regression"],required=True)
    p.add_argument("--snapshots",type=Path,required=True)
    p.add_argument("--output",type=Path,required=True)
    a=p.parse_args()
    if a.set=="phase16-regression":
        docs=json.loads((ROOT/"holdout/phase-1.6/labels.json").read_text())
        trace=json.loads((ROOT/"docs/evaluations/phase-1.7/phase16-transaction-trace.json").read_text())
        for d in docs:
            pages={r["location"]["page"] for r in trace["rows"] if r["document"]==d["id"] and r["location"]}
            if pages: d["collectionPages"]=sorted(pages)
    else:
        truth=json.loads((ROOT/"docs/evaluations/phase-1.5/collection-ground-truth.json").read_text())["documents"]
        docs=[]
        for file in sorted((ROOT/"starter-pack/labels").glob("*.json")):
            d=json.loads(file.read_text())
            tx=truth.get(d["id"],{}).get("transactions",[])
            docs.append({"id":d["id"],"type":d["doc_type"].upper(),
                "scalars":{PATHS[k]:v for k,v in leaves(d["fields"]) if k in PATHS and v is not None},
                **({"payroll":{("otherEarnings" if k=="earnings" else k):v for k,v in
                    truth.get(d["id"],{}).items() if k in ("earnings","deductions","employerContributions")}}
                   if d["doc_type"]=="paystub" else {}),
                **({"transactions":[{"transactionDate":t["transaction_date"],"description":t["description"],
                     "amount":t["amount"],"direction":t["transaction_type"]} for t in tx]}
                   if d["doc_type"]=="bank_statement" else {})})
    snapshots={d["id"]:json.loads((a.snapshots/(d["id"]+".json")).read_text()) for d in docs}
    a.output.parent.mkdir(parents=True,exist_ok=True)
    a.output.write_text(json.dumps(evaluate(docs,snapshots,a.set),indent=2)+"\n")

if __name__=="__main__":
    main()
