#!/usr/bin/env python3
"""Score Phase 1.24 Maven snapshots against unchanged reference labels."""
from collections import Counter
from decimal import Decimal
import json
from phase122_evaluation import ROOT,dump
OUT=ROOT/"docs/evaluations/phase-1.24"

def norm(s):return " ".join(str(s or "").casefold().replace("_"," ").split())
def dec(v):return None if v is None else Decimal(str(v)).quantize(Decimal(".01"))
def val(row,k):return (row.get(k) or {}).get("value")
def signed(amount,direction):
    amount=dec(amount)
    if amount is None:return None
    direction=norm(direction)
    if direction=="debit":return -abs(amount)
    if direction=="credit" and amount>=0:return amount
    return None
def txtruth(r):return (r["transaction_date"],norm(r["description"]),
                      signed(r["amount"],r["transaction_type"]),norm(r["transaction_type"]))
def txactual(r):return (val(r,"transactionDate"),norm(val(r,"description")),
                        signed(val(r,"amount"),val(r,"direction")),norm(val(r,"direction")))
def category(s):
    # Fixed vocabulary for the existing source labels and displayed tax names.
    aliases={"federal income tax":"federal tax","social security tax":"social security",
             "medicare tax":"medicare","401 (k) *":"401k"}
    return aliases.get(norm(s),norm(s))
def deductions(r):return (category(r["type"]),dec(r["current_amount"]),dec(r.get("ytd_amount")))
def actual_ded(r):return (category(val(r,"description")),dec(val(r,"amount")),dec(val(r,"yearToDateAmount")))
def match(a,b):
    truth,found=Counter(a),Counter(b);matched=sum((truth&found).values())
    return {"expected":len(a),"predicted":len(b),"matched":matched,"missing":len(a)-matched,
            "extra":len(b)-matched,"duplicates":sum(max(0,n-max(1,truth[k])) for k,n in found.items())}

def main():
    out={"scope":"Development-exposed starter-pack verified subset; no independent validation","banks":[],"paystubs":[]}
    for typ in ("bank","paystub"):
        for i in range(3,7):
            id=f"{typ}_{i:02d}"
            label=json.loads((ROOT/f"starter-pack/labels/{id}.json").read_text())["fields"]
            response=json.loads((ROOT/f"target/evaluation-diagnostics/{id}.json").read_text())["response"]["extractedDocument"]
            if typ=="bank":
                a=[txtruth(r) for r in label["transactions"]];b=[txactual(r) for r in response["transactions"]]
                result=match(a,b)
                opening=dec(val(response,"beginningBalance"));closing=dec(val(response,"endingBalance"))
                calculated=None if opening is None or any(x[2] is None or x[3] not in ("debit","credit") for x in b) else opening+sum((x[2] for x in b),Decimal(0))
                result.update({"id":id,"balanceRollForward":None if calculated is None or closing is None else calculated==closing,
                               "accountAssociation":"Document-level only"})
                out["banks"].append(result)
            else:
                a=[deductions(r) for r in label["deductions"]];b=[actual_ded(r) for r in response["deductions"]]
                gross=dec(val(response,"grossEarnings"));net=dec(val(response,"netPay"))
                amounts=[r[1] for r in b]
                rec=None if gross is None or net is None or None in amounts else gross-sum(amounts,Decimal(0))==net
                out["paystubs"].append({"id":id,"deductions":match(a,b),"currentPeriodReconciles":rec})
    for name,rows in (("bankTotals",out["banks"]),("deductionTotals",[r["deductions"] for r in out["paystubs"]])):
        out[name]={k:sum(r[k] for r in rows) for k in ("expected","predicted","matched","missing","extra","duplicates")}
    dump(OUT/"reference-replay-results.json",out)
    print(out["bankTotals"],out["deductionTotals"])
if __name__=="__main__":main()
