#!/usr/bin/env python3
"""Observe same-revision updates across two disposable local application instances."""
import argparse
from concurrent.futures import ThreadPoolExecutor
import json
from pathlib import Path
import shutil
from threading import Barrier
import time
from uuid import uuid4
from phase122_review_stress import call

def main():
    p=argparse.ArgumentParser()
    p.add_argument("--store",type=Path,required=True)
    p.add_argument("--output",type=Path,required=True)
    p.add_argument("--runs",type=int,default=10)
    a=p.parse_args()
    bases=["http://127.0.0.1:18082","http://127.0.0.1:18083"]
    source=next(x for x in a.store.glob("*.json") if json.loads(x.read_text()).get("httpStatus")==200)
    snapshot=json.loads(source.read_text()); results=[]
    for _ in range(a.runs):
        id=str(uuid4()); target=a.store/(id+".json"); history=a.store/(id+".review")
        n=json.loads(json.dumps(snapshot));n["response"]["documentId"]=id
        target.write_text(json.dumps(n));path="/api/v1/documents/"+id+"/review"
        try:
            deadline=time.monotonic()+15
            for base in bases:
                while call(base,path)[0]!=200:
                    if time.monotonic()>deadline:raise RuntimeError("Snapshot not visible")
                    time.sleep(.1)
            barrier=Barrier(2)
            def submit(base):
                barrier.wait()
                return call(base,path+"/lifecycle",{"action":"START","reason":"test","reviewer":"test"},uuid4(),0)[0]
            with ThreadPoolExecutor(max_workers=2) as pool:statuses=list(pool.map(submit,bases))
            # Observe persisted results after both requests have returned.
            reads=[call(base,path)[0] for base in bases]
            results.append({"writeStatuses":statuses,"readStatuses":reads,
                            "bothAccepted":statuses.count(201)>1})
        finally:
            target.unlink(missing_ok=True)
            if history.is_dir():shutil.rmtree(history)
    report={"scope":"Two local instances sharing a mounted directory; client-side barrier, no server-side synchronization hook",
            "runs":results,"doubleAcceptances":sum(r["bothAccepted"] for r in results),
            "status":"FAIL" if any(r["bothAccepted"] for r in results) else "NO_VIOLATION_OBSERVED"}
    a.output.write_text(json.dumps(report,indent=2)+"\n")
    print(report["status"],"double acceptances",report["doubleAcceptances"],"/",len(results))
    return 1 if report["status"]=="FAIL" else 0
if __name__=="__main__":raise SystemExit(main())
