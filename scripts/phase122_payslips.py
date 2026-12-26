#!/usr/bin/env python3
"""Supplementary replay of the previously exposed Payslips validation split."""
import argparse
from collections import Counter,defaultdict
import gzip
import hashlib
import json
import math
from pathlib import Path
from phase122_evaluation import ROOT,OUT,sha,dump,parse,same
from render_payslips_phase17 import render,labels

DATA=ROOT/"datasets/payslips-layout-v1"
WORK=ROOT/"target/phase122-payslips"
MANIFEST=OUT/"payslip-validation-manifest.json"

def freeze():
    meta=json.loads((DATA/"manifest.json").read_text())
    data=(DATA/"validation.jsonl.gz").read_bytes()
    if sha(data)!=meta["splits"]["validation"]["sha256"]:raise SystemExit("Dataset hash mismatch")
    WORK.mkdir(parents=True,exist_ok=True)
    rows=[]
    with gzip.open(DATA/"validation.jsonl.gz","rt") as f:
        for i,line in enumerate(f):
            record=json.loads(line);ident=f"validation-{i:04d}";ann=record["annotation"]
            pdf=render(ann);(WORK/(ident+".pdf")).write_bytes(pdf)
            rows.append({"id":ident,"sha256":sha(pdf),"customerGroup":record["customerGroup"],
                         "expected":labels(ann)})
    if MANIFEST.exists() and json.loads(MANIFEST.read_text())!=rows:raise SystemExit("Frozen manifest differs")
    dump(MANIFEST,rows)
    print("Frozen",len(rows),"derived PDFs")

def interval(k,n):
    if not n:return None
    z=1.95996398454;p=k/n;d=1+z*z/n
    c=(p+z*z/(2*n))/d;h=z*math.sqrt(p*(1-p)/n+z*z/(4*n*n))/d
    return [max(0,c-h),min(1,c+h)]

def run(base):
    rows=json.loads(MANIFEST.read_text());dest=WORK/"predictions.json"
    if dest.exists():raise SystemExit("Predictions already frozen")
    predictions=[]
    for row in rows:
        data=(WORK/(row["id"]+".pdf")).read_bytes()
        if sha(data)!=row["sha256"]:raise SystemExit("PDF hash mismatch")
        status,response=parse(data,base);fields=response.get("extractedDocument",{})
        predictions.append({"id":row["id"],"httpStatus":status,"type":response.get("documentType"),
            "fields":{k:{"value":fields.get(k,{}).get("value"),"status":fields.get(k,{}).get("status")}
                      for k in row["expected"]}})
        dump(dest,predictions);print(row["id"],status,flush=True)
    score(rows,predictions)

def score(rows,predictions):
    totals=Counter();byfield=defaultdict(Counter);bygroup=defaultdict(Counter);docs=[]
    for row,pred in zip(rows,predictions):
        count=Counter();fields={}
        bygroup[row["customerGroup"]]  # Include groups with no eligible annotations.
        for k,expected in row["expected"].items():
            got=pred["fields"][k];v=got["value"]
            accepted=v is not None and got["status"]=="EXTRACTED"
            result=("correct" if same(expected,v) else "incorrect") if accepted else (
                "processingFailed" if pred["httpStatus"]!=200 else "abstained")
            for c in (count,byfield[k],bygroup[row["customerGroup"]],totals):
                c["eligible"]+=1;c[result]+=1
            fields[k]={"expected":expected,"actual":v,"status":got["status"],"outcome":result}
        docs.append({"id":row["id"],"customerGroup":row["customerGroup"],"httpStatus":pred["httpStatus"],
                     "classification":pred["type"],"metrics":metrics(count),"fields":fields})
    result={"status":"PRELIMINARY","scope":"Previously exposed upstream validation split, derived PDFs, not a locked independent test",
      "datasetSha256":json.loads((DATA/"manifest.json").read_text())["splits"]["validation"]["sha256"],
      "documents":len(rows),"customerGroups":len(bygroup),"metrics":metrics(totals),
      "httpStatuses":dict(Counter(str(p["httpStatus"]) for p in predictions)),
      "predictionSha256":sha(json.dumps(predictions,sort_keys=True).encode()),
      "byField":{k:metrics(v) for k,v in byfield.items()},"byCustomerGroup":{k:metrics(v) for k,v in bygroup.items()},
      "perDocument":docs,"limitations":["Only five mapped scalar fields where source annotations yield unique parseable values",
        "No original scans or template identity; no independent local second review",
        "This validation split was evaluated in Phase 1.7; not independent or locked",
        "Wilson intervals treat fields as independent and do not account for customer clustering"]}
    dump(OUT/"payslip-validation-results.json",result)

def metrics(c):
    n=c["eligible"];accepted=c["correct"]+c["incorrect"]
    return {"eligible":n,"correct":c["correct"],"incorrect":c["incorrect"],"abstained":c["abstained"],
            "processingFailed":c["processingFailed"],"accuracy":c["correct"]/n if n else None,"coverage":accepted/n if n else None,
            "precision":c["correct"]/accepted if accepted else None,"accuracyWilson95":interval(c["correct"],n)}

if __name__=="__main__":
    p=argparse.ArgumentParser();p.add_argument("action",choices=("freeze","run"));p.add_argument("--base",default="http://127.0.0.1:18082")
    a=p.parse_args()
    if a.action=="freeze":freeze()
    else:run(a.base)
