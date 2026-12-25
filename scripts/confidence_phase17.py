#!/usr/bin/env python3
"""Describe evidence signals against labels; never changes decisions or scores."""
import argparse
from collections import defaultdict
import json
from pathlib import Path
from evaluate_phase17 import ROOT, PATHS, leaves, key, exact, unwrap

def docs_for(name):
    if name=="phase16-regression":
        return json.loads((ROOT/"holdout/phase-1.6/labels.json").read_text())
    truth=json.loads((ROOT/"docs/evaluations/phase-1.5/collection-ground-truth.json").read_text())["documents"]
    out=[]
    for file in sorted((ROOT/"starter-pack/labels").glob("*.json")):
        d=json.loads(file.read_text())
        t=truth.get(d["id"],{})
        out.append({"id":d["id"],"type":d["doc_type"].upper(),
            "scalars":{PATHS[k]:v for k,v in leaves(d["fields"]) if k in PATHS and v is not None},
            **({"transactions":[{"transactionDate":r["transaction_date"],"description":r["description"],
                 "amount":r["amount"],"direction":r["transaction_type"]} for r in t["transactions"]]}
               if "transactions" in t else {})})
    return out

def observations(docs, snapshots):
    out=[]
    def add(kind,score,correct,doc):
        if score is not None:
            out.append({"kind":kind,"score":float(score),"correct":bool(correct),"document":doc})
    for d in docs:
        snap=json.loads((snapshots/(d["id"]+".json")).read_text())
        response=snap.get("response",{})
        extracted=response.get("extractedDocument",{})
        classification=snap.get("classification",{})
        if classification.get("outcome")=="SUPPORTED":
            add("classification",1,response.get("documentType")==d["type"],d["id"])
        for name,truth in d["scalars"].items():
            f=extracted.get(name,{})
            if f.get("value") is not None:
                add("scalar",f.get("grounding",0)/100,exact(truth,f["value"]),d["id"])
        if "transactions" not in d:
            continue
        assessment=snap.get("collectionAssessment",{})
        discovered=bool(assessment.get("transactionDiscovery",{}).get("discovered") or
            extracted.get("transactions") or any(t.get("kind") in ("TRANSACTIONS","OCR_TEXT_TRANSACTIONS","CHECK_SUMMARY")
                for t in assessment.get("tables",[])))
        add("collectionDiscovery",int(discovered),bool(d["transactions"]),d["id"])
        truth=list(d["transactions"])
        for row in extracted.get("transactions",[]):
            rk=key(row,True)
            matches=[i for i,t in enumerate(truth) if key(t)==rk]
            if matches:
                truth.pop(matches[0])
                pair=None
                correct=True
            else:
                candidates=[i for i,t in enumerate(truth) if key(t)[0]==rk[0] and
                            (key(t)[1]==rk[1] or key(t)[2]==rk[2]) and rk[0] is not None]
                pair=truth.pop(candidates[0]) if len(candidates)==1 else None
                correct=False
            fields=("transactionDate","description","amount","direction")
            evidence=sum(bool((row.get(k) or {}).get("evidence")) for k in fields)
            add("transactionRecord",evidence/4,correct,d["id"])
            if correct or pair is not None:
                target=rk if correct else key(pair)
                for i,k in enumerate(fields):
                    f=row.get(k) or {}
                    if f.get("value") is not None:
                        add("transactionField",f.get("grounding",0)/100,rk[i]==target[i],d["id"])
    return out

def measures(rows):
    result={}
    for kind in sorted({r["kind"] for r in rows}):
        items=[r for r in rows if r["kind"]==kind]
        bins=defaultdict(list)
        for r in items: bins[r["score"]].append(r)
        diagram=[{"signal":score,"count":len(rs),"correct":sum(r["correct"] for r in rs),
                  "observedAccuracy":sum(r["correct"] for r in rs)/len(rs)}
                 for score,rs in sorted(bins.items())]
        thresholds=[]
        for threshold in (0,.25,.5,.75,1):
            accepted=[r for r in items if r["score"]>=threshold]
            rejected=[r for r in items if r["score"]<threshold]
            tp=sum(r["correct"] for r in accepted)
            fp=len(accepted)-tp
            fn=sum(r["correct"] for r in rejected)
            thresholds.append({"threshold":threshold,"precision":tp/len(accepted) if accepted else None,
                "candidateRecall":tp/(tp+fn) if tp+fn else None,
                "falseAcceptanceRate":fp/len(accepted) if accepted else None,
                "falseRejectionRate":fn/(tp+fn) if tp+fn else None})
        predictions=[]
        for r in items:
            peers=[p for p in bins[r["score"]] if p["document"]!=r["document"]]
            if peers: predictions.append((sum(p["correct"] for p in peers)/len(peers),r["correct"]))
        brier=sum((p-int(c))**2 for p,c in predictions)/len(predictions) if predictions else None
        ece=None
        if predictions:
            groups=defaultdict(list)
            for p,c in predictions: groups[p].append(c)
            ece=sum(len(cs)*abs(p-sum(cs)/len(cs)) for p,cs in groups.items())/len(predictions)
        result[kind]={"count":len(items),"reliability":diagram,"thresholds":thresholds,
                      "leaveOneDocumentOut":{"count":len(predictions),"brier":brier,"ece":ece}}
    return result

def svg(kind, bins):
    parts=['<svg xmlns="http://www.w3.org/2000/svg" width="340" height="310" viewBox="0 0 340 310">',
           '<rect width="340" height="310" fill="white"/>',
           '<path d="M45 20 V265 H315 M45 265 L315 20" fill="none" stroke="#888"/>',
           f'<text x="45" y="15" font-size="12">{kind}</text>',
           '<text x="108" y="295" font-size="12">Evidence signal</text>',
           '<text x="4" y="280" font-size="10">0</text><text x="4" y="25" font-size="10">1</text>']
    for b in bins:
        x=45+270*b["signal"]; y=265-245*b["observedAccuracy"]
        parts.append(f'<circle cx="{x:.1f}" cy="{y:.1f}" r="5" fill="#1768ac"/>')
        parts.append(f'<text x="{min(x+7,292):.1f}" y="{max(y-7,12):.1f}" font-size="10">n={b["count"]}</text>')
    return "".join(parts)+"</svg>\n"

def main():
    p=argparse.ArgumentParser()
    p.add_argument("--set",choices=("development","phase16-regression","payslips-validation","payslips-holdout"),required=True)
    p.add_argument("--labels",type=Path,help="Rendered payslip labels for supplementary splits")
    p.add_argument("--snapshots",type=Path,required=True)
    p.add_argument("--output",type=Path,required=True)
    a=p.parse_args()
    if a.set.startswith("payslips-") and not a.labels:
        p.error("Supplementary splits require --labels")
    docs=json.loads(a.labels.read_text()) if a.labels else docs_for(a.set)
    result=measures(observations(docs,a.snapshots))
    a.output.parent.mkdir(parents=True,exist_ok=True)
    a.output.write_text(json.dumps({"dataset":a.set,"signals":result,
      "limits":"Signals are evidence heuristics, not probabilities. Thresholds describe observed candidates only. "
               "Brier and ECE use empirical leave-one-document-out bins; sparse bins abstain. No routing thresholds are changed."},indent=2)+"\n")
    for kind,data in result.items():
        (a.output.parent/(a.output.stem+"-"+kind+".svg")).write_text(svg(kind,data["reliability"]))
if __name__=="__main__":
    main()
