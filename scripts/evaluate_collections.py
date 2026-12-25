#!/usr/bin/env python3
"""Score retained collection outputs against an independent reference."""
import argparse
import collections
import json
import pathlib
import re


def unwrap(field):
    return field.get("value") if isinstance(field, dict) else field


def normalize(text):
    return " ".join(re.sub(r"[^a-z0-9]+", " ", str(text or "").lower()).split())


def number_equal(actual, expected, absolute=False):
    if actual is None or expected is None:
        return actual is None and expected is None
    try:
        a, e = float(actual), float(expected)
        return abs(a) == abs(e) if absolute else a == e
    except (TypeError, ValueError):
        return False


def score_rows(expected, actual, kind):
    used, exact = set(), 0
    matched_rows = 0
    fields = ("date", "description", "amount", "direction") if kind == "transaction" else (
        "description", "amount", "yearToDateAmount")
    field_exact = collections.Counter()
    for target in expected:
        candidates = [(i, row) for i, row in enumerate(actual) if i not in used and
                      normalize(unwrap(row.get("description"))) == normalize(target.get("description"))]
        if kind == "transaction":
            dated = [(i, row) for i, row in candidates if unwrap(row.get("transactionDate")) == target.get("transaction_date")]
            if dated:
                candidates = dated
        if len(candidates) > 1:
            valued = [(i, row) for i, row in candidates if number_equal(unwrap(row.get("amount")),
                      target.get("amount"), absolute=kind == "transaction")]
            if valued:
                candidates = valued
        match = candidates[0] if candidates else None
        checks = {key: False for key in fields}
        if match:
            index, row = match
            used.add(index)
            matched_rows += 1
            if kind == "transaction":
                checks = {
                    "date": unwrap(row.get("transactionDate")) == target.get("transaction_date"),
                    "description": normalize(unwrap(row.get("description"))) == normalize(target.get("description")),
                    "amount": number_equal(unwrap(row.get("amount")), target.get("amount"), absolute=True),
                    "direction": normalize(unwrap(row.get("direction"))) == normalize(target.get("transaction_type")),
                }
            else:
                checks = {
                    "description": normalize(unwrap(row.get("description"))) == normalize(target.get("description")),
                    "amount": number_equal(unwrap(row.get("amount")), target.get("amount")),
                    "yearToDateAmount": number_equal(unwrap(row.get("yearToDateAmount")), target.get("yearToDateAmount")),
                }
        for name, ok in checks.items():
            field_exact[name] += int(ok)
        exact += int(all(checks.values()))
    signatures=[]
    for row in actual:
        if kind == "transaction":
            signatures.append((unwrap(row.get("transactionDate")), normalize(unwrap(row.get("description"))),
                               unwrap(row.get("amount")), normalize(unwrap(row.get("direction")))))
        else:
            signatures.append((normalize(unwrap(row.get("description"))), unwrap(row.get("amount")),
                               unwrap(row.get("yearToDateAmount"))))
    populated = evidence = 0
    value_names = ("transactionDate", "description", "amount", "direction") if kind == "transaction" else (
        "description", "amount", "yearToDateAmount")
    for row in actual:
        for name in value_names:
            item = row.get(name)
            if unwrap(item) is not None:
                populated += 1
                evidence_obj = item.get("evidence") or {} if isinstance(item, dict) else {}
                if evidence_obj.get("sourceId") and evidence_obj.get("quote"):
                    evidence += 1
    return {"expectedRows": len(expected), "predictedRows": len(actual), "exactRows": exact,
            "rowAccuracy": exact / len(expected) if expected else None,
            "rowCompleteness": matched_rows / len(expected) if expected else None,
            "fieldComparisons": {name: len(expected) for name in fields},
            "exactFieldMatches": dict(field_exact),
            "fieldAccuracy": sum(field_exact.values()) / (len(expected) * len(fields)) if expected else None,
            "extraRows": max(0, len(actual) - len(used)),
            "duplicateRows": len(signatures) - len(set(signatures)),
            "populatedFieldValues": populated, "valuesWithEvidence": evidence,
            "valuesMissingEvidence": populated - evidence}


def audit_accepted(expected, actual, kind):
    """Audit emitted values independently of row accuracy. Unpaired rows need review."""
    remaining = set(range(len(expected)))
    findings = []
    for row in actual:
        desc = normalize(unwrap(row.get("description")))
        candidates = [i for i in remaining if normalize(expected[i].get("description")) == desc]
        if len(candidates) > 1:
            if kind == "transaction":
                dated = [i for i in candidates if expected[i].get("transaction_date") == unwrap(row.get("transactionDate"))]
                if dated:
                    candidates = dated
        if len(candidates) > 1:
            candidates = [i for i in candidates if number_equal(unwrap(row.get("amount")),
                          expected[i].get("amount"), absolute=kind == "transaction")]
        if len(candidates) != 1:
            findings.append({"result": "UNPAIRED_REVIEW", "actual": row})
            continue
        index = candidates[0]
        remaining.remove(index)
        target = expected[index]
        fields = {"description": normalize(unwrap(row.get("description"))) == normalize(target.get("description")),
                  "amount": number_equal(unwrap(row.get("amount")), target.get("amount"), absolute=kind == "transaction")}
        if kind == "transaction":
            fields.update(date=unwrap(row.get("transactionDate")) == target.get("transaction_date"),
                          direction=normalize(unwrap(row.get("direction"))) == normalize(target.get("transaction_type")))
        else:
            fields["yearToDateAmount"] = number_equal(unwrap(row.get("yearToDateAmount")), target.get("yearToDateAmount"))
        for key, ok in fields.items():
            actual_key = {"date": "transactionDate"}.get(key, key)
            if not ok and unwrap(row.get(actual_key)) is not None:
                findings.append({"result": "INCORRECT_ACCEPTED", "field": key, "expectedRow": target,
                                 "actual": row.get(actual_key)})
    return findings


