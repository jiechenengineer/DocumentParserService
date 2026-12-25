#!/usr/bin/env python3
"""Summarize the Phase 1.5 run against the preserved Phase 1.4 scalar baseline."""
import collections
import json
import pathlib

ROOT = pathlib.Path(__file__).resolve().parents[1]
OUT = ROOT / "docs/evaluations/phase-1.5"
DIAGNOSTICS = ROOT / "target/evaluation-diagnostics"


def main():
    baseline = json.loads((ROOT / "docs/evaluations/phase-1.4/scalar-evaluation.json").read_text())
    current = json.loads((ROOT / "target/evaluation-report.json").read_text())
    collections_report = json.loads((OUT / "collection-accuracy.json").read_text())
    old = {d["id"]: d for d in baseline["documentResults"]}
    transitions = collections.Counter()
    reconciliation = collections.defaultdict(collections.Counter)
    documents = {}
    retained = lost = 0
    for doc in current["documentResults"]:
        name = doc["id"]
        fields = doc["fields"]
        for field, result in fields.items():
            previous = old[name]["fields"][field]
            transitions[f'{previous["status"]}->{result["status"]}'] += 1
            if previous.get("exactMatch"):
                retained += int(result.get("exactMatch", False))
                lost += int(not result.get("exactMatch", False))
        snapshot = json.loads((DIAGNOSTICS / f"{name}.json").read_text())
        checks = {v["rule"]: v for v in snapshot["response"]["trustAssessment"]["validations"]}
        for rule, check in checks.items():
            reconciliation[rule][check["status"]] += 1
        documents[name] = {"scalarExact": sum(bool(v.get("exactMatch")) for v in fields.values()),
            "classification": doc.get("detectedType"), "collectionStatus": doc.get("collectionStatus"),
            "collections": collections_report["documents"][name], "reconciliation": checks,
            "payrollCategoryAudit": collections_report["payrollCategoryAudit"][name]}
    audit_counts = collections.Counter()
    for doc in collections_report["acceptedValueAudit"].values():
        for findings in doc.values():
            audit_counts.update(f["result"] for f in findings)
    scalar = {"denominator": current["labeledMappedFields"], "exact": current["exactMatchFields"],
              "precision": current["exactMatchFields"] / current["fieldStatuses"].get("EXTRACTED", 1),
              "recall": current["exactMatchAccuracy"], "incorrectAccepted": current["incorrectExtractedValues"],
              "previousExactRetained": retained, "previousExactLost": lost}
    summary = {"scalar": scalar, "statusTransitions": dict(transitions), "collectionValueAudit": dict(audit_counts),
               "reconciliation": dict(reconciliation), "documents": documents,
               "shouldFailResults": current["shouldFailResults"]}
    (OUT / "scalar-evaluation.json").write_text(json.dumps(current, indent=2) + "\n")
    (OUT / "run-summary.json").write_text(json.dumps(summary, indent=2) + "\n")
    print(json.dumps({k: v for k, v in summary.items() if k != "documents"}, indent=2))


if __name__ == "__main__":
    main()
