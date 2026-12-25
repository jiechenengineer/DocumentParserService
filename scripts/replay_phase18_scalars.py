#!/usr/bin/env python3
"""Replay saved payroll proposals and OCR checks against the current grounding rules."""
import argparse
import json
from pathlib import Path
import subprocess
import xml.etree.ElementTree as ET
from evaluate_phase17 import exact, ROOT


def main():
    p=argparse.ArgumentParser()
    p.add_argument("--snapshots",type=Path,required=True)
    p.add_argument("--labels",type=Path,required=True)
    p.add_argument("--output",type=Path,required=True)
    a=p.parse_args()
    report=ROOT/"target/surefire-reports/TEST-service.PhaseOnePointEightTest.xml"
    properties=ET.parse(report).findall("./properties/property")
    cp=next(x.get("value") for x in properties if x.get("name")=="surefire.test.class.path")
    out=ROOT/"target/phase18-replay-classes"; out.mkdir(parents=True,exist_ok=True)
    subprocess.run(["javac","-cp",cp,"-d",str(out),str(ROOT/"scripts/Phase18ScalarReplay.java")],check=True)
    raw=out/"results.json"
    import os
    subprocess.run(["java","-cp",str(out)+os.pathsep+cp,"service.Phase18ScalarReplay",str(a.snapshots),str(raw)],check=True)
    replay=json.loads(raw.read_text()); labels=json.loads(a.labels.read_text())
    counts={"documents":len(labels),"labeled":0,"correct":0,"incorrect":0,"missing":0}; errors=[]
    for doc in labels:
        fields=replay.get(doc["id"],{})
        for field,expected in doc["scalars"].items():
            if field not in ("grossEarnings","grossEarningsYtd","netPay","netPayYtd") or expected is None: continue
            counts["labeled"]+=1
            actual=fields.get(field,{}).get("value")
            if actual is None: counts["missing"]+=1
            elif exact(expected,actual): counts["correct"]+=1
            else:
                counts["incorrect"]+=1
                errors.append({"document":doc["id"],"field":field,"expected":expected,"actual":actual})
    a.output.write_text(json.dumps({"method":"Saved proposals and OCR assessments, no new model calls",
        "counts":counts,"incorrectValues":errors},indent=2)+"\n")


if __name__=="__main__": main()
