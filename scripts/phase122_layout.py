#!/usr/bin/env python3
"""Controlled synthetic PDF transformations, with frozen expectations."""
import argparse
import json
from pathlib import Path
import subprocess
import os
import xml.etree.ElementTree as ET
from phase122_evaluation import ROOT, OUT, WORK, BASE_LINES, pdf, sha, dump, parse, same

LAY=ROOT/"target/phase122-layout"
VARIANTS={"native":None,"raster72":72,"raster150":150,"raster300":300,
          "jpeg20":150,"rotate90":150,"skew4":150,"lowcontrast":150,
          "smallfont":None,"tightrows":None,"widecolumns":None,"tableborders":None,"smallpage":None,"multipage":None}

def jpeg_pdf(data,w,h):
    # The source page is US letter. Quarter-turn images use the rotated page.
    pw,ph=(792,612) if w>h else (612,792)
    stream=f"q {pw} 0 0 {ph} 0 0 cm /Im0 Do Q\n".encode()
    objects=[b"<< /Type /Catalog /Pages 2 0 R >>",b"<< /Type /Pages /Kids [3 0 R] /Count 1 >>",
      f"<< /Type /Page /Parent 2 0 R /MediaBox [0 0 {pw} {ph}] /Resources << /XObject << /Im0 4 0 R >> >> /Contents 5 0 R >>".encode(),
      f"<< /Type /XObject /Subtype /Image /Width {w} /Height {h} /ColorSpace /DeviceRGB /BitsPerComponent 8 /Filter /DCTDecode /Length {len(data)} >>\nstream\n".encode()+data+b"\nendstream",
      f"<< /Length {len(stream)} >>\nstream\n".encode()+stream+b"endstream"]
    out=bytearray(b"%PDF-1.4\n");offsets=[0]
    for i,obj in enumerate(objects,1):
        offsets.append(len(out));out.extend(f"{i} 0 obj\n".encode()+obj+b"\nendobj\n")
    start=len(out);out.extend(f"xref\n0 {len(offsets)}\n0000000000 65535 f \n".encode())
    for offset in offsets[1:]:out.extend(f"{offset:010d} 00000 n \n".encode())
    out.extend(f"trailer << /Size {len(offsets)} /Root 1 0 R >>\nstartxref\n{start}\n%%EOF\n".encode())
    return bytes(out)

def layout_pdf(mode):
    width,height=(540,720) if mode=="smallpage" else (612,792)
    def text(x,y,s):
        return f"BT /F1 12 Tf 1 0 0 1 {x} {y} Tm ({s}) Tj ET\n"
    if mode in ("widecolumns","tableborders"):
        stream="".join(text(45,height-40-i*22,line) for i,line in enumerate(BASE_LINES[:6]))
        stream+=text(45,height-180,"Gross Pay")+text(390 if mode=="widecolumns" else 250,height-180,"3200.00")
        stream+=text(45,height-205,"Net Pay")+text(390 if mode=="widecolumns" else 250,height-205,"2428.69")
        if mode=="tableborders":
            for y in (height-165,height-190,height-215):stream+=f"40 {y} m 350 {y} l S\n"
            for x in (40,230,350):stream+=f"{x} {height-165} m {x} {height-215} l S\n"
    else:
        stream="".join(text(45,height-40-i*22,line) for i,line in enumerate(BASE_LINES))
    pages=[stream]
    if mode=="multipage":
        pages.append(text(45,height-40,"Pay Stub")+text(45,height-65,"Statement continuation"))
    # Objects 1/2 are catalog/page tree, 3 is the font, then page/stream pairs.
    kids=" ".join(f"{4+2*i} 0 R" for i in range(len(pages)))
    objects=[b"<< /Type /Catalog /Pages 2 0 R >>",
       f"<< /Type /Pages /Kids [{kids}] /Count {len(pages)} >>".encode(),
       b"<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>"]
    for i,stream in enumerate(pages):
        data=stream.encode("ascii")
        objects.append(f"<< /Type /Page /Parent 2 0 R /MediaBox [0 0 {width} {height}] /Resources << /Font << /F1 3 0 R >> >> /Contents {5+2*i} 0 R >>".encode())
        objects.append(f"<< /Length {len(data)} >>\nstream\n".encode()+data+b"endstream")
    out=bytearray(b"%PDF-1.4\n");offsets=[0]
    for i,obj in enumerate(objects,1):
        offsets.append(len(out));out.extend(f"{i} 0 obj\n".encode()+obj+b"\nendobj\n")
    start=len(out);out.extend(f"xref\n0 {len(offsets)}\n0000000000 65535 f \n".encode())
    for offset in offsets[1:]:out.extend(f"{offset:010d} 00000 n \n".encode())
    out.extend(f"trailer << /Size {len(offsets)} /Root 1 0 R >>\nstartxref\n{start}\n%%EOF\n".encode())
    return bytes(out)