def payroll_category_audit(ground, output):
    categories = ("earnings", "deductions", "employerContributions")
    matched = correct = 0
    unpaired = 0
    for category in categories:
        for row in output.get("otherEarnings" if category == "earnings" else category, []):
            candidates = [kind for kind in categories for target in ground.get(kind, [])
                          if normalize(unwrap(row.get("description"))) == normalize(target.get("description"))
                          and number_equal(unwrap(row.get("amount")), target.get("amount"))]
            if len(candidates) == 1:
                matched += 1
                correct += int(candidates[0] == category)
            else:
                unpaired += 1
    return {"matchedRows": matched, "correctCategories": correct, "unpairedRows": unpaired,
            "accuracyOnMatchedRows": correct / matched if matched else None}


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--diagnostics", type=pathlib.Path, default=pathlib.Path("target/evaluation-diagnostics"))
    parser.add_argument("--ground-truth", type=pathlib.Path,
                        default=pathlib.Path("docs/evaluations/phase-1.5/collection-ground-truth.json"))
    parser.add_argument("--output", type=pathlib.Path,
                        default=pathlib.Path("docs/evaluations/phase-1.5/collection-accuracy.json"))
    args = parser.parse_args()
    reference = json.loads(args.ground_truth.read_text())["documents"]
    categories = {"transactions": "transaction", "earnings": "earnings", "deductions": "deductions",
                  "employerContributions": "employerContributions"}
    accum = {name: {"expectedRows": 0, "exactRows": 0, "fieldCorrect": collections.Counter(),
                    "fieldCount": collections.Counter(), "extraRows": 0, "duplicateRows": 0,
                    "populatedFieldValues": 0, "valuesWithEvidence": 0} for name in categories.values()}
    per_document = {}
    accepted_audit = {}
    category_audit = {}
    for document_id, ground in reference.items():
        path = args.diagnostics / f"{document_id}.json"
        if not path.exists():
            raise SystemExit(f"Missing diagnostic snapshot for {document_id}")
        diagnostic = json.loads(path.read_text())
        output = diagnostic.get("response", {}).get("extractedDocument", {})
        category_audit[document_id] = payroll_category_audit(ground, output)
        doc_summary = {}
        accepted_audit[document_id] = {}
        for input_name, category in categories.items():
            actual_name = "otherEarnings" if input_name == "earnings" else input_name
            expected = ground.get(input_name, [])
            actual = output.get(actual_name, [])
            result = score_rows(expected, actual, category)
            accepted_audit[document_id][input_name] = audit_accepted(expected, actual, category)
            doc_summary[input_name] = result
            acc = accum[category]
            acc["expectedRows"] += result["expectedRows"]
            acc["exactRows"] += result["exactRows"]
            acc["extraRows"] += result["extraRows"]
            acc["duplicateRows"] += result["duplicateRows"]
            acc["populatedFieldValues"] += result["populatedFieldValues"]
            acc["valuesWithEvidence"] += result["valuesWithEvidence"]
            for name, count in result["fieldComparisons"].items():
                acc["fieldCount"][name] += count
            for name, count in result["exactFieldMatches"].items():
                acc["fieldCorrect"][name] += count
        per_document[document_id] = doc_summary
    summary = {}
    for category, acc in accum.items():
        field_count = sum(acc["fieldCount"].values())
        summary[category] = {"expectedRows": acc["expectedRows"], "exactRows": acc["exactRows"],
                             "rowAccuracy": acc["exactRows"] / acc["expectedRows"] if acc["expectedRows"] else None,
                             "fieldComparisons": dict(acc["fieldCount"]),
                             "exactFieldMatches": dict(acc["fieldCorrect"]),
                             "fieldAccuracy": sum(acc["fieldCorrect"].values()) / field_count if field_count else None,
                             "extraRows": acc["extraRows"], "duplicateRows": acc["duplicateRows"],
                             "populatedFieldValues": acc["populatedFieldValues"],
                             "valuesWithEvidence": acc["valuesWithEvidence"],
                             "valuesMissingEvidence": acc["populatedFieldValues"] - acc["valuesWithEvidence"]}
    args.output.parent.mkdir(parents=True, exist_ok=True)
    for category, result in summary.items():
        docs_key = {"transaction": "transactions"}.get(category, category)
        predicted = sum(d[docs_key]["predictedRows"] for d in per_document.values())
        result["predictedRows"] = predicted
        result["exactRowRecall"] = result["rowAccuracy"]
        result["rowCompleteness"] = (sum(d[docs_key]["rowCompleteness"] * d[docs_key]["expectedRows"]
            for d in per_document.values() if d[docs_key]["expectedRows"]) / result["expectedRows"]
            if result["expectedRows"] else None)
        result["duplicateRate"] = result["duplicateRows"] / predicted if predicted else 0
        if category == "transaction":
            result["directionAccuracy"] = result["exactFieldMatches"].get("direction", 0) / result["expectedRows"] if result["expectedRows"] else None
    args.output.write_text(json.dumps({"method":"one-to-one exact description association after lowercase alphanumeric punctuation normalization; transaction amount compared by magnitude and separate direction; no fuzzy matching","categories":summary,"documents":per_document,"acceptedValueAudit":accepted_audit,"payrollCategoryAudit":category_audit}, indent=2) + "\n")
    print(json.dumps(summary, indent=2))


if __name__ == "__main__":
    main()
