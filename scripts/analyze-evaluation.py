#!/usr/bin/env python3
"""Explain each labelled field using retained diagnostics. Run from the project root."""
import argparse
import datetime as dt
import json
import pathlib
import re
from decimal import Decimal, InvalidOperation

parser = argparse.ArgumentParser()
parser.add_argument("run", type=pathlib.Path, help="Directory containing report.json and diagnostics/")
args = parser.parse_args()
run = args.run
report_path = run / "report.json"
if not report_path.exists():
    report_path = run / "evaluation-report.json"
report = json.loads(report_path.read_text())
paths = dict(re.findall(r'Map.entry\("([^"]+)","([^"]+)"\)',
                        pathlib.Path("src/test/java/service/StarterPackEvaluationIT.java").read_text()))


def leaves(value, prefix=""):
    if isinstance(value, dict):
        for key, child in value.items():
            yield from leaves(child, prefix + "." + key if prefix else key)
    elif value is not None and not isinstance(value, list):
        yield prefix, value


def variants(value):
    text = str(value).strip()
    result = {text.lower()}
    try:
        date = dt.date.fromisoformat(text)
        for fmt in ("%m/%d/%Y", "%m/%d/%y", "%B %d, %Y", "%b %d, %Y"):
            result.add(date.strftime(fmt).lower())
        result.add(f"{date.month}/{date.day}/{date.year}")
    except ValueError:
        pass
    try:
        n = Decimal(text)
        result.update((f"{n:,.2f}", f"{n:.2f}"))
    except InvalidOperation:
        pass
    return result


def matches(value, elements):
    needles = variants(value)
    return [{"id": e["id"], "page": e["page"], "text": e["text"]}
            for e in elements if any(n in e["text"].lower() for n in needles if n)]


results = []
for document in report["documentResults"]:
    name = document["id"]
    labels = json.loads(pathlib.Path("starter-pack/labels", name + ".json").read_text())
    expected = {paths[k]: v for k, v in leaves(labels["fields"]) if k in paths}
    diagnostic_dir = run / "diagnostics"
    if not diagnostic_dir.exists():
        diagnostic_dir = run / "evaluation-diagnostics"
    diagnostic = json.loads((diagnostic_dir / (name + ".json")).read_text())
    docling = diagnostic.get("doclingSourceElements", diagnostic.get("sourceElements", []))
    image = [e for p in diagnostic.get("ocrPages", []) for e in p.get("elements", [])]
    fields = []
    for field, value in expected.items():
        d = diagnostic.get("fields", {}).get(field, {})
        evaluation = document["fields"].get(field, {})
        status = evaluation.get("status", "NO_RESPONSE_FIELD")
        candidates = d.get("candidates", [])
        source_hits, image_hits = matches(value, docling), matches(value, image)
        reasons = sorted({c["rejectionReason"] for c in candidates if c.get("rejectionReason")})
        ocr_flags = sorted({flag for c in candidates for flag in (c.get("ocr") or {}).get("indicators", [])})
        if evaluation.get("exactMatch"):
            cause = "CORRECT"
        elif status == "NO_RESPONSE_FIELD":
            cause = "DOCUMENT_NOT_COMPLETED:" + document["outcome"]
        elif d.get("reason") == "CONFLICTING_SUPPORTED_CANDIDATES":
            cause = "CONFLICTING_SUPPORTED_CANDIDATES"
        elif status == "UNREADABLE":
            cause = "INDEPENDENT_NUMERIC_VERIFICATION_UNRESOLVED"
        elif status == "EXTRACTED":
            cause = "INCORRECT_VALUE_ACCEPTED"
        elif reasons:
            cause = "CANDIDATE_REJECTED:" + ",".join(reasons)
        elif source_hits or image_hits:
            cause = "EXPECTED_VALUE_TEXT_PRESENT_ASSOCIATION_OR_PROPOSAL_MISSING"
        else:
            cause = "NO_MATCHING_READING_OR_PROPOSAL"
        fields.append({"field": field, "expected": value, "mappedValue": d.get("mappedValue"),
                       "status": status, "exactMatch": evaluation.get("exactMatch", False),
                       "observedCause": cause, "candidateRejections": reasons, "ocrIndicators": ocr_flags,
                       "matchingDoclingElements": source_hits, "matchingImageElements": image_hits,
                       "candidates": candidates})
    results.append({"document": name, "classification": document["detectedType"], "fields": fields})
output = {"note": "Causes describe observed pipeline gates. Matching text is a diagnostic lead and does not establish field meaning.",
          "documents": results}
(run / "field-audit.json").write_text(json.dumps(output, indent=2, ensure_ascii=False))