def freeze():
    LAY.mkdir(parents=True,exist_ok=True)
    src=LAY/"source.pdf";src.write_bytes(pdf(BASE_LINES))
    classes=LAY/"classes";classes.mkdir(exist_ok=True)
    props=ET.parse(ROOT/"target/surefire-reports/TEST-service.PhaseOnePointEightTest.xml").findall("./properties/property")
    cp=next(p.get("value") for p in props if p.get("name")=="surefire.test.class.path")
    subprocess.run(["javac","-proc:none","-cp",cp,"-d",str(classes),str(ROOT/"scripts/Phase122ImageTransform.java")],check=True)
    rows=[]
    for name,dpi in VARIANTS.items():
        dest=LAY/(name+".pdf")
        if name=="native":dest.write_bytes(src.read_bytes())
        elif name in ("widecolumns","tableborders","smallpage","multipage"):dest.write_bytes(layout_pdf(name))
        elif name in ("smallfont","tightrows"):
            dest.write_bytes(pdf(BASE_LINES,size=8 if name=="smallfont" else 12,spacing=12 if name=="tightrows" else 22))
        else:
            jpg=LAY/(name+".jpg")
            wh=subprocess.check_output(["java","-Djava.awt.headless=true","-cp",str(classes)+os.pathsep+cp,
                "Phase122ImageTransform",str(src),str(jpg),name,str(dpi)],text=True).splitlines()[-1].split()
            dest.write_bytes(jpeg_pdf(jpg.read_bytes(),*map(int,wh)))
        rows.append({"id":name,"sha256":sha(dest.read_bytes()),"expected":{"payDate":"2026-04-06","grossEarnings":3200,"netPay":2428.69}})
    manifest=OUT/"layout-probe-manifest.json"
    if manifest.exists() and json.loads(manifest.read_text())!=rows: raise SystemExit("Layout manifest changed")
    dump(manifest,rows)

def run(base):
    rows=json.loads((OUT/"layout-probe-manifest.json").read_text())
    dest=LAY/"predictions.json"
    if dest.exists():raise SystemExit("Predictions already frozen")
    predictions=[]
    for row in rows:
        data=(LAY/(row["id"]+".pdf")).read_bytes()
        if sha(data)!=row["sha256"]:raise SystemExit("Layout fixture changed")
        status,response=parse(data,base)
        fields={}
        for field,expected in row["expected"].items():
            actual=response.get("extractedDocument",{}).get(field,{})
            value=actual.get("value"); accepted=value is not None and actual.get("status")=="EXTRACTED"
            outcome=("CORRECT" if same(expected,value) else "INCORRECT") if accepted else "ABSTAINED"
            fields[field]={"value":value,"status":actual.get("status"),"outcome":outcome}
        predictions.append({"id":row["id"],"httpStatus":status,"fields":fields})
        dump(dest,predictions);print(row["id"],status,flush=True)
    dump(OUT/"layout-probe-results.json",{"scope":"Controlled synthetic transformations of one document",
      "results":predictions,"predictionsSha256":sha(dest.read_bytes())})

if __name__=="__main__":
    p=argparse.ArgumentParser();p.add_argument("action",choices=("freeze","run"));p.add_argument("--base",default="http://127.0.0.1:18082")
    a=p.parse_args()
    if a.action=="freeze":freeze()
    else:run(a.base)
