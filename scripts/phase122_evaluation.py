#!/usr/bin/env python3
"""Generate and score synthetic functional probes without changing the parser."""
import argparse
from collections import Counter
from decimal import Decimal, InvalidOperation
import hashlib
import json
from pathlib import Path
import subprocess
import sys
from urllib import error, request
from uuid import uuid4

ROOT = Path(__file__).resolve().parents[1]
OUT = ROOT / "docs/evaluations/phase-1.22"
WORK = ROOT / "target/phase122-probes"
BASE_LINES = [
    "Example Manufacturing LLC",
    "12 Main Street, Boston, MA 02101",
    "Pay Stub",
    "Employee: Jordan Taylor",
    "Pay Period: 2026-03-26 to 2026-04-01",
    "Pay Date: 2026-04-06",
    "Pay Frequency: weekly",
    "Gross Pay: 3200.00",
    "Net Pay: 2428.69",
]
# Expectations are authored before any parser calls. None means the source
# does not establish a unique value and the field should be withheld.
CASES = [
    ("baseline", [], {"payDate":"2026-04-06","grossEarnings":3200,"netPay":2428.69}),
    ("provider_footer", ["Payroll processing by Other Payroll Inc"], {"employerName":"Example Manufacturing LLC"}),
    ("employee_address", ["Employee Address: 77 Ocean Street, Boston, MA 02102"], {"employerAddress":"12 Main Street, Boston, MA 02101"}),
    ("similar_company", ["Vendor: Example Manufacturing Inc"], {"employerName":"Example Manufacturing LLC"}),
    ("historical_date", ["Historical pay date: 2025-01-06"], {"payDate":"2026-04-06"}),
    ("date_formats", ["Previous period: 03/01/2025"], {"startDate":"2026-03-26","endDate":"2026-04-01"}),
    ("conflicting_date", ["Pay Date: 2026-04-09"], {"payDate":None}),
    ("current_ytd", ["Gross Pay YTD: 36000.00","Net Pay YTD: 27000.00"], {"grossEarnings":3200,"netPay":2428.69}),
    ("tax_rows", ["Federal Tax 161.08 2094.04","State Tax 59.95 779.35"], {"netPay":2428.69}),
    ("negative_adjustment", ["Adjustment: -17.43","Employer contribution: 88.00"], {"netPay":2428.69}),
    ("similar_amounts", ["Loan Amt Paid: 2428.68"], {"netPay":2428.69}),
    ("missing_net", [], {"netPay":None}),
    ("conflicting_gross", ["Gross Pay: 4300.00"], {"grossEarnings":None}),
    ("repeated_header", ["Pay Stub","Pay Date: 2026-04-06"], {"payDate":"2026-04-06"}),
    ("ambiguous_employer", ["Other Company LLC","98 Elm Street, Boston, MA 02102"], {"employerName":None}),
    ("currency_format", ["Currency: USD"], {"grossEarnings":3200,"netPay":2428.69}),
]

def sha(data):
    return hashlib.sha256(data).hexdigest()

def dump(path, value):
    path.parent.mkdir(parents=True,exist_ok=True)
    path.write_text(json.dumps(value,indent=2,ensure_ascii=False)+"\n")

def pdf(lines, size=12, spacing=22):
    esc=lambda s: s.replace("\\","\\\\").replace("(","\\(").replace(")","\\)").encode("ascii")
    stream=b"".join(f"BT /F1 {size} Tf 1 0 0 1 45 {750-i*spacing} Tm (".encode()+esc(s)+b") Tj ET\n" for i,s in enumerate(lines))
    objects=[b"<< /Type /Catalog /Pages 2 0 R >>",b"<< /Type /Pages /Kids [3 0 R] /Count 1 >>",
      b"<< /Type /Page /Parent 2 0 R /MediaBox [0 0 612 792] /Resources << /Font << /F1 4 0 R >> >> /Contents 5 0 R >>",
      b"<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>",
      f"<< /Length {len(stream)} >>\nstream\n".encode()+stream+b"endstream"]
    out=bytearray(b"%PDF-1.4\n"); offsets=[0]
    for i,obj in enumerate(objects,1):
        offsets.append(len(out)); out.extend(f"{i} 0 obj\n".encode()+obj+b"\nendobj\n")
    start=len(out); out.extend(f"xref\n0 {len(offsets)}\n0000000000 65535 f \n".encode())
    for offset in offsets[1:]: out.extend(f"{offset:010d} 00000 n \n".encode())
    out.extend(f"trailer\n<< /Size {len(offsets)} /Root 1 0 R >>\nstartxref\n{start}\n%%EOF\n".encode())
    return bytes(out)

