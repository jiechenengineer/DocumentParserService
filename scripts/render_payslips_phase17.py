#!/usr/bin/env python3
"""Render annotated text layouts as derivative PDFs for supplementary evaluation."""
import argparse
from collections import defaultdict
from datetime import datetime
from decimal import Decimal, InvalidOperation
import gzip
import json
from pathlib import Path
import re
from evaluate_phase16 import ROOT

FIELDS = {"BEGIN_PAY_PERIOD":"startDate", "END_PAY_PERIOD":"endDate",
          "PAY_DATE":"payDate", "GROSS_PAY_PER_PERIOD":"grossEarnings",
          "NET_PAY_PER_PERIOD":"netPay"}

def pdf_string(text):
    return text.encode("cp1252", errors="replace").replace(b"\\", b"\\\\").replace(b"(", b"\\(").replace(b")", b"\\)")

def render(annotation):
    width = 612.0
    scale = width / annotation["page_width"]
    height = annotation["page_height"] * scale
    commands = []
    for word, box in zip(annotation["words"], annotation["actual_boxes"]):
        if not word or len(box) != 4:
            continue
        x0,y0,x1,y1 = (float(x)*scale for x in box)
        size = max(1.0, (y1-y0)*1.15)
        # Fit each word to its original box using PDF horizontal text scaling.
        width_est = max(size * 0.5 * len(word), 0.1)
        stretch = max(40, min(250, 100*(x1-x0)/width_est))
        commands.append((f"BT /F1 {size:.3f} Tf {stretch:.2f} Tz 1 0 0 1 {x0:.3f} {height-y1:.3f} Tm (".encode()
                         + pdf_string(word) + b") Tj ET\n"))
    stream = b"".join(commands)
    objects = [
        b"<< /Type /Catalog /Pages 2 0 R >>",
        b"<< /Type /Pages /Kids [3 0 R] /Count 1 >>",
        f"<< /Type /Page /Parent 2 0 R /MediaBox [0 0 {width:.3f} {height:.3f}] /Resources << /Font << /F1 4 0 R >> >> /Contents 5 0 R >>".encode(),
        b"<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica /Encoding /WinAnsiEncoding >>",
        f"<< /Length {len(stream)} >>\nstream\n".encode()+stream+b"endstream"]
    out = bytearray(b"%PDF-1.4\n")
    offsets = [0]
    for i,obj in enumerate(objects,1):
        offsets.append(len(out))
        out.extend(f"{i} 0 obj\n".encode()+obj+b"\nendobj\n")
    start = len(out)
    out.extend(f"xref\n0 {len(offsets)}\n0000000000 65535 f \n".encode())
    for offset in offsets[1:]:
        out.extend(f"{offset:010d} 00000 n \n".encode())
    out.extend(f"trailer\n<< /Size {len(offsets)} /Root 1 0 R >>\nstartxref\n{start}\n%%EOF\n".encode())
    return out

def spans(annotation):
    current, words = None, []
    for word,label in zip(annotation["words"], annotation["labels"]):
        if label.startswith("I-") and current == label[2:]:
            words.append(word)
        else:
            if current is not None:
                yield current, " ".join(words)
            current = label[2:] if label.startswith("B-") else None
            words = [word] if current else []
    if current is not None:
        yield current, " ".join(words)

def normalize_value(field, text):
    if field in ("startDate","endDate","payDate"):
        candidates = set()
        for fmt in ("%Y-%m-%d","%m/%d/%Y","%d/%m/%Y","%d-%b-%Y","%b %d, %Y"):
            try:
                candidates.add(datetime.strptime(text.strip(), fmt).date().isoformat())
            except ValueError:
                pass
        return next(iter(candidates)) if len(candidates)==1 else None
    s = re.sub(r"[\s$£€]", "", text)
    if not re.fullmatch(r"\d{1,3}(?:,\d{3})*\.\d{2}|\d+\.\d{2}", s):
        return None
    try:
        return float(Decimal(s.replace(",","")))
    except InvalidOperation:
        return None

def labels(annotation):
    candidates = defaultdict(list)
    for tag,text in spans(annotation):
        if tag in FIELDS:
            field=FIELDS[tag]
            candidates[field].append(normalize_value(field,text))
    return {k:next(iter(set(v))) for k,v in candidates.items() if None not in v and len(set(v))==1}

def main():
    p=argparse.ArgumentParser()
    p.add_argument("--split",choices=("development","validation","holdout"),required=True)
    p.add_argument("--allow-final",action="store_true")
    p.add_argument("--limit",type=int)
    a=p.parse_args()
    if a.split=="holdout" and (not a.allow_final or a.limit is not None):
        p.error("Final holdout requires --allow-final and must include every page")
    out=ROOT/"target/phase-1.7-payslips"/a.split
    (out/"pdf").mkdir(parents=True,exist_ok=True)
    docs=[]
    with gzip.open(ROOT/"datasets/payslips-layout-v1"/(a.split+".jsonl.gz"),"rt") as f:
        for i,line in enumerate(f):
            if a.limit is not None and i>=a.limit:
                break
            record=json.loads(line)
            ident=f"{a.split}-{i:04d}"
            annotation=record["annotation"]
            (out/"pdf"/(ident+".pdf")).write_bytes(render(annotation))
            docs.append({"id":ident,"type":"PAYSTUB","sourceDocId":annotation["docid"],
                         "customerGroup":record["customerGroup"],"scalars":labels(annotation)})
    (out/"labels.json").write_text(json.dumps(docs,indent=2)+"\n")
    print(f"Rendered {len(docs)} {a.split} pages")
if __name__=="__main__":
    main()
