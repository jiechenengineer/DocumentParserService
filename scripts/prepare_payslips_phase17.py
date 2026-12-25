#!/usr/bin/env python3
"""Import the pinned, MIT licensed Payslips annotations for evaluation only."""
import argparse
import gzip
import hashlib
import json
from pathlib import Path
import re
import shutil
import subprocess

ROOT = Path(__file__).resolve().parents[1]
COMMIT = "ec64d17fa94d876b1834760594340a058dac5106"
OUT = ROOT / "datasets/payslips-layout-v1"

def group(name):
    match = re.search(r"Customer[_ ]*0*(\d+)", name, re.I)
    if not match:
        raise ValueError("Cannot establish customer group")
    return str(int(match.group(1)))

def main():
    p = argparse.ArgumentParser()
    p.add_argument("checkout", type=Path)
    args = p.parse_args()
    commit = subprocess.check_output(["git", "-C", str(args.checkout), "rev-parse", "HEAD"], text=True).strip()
    if commit != COMMIT:
        raise SystemExit("Unexpected upstream revision")
    splits = {"development": [], "validation": [], "holdout": []}
    groups = {k: set() for k in splits}
    for upstream in ("train", "test"):
        for file in sorted((args.checkout / upstream / "annotations").glob("*.json")):
            customer = group(file.name)
            bucket = int(hashlib.sha256(("phase17:" + customer).encode()).hexdigest()[:8], 16) % 5
            split = "holdout" if upstream == "test" else ("validation" if bucket == 0 else "development")
            groups[split].add(customer)
            splits[split].append({"sourceName": file.name, "customerGroup": customer,
                                  "annotation": json.loads(file.read_text())})
    for a in groups:
        for b in groups:
            if a < b and groups[a] & groups[b]:
                raise SystemExit("Customer groups cross splits")
    OUT.mkdir(parents=True, exist_ok=True)
    manifest = {"version": "payslips-layout-v1", "source": "https://github.com/buthaya/payslips",
                "revision": COMMIT, "license": "MIT", "modality": "anonymized text and layout; no original images",
                "splitPolicy": "upstream test is final holdout; upstream train grouped by customer, hash bucket 0 for validation",
                "limitations": ["No transaction labels or bank statements", "Template identity unavailable",
                                "PDFs are rendered derivatives, not original documents"], "splits": {}}
    for split, records in splits.items():
        raw = "".join(json.dumps(r, ensure_ascii=False, separators=(",", ":")) + "\n" for r in records).encode()
        compressed = gzip.compress(raw, mtime=0)
        (OUT / (split + ".jsonl.gz")).write_bytes(compressed)
        manifest["splits"][split] = {"pages": len(records), "customerGroups": len(groups[split]),
                                     "sha256": hashlib.sha256(compressed).hexdigest()}
    shutil.copyfile(args.checkout / "LICENSE", OUT / "LICENSE")
    (OUT / "manifest.json").write_text(json.dumps(manifest, indent=2) + "\n")

if __name__ == "__main__":
    main()