def freeze():
    WORK.mkdir(parents=True,exist_ok=True)
    cases=[]
    for name,extra,expected in CASES:
        lines=BASE_LINES+extra
        if name=="missing_net": lines=[s for s in lines if not s.startswith("Net Pay:")]
        data=pdf(lines)
        (WORK/(name+".pdf")).write_bytes(data)
        cases.append({"id":name,"sha256":sha(data),"expected":expected})
    manifest=OUT/"synthetic-probe-manifest.json"
    if manifest.exists() and json.loads(manifest.read_text()) != cases:
        raise SystemExit("Existing frozen probe manifest differs")
    dump(manifest,cases)

def parse(data,base):
    boundary="phase122-"+uuid4().hex
    body=(f"--{boundary}\r\nContent-Disposition: form-data; name=\"file\"; filename=\"fixture.pdf\"\r\nContent-Type: application/pdf\r\n\r\n".encode()+data+f"\r\n--{boundary}--\r\n".encode())
    req=request.Request(base+"/api/v1/documents/parse",data=body,headers={"Content-Type":"multipart/form-data; boundary="+boundary})
    try:
        with request.urlopen(req,timeout=750) as r: return r.status,json.load(r)
    except error.HTTPError as e:
        try: return e.code,json.load(e)
        except ValueError: return e.code,{}
    except (OSError,ValueError) as e: return 0,{"error":type(e).__name__}

def same(a,b):
    if isinstance(a,(int,float)) and not isinstance(a,bool):
        try: return Decimal(str(a))==Decimal(str(b))
        except InvalidOperation: return False
    return str(a).strip().casefold()==str(b).strip().casefold()

def run(base):
    manifest=json.loads((OUT/"synthetic-probe-manifest.json").read_text())
    predictions=WORK/"predictions.json"
    if predictions.exists(): raise SystemExit("Predictions already frozen; use a fresh work directory for a new run")
    frozen=[]
    for c in manifest:
        data=(WORK/(c["id"]+".pdf")).read_bytes()
        if sha(data)!=c["sha256"]: raise SystemExit("Fixture hash mismatch")
        status,response=parse(data,base)
        extracted=response.get("extractedDocument",{})
        fields={k:{"value":v.get("value"),"status":v.get("status")} for k,v in extracted.items() if isinstance(v,dict) and "status" in v}
        frozen.append({"id":c["id"],"httpStatus":status,"documentType":response.get("documentType"),"fields":fields})
        dump(predictions,frozen)
        print(c["id"],status,flush=True)
    score(manifest,frozen)

def score(manifest, predictions):
    byid={p["id"]:p for p in predictions}; counts=Counter(); rows=[]
    for c in manifest:
        p=byid[c["id"]]
        for field,expected in c["expected"].items():
            got=p["fields"].get(field,{}); value=got.get("value"); accepted=value is not None and got.get("status")=="EXTRACTED"
            if expected is None: outcome="INCORRECT_ACCEPTANCE" if accepted else "CORRECT_ABSTENTION"
            elif not accepted: outcome="INCORRECT_ABSTENTION"
            else: outcome="CORRECT_EXTRACTION" if same(expected,value) else "INCORRECT_VALUE"
            counts[outcome]+=1
            rows.append({"document":c["id"],"field":field,"expected":expected,"actual":value,"status":got.get("status"),"outcome":outcome})
    dump(OUT/"synthetic-probe-results.json",{"scope":"Synthetic functional probes; not independent validation",
      "counts":dict(counts),"rows":rows,"predictionsSha256":sha(json.dumps(predictions,sort_keys=True).encode()),
      "incorrectAcceptanceDenominator":"All explicitly ambiguous field cases",
      "falsePositiveRateOnAmbiguous":counts["INCORRECT_ACCEPTANCE"]/max(1,counts["INCORRECT_ACCEPTANCE"]+counts["CORRECT_ABSTENTION"]),
      "incorrectAcceptanceRate":(counts["INCORRECT_ACCEPTANCE"]+counts["INCORRECT_VALUE"])/max(1,counts["CORRECT_EXTRACTION"]+counts["INCORRECT_VALUE"]+counts["INCORRECT_ACCEPTANCE"]),
      "coverage":(counts["CORRECT_EXTRACTION"]+counts["INCORRECT_VALUE"]+counts["INCORRECT_ACCEPTANCE"])/len(rows),
      "accuracyOnEligible":counts["CORRECT_EXTRACTION"]/max(1,counts["CORRECT_EXTRACTION"]+counts["INCORRECT_VALUE"]+counts["INCORRECT_ABSTENTION"]),
      "precision":counts["CORRECT_EXTRACTION"]/max(1,counts["CORRECT_EXTRACTION"]+counts["INCORRECT_VALUE"]+counts["INCORRECT_ACCEPTANCE"])})

if __name__=="__main__":
    p=argparse.ArgumentParser(); p.add_argument("action",choices=("freeze","run")); p.add_argument("--base",default="http://127.0.0.1:18082")
    args=p.parse_args()
    if args.action=="freeze": freeze()
    else: run(args.base)
