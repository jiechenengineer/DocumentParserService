#!/usr/bin/env python3
"""Evaluate an independently reviewed bank statement manifest against the local API."""
import argparse
import hashlib
import json
from pathlib import Path
import uuid
from evaluate_phase17 import evaluate
from run_phase17 import request, source_version


def load_manifest(path, split):
    manifest=json.loads(path.read_text())
    if not manifest.get("version"): raise ValueError("Dataset version required")
    docs=manifest["documents"]
    seen_ids=set(); hashes={}; groups={}; templates={}
    for d in docs:
        ident=d["id"]
        if not ident or not all(c.isalnum() or c in "-_" for c in ident):
            raise ValueError("Document identifier must contain letters, digits, hyphens or underscores")
        if d.get("type")!="BANK_STATEMENT" or d.get("split") not in ("development","validation","holdout"):
            raise ValueError("Invalid document type or split: "+ident)
        if ident in seen_ids: raise ValueError("Duplicate document identifier: "+ident)
        seen_ids.add(ident)
        for name in ("institution","accountType","layout","originalDocumentGroup","templateGroup","split"):
            if not d.get(name): raise ValueError("Missing "+name+" for "+ident)
        if d.get("sourceKind")!="REAL_ANONYMIZED" or not d.get("provenance"):
            raise ValueError("Real anonymized source and provenance required for "+ident)
        reviewers=d.get("reviewers",[])
        if len(set(reviewers))<2 or d.get("labelReview")!="APPROVED":
            raise ValueError("Two distinct label reviewers required for "+ident)
        file=path.parent/d["file"]
        digest=hashlib.sha256(file.read_bytes()).hexdigest()
        if digest!=d.get("sha256"): raise ValueError("Document hash mismatch: "+ident)
        for key,table in ((digest,hashes),(d["originalDocumentGroup"],groups),(d["templateGroup"],templates)):
            previous=table.setdefault(key,d["split"])
            if previous!=d["split"]: raise ValueError("Related documents cross splits: "+ident)
        if not isinstance(d.get("transactions"),list) or not isinstance(d.get("scalars"),dict):
            raise ValueError("Explicit scalar and transaction labels required for "+ident)
        for row in d["transactions"]:
            if any(row.get(k) is None for k in ("transactionDate","description","amount","direction","page","row")):
                raise ValueError("Incomplete transaction label: "+ident)
            if row["direction"] not in ("DEBIT","CREDIT") or not isinstance(row["page"],int) or row["page"]<1:
                raise ValueError("Invalid transaction direction or page: "+ident)
        if d["transactions"]:
            d["collectionPages"]=sorted({r["page"] for r in d["transactions"]})
        d["_file"]=file
    selected=[d for d in docs if d["split"]==split]
    if not selected: raise ValueError("No documents in requested split")
    return manifest["version"],selected


def grouped(docs,snapshots,version):
    report=evaluate(docs,snapshots,version)
    for dimension in ("institution","accountType","layout"):
        report["by"+dimension[0].upper()+dimension[1:]]={}
        for value in sorted({d[dimension] for d in docs}):
            subset=[d for d in docs if d[dimension]==value]
            metrics=evaluate(subset,snapshots,version)
            report["by"+dimension[0].upper()+dimension[1:]][value]={k:metrics[k] for k in
                ("documents","counts","scalar","transactions","classification","operations")}
    return report


def main():
    p=argparse.ArgumentParser()
    p.add_argument("--manifest",type=Path,required=True)
    p.add_argument("--split",choices=("development","validation","holdout"),required=True)
    p.add_argument("--output",type=Path,required=True)
    p.add_argument("--diagnostics",type=Path,default=Path("diagnostics"))
    p.add_argument("--execute",action="store_true")
    p.add_argument("--allow-final",action="store_true")
    a=p.parse_args()
    if a.split=="holdout" and not a.allow_final: p.error("Holdout requires --allow-final")
    version,docs=load_manifest(a.manifest,a.split)
    a.output.mkdir(parents=True,exist_ok=True)
    run_file=a.output/"run.json"
    manifest_hash=hashlib.sha256(a.manifest.read_bytes()).hexdigest()
    identity={"datasetVersion":version,"manifestHash":manifest_hash,"sourceHash":source_version(),"split":a.split}
    if run_file.exists():
        run=json.loads(run_file.read_text())
        if any(run.get(k)!=v for k,v in identity.items()): p.error("Run identity changed")
    else:
        if not a.execute: p.error("No saved run; use --execute to start")
        run={**identity,"runId":str(uuid.uuid4())}; run_file.write_text(json.dumps(run,indent=2)+"\n")
    folder=a.output/"snapshots"; folder.mkdir(exist_ok=True)
    for d in docs:
        dest=folder/(d["id"]+".json")
        if dest.exists(): continue
        if not a.execute: p.error("Incomplete saved run; use --execute to resume")
        status,response=request(d["_file"],"http://127.0.0.1:8080",uuid.uuid5(uuid.UUID(run["runId"]),d["id"]))
        did=response.get("documentId"); diag={}
        if did and (a.diagnostics/(did+".json")).exists():
            diag=json.loads((a.diagnostics/(did+".json")).read_text())
        diag.update({"httpStatus":status,"response":response})
        temp=dest.with_suffix(".tmp"); temp.write_text(json.dumps(diag)); temp.replace(dest)
    snapshots={d["id"]:json.loads((folder/(d["id"]+".json")).read_text()) for d in docs}
    (a.output/"report.json").write_text(json.dumps(grouped(docs,snapshots,version),indent=2)+"\n")


if __name__=="__main__": main()
