#!/usr/bin/env python3
"""Trace the frozen Phase 1.6 synthetic bank holdout. Does not call the model."""
import json
from pathlib import Path
import re

ROOT = Path(__file__).resolve().parents[1]

def value(field):
    return field.get("value") if isinstance(field, dict) else field

def signature(row, expected=False):
    if expected:
        return (row["transactionDate"], row["description"].casefold(),
                abs(float(row["amount"])), row["direction"].upper())
    return (value(row.get("transactionDate")), str(value(row.get("description"))).casefold(),
            abs(float(value(row.get("amount")) or 0)), str(value(row.get("direction"))).upper())

def center(e):
    b = e.get("box")
    return (b["top"] + b["bottom"]) / 2 if b else None

def main():
    labels = json.loads((ROOT/"holdout/phase-1.6/labels.json").read_text())
    output = []
    for doc in labels:
        if doc["type"] != "BANK_STATEMENT":
            continue
        snap = json.loads((ROOT/"docs/evaluations/phase-1.7/baseline-snapshots"/(doc["id"]+".json")).read_text())
        actual = snap["response"]["extractedDocument"]["transactions"]
        remaining = list(actual)
        assessment = snap.get("collectionAssessment", {})
        cells = [e for e in snap.get("sourceElements", []) if e.get("row") is not None]
        for expected in doc["transactions"]:
            exact = next((r for r in remaining if signature(r) == signature(expected, True)), None)
            if exact is not None:
                remaining.remove(exact)
            date = expected["transactionDate"]
            month, day = int(date[5:7]), int(date[8:10])
            date_pattern = re.compile(rf"\b0?{month}/0?{day}/\d{{4}}\b")
            located = []
            for page in snap.get("ocrPages", []):
                elements = page.get("elements", [])
                for e in elements:
                    if not date_pattern.search(e.get("text", "")) or center(e) is None:
                        continue
                    peers = [p for p in elements if center(p) is not None and abs(center(p)-center(e)) <= 5]
                    located.append({"page": page["page"], "dateSourceId": e["id"],
                        "sourceElements": [{"id": p["id"], "text": p["text"], "box": p.get("box")}
                                           for p in peers],
                        "tableCellsOnPage": sum(c["page"] == page["page"] for c in cells)})
            location = located[0] if len(located) == 1 else None
            if exact is not None:
                reason = "EVALUATOR_MATCHING_FAILURE"
                detail = "Exact output exists; the original greedy description matcher consumed it for an earlier missing row."
            elif location and not location["tableCellsOnPage"]:
                reason = "PAGINATION_FAILURE" if assessment.get("recognizedTables", 0) else "COLLECTION_NOT_DISCOVERED"
                detail = "OCR contains the date and aligned amount; no Docling table cells on this page."
            else:
                reason = "UNKNOWN"
                detail = "Source association requires manual inspection."
            output.append({"document": doc["id"], "expected": expected, "actualExact": exact,
                "originalReportedExact": False, "location": location, "failureCategory": reason,
                "detail": detail, "collectionDiscoveredOnPage": bool(location and location["tableCellsOnPage"]),
                "documentCollectionDiscovered": bool(assessment.get("recognizedTables")),
                "detectedTables": assessment.get("tables", []),
                "validation": "NOT_REACHED" if exact is None else "ACCEPTED"})
    out = ROOT/"docs/evaluations/phase-1.7/phase16-transaction-trace.json"
    out.write_text(json.dumps({"source": "Phase 1.6 frozen synthetic holdout",
        "originalReportedExactRows": 0, "exactMultisetMatches": sum(r["actualExact"] is not None for r in output),
        "rows": output}, indent=2)+"\n")

if __name__ == "__main__":
    main()
