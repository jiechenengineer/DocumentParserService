#!/usr/bin/env python3
"""Controlled two-process review tests against the isolated PostgreSQL database."""
import argparse,ctypes, json, random, time
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path
from uuid import uuid4
from phase122_review_stress import call

class Database:
    def __init__(self,dsn):
        self.lib=ctypes.CDLL('/opt/homebrew/opt/postgresql@17/lib/postgresql/libpq.dylib')
        for name,args,ret in [
            ('PQconnectdb',[ctypes.c_char_p],ctypes.c_void_p),('PQstatus',[ctypes.c_void_p],ctypes.c_int),
            ('PQexec',[ctypes.c_void_p,ctypes.c_char_p],ctypes.c_void_p),
            ('PQresultStatus',[ctypes.c_void_p],ctypes.c_int),('PQntuples',[ctypes.c_void_p],ctypes.c_int),
            ('PQnfields',[ctypes.c_void_p],ctypes.c_int),('PQgetvalue',[ctypes.c_void_p,ctypes.c_int,ctypes.c_int],ctypes.c_char_p),
            ('PQerrorMessage',[ctypes.c_void_p],ctypes.c_char_p),('PQclear',[ctypes.c_void_p],None),
            ('PQfinish',[ctypes.c_void_p],None)]:
            f=getattr(self.lib,name);f.argtypes=args;f.restype=ret
        self.conn=self.lib.PQconnectdb(dsn.encode())
        if self.lib.PQstatus(self.conn)!=0:raise RuntimeError(self.lib.PQerrorMessage(self.conn).decode())
    def query(self,sql):
        r=self.lib.PQexec(self.conn,sql.encode())
        try:
            if self.lib.PQresultStatus(r) not in (1,2):raise RuntimeError(self.lib.PQerrorMessage(self.conn).decode())
            return [[self.lib.PQgetvalue(r,i,j).decode() for j in range(self.lib.PQnfields(r))]
                    for i in range(self.lib.PQntuples(r))]
        finally:self.lib.PQclear(r)
    def close(self):self.lib.PQfinish(self.conn)

def main():
    p=argparse.ArgumentParser();p.add_argument('--store',type=Path,required=True)
    p.add_argument('--output',type=Path,required=True);p.add_argument('--trials',type=int,default=1000)
    p.add_argument('--dsn',default='host=localhost port=15423 dbname=document_parser')
    a=p.parse_args();bases=['http://127.0.0.1:18082','http://127.0.0.1:18083']
    lock=Database(a.dsn);observer=Database(a.dsn);rng=random.Random(123)
    results=[];failed=0
    def action(base,id,key,rev,act='START'):
        return call(base,'/api/v1/documents/'+id+'/review/lifecycle',
                    {'action':act,'reason':'controlled test','reviewer':'test'},key,rev)[0]
    try:
        with ThreadPoolExecutor(max_workers=4) as pool:
            for trial in range(a.trials):
                id=str(uuid4());path=a.store/(id+'.json')
                path.write_text('{"httpStatus":200,"response":{"extractedDocument":{}}}')
                keys=[str(uuid4()),str(uuid4())]
                route=[0,1];rng.shuffle(route)
                # Establish the head before holding its database row lock.
                for base in bases:
                    code,_=call(base,'/api/v1/documents/'+id+'/review')
                    if code!=200:raise RuntimeError(('initial read',code))
                lock.query('BEGIN')
                try:
                    lock.query(f"SELECT revision FROM review_head WHERE document_id='{id}' FOR UPDATE")
                    futures=[pool.submit(action,bases[i],id,keys[i],0) for i in route]
                    deadline=time.monotonic()+15
                    while True:
                        waiting=int(observer.query("SELECT count(*) FROM pg_stat_activity WHERE wait_event_type='Lock' "
                            "AND query LIKE 'SELECT revision FROM review_head WHERE document_id=%'")[0][0])
                        if waiting>=2:break
                        if time.monotonic()>deadline:raise RuntimeError('Both requests did not reach the database lock')
                        time.sleep(.005)
                    lock.query('COMMIT')
                except BaseException:
                    lock.query('ROLLBACK');raise
                codes=[f.result() for f in futures]
                by_instance=dict(zip(route,codes))
                winner=next((i for i,c in by_instance.items() if c==201),None)
                replay=action(bases[1-winner],id,keys[winner],0) if winner is not None else None
                stale=action(bases[0],id,str(uuid4()),0)
                head,events,distinct=observer.query(
                    f"SELECT h.revision,count(e.revision),count(DISTINCT e.submission_id) FROM review_head h "
                    f"LEFT JOIN review_event e USING(document_id) WHERE h.document_id='{id}' GROUP BY h.revision")[0]
                ok=sorted(codes)==[201,409] and replay==200 and stale==409 and (head,events,distinct)==('1','1','1')
                failed+=not ok
                results.append({'trial':trial,'documentId':id,'instances':route,'expectedRevision':0,
                    'submissionIds':keys,'outcomes':by_instance,'databaseWaiters':waiting,'replay':replay,
                    'stale':stale,'headRevision':int(head),'events':int(events),'distinctSubmissions':int(distinct),'pass':ok})
                if (trial+1)%100==0:print(trial+1,'trials, failures',failed,flush=True)
    finally:
        lock.close();observer.close()
        a.output.write_text(json.dumps({'configuration':{'instances':bases,'database':'PostgreSQL',
          'criticalSection':'Both requests observed waiting on the held database row lock before release',
          'arrivalOrder':'seeded shuffle','trialsRequested':a.trials},'completed':len(results),'failures':failed,
          'doubleAcceptances':sum(list(r['outcomes'].values()).count(201)>1 for r in results),
          'staleAcceptances':sum(r['stale']==201 for r in results),
          'inconsistentStates':sum(r['headRevision']!=r['events'] for r in results),
          'trials':results},indent=2)+'\n')
    return 0 if failed==0 and len(results)==a.trials else 1
if __name__=='__main__':raise SystemExit(main())
