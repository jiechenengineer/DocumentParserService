#!/usr/bin/env python3
"""Run a frozen evaluation set and retain per-document results for rescoring."""
import argparse
from concurrent.futures import ThreadPoolExecutor, as_completed
import hashlib
import json
from pathlib import Path
import time
import urllib.error
import urllib.request
import uuid
from evaluate_phase17 import ROOT, evaluate, ratio

def source_version():
    h=hashlib.sha256()
    for p in sorted((ROOT/"src/main").rglob("*")):
        if p.is_file():
            h.update(str(p.relative_to(ROOT)).encode()); h.update(p.read_bytes())
    return h.hexdigest()

def request(pdf,base,key):
    boundary="phase17-multipart"
    body=(f"--{boundary}\r\nContent-Disposition: form-data; name=\"file\"; filename=\"fixture.pdf\"\r\n"
          "Content-Type: application/pdf\r\n\r\n").encode()+pdf.read_bytes()+f"\r\n--{boundary}--\r\n".encode()
    req=urllib.request.Request(base+"/api/v1/documents/parse",data=body,
        headers={"Content-Type":"multipart/form-data; boundary="+boundary,"Idempotency-Key":str(key)})
    try:
        with urllib.request.urlopen(req,timeout=750) as r: return r.status,json.load(r)
    except urllib.error.HTTPError as e:
        try: return e.code,json.load(e)
        except (ValueError,TypeError): return e.code,{"error":"NON_JSON_RESPONSE"}
    except (OSError,ValueError):
        return 0,{"error":"CLIENT_REQUEST_FAILED"}

def main():
    p=argparse.ArgumentParser()
    p.add_argument("--set",choices=("synthetic-regression","payslips-validation","payslips-holdout"),required=True)
    p.add_argument("--allow-final",action="store_true")
    p.add_argument("--base",default="http://127.0.0.1:8080")
    p.add_argument("--diagnostics",type=Path,default=ROOT/"diagnostics")
    p.add_argument("--output",type=Path,required=True)
    p.add_argument("--resume",action="store_true")
    p.add_argument("--workers",type=int,choices=range(1,3),default=1)
    a=p.parse_args()
    if a.set=="payslips-holdout" and not a.allow_final:
        p.error("Final evaluation requires --allow-final")
    if a.set=="synthetic-regression":
        docs=json.loads((ROOT/"holdout/phase-1.6/labels.json").read_text())
        pdfdir=ROOT/"holdout/phase-1.6/pdf"
    else:
        split="holdout" if a.set=="payslips-holdout" else "validation"
        pdfdir=ROOT/"target/phase-1.7-payslips"/split/"pdf"
        docs=json.loads((pdfdir.parent/"labels.json").read_text())
    a.output.mkdir(parents=True,exist_ok=True)
    manifest=a.output/"run.json"
    version=source_version()
    if manifest.exists():
        old=json.loads(manifest.read_text())
        if not a.resume or old["set"]!=a.set or old["sourceHash"]!=version:
            p.error("Output already exists or source version changed")
        run=uuid.UUID(old["runId"])
    else:
        run=uuid.uuid4()
        manifest.write_text(json.dumps({"set":a.set,"sourceHash":version,"runId":str(run),
            "documents":len(docs)},indent=2)+"\n")
    snapshots=a.output/"snapshots"; snapshots.mkdir(exist_ok=True)
    def process(doc):
        dest=snapshots/(doc["id"]+".json")
        if dest.exists(): return
        key=uuid.uuid5(run,doc["id"])
        started=time.monotonic()
        status,response=request(pdfdir/(doc["id"]+".pdf"),a.base,key)
        did=response.get("documentId")
        diag={}
        if did and (a.diagnostics/(did+".json")).exists():
            diag=json.loads((a.diagnostics/(did+".json")).read_text())
        diag.update({"httpStatus":status,"response":response})
        diag.setdefault("processingMetrics",{"elapsedMs":round((time.monotonic()-started)*1000)})
        temp=dest.with_suffix(".tmp"); temp.write_text(json.dumps(diag)); temp.replace(dest)
    with ThreadPoolExecutor(max_workers=a.workers) as pool:
        for f in as_completed([pool.submit(process,d) for d in docs]): f.result()
    saved={d["id"]:json.loads((snapshots/(d["id"]+".json")).read_text()) for d in docs}
    report=evaluate(docs,saved,a.set)
    (a.output/"report.json").write_text(json.dumps(report,indent=2)+"\n")
    print(f"Evaluated {len(docs)} documents for {a.set}")
if __name__=="__main__":
    main()
