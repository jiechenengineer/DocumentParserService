#!/usr/bin/env python3
"""Freeze or verify the Phase 1.21 input tree and historical evidence."""
import argparse
import hashlib
import json
from pathlib import Path
import subprocess

ROOT=Path(__file__).resolve().parents[1]
OUT=ROOT/"docs/evaluations/phase-1.22/baseline-manifest.json"
SOURCE=Path("/Users/j/Documents/projects/DocumentParserService/DocumentParserService-phase-1.21")
BASE="0670b8cd5e17142f44ecd447e3674b831edf3dd9"

def digest(path): return hashlib.sha256(path.read_bytes()).hexdigest()
def git(root,*args): return subprocess.check_output(["git","-C",str(root),*args],text=True).strip()
def files():
    roots=[ROOT/"src",ROOT/"starter-pack",ROOT/"datasets/payslips-layout-v1",
           ROOT/"docs/evaluations/starter-pack-ground-truth"]
    roots += [ROOT/f"docs/evaluations/phase-1.{i}" for i in range(13,22)]
    return sorted(p for r in roots for p in r.rglob("*") if p.is_file())
def run(freeze):
    if git(ROOT,"rev-parse","HEAD")!=BASE: raise SystemExit("Unexpected base commit")
    manifest=json.loads((ROOT/"docs/evaluations/starter-pack-ground-truth/ground-truth-manifest.json").read_text())
    pairs=[]
    for d in manifest["documents"]:
        for entry in [*d["source_pdfs"],d["label_json"]]:
            p=ROOT/entry["path"]
            pairs.append({"path":entry["path"],"expected":entry["sha256"],"actual":digest(p) if p.exists() else None})
    if any(x["expected"]!=x["actual"] for x in pairs): raise SystemExit("Dataset fingerprint mismatch")
    entries={str(p.relative_to(ROOT)):digest(p) for p in files()}
    baseline_mismatches=[name for name,h in entries.items() if not (SOURCE/name).is_file() or digest(SOURCE/name)!=h]
    if baseline_mismatches: raise SystemExit("Phase 1.21 baseline differs: "+str(baseline_mismatches))
    data={"baseCommit":BASE,"implementationCommit":None,
          "implementationNote":"Phase 1.21 changes are uncommitted on its branch. File fingerprints identify the effective implementation.",
          "referenceFileCount":len(pairs),"referenceFiles":pairs,"files":entries,
          "phase21SourceBranch":git(SOURCE,"branch","--show-current")}
    if freeze:
        if OUT.exists(): raise SystemExit("Manifest already exists")
        OUT.write_text(json.dumps(data,indent=2)+"\n")
    else:
        old=json.loads(OUT.read_text())
        if data!=old: raise SystemExit("Frozen tree changed")
    print(f"{len(pairs)} reference fingerprints and {len(entries)} baseline files match")
if __name__=="__main__":
    p=argparse.ArgumentParser();p.add_argument("action",choices=("freeze","verify"))
    run(p.parse_args().action=="freeze")
