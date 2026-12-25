#!/usr/bin/env python3
"""Summarize labeled scalar outcomes without including document values."""
import argparse
from collections import defaultdict, Counter
import json
from pathlib import Path
from evaluate_phase17 import exact


def breakdown(docs, snapshots):
    fields = defaultdict(Counter)
    for doc in docs:
        response = snapshots[doc["id"]].get("response", {})
        extracted = response.get("extractedDocument", {})
        for name, expected in doc.get("scalars", {}).items():
            if expected is None:
                continue
            value = (extracted.get(name) or {}).get("value")
            result = "missing" if value is None else "correct" if exact(expected, value) else "incorrect"
            fields[name].update(["expected", result])
    return {name: dict(counts) for name, counts in sorted(fields.items())}


def main():
    p = argparse.ArgumentParser()
    p.add_argument("--labels", type=Path, required=True)
    p.add_argument("--snapshots", type=Path, required=True)
    p.add_argument("--output", type=Path, required=True)
    a = p.parse_args()
    docs = json.loads(a.labels.read_text())
    snapshots = {d["id"]: json.loads((a.snapshots / (d["id"] + ".json")).read_text()) for d in docs}
    a.output.write_text(json.dumps(breakdown(docs, snapshots), indent=2) + "\n")


if __name__ == "__main__":
    main()
