#!/usr/bin/env python3
"""Exercise review state transitions on disposable copies in the isolated local store."""
import argparse
from concurrent.futures import ThreadPoolExecutor
from datetime import datetime, timezone
import json
from pathlib import Path
from threading import Barrier
import time
from urllib import request,error
from uuid import uuid4

def call(base,path,body=None,key=None,revision=None):
    headers={}
    if body is not None: headers["Content-Type"]="application/json"
    if key is not None:headers["Idempotency-Key"]=str(key)
    if revision is not None:headers["If-Match"]=str(revision)
    req=request.Request(base+path,data=None if body is None else json.dumps(body).encode(),headers=headers)
    try:
        with request.urlopen(req,timeout=30) as r:return r.status,json.load(r)
    except error.HTTPError as e:
        try:return e.code,json.load(e)
        except ValueError:return e.code,{}

def main():
    p=argparse.ArgumentParser()
    p.add_argument("--store",type=Path,required=True)
    p.add_argument("--base",default="http://127.0.0.1:18082")
    p.add_argument("--output",type=Path,required=True)
    a=p.parse_args()
    source=next(x for x in a.store.glob("*.json") if json.loads(x.read_text()).get("httpStatus")==200)
    snapshot=json.loads(source.read_text())
    created=[]
    def fresh():
        id=str(uuid4()); n=json.loads(json.dumps(snapshot))
        if "response" in n:n["response"]["documentId"]=id
        (a.store/(id+".json")).write_text(json.dumps(n))
        created.append(id)
        return id,"/api/v1/documents/"+id+"/review"
    def transition(path,action,rev,key=None):
        return call(a.base,path+"/lifecycle",{"action":action,"reason":"functional test","reviewer":"test"},key or uuid4(),rev)
    results={}
    try:
        id,path=fresh()
        for i,action in enumerate(("START","REJECT","REOPEN","START","APPROVE")):
            status,_=transition(path,action,i); assert status==201,(action,status)
        status,review=call(a.base,path)
        results["transitions"]={"status":status,"state":review.get("reviewState"),"revision":review.get("reviewRevision")}
        assert review.get("reviewState")=="APPROVED" and review.get("reviewRevision")==5
        id,path=fresh()
        barrier=Barrier(12)
        def race(_):
            barrier.wait();return transition(path,"START",0)[0]
        with ThreadPoolExecutor(max_workers=12) as pool:statuses=list(pool.map(race,range(12)))
        _,review=call(a.base,path)
        results["sameRevisionConcurrent"]={"statuses":statuses,"revision":review.get("reviewRevision"),"state":review.get("reviewState")}
        assert statuses.count(201)==1 and statuses.count(409)==11 and review.get("reviewRevision")==1
        id,path=fresh();key=uuid4();barrier=Barrier(12)
        def retry(_):
            barrier.wait();return transition(path,"START",0,key)[0]
        with ThreadPoolExecutor(max_workers=12) as pool:statuses=list(pool.map(retry,range(12)))
        _,review=call(a.base,path)
        results["duplicateDelivery"]={"statuses":statuses,"revision":review.get("reviewRevision")}
        assert statuses.count(201)==1 and statuses.count(200)==11 and review.get("reviewRevision")==1
        id,path=fresh()
        history=a.store/(id+".review");history.mkdir()
        # Reverse timestamp and insertion order to check authoritative revisions.
        for rev,state in [(3,"REJECTED"),(1,"IN_PROGRESS"),(2,"REOPENED")]:
            (history/(str(rev)+".json")).write_text(json.dumps({"revision":rev,"decisionId":str(rev),
                "timestamp":"2026-01-01T00:00:0"+str(4-rev)+"Z","reviewState":state,"kind":"LIFECYCLE"}))
        _,review=call(a.base,path)
        results["outOfOrder"]={"revisions":[x["revision"] for x in review.get("reviewHistory",[])],"state":review.get("reviewState")}
        assert results["outOfOrder"]["revisions"]==[1,2,3] and review.get("reviewState")=="REJECTED"
        (history/"duplicate.json").write_text(json.dumps({"revision":2,"decisionId":"duplicate","reviewState":"IN_PROGRESS"}))
        status,_=call(a.base,path);results["conflictingRevision"]={"status":status};assert status==409
        id,path=fresh();history=a.store/(id+".review")
        history.write_text("synthetic persistence obstruction")
        key=uuid4();status,_=transition(path,"START",0,key)
        history.unlink()
        # The host and container share a mounted directory. Wait for the
        # application to observe removal before testing the retry itself.
        deadline=time.monotonic()+10
        visibility=[]
        while True:
            visible,_=call(a.base,path)
            visibility.append(visible)
            if visible==200:break
            if time.monotonic()>=deadline:raise RuntimeError("Store removal not visible")
            time.sleep(.1)
        retry_status,_=transition(path,"START",0,key)
        replay_status,_=transition(path,"START",0,key)
        _,review=call(a.base,path)
        results["persistenceFailureAndRetry"]={"failureStatus":status,"retryStatus":retry_status,
             "replayStatus":replay_status,"revision":review.get("reviewRevision"),"visibilityStatuses":visibility}
        assert status==500 and retry_status==201 and replay_status==200 and review.get("reviewRevision")==1
        id,path=fresh();history=a.store/(id+".review");history.mkdir()
        (history/"legacy.json").write_text(json.dumps({"decisionId":"legacy","timestamp":"2026-01-01T00:00:00Z",
             "reviewState":"IN_PROGRESS","kind":"LIFECYCLE"}))
        status,_=transition(path,"REJECT",1);_,review=call(a.base,path)
        results["legacy"]={"status":status,"state":review.get("reviewState"),"revision":review.get("reviewRevision")}
        assert status==201 and review.get("reviewState")=="REJECTED"
        results["status"]="PASS"
    except Exception as e:
        results["status"]="FAIL";results["error"]=repr(e)
        raise
    finally:
        a.output.write_text(json.dumps(results,indent=2)+"\n")
        # Only remove the uniquely generated disposable copies, never the source.
        import shutil
        for id in created:
            (a.store/(id+".json")).unlink(missing_ok=True)
            d=a.store/(id+".review")
            if d.is_dir():shutil.rmtree(d)
            elif d.exists():d.unlink()

if __name__=="__main__":main()
