#!/usr/bin/env python3
"""Summarize collection evidence and independent labels for the development set."""
import argparse
from collections import Counter
import json
from pathlib import Path
from evaluate_phase17 import ROOT, tx_score


def audit(snapshots):
    truth=json.loads((ROOT/"docs/evaluations/phase-1.5/collection-ground-truth.json").read_text())["documents"]
    result={}
    for ident,labels in sorted(truth.items()):
        if not ident.startswith("bank_"): continue
        snapshot=json.loads((snapshots/(ident+".json")).read_text())
        assessment=snapshot.get("collectionAssessment",{})
        actual=snapshot.get("response",{}).get("extractedDocument",{}).get("transactions",[])
        expected=[{"transactionDate":r["transaction_date"],"description":r["description"],
                   "amount":r["amount"],"direction":r["transaction_type"]} for r in labels["transactions"]]
        discovery=assessment.get("transactionDiscovery",{})
        result[ident]={"rowScore":tx_score(expected,actual),"status":assessment.get("status"),
            "coverage":assessment.get("coverage"),"unresolvedRows":assessment.get("unresolvedRows"),
            "malformedAmounts":assessment.get("malformedAmounts"),
            "balanceConflicts":assessment.get("runningBalanceConflicts"),
            "balanceDiscrepancies":assessment.get("runningBalanceDiscrepancies"),
            "possibleBoundaryGaps":len(assessment.get("possibleUnrepresentedRows",[])),
            "discoveryReasons":dict(Counter(r.get("reason") for r in discovery.get("rowEvidence",[]))),
            "discoveryIntegrity":assessment.get("discoveryIntegrity")}
    return result


def main():
    p=argparse.ArgumentParser()
    p.add_argument("--snapshots",type=Path,required=True)
    p.add_argument("--output",type=Path,required=True)
    a=p.parse_args()
    a.output.write_text(json.dumps(audit(a.snapshots),indent=2)+"\n")


if __name__=="__main__": main()
