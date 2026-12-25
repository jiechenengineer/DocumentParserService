#!/usr/bin/env python3
"""Explain collection discrepancies using retained diagnostic snapshots.

Diagnostic pairing may use a unique amount when descriptions differ. It never
changes the exact matching used by evaluate_collections.py.
"""
import argparse
import json
import pathlib
import re
from evaluate_collections import normalize, number_equal, unwrap


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--diagnostics", type=pathlib.Path, required=True)
    parser.add_argument("--ground-truth", type=pathlib.Path, required=True)
    parser.add_argument("--output", type=pathlib.Path, required=True)
    parser.add_argument("--snapshot-manifest", type=pathlib.Path,
                        help="Map fixture names to UUID filenames in a retained diagnostics directory")
    args = parser.parse_args()
    ground = json.loads(args.ground_truth.read_text())["documents"]
    manifest = json.loads(args.snapshot_manifest.read_text()) if args.snapshot_manifest else {}
    audit = {}
    for doc, reference in ground.items():
        diagnostic = json.loads((args.diagnostics / f"{manifest.get(doc, doc)}.json").read_text())
        output = diagnostic.get("response", {}).get("extractedDocument", {})
        elements = {e["id"]: e for e in diagnostic.get("sourceElements", []) if e.get("id")}
        elements.update({e["id"]: e for e in diagnostic.get("collectionSourceElements", []) if e.get("id")})
        ocr_lines = [e for page in diagnostic.get("ocrPages", []) for e in page.get("elements", [])]
        doc_audit = {}
        for category in ("transactions", "earnings", "deductions", "employerContributions"):
            expected = reference.get(category, [])
            actual = output.get("otherEarnings" if category == "earnings" else category, [])
            used, findings = set(), []
            for target in expected:
                candidates = [i for i, row in enumerate(actual) if i not in used and
                              normalize(unwrap(row.get("description"))) == normalize(target.get("description"))]
                if len(candidates) > 1:
                    candidates = [i for i in candidates if number_equal(unwrap(actual[i].get("amount")),
                                  target.get("amount"), absolute=category == "transactions")]
                pairing = "DESCRIPTION" if len(candidates) == 1 else "UNPAIRED"
                if not candidates:
                    candidates = [i for i, row in enumerate(actual) if i not in used and
                                  number_equal(unwrap(row.get("amount")), target.get("amount"),
                                               absolute=category == "transactions")]
                    if len(candidates) == 1:
                        pairing = "UNIQUE_AMOUNT_DIAGNOSTIC_ONLY"
                row = actual[candidates[0]] if len(candidates) == 1 else {}
                if row:
                    used.add(candidates[0])
                mapping = ({"date": ("transactionDate", "transaction_date"), "description": ("description", "description"),
                            "amount": ("amount", "amount"), "direction": ("direction", "transaction_type")}
                           if category == "transactions" else
                           {k: (k, k) for k in ("description", "amount", "yearToDateAmount")})
                for field, (actual_key, expected_key) in mapping.items():
                    value, wanted = unwrap(row.get(actual_key)), target.get(expected_key)
                    if field in ("description", "direction"):
                        equal = normalize(value) == normalize(wanted)
                    elif field == "amount":
                        equal = number_equal(value, wanted, absolute=category == "transactions")
                    else:
                        equal = value == wanted
                    if equal:
                        continue
                    item = row.get(actual_key) or {}
                    evidence = item.get("evidence") or {} if isinstance(item, dict) else {}
                    element = elements.get(evidence.get("sourceId"), {})
                    quote = evidence.get("quote") or ""
                    terms = [str(x) for x in (value, wanted, target.get("description")) if x is not None]
                    related = [e for e in ocr_lines if any(normalize(t) and normalize(t) in normalize(e.get("text"))
                               for t in terms)][:8]
                    findings.append({"field": field, "expectedRow": target, "actualValue": value,
                        "pairing": pairing, "evidence": evidence, "sourceRow": element.get("row"),
                        "sourceColumn": element.get("column"), "ocrTextMatches": [
                            {"id": e.get("id"), "page": e.get("page"), "text": e.get("text"),
                             "confidence": e.get("confidence")} for e in related],
                        "cause": ("Row absent or description unpaired" if not row else
                                  "Description differs; inspect row association" if field == "description" else
                                  "Value absent or differs; inspect cited cell and OCR"),
                        "recoverability": "REVIEW_SOURCE" if related else "UNESTABLISHED"})
            for i, row in enumerate(actual):
                if i not in used:
                    findings.append({"cause": "Unpaired output row", "actualRow": row,
                                     "recoverability": "REVIEW_SOURCE"})
            doc_audit[category] = findings
        audit[doc] = doc_audit
    args.output.write_text(json.dumps({"method": "OCR text matches are candidates for review, not proof of spatial association",
                                      "documents": audit}, indent=2) + "\n")


if __name__ == "__main__":
    main()
